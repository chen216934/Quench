/*
 * Quench —— Minecraft Paper 锻剑玩法插件
 * Copyright (C) 2026 SkyLegacy
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.skylegacy.quench;

import com.skylegacy.quench.core.QuenchBlueprint;
import com.skylegacy.quench.core.QuenchCore;
import com.skylegacy.quench.core.QuenchItem;
import com.skylegacy.quench.core.QuenchItemType;
import com.skylegacy.quench.core.QuenchTraitRegistry;
import com.skylegacy.quench.event.QuenchActivationEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Quench 1.2.0 —— 锻剑玩法 + 通用锻造核心（附属兼容层）
 *
 * <p>服主需求（完整版见交接文档《新项目_SkyForge_锻剑_需求与设计.md》）：</p>
 * <ul>
 *   <li>领一炉 = 铁砧 ×1 + 石剑 ×3 + 锤子 ×1（背包要够 5 格）；</li>
 *   <li>每天免费 2 炉，之后 1000 旧币一炉；取消接单罚 100 旧币；</li>
 *   <li>所有发放物打 PDC 标记，<b>非发放的同类物品一律无效</b>；</li>
 *   <li>剑没有攻击力/剑技，不能放置；锤子只是用来敲。</li>
 * </ul>
 *
 * <p>1.2.0 起，写死在"剑"上的判定挪进了 {@link QuenchCore}（类型 / 词条 / 蓝图 / 激活四张表），
 * 附属插件通过 {@link QuenchAPI} 注册自己的玩法；<b>没有附属时核心自己就是完整玩法，
 * 数值与文案与 1.1.0 一致</b>。</p>
 */
public final class QuenchPlugin extends JavaPlugin implements CommandExecutor {

    /** 全部 PDC 键（集中管理，见 {@link ForgeKeys}） */
    private ForgeKeys keys;

    private File stateFile;
    private YamlConfiguration state;

    /** 1.2.0：类型 / 词条 / 蓝图 / 激活 都在这里 */
    private QuenchCore core;

    private ForgePricing pricing;

    private ForgeGame game;
    private ForgeSale sale;
    private Economy economy;

    /** 玩法是否已经挂上（待机时是 false，一个监听器都不注册） */
    private boolean booted;

    public Economy economy() {
        return economy;
    }

    /** 核心注册表容器（内部用；附属请走 {@link QuenchAPI}）。 */
    public QuenchCore core() {
        return core;
    }

    /** 每个玩家当前这一炉的状态（还剩几把没处理完、铁砧/营火位置、开始时间、客人订单）。 */
    public static final class Round {
        public java.util.UUID owner;
        public String id;
        public org.bukkit.Location anvil;
        public org.bukkit.Location campfire;
        /** 【0.6.0】水淬用的炼药锅 */
        public org.bukkit.Location cauldron;
        public int remaining = 3;
        public long startedAt = System.currentTimeMillis();
        /** 【0.6.0】放铁砧时的朝向（剑一直用这个方向，不随玩家实时转） */
        public float yaw;
        /** 【P5】这一炉的客人订单（领炉时就定下来） */
        public ForgeOrder order;
    }

    private final java.util.Map<java.util.UUID, Round> rounds =
            new java.util.concurrent.ConcurrentHashMap<java.util.UUID, Round>();

    public Round roundOf(java.util.UUID id) {
        return rounds.get(id);
    }

    public void putRound(Round round) {
        if (round != null && round.owner != null) {
            rounds.put(round.owner, round);
        }
    }

    /**
     * 【P5】一把剑只算一次数：已经结算过（收藏/卖过）的剑再次碎裂或再收藏时不再扣把数。
     * 回炉重开的剑因此可以随便再敲、再卖，不会把"三把"的名额吃掉两次。
     *
     * <p>【1.2.1 修】原来只判断"有没有 settled 标记"，不判断"是哪一炉的"。
     * 一把带着<b>上一炉</b>标记的剑（回炉 / 收藏过再卖）到这里会被直接 return，
     * 这一炉的名额就永远减不到 0 → 铁砧和锤子不会收场（服主报的"最后一把卖完不收场"）。
     * 现在只有"已经在本炉结算过"才跳过，旧炉的标记照常扣名额。</p>
     */
    public void consumeOnce(Round round, ItemStack sword, String why) {
        if (round == null || sword == null) {
            return;
        }
        String settled = tagOf(sword, keys.settled);
        if (settled != null && !settled.isEmpty() && settled.equals(round.id)) {
            return;
        }
        String roundId = tagOf(sword, keys.round);
        if (roundId != null && !roundId.isEmpty()) {
            ItemMeta meta = sword.getItemMeta();
            if (meta != null) {
                meta.getPersistentDataContainer().set(keys.settled, PersistentDataType.STRING, roundId);
                sword.setItemMeta(meta);
            }
        }
        consume(round, why);
    }

    /** 消耗一把（碎裂 / 售出 / 蹲右键收藏）。三把都用完就收掉铁砧和营火。 */
    public void consume(Round round, String why) {
        if (round == null) {
            return;
        }
        round.remaining -= 1;
        Player player = Bukkit.getPlayer(round.owner);
        if (round.remaining > 0) {
            if (player != null && player.isOnline()) {
                player.sendMessage("§7[锻剑] 这一把已处理（" + why + "），本炉还剩 §f" + round.remaining + " §7把。");
            }
            return;
        }
        // 三把都处理完：铁砧 + 营火熄灭消失
        clearStructure(round);
        rounds.remove(round.owner);
        if (player != null && player.isOnline()) {
            player.sendMessage("§6§l[锻剑] §r§7三把都处理完了，铁砧和营火熄灭了。可以开下一炉。");
        }
    }

    /** 把这一炉的铁砧 / 营火 / 炼药锅从世界里抹掉，并回收锤子。 */
    public void clearStructure(Round round) {
        if (round == null) {
            return;
        }
        try {
            if (round.anvil != null && round.anvil.getBlock().getType() == Material.ANVIL) {
                round.anvil.getBlock().setType(Material.AIR);
            }
            if (round.campfire != null && round.campfire.getBlock().getType() == Material.CAMPFIRE) {
                round.campfire.getBlock().setType(Material.AIR);
            }
            if (round.cauldron != null
                    && round.cauldron.getBlock().getType() == Material.WATER_CAULDRON) {
                round.cauldron.getBlock().setType(Material.AIR);
            }
        } catch (Throwable ignored) {
        }
        // 【0.6.0】收场时把锤子收回（服主要求）
        Player owner = Bukkit.getPlayer(round.owner);
        if (owner != null && owner.isOnline()) {
            retrieveHammer(owner);
        }
    }

    /** 把玩家身上这一炉的锤子收走。 */
    public void retrieveHammer(Player player) {
        org.bukkit.inventory.ItemStack[] contents = player.getInventory().getContents();
        boolean changed = false;
        for (int i = 0; i < contents.length; i++) {
            org.bukkit.inventory.ItemStack item = contents[i];
            if (item == null || item.getType() == Material.AIR) {
                continue;
            }
            if (QuenchItem.KIND_HAMMER.equals(tagOf(item, keys.kind))) {
                player.getInventory().setItem(i, null);
                changed = true;
            }
        }
        if (changed) {
            player.updateInventory();
            player.sendMessage("§7[锻剑] 这一炉结束了，锤子已回收。");
        }
    }

    /** 超时（1 小时）：铁砧、营火、剑胚全部消失。 */
    private void sweepTimeouts() {
        long now = System.currentTimeMillis();
        long limit = Math.max(60, getConfig().getInt("round-timeout-seconds", 3600)) * 1000L;

        java.util.Iterator<java.util.Map.Entry<java.util.UUID, Round>> it = rounds.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<java.util.UUID, Round> entry = it.next();
            Round round = entry.getValue();
            if (now - round.startedAt < limit) {
                continue;
            }
            clearStructure(round);
            it.remove();
            Player player = Bukkit.getPlayer(round.owner);
            if (player != null && player.isOnline()) {
                removeForgeItems(player);
                player.sendMessage("§c[锻剑] 这一炉超时了（超过 "
                        + (limit / 60000L) + " 分钟），铁砧、营火和没敲完的剑胚都消失了。");
            } else {
                // 人不在线也把状态清掉，下次上线手里残留的会被 removeForgeItems 一起清
                round.owner = round.owner;
            }
        }
    }

    /** 收走玩家身上所有"锻剑发放物"（超时/取消时用）。已经收藏（settled）的剑算玩家私产，不动。 */
    public int removeForgeItems(Player player) {
        int removed = 0;
        org.bukkit.inventory.ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            org.bukkit.inventory.ItemStack item = contents[i];
            if (item == null || item.getType() == Material.AIR) {
                continue;
            }
            if (tagOf(item, keys.kind) != null && !isSettled(item)) {
                player.getInventory().setItem(i, null);
                removed++;
            }
        }
        player.updateInventory();
        return removed;
    }

    /** 这把剑是不是已经"结算过"（收藏/售出过），是的话就是玩家自己的东西了。 */
    private boolean isSettled(ItemStack item) {
        String settled = tagOf(item, keys.settled);
        return settled != null && !settled.isEmpty();
    }

    private int freeRoundsPerDay = 2;
    private int roundPrice = 1000;
    private int cancelFine = 100;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        keys = new ForgeKeys(this);

        stateFile = new File(getDataFolder(), "state.yml");
        state = YamlConfiguration.loadConfiguration(stateFile);

        // 【1.2.0】通用锻造核心：类型 / 词条 / 蓝图 / 激活 四张注册表
        core = new QuenchCore(keys, this::boot);
        QuenchCore.install(core);

        readConfig();

        // 【0.6.0】经济适配：Vault → 计分板 → 无（结果落盘，不重复探测）
        this.economy = new Economy(this);
        this.economy.load();

        // 【1.0.0】对外 API：附属包通过 QuenchAPI.get() 访问
        QuenchAPI.install(this);

        if (getCommand("forge") != null) {
            getCommand("forge").setExecutor(this);
        }

        /*
         * 【1.2.0】激活握手：
         *   1) 先给已启用的附属发一次 QuenchActivationEvent（它们可以当场激活）；
         *   2) activation.required=false（默认）时，核心自己激活自己 —— 行为和 1.1.0 完全一样；
         *   3) 还是没人激活 = 待机：不挂监听器、不生成任何东西，只记日志。
         */
        Bukkit.getPluginManager().callEvent(new QuenchActivationEvent(this, core.activation()));
        if (!core.activation().required() && !core.activation().active()) {
            core.activation().activate(getName());
        }
        if (!core.activation().active()) {
            getLogger().info("Quench " + getDescription().getVersion()
                    + " 已加载，但通用锻造核心在待机（activation.required=true 且没有附属激活）。");
            getLogger().info("自测：/forge activate　|　附属：打开时调用 QuenchAPI.get().activate(this)");
            return;
        }

        getLogger().info("Quench " + getDescription().getVersion() + " enabled（每日免费 "
                + freeRoundsPerDay + " 炉，之后 " + roundPrice + " 旧币/炉，取消罚 " + cancelFine
                + "，词条 " + core.traits().size() + " 个 / 升级 "
                + Math.round(core.traits().chance() * 100) + "% 得）");
    }

    /**
     * 【1.2.0】挂上玩法：监听器 + 超时巡检。只挂一次。
     *
     * <p>被激活握手调用（{@code /forge activate}、附属激活、或者默认自己激活自己）。
     * 待机状态下这个世界里不会有任何锻炉，{@code /forge} 也不会发东西。</p>
     */
    public void boot() {
        if (booted) {
            return;
        }
        booted = true;

        this.game = new ForgeGame(this);
        Bukkit.getPluginManager().registerEvents(game, this);

        this.sale = new ForgeSale(this);
        Bukkit.getPluginManager().registerEvents(sale, this);

        // 每分钟巡检一次超时炉子（1 小时）
        Bukkit.getScheduler().runTaskTimer(this, this::sweepTimeouts, 200L, 1200L);

        getLogger().info("通用锻造核心已激活（激活方：" + core.activation().ownerText()
                + "；类型 " + core.itemTypes().size() + " / 词条 " + core.traits().size()
                + " / 蓝图 " + core.blueprints().size() + "，/forge 发放蓝图："
                + core.blueprints().primaryId() + "）");
    }

    /** 玩法挂上了没有（待机 = false）。 */
    public boolean booted() {
        return booted;
    }

    /** 读配置（onEnable 与 /forge reload 共用）。 */
    private void readConfig() {
        reloadConfig();
        freeRoundsPerDay = Math.max(0, getConfig().getInt("free-rounds-per-day", 2));
        roundPrice = Math.max(0, getConfig().getInt("round-price", 1000));
        cancelFine = Math.max(0, getConfig().getInt("cancel-fine", 100));

        core.activation().setRequired(getConfig().getBoolean("activation.required", false));

        // 内置 8 条词条照旧从 config 重建；附属注册的词条不受影响
        core.traits().load(getConfig());
        core.baseRate(level -> baseRate(level));

        if (pricing == null) {
            pricing = new ForgePricing(core.traits(), getConfig());
        } else {
            pricing.load(getConfig());
        }
        loadOffsets();
    }

    // ================================================================== 成功率 / 入神 / 概率（0.5.1）

    private static int clampLevel(int level) {
        return Math.max(0, Math.min(5, level));
    }

    /** 该等级的初始成功率：0 级 100、每级 -10，再加 success-bonus（默认 +10 点）。 */
    public double baseRate(int level) {
        double base = 100.0D - clampLevel(level) * 10.0D;
        double bonus = getConfig().getDouble("success-bonus", 10.0D);
        return Math.max(1.0D, Math.min(100.0D, base + bonus));
    }

    /** 每锤掉多少（下限 / 上限）。 */
    public double rateDropMin() {
        return Math.max(0.0D, getConfig().getDouble("rate-drop-min", 1.5D));
    }

    public double rateDropMax() {
        return Math.max(rateDropMin(), getConfig().getDouble("rate-drop-max", 2.0D));
    }

    /** 成功率最低压到多少（敲到这里基本就敲不动了，可以按 F 放弃）。 */
    public double minRate() {
        return Math.max(0.0D, Math.min(100.0D, getConfig().getDouble("min-success-rate", 5.0D)));
    }

    /** 低于这个成功率，action bar 会提示可以按 F 放弃。 */
    public double abandonHintRate() {
        return Math.max(0.0D, getConfig().getDouble("abandon-hint-rate", 35.0D));
    }

    // ---- 0.5.2：命中/失手的分配改成按等级走 ----

    /** 命中里"成功 +1"的份额。 */
    public double hitSuccessShare() {
        return clamp01(getConfig().getDouble("hit-success", 0.62D));
    }

    /** 命中里"大成功 +3"的份额（剩下的都是"不变"）。 */
    public double hitBigShare() {
        double big = clamp01(getConfig().getDouble("hit-big", 0.36D));
        return Math.min(big, Math.max(0.0D, 1.0D - hitSuccessShare()));
    }

    /** 失手里"什么事都没发生"的份额。 */
    public double missNothingShare() {
        return clamp01(getConfig().getDouble("miss-nothing", 0.03D));
    }

    /** 失手里"碎裂"的份额：按等级给，低级高（防刷钱）、高级低（让 5 级有活路）。 */
    public double breakShare(int level) {
        int lv = clampLevel(level);
        java.util.List<Double> list = null;
        try {
            list = getConfig().getDoubleList("break-share-by-level");
        } catch (Throwable ignored) {
        }
        if (list == null || list.size() < 6) {
            double[] def = {0.50D, 0.45D, 0.35D, 0.25D, 0.15D, 0.10D};
            return def[lv];
        }
        Double v = list.get(lv);
        return v == null ? 0.0D : clamp01(v.doubleValue());
    }

    /** 失手里"损坏（掉 1 次成功）"的份额 = 1 - 碎裂 - 无事。 */
    public double damageShare(int level) {
        double damage = 1.0D - breakShare(level) - missNothingShare();
        return Math.max(0.0D, damage);
    }

    public int zenNeedMin() {
        return Math.max(1, Math.min(50, getConfig().getInt("zen-min-hammers", 6)));
    }

    public int zenNeedMax() {
        return Math.max(zenNeedMin(), Math.min(50, getConfig().getInt("zen-max-hammers", 8)));
    }

    public int rollZenNeed(Random random) {
        int min = zenNeedMin();
        int max = zenNeedMax();
        return min + random.nextInt(max - min + 1);
    }

    public int zenCharges() {
        return Math.max(1, Math.min(20, getConfig().getInt("zen-charges", 4)));
    }

    // ================================================================== 剑的摆放位置微调（/forge tune）

    private File offsetsFile;
    private double offX;
    private double offY;
    private double offZ;
    private double offYaw;
    /** 【0.6.1】剑的手/臂姿势（度）：默认 90/0/90 = 平躺 */
    private double poseX = 90.0D;
    private double poseY = 0.0D;
    private double poseZ = 90.0D;
    /** 【0.6.3】水淬时剑自己的朝向（和铁砧/营火那套分开，互不影响） */
    private double quenchYaw = 0.0D;
    /** 【0.6.8】铁砧方块朝向：auto / north / south / east / west */
    private String anvilFace = "auto";
    /** 【0.6.4】水淬剑的姿势（纵轴在这里调） */
    private double qPoseX = 0.0D;
    private double qPoseY = 0.0D;
    private double qPoseZ = 0.0D;

    /** 【0.5.4】剑的"视觉中心"在盔甲架本地坐标里的位置（手臂在肩偏 -0.31，再沿剑身半格）。 */
    private double centerX = -0.68D;
    private double centerZ = -0.49D;

    /** 剑拿在手里时贴图自带 55° 的 roll，落到平面上就是歪 35°；默认把它转回来。 */
    private static final double DEFAULT_YAW = 150.0D;

    private void loadOffsets() {
        if (offsetsFile == null) {
            offsetsFile = new File(getDataFolder(), "display.yml");
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(offsetsFile);
        offX = yml.getDouble("x", 0.10D);
        offY = yml.getDouble("y", 0.0D);
        offZ = yml.getDouble("z", 0.0D);
        offYaw = yml.getDouble("yaw", DEFAULT_YAW);
        poseX = yml.getDouble("pose-x", 90.0D);
        poseY = yml.getDouble("pose-y", 0.0D);
        poseZ = yml.getDouble("pose-z", 90.0D);
        quenchYaw = yml.getDouble("quench-yaw", 0.0D);
        anvilFace = yml.getString("anvil-face", "auto");
        qPoseX = yml.getDouble("quench-pose-x", 0.0D);
        qPoseY = yml.getDouble("quench-pose-y", 0.0D);
        qPoseZ = yml.getDouble("quench-pose-z", 0.0D);
        centerX = yml.getDouble("center-x", -0.68D);
        centerZ = yml.getDouble("center-z", -0.49D);
    }

    private void saveOffsets() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("x", offX);
        yml.set("y", offY);
        yml.set("z", offZ);
        yml.set("yaw", offYaw);
        yml.set("pose-x", poseX);
        yml.set("pose-y", poseY);
        yml.set("pose-z", poseZ);
        yml.set("quench-yaw", quenchYaw);
        yml.set("anvil-face", anvilFace);
        yml.set("quench-pose-x", qPoseX);
        yml.set("quench-pose-y", qPoseY);
        yml.set("quench-pose-z", qPoseZ);
        yml.set("center-x", centerX);
        yml.set("center-z", centerZ);
        try {
            yml.save(offsetsFile);
        } catch (Exception e) {
            getLogger().warning("保存 display.yml 失败: " + e.getMessage());
        }
    }

    public double offsetX() {
        return offX;
    }

    public double offsetY() {
        return offY;
    }

    public double offsetZ() {
        return offZ;
    }

    /** 盔甲架的水平朝向（度），用来把斜着的剑转正。 */
    public double quenchYaw() { return quenchYaw; }

    public String anvilFace() { return anvilFace; }

    public void setAnvilFace(String face) { anvilFace = face == null ? "auto" : face.toLowerCase(); saveOffsets(); }

    public double quenchPoseX() { return qPoseX; }
    public double quenchPoseY() { return qPoseY; }
    public double quenchPoseZ() { return qPoseZ; }

    public double poseX() { return poseX; }
    public double poseY() { return poseY; }
    public double poseZ() { return poseZ; }

    public double offsetYaw() {
        return offYaw;
    }

    public double centerX() {
        return centerX;
    }

    public double centerZ() {
        return centerZ;
    }

    public void nudgeOffset(String axis, double delta) {
        if ("x".equals(axis)) {
            offX += delta;
        } else if ("y".equals(axis)) {
            offY += delta;
        } else if ("z".equals(axis)) {
            offZ += delta;
        } else if ("yaw".equals(axis)) {
            offYaw += delta;
        } else if ("qyaw".equals(axis)) {
            quenchYaw += delta;
        } else if ("px".equals(axis)) {
            poseX += delta;
        } else if ("py".equals(axis)) {
            poseY += delta;
        } else if ("pz".equals(axis)) {
            poseZ += delta;
        } else if ("cx".equals(axis)) {
            centerX += delta;
        } else if ("cz".equals(axis)) {
            centerZ += delta;
        }
        saveOffsets();
    }

    public void resetOffsets() {
        offX = 0.10D;
        offY = 0.0D;
        offZ = 0.0D;
        offYaw = DEFAULT_YAW;
        centerX = -0.68D;
        centerZ = -0.49D;
        saveOffsets();
    }

    public ForgeGame game() {
        return game;
    }

    @Override
    public void onDisable() {
        try {
            if (game != null) {
                game.cleanup();
            }
        } catch (Throwable ignored) {
        }
        saveState();
        // 【1.2.0】把对外 API 与核心静态入口一起收掉，热重载时不会指向一个已经关掉的插件
        try {
            QuenchAPI.uninstall();
            QuenchCore.uninstall();
        } catch (Throwable ignored) {
        }
    }

    private void saveState() {
        try {
            state.save(stateFile);
        } catch (Exception e) {
            getLogger().warning("保存 state.yml 失败: " + e.getMessage());
        }
    }

    // ================================================================== 命令

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        String sub = args.length > 0 ? args[0].toLowerCase(java.util.Locale.ROOT) : "";

        if ("reload".equals(sub)) {
            if (!sender.hasPermission("quench.admin")) {
                sender.sendMessage("§c你没有权限。");
                return true;
            }
            readConfig();
            // 【1.2.0】重载之后如果配置不再要求"必须附属激活"，顺手把核心叫醒
            if (!booted && !core.activation().required()) {
                core.activation().activate(getName());
            }
            // 【0.6.0】重载时重新探测经济（清空"已知不存在"列表）
            if (economy != null) {
                economy.detect(true);
            }
            sender.sendMessage("§a[锻剑] 配置已重载：词条 " + core.traits().size()
                    + " 个，升级得词条 " + Math.round(core.traits().chance() * 100) + "%。");
            if (economy != null) {
                sender.sendMessage(economy.describe());
            }
            getLogger().info("配置已重载（" + core.traits().size() + " 个词条）");
            return true;
        }

        /*
         * 【1.2.0】激活握手：
         *   /forge activate —— 管理员自测用（归属 selftest），让待机的核心当场开工；
         *   /forge status   —— 看核心状态、注册表里有多少内置/附属的东西。
         */
        if ("activate".equals(sub)) {
            if (!sender.hasPermission("quench.admin")) {
                sender.sendMessage("§c你没有权限。");
                return true;
            }
            boolean woke = core.activation().activate(com.skylegacy.quench.core.QuenchActivation.SELFTEST);
            sender.sendMessage((woke ? "§a[锻剑] 核心已被自测激活。" : "§7[锻剑] 核心早就是激活状态。")
                    + " §7激活方：" + core.activation().ownerText());
            if (woke) {
                sender.sendMessage("§7现在可以 §f/forge §7领一炉试试；玩法与 1.1.0 完全一致。");
            }
            return true;
        }

        if ("status".equals(sub) || "info".equals(sub)) {
            if (!sender.hasPermission("quench.admin")) {
                sender.sendMessage("§c你没有权限。");
                return true;
            }
            sender.sendMessage("§6§l[锻剑] §r§7通用锻造核心 " + getDescription().getVersion());
            sender.sendMessage("§7 状态：" + (booted ? "§a已激活" : "§c待机")
                    + " §8· 激活方 §f" + core.activation().ownerText()
                    + " §8· 必须附属激活：" + (core.activation().required() ? "§a是" : "§7否"));
            sender.sendMessage("§7 类型 §f" + core.itemTypes().size()
                    + " §8（内置 " + core.itemTypes().countByOwner(QuenchItemType.BUILTIN_OWNER)
                    + " / 附属 " + (core.itemTypes().size()
                    - core.itemTypes().countByOwner(QuenchItemType.BUILTIN_OWNER)) + "）"
                    + " §8· §7词条 §f" + core.traits().size()
                    + " §8（内置 " + core.traits().countByOwner(com.skylegacy.quench.core.QuenchTrait.BUILTIN_OWNER)
                    + " / 附属 " + (core.traits().size()
                    - core.traits().countByOwner(com.skylegacy.quench.core.QuenchTrait.BUILTIN_OWNER)) + "）");
            sender.sendMessage("§7 蓝图 §f" + core.blueprints().size()
                    + " §8（/forge 发：§f" + core.blueprints().primaryId() + "§8）");
            StringBuilder types = new StringBuilder();
            for (QuenchItemType type : core.itemTypes().all()) {
                if (types.length() > 0) {
                    types.append("§8, §7");
                }
                types.append(type.id());
            }
            sender.sendMessage("§8 类型：" + types);
            return true;
        }

        if ("economy".equals(sub) || "eco".equals(sub)) {
            if (!sender.hasPermission("quench.admin")) {
                sender.sendMessage("§c你没有权限。");
                return true;
            }
            if (economy != null) {
                economy.detect(true);
                sender.sendMessage(economy.describe());
            }
            return true;
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage("§c只有玩家能用。");
            return true;
        }

        Player player = (Player) sender;

        if ("help".equals(sub) || "?".equals(sub)) {
            sendHelp(player);
            return true;
        }

        // 【1.2.0】待机状态：除了 help / status，玩法指令一律不响应、不发东西
        if (!booted) {
            player.sendMessage("§c[锻剑] 通用锻造核心在待机中（还没有玩法激活它）。");
            player.sendMessage("§7管理员：§f/forge activate §7自测　·　附属：onEnable 里调用 "
                    + "§fQuenchAPI.get().activate(this)");
            return true;
        }

        // 【0.6.5】预览：召唤一把持续 20 秒的测试剑，配合 /forge tune 实时调
        if ("preview".equals(sub)) {
            if (!player.hasPermission("quench.admin")) {
                player.sendMessage("§c你没有权限。");
                return true;
            }
            game.preview(player, args);
            return true;
        }

        if ("cancel".equals(sub)) {
            cancelRound(player);
            return true;
        }

        if ("order".equals(sub) || "guest".equals(sub)) {
            showOrder(player);
            return true;
        }

        if ("tune".equals(sub)) {
            if (!player.hasPermission("quench.admin")) {
                player.sendMessage("§c你没有权限。");
                return true;
            }
            tune(player, args);
            return true;
        }

        giveRound(player);
        return true;
    }

    /** 【1.2.0】/forge help：把整条玩法链和所有子指令一次说清楚。 */
    private void sendHelp(Player player) {
        boolean dormant = !booted;
        player.sendMessage("§6§l[锻剑] §r§7玩法：");
        player.sendMessage("§7 1. §f/forge §7领一炉：铁砧×1 + 剑胚×3 + 锤子×1");
        player.sendMessage("§7 2. §f右键 §7放铁砧（旁边会摆出水槽、点起营火）");
        player.sendMessage("§7 3. §f剑胚右键营火 §7→ 烧红 2 秒变炽热之剑");
        player.sendMessage("§7 4. §f炽热剑右键铁砧 §7→ 放上砧");
        player.sendMessage("§7 5. §f左键铁砧 §7用锤子敲，10 次成功升 1 级（0→5 级）");
        player.sendMessage("§7 6. §f空手右键铁砧 §7把剑取下来（免费）→ §b右键水槽水淬§7（每把一次）");
        player.sendMessage("§7 7. §f手持剑按 Q §7卖掉　·　§f潜行右键 §7收藏（罚 "
                + getConfig().getInt("collect-fine", 500) + "）　·　§fF §7放弃（罚 "
                + getConfig().getInt("abandon-fine", 200) + "）");
        player.sendMessage("§7 8. §f不达标可以回炉重开一次：把剑右键营火再敲一遍");
        player.sendMessage("§8 玩家：§f/forge order§8 看客人要什么　·　§f/forge cancel§8 退掉这一炉（罚 "
                + cancelFine + "）");
        if (player.hasPermission("quench.admin")) {
            player.sendMessage("§8 管理：§f/forge reload§8 重载配置　·　§f/forge status§8 核心状态　·　"
                    + "§f/forge activate§8 激活自测　·　§f/forge tune <x|y|z|yaw|...>§8 微调摆放");
        }
        if (dormant) {
            player.sendMessage("§c 注意：核心现在是待机状态，上面的玩法要有人激活才生效（§f/forge activate§c）。");
        }
    }

    // ================================================================== 领取一炉

    private void giveRound(Player player) {

        // 【0.3.0】上一炉还有剑没处理完（碎裂/卖出/收藏）就不能开下一炉
        Round active = rounds.get(player.getUniqueId());
        if (active != null) {
            player.sendMessage("§c你上一炉还有 §f" + active.remaining
                    + " §c把剑没处理完：敲碎、卖掉（Q）或者右键铁砧取下来都算处理。");
            return;
        }

        if (usedToday(player.getUniqueId()) >= freeRoundsPerDay) {
            int balance = balance(player.getName());
            if (balance < roundPrice) {
                player.sendMessage("§c今日免费炉子已用完（" + freeRoundsPerDay + " 炉），开新炉要 §6"
                        + roundPrice + " §c旧币，你现在只有 §6" + balance + "§c。");
                return;
            }
            setBalance(player.getName(), balance - roundPrice);
            player.sendMessage("§7已扣除 §6" + roundPrice + " §7旧币（余额 " + (balance - roundPrice) + "）。");
        }

        // 【1.2.0】这一炉发什么胚子由"主蓝图"决定（默认 = 内置剑蓝图，石剑胚，和 1.1.0 一样）
        QuenchBlueprint blueprint = core.blueprints().primary();
        QuenchItemType type = blueprint == null ? core.itemTypes().sword() : blueprint.type();
        Material blankMaterial = blueprint == null ? Material.STONE_SWORD : blueprint.blank();

        if (freeSlots(player) < 5) {
            player.sendMessage("§c背包至少要空出 §f5 §c格才能领取一炉（铁砧 + 3 "
                    + type.classifier() + type.noun() + " + 锤子）。");
            return;
        }

        String round = UUID.randomUUID().toString();
        String owner = player.getUniqueId().toString();

        // 铁砧
        ItemStack anvil = special(Material.ANVIL, "§8§l神匠铁砧",
                "§7右键放置在空地上开始锻造",
                "§8铺下后会在旁边点起一炉火",
                "§7空间需要 §f5×3 §7方块");
        tag(anvil, QuenchItem.KIND_ANVIL, round, owner);

        // 锤子
        ItemStack hammer = special(Material.IRON_AXE, "§6§l玄铁锻魂锤",
                "§7对着铁砧上的剑敲击",
                "§7一锤定成败",
                "§8这一炉的成败，全在你手上");
        tag(hammer, QuenchItem.KIND_HAMMER, round, owner);

        player.getInventory().addItem(anvil, hammer);

        // 三把胚子（没有攻击力、不能用）
        for (int i = 0; i < 3; i++) {
            ItemStack blank = special(blankMaterial, "§7§l未成形的" + type.noun() + "胚",
                    "§7放到营火上烧红，再上铁砧锻打",
                    "§8它现在只是一块顽铁",
                    "§8（不能拿来砍人）");
            tag(blank, QuenchItem.KIND_BLANK, round, owner);
            ForgeItem.setStr(blank, keys.type, type.id());
            if (blueprint != null) {
                ForgeItem.setStr(blank, keys.blueprint, blueprint.id());
            }
            player.getInventory().addItem(blank);
        }

        incUsedToday(player.getUniqueId());
        saveState();

        // 【P5】领炉即"接单"：客人需求和 5 件东西一起定下来
        Round state = new Round();
        state.owner = player.getUniqueId();
        state.id = round;
        state.remaining = 3;
        state.startedAt = System.currentTimeMillis();
        state.order = ForgeOrder.generate(core.traits(), getConfig(), new java.util.Random());
        putRound(state);

        player.sendMessage("§6§l[锻剑] §r§7这一炉交到你手上了：§f铁砧 ×1 §7· §f"
                + type.noun() + "胚 ×3 §7· §f锤子 ×1");
        player.sendMessage("§6§l[客人] §r" + state.order.summary(core.traits(), type.noun()));
        player.sendMessage("§8今日已开 " + usedToday(player.getUniqueId()) + "/" + freeRoundsPerDay + " 炉（免费的）");
    }

    /** 【P5】/forge order：再看一眼这一单的客人要什么。 */
    private void showOrder(Player player) {
        Round round = rounds.get(player.getUniqueId());
        if (round == null) {
            player.sendMessage("§c你现在没有在做的单子，先用 §f/forge §c接一单。");
            return;
        }
        player.sendMessage("§6§l[客人] §r" + (round.order == null
                ? "§7这个客人没什么特别要求。"
                : round.order.summary(core.traits(),
                        core.blueprints().primary() == null ? "剑" : core.blueprints().primary().type().noun())));
        player.sendMessage("§7本炉还剩 §f" + round.remaining + " §7把剑没处理。");
    }

    /**
     * 【0.5.1】/forge tune &lt;x|y|z&gt; &lt;增量&gt; —— 现场微调剑摆在砧上的位置，不用改代码重编。
     * <p>例：{@code /forge tune y -0.1} 让剑往下沉 0.1 格；{@code /forge tune reset} 归零。</p>
     */
    private void tune(Player player, String[] args) {

        if (args.length >= 2 && "reset".equalsIgnoreCase(args[1])) {
            resetOffsets();
            if (game != null) {
                game.refreshStand(player);
                game.refreshPreview(player);
            }
            player.sendMessage("§a[锻剑] 摆放偏移已归零。");
            return;
        }

        // 【0.6.2】绝对设置，避免加减法越调越乱
        if (args.length >= 3 && "anvilface".equalsIgnoreCase(args[1])) {
            String f = args[2].toLowerCase();
            if (!f.equals("auto") && !f.matches("north|south|east|west")) {
                player.sendMessage("§c只能是 auto / north / south / east / west");
                return;
            }
            setAnvilFace(f);
            player.sendMessage("§a[锻剑] 铁砧朝向设为 §f" + f + "§a（下一炉生效，或重放铁砧）");
            return;
        }
        if (args.length >= 3 && "setqyaw".equalsIgnoreCase(args[1])) {
            try {
                quenchYaw = Double.parseDouble(args[2]);
                saveOffsets();
                if (game != null) { game.refreshStand(player);
                game.refreshPreview(player); }
                player.sendMessage("§a[锻剑] 水淬朝向设为 §f" + quenchYaw + "°");
            } catch (NumberFormatException e) { player.sendMessage("§c要数字。"); }
            return;
        }
        if (args.length >= 3 && "setyaw".equalsIgnoreCase(args[1])) {
            try {
                offYaw = Double.parseDouble(args[2]);
                saveOffsets();
                if (game != null) {
                    game.refreshStand(player);
                game.refreshPreview(player);
                }
                player.sendMessage("§a[锻剑] yaw 设为 §f" + String.format("%.1f", offYaw) + "°");
            } catch (NumberFormatException e) {
                player.sendMessage("§c要数字。");
            }
            return;
        }
        if (args.length >= 5 && "setpose".equalsIgnoreCase(args[1])) {
            try {
                poseX = Double.parseDouble(args[2]);
                poseY = Double.parseDouble(args[3]);
                poseZ = Double.parseDouble(args[4]);
                saveOffsets();
                if (game != null) {
                    game.refreshStand(player);
                game.refreshPreview(player);
                }
                player.sendMessage("§a[锻剑] 姿势设为 §f(" + poseX + ", " + poseY + ", " + poseZ + ")");
            } catch (NumberFormatException e) {
                player.sendMessage("§c要三个数字。");
            }
            return;
        }
        if (args.length < 3) {
            player.sendMessage("§e[锻剑] 用法：§f/forge tune <x|y|z|yaw|cx|cz> <增量>");
            player.sendMessage("§7例：§f/forge tune y -0.1 §7下沉、§f/forge tune yaw 35 §7转正");
            player.sendMessage("§7当前：§fx=" + String.format("%.2f", offX)
                    + " §fy=" + String.format("%.2f", offY)
                    + " §fz=" + String.format("%.2f", offZ)
                    + " §fyaw=" + String.format("%.1f", offYaw) + "°");
            return;
        }

        String axis = args[1].toLowerCase();
        if (!"x".equals(axis) && !"y".equals(axis) && !"z".equals(axis)
                && !"yaw".equals(axis) && !"cx".equals(axis) && !"cz".equals(axis)
                && !"px".equals(axis) && !"py".equals(axis) && !"pz".equals(axis) && !"qyaw".equals(axis) && !"qx".equals(axis) && !"qy".equals(axis) && !"qz".equals(axis)) {
            player.sendMessage("§c只能是 x / y / z / yaw / cx / cz。");
            return;
        }
        double delta;
        try {
            delta = Double.parseDouble(args[2]);
        } catch (NumberFormatException e) {
            player.sendMessage("§c增量要是个数字，例：§f/forge tune y -0.1");
            return;
        }
        double limit = ("yaw".equals(axis) || axis.startsWith("p") || axis.startsWith("q")) ? 180.0D : 2.0D;
        if (Math.abs(delta) > limit) {
            player.sendMessage("§c一次最多挪 " + limit + ("yaw".equals(axis) ? " 度。" : " 格。"));
            return;
        }

        nudgeOffset(axis, delta);
        if (game != null) {
            game.refreshStand(player);
                game.refreshPreview(player);
        }
        player.sendMessage("§a[锻剑] " + axis + " " + (delta >= 0 ? "+" : "") + delta
                + " → §fx=" + String.format("%.2f", offX)
                + " §fy=" + String.format("%.2f", offY)
                + " §fz=" + String.format("%.2f", offZ)
                + " §fyaw=" + String.format("%.1f", offYaw) + "°"
                + " §8（砧上的剑已重新摆放）");
    }

    /** 取消接单：把这一炉的发放物收回并罚款。 */
    private void cancelRound(Player player) {

        String owner = player.getUniqueId().toString();
        Round active = rounds.get(player.getUniqueId());
        int removed = 0;

        // 【0.6.3】按"格子"精确删除，绝不 clear 整个背包：
        // 原来 clear + addItem 会把手持/副手/盔甲全部重排，玩家看到的就是"盔甲被卸了、物品乱套"。
        ItemStack[] contents = player.getInventory().getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (item == null || item.getType() == Material.AIR) {
                continue;
            }
            if (owner.equals(tagOf(item, keys.owner)) && !isSettled(item)) {
                player.getInventory().setItem(slot, null);
                removed++;
            }
        }

        if (removed == 0 && active == null) {
            player.sendMessage("§c你手上没有未完成的炉子。");
            return;
        }

        player.updateInventory();


        // 【P5】炉子一起收掉（铁砧/营火抹掉、订单作废）
        if (active != null) {
            clearStructure(active);
            rounds.remove(player.getUniqueId());
        }

        int balance = balance(player.getName());
        int after = Math.max(0, balance - cancelFine);
        setBalance(player.getName(), after);

        player.sendMessage("§e已取消这一炉（收回 " + removed + " 件），罚款 §6" + cancelFine
                + " §e旧币（余额 " + after + "）。");
    }

    // ================================================================== 工具

    private ItemStack special(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore != null && lore.length > 0) {
                meta.setLore(java.util.Arrays.asList(lore));
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private void tag(ItemStack item, String kind, String round, String owner) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().set(keys.kind, PersistentDataType.STRING, kind);
        meta.getPersistentDataContainer().set(keys.round, PersistentDataType.STRING, round);
        meta.getPersistentDataContainer().set(keys.owner, PersistentDataType.STRING, owner);
        item.setItemMeta(meta);
    }

    public ForgeKeys keys() {
        return keys;
    }

    /** 词条注册表（内置 8 条 + 附属注册的）。 */
    public QuenchTraitRegistry traits() {
        return core.traits();
    }

    public ForgePricing pricing() {
        return pricing;
    }

    /** 读某个 PDC 标记（没有返回 null）。 */
    public NamespacedKey keyKind() {
        return keys.kind;
    }

    public NamespacedKey keyRound() {
        return keys.round;
    }

    public NamespacedKey keyOwnerKey() {
        return keys.owner;
    }

    public String tagOf(ItemStack item, NamespacedKey key) {
        if (item == null || item.getType() == Material.AIR || item.getItemMeta() == null) {
            return null;
        }
        return item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    private int freeSlots(Player player) {
        int n = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || item.getType() == Material.AIR) {
                n++;
            }
        }
        return n;
    }

    private static double clamp01(double v) {
        return Math.max(0.0D, Math.min(1.0D, v));
    }

    // ================================================================== 每日炉数

    private String today() {
        return LocalDate.now().toString();
    }

    private String dailyPath(UUID id) {
        return "daily." + id + "." + today();
    }

    private int usedToday(UUID id) {
        return state.getInt(dailyPath(id), 0);
    }

    private void incUsedToday(UUID id) {
        state.set(dailyPath(id), usedToday(id) + 1);
    }

    // ================================================================== 旧币（money 计分板）

    private Objective objective() {
        Scoreboard sb = Bukkit.getScoreboardManager() == null
                ? null : Bukkit.getScoreboardManager().getMainScoreboard();
        if (sb == null) {
            return null;
        }
        Objective obj = sb.getObjective(getConfig().getString("currency-objective", "money"));
        return obj;
    }

    public int balanceOf(String name) {
        return balance(name);
    }

    public void setBalanceOf(String name, int value) {
        setBalance(name, value);
    }

    /** 加钱（售卖结算用），返回加完后的余额。 */
    public int addBalance(String name, int delta) {
        int after = Math.max(0, balance(name) + delta);
        setBalance(name, after);
        return after;
    }

    /** 读余额：走经济适配层（Vault → 计分板 → 无）。 */
    private int balance(String name) {
        return economy == null ? 0 : economy.provider().get(name);
    }

    /** 写余额：走经济适配层；没有经济时静默跳过。 */
    private void setBalance(String name, int value) {
        if (economy != null) {
            economy.provider().set(name, Math.max(0, value));
        }
    }
}
