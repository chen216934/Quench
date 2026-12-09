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
import com.skylegacy.quench.core.QuenchItem;
import com.skylegacy.quench.core.QuenchItemType;
import com.skylegacy.quench.core.QuenchTrait;
import com.skylegacy.quench.event.QuenchHammerEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Campfire;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.EulerAngle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * 锻剑玩法：P2（营地/烧红）+ P3（敲击）
 *
 * <p>流程：放铁砧 → 旁边出营火 → 剑胚放营火横躺 2 秒 → 炽热之剑 → 右键铁砧悬浮 →
 * 锤子敲击（成功率 100% 起，每锤 -3~5%，成功 10 次升 1 级，0→5 级；60% 成功 / 20% 大成功+3 / 20% 不变；
 * 未命中时 75% 损坏 / 25% 碎裂；敲 6~8 锤入神，之后 4 锤不碎）。</p>
 */
public final class ForgeGame implements Listener {

    private final QuenchPlugin plugin;
    private final Random random = new Random();

    private final NamespacedKey kKind;
    private final NamespacedKey kRound;

    // 剑的状态（存在物品 PDC 上）
    private final NamespacedKey kLevel;      // 等级 0~5
    private final NamespacedKey kGood;       // 本级成功次数
    private final NamespacedKey kHits;       // 已敲锤数
    private final NamespacedKey kRate;       // 这把剑"下一锤"的成功率（百分比，double）
    private final NamespacedKey kTraits;     // 【P4】词条 id 列表
    private final NamespacedKey kSettled;    // 【P4】已经结算过的炉号
    private final NamespacedKey kReforge;    // 【P5】回炉重开次数
    private final NamespacedKey kQuenched;   // 【0.6.0】水淬过
    private final NamespacedKey kZen;        // 入神剩余保护锤数
    private final NamespacedKey kZenNeed;    // 【0.5.1】下一次入神还差几锤
    private final NamespacedKey kZenGauge;   // 【0.5.1】距离上次入神已经敲了几锤

    /** 【0.5.1】盔甲架手臂（肩）离脚的高度：剑就挂在肩的高度上。 */
    private static final double SHOULDER = 1.375D;

    /** 营火方块本身的顶面高度（7/16）。 */
    private static final double CAMPFIRE_TOP = 0.4375D;

    /** 每个玩家当前砧上的工件（盔甲架 + 所属铁砧） */
    private static final class Work {
        UUID player;
        Location anvil;
        ArmorStand stand;
        ItemStack sword;
        long lastHit;
    }

    private final List<Work> works = new ArrayList<Work>();
    private final Map<String, Long> structureOwner = new HashMap<String, Long>();   // 铁砧位置 -> 放置时间
    private final Map<UUID, Long> lastHitAt = new HashMap<UUID, Long>();

    public ForgeGame(QuenchPlugin plugin) {
        this.plugin = plugin;
        ForgeKeys k = plugin.keys();
        this.kKind = k.kind;
        this.kRound = k.round;
        this.kLevel = k.level;
        this.kGood = k.good;
        this.kHits = k.hits;
        this.kRate = k.rate;
        this.kTraits = k.traits;
        this.kSettled = k.settled;
        this.kReforge = k.reforge;
        this.kQuenched = k.quenched;
        this.kZen = k.zen;
        this.kZenNeed = new NamespacedKey(plugin, "forge_zen_need");
        this.kZenGauge = new NamespacedKey(plugin, "forge_zen_gauge");
    }

    // ================================================================== 放铁砧：生成营火 + 铁砧

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceAnvil(PlayerInteractEvent event) {

        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        ItemStack hand = event.getPlayer().getInventory().getItemInMainHand();
        if (!QuenchItem.KIND_ANVIL.equals(kindOf(hand))) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null) {
            return;
        }
        event.setCancelled(true);

        Player player = event.getPlayer();

        // 【0.3.1】必须生存模式才能玩（创造/旁观不行）
        if (player.getGameMode() != org.bukkit.GameMode.SURVIVAL) {
            player.sendMessage("§c锻剑只能在生存模式下使用。");
            return;
        }

        /*
         * 落点：优先"点的那一面的相邻格"；被占了就退一步用"点的那块的正上方"；
         * 都不空才拒绝。（客户端发来的 face 有时是点在自己脚下的方块上，硬判会一直"放不下"）
         */
        Block target = clicked.getRelative(event.getBlockFace());
        if (!target.getType().isAir()) {
            Block up = clicked.getRelative(BlockFace.UP);
            if (up.getType().isAir()) {
                target = up;
            } else {
                player.sendMessage("§c这里放不下铁砧，对着空地右键试试。");
                return;
            }
        }

        /*
         * 【0.6.0】三连排，正对玩家：水槽 → 铁砧 → 营火
         *   以铁砧为基准，沿"玩家的左右方向"各摆一格。
         */
        Block cauldron = target.getRelative(leftOf(player));
        Block fire = target.getRelative(rightOf(player));

        if (!cauldron.getType().isAir() || !fire.getType().isAir()) {
            player.sendMessage("§c左右两边要空出来放水槽和营火，先清一下。");
            return;
        }

        // 3 宽 × 3 高 × 1 深
        if (!rowIsClear(target, cauldron, fire)) {
            player.sendMessage("§c周围空间不够：需要 §f3 格宽 × 3 格高 §c的空地。");
            return;
        }

        target.setType(Material.ANVIL);
        applyAnvilFace(target, player);


        fire.setType(Material.CAMPFIRE);
        if (fire.getBlockData() instanceof Campfire) {
            Campfire data = (Campfire) fire.getBlockData();
            data.setLit(true);
            fire.setBlockData(data);
        }

        // 满水水槽
        cauldron.setType(Material.WATER_CAULDRON);
        if (cauldron.getBlockData() instanceof org.bukkit.block.data.Levelled) {
            org.bukkit.block.data.Levelled lv = (org.bukkit.block.data.Levelled) cauldron.getBlockData();
            lv.setLevel(lv.getMaximumLevel());
            cauldron.setBlockData(lv);
        }

        // 消耗铁砧
        hand.setAmount(hand.getAmount() - 1);
        player.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);

        structureOwner.put(locKey(target), System.currentTimeMillis());

        QuenchPlugin.Round round = plugin.roundOf(player.getUniqueId());
        if (round == null) {
            round = new QuenchPlugin.Round();
            round.owner = player.getUniqueId();
            round.id = plugin.tagOf(hand, plugin.keyRound());
            round.remaining = 3;
            round.startedAt = System.currentTimeMillis();
            round.order = ForgeOrder.generate(plugin.traits(), plugin.getConfig(), random);
        }
        round.anvil = target.getLocation();
        round.campfire = fire.getLocation();
        round.cauldron = cauldron.getLocation();
        round.yaw = player.getLocation().getYaw();
        plugin.putRound(round);

        player.sendMessage("§6§l[锻剑] §r§7炉子架好了：§f水槽 §7· §f铁砧 §7· §f营火");
        player.sendMessage("§7剑胚 → 营火烧红 → 上砧敲 → 取下 → §b右键水槽水淬§7，淬过才能卖。");
        if (round.order != null) {
            player.sendMessage("§6§l[客人] §r" + round.order.summary(plugin.traits()));
        }
    }

    /** 【0.6.8】按 display.yml 的 anvil-face 设置铁砧朝向（auto = 不动）。 */
    private void applyAnvilFace(Block block, Player player) {
        String face = plugin.anvilFace();
        if (face == null || "auto".equalsIgnoreCase(face)) {
            // auto = 横向面对玩家：长轴沿"水槽-铁砧-营火"这一排，宽面正对玩家
            // 行方向的反面：长轴跟"水槽-铁砧-营火"这一排同向，宽面正对玩家
            face = rightOf(player).getOppositeFace().name();
        }
        try {
            if (block.getBlockData() instanceof org.bukkit.block.data.Directional) {
                org.bukkit.block.data.Directional dir =
                        (org.bukkit.block.data.Directional) block.getBlockData();
                dir.setFacing(org.bukkit.block.BlockFace.valueOf(face.toUpperCase()));
                block.setBlockData(dir);
            }
        } catch (Throwable ignored) {
        }
    }
    /** 【0.6.0】玩家左手方向（水平）。 */
    private BlockFace leftOf(Player player) {
        return rightOf(player).getOppositeFace();
    }

    /** 【0.6.0】玩家右手方向（水平）。 */
    private BlockFace rightOf(Player player) {
        float yaw = player.getLocation().getYaw();
        // 归一化到 0~360
        yaw = (yaw % 360 + 360) % 360;
        if (yaw >= 45 && yaw < 135) {
            return BlockFace.NORTH;   // 面向西
        } else if (yaw >= 135 && yaw < 225) {
            return BlockFace.EAST;    // 面向北
        } else if (yaw >= 225 && yaw < 315) {
            return BlockFace.SOUTH;   // 面向东
        }
        return BlockFace.WEST;        // 面向南
    }

    /** 三格并排 + 上方两格都要空。 */
    private boolean rowIsClear(Block center, Block a, Block b) {
        for (Block base : new Block[]{center, a, b}) {
            for (int dy = 0; dy <= 2; dy++) {
                Block block = base.getRelative(BlockFace.UP, dy);
                if (block.getType().isSolid() || block.getType() == Material.WATER) {
                    return false;
                }
            }
            Block below = base.getRelative(BlockFace.DOWN);
            if (below.getType().isAir()) {
                return false;   // 下面要有地
            }
        }
        return true;
    }

    private boolean hasRoom(Block center) {
        World world = center.getWorld();
        int baseY = center.getY();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = 0; dy <= 2; dy++) {
                    Block b = world.getBlockAt(center.getX() + dx, baseY + dy, center.getZ() + dz);
                    if (b.getType().isSolid()) {
                        // 铁砧自己的位置允许是刚检查过的空气
                        if (b.getLocation().equals(center.getLocation()) && dy == 0) {
                            continue;
                        }
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** 找营火位置：铁砧旁边（前后左右）第一个可以点火的空气块。 */
    private Block campfireSpot(Block anvil) {
        BlockFace[] faces = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
        for (BlockFace face : faces) {
            Block b = anvil.getRelative(face);
            if (b.getType().isAir()) {
                Block below = b.getRelative(BlockFace.DOWN);
                if (below.getType().isSolid()) {
                    return b;
                }
            }
        }
        return null;
    }

    // ================================================================== 烧红：剑胚放到营火

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHeat(PlayerInteractEvent event) {

        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        ItemStack hand = event.getPlayer().getInventory().getItemInMainHand();
        String kind = kindOf(hand);
        boolean reforge = QuenchItem.KIND_FORGED.equals(kind);
        if (!QuenchItem.KIND_BLANK.equals(kind) && !reforge) {
            return;
        }
        String noun = nounOf(hand);
        // 【0.6.0】水淬过就是定稿，不能再回炉重打
        if (reforge && ForgeItem.integer(hand, kQuenched, 0) > 0) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§c这" + typeOf(hand).classifier() + noun + "已经水淬过了，不能再回炉。");
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.CAMPFIRE) {
            return;
        }
        // 只认我们放的火：附近有铁砧
        Block anvil = nearbyAnvil(clicked);
        if (anvil == null) {
            event.getPlayer().sendMessage("§c这炉火不是你的锻炉（要先放好铁砧）。");
            return;
        }

        // 【P5】已锻造的剑可以回炉重开，但每把剑只有限次数（默认 1 次）
        if (reforge) {
            int limit = Math.max(0, plugin.getConfig().getInt("reforge-limit", 1));
            int used = ForgeItem.integer(hand, kReforge, 0);
            if (used >= limit) {
                event.getPlayer().sendMessage("§c这" + typeOf(hand).classifier() + noun
                        + "已经重开过了（每" + typeOf(hand).classifier() + "最多 " + limit + " 次）。");
                return;
            }
            ForgeItem.setInt(hand, kReforge, used + 1);
        }

        event.setCancelled(true);

        final Player player = event.getPlayer();
        final ItemStack sword = hand.clone();
        sword.setAmount(1);
        final int handSlot = player.getInventory().getHeldItemSlot();

        // 剑横躺在营火上（盔甲架方案：手臂/身体摆平）
        Location at = standLocation(clicked, CAMPFIRE_TOP, roundYaw(event.getPlayer()));
        final ArmorStand stand = spawnFlatSword(at, sword, 90.0D);
        // 【0.6.0】烧制时的"岩浆烧毁物品"音效
        clicked.getWorld().playSound(clicked.getLocation(), Sound.BLOCK_LAVA_EXTINGUISH, 0.9F, 0.9F);

        // 消耗一把剑胚
        hand.setAmount(hand.getAmount() - 1);
        player.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);

        player.sendMessage(reforge
                ? "§7把" + noun + "送回炉子里回火……§8（等级和词条都还在）"
                : "§7" + noun + "胚放进火里了，等它烧红……");

        new BukkitRunnable() {
            @Override
            public void run() {
                if (stand != null && stand.isValid()) {
                    stand.remove();
                }
                if (!player.isOnline()) {
                    return;
                }
                ItemStack hot = sword.clone();
                ItemMeta meta = hot.getItemMeta();
                if (meta != null) {
                    meta.setDisplayName("§c§l炽热之" + noun);
                    List<String> lore = new ArrayList<String>();
                    lore.add("§7烧得通红的" + noun + "身，只能再撑一小会儿");
                    lore.add("§7右键铁砧把它放上去");
                    meta.setLore(lore);
                    meta.getPersistentDataContainer().set(kKind, PersistentDataType.STRING, QuenchItem.KIND_HOT);
                    hot.setItemMeta(meta);
                }
                giveBack(player, hot, handSlot);
                player.sendMessage("§6§l[锻剑] §r§c" + noun + "烧红了！§7右键铁砧把它放上去。");
            }
        }.runTaskLater(plugin, 40L);
    }

    /** 生成一把"横躺"的剑（盔甲架 + 手臂角度拍平）。 */
    private ArmorStand spawnFlatSword(Location at, ItemStack sword, double pitchDeg) {
        try {
            ArmorStand stand = at.getWorld().spawn(at, ArmorStand.class, s -> {
                s.setVisible(false);
                s.setMarker(false);
                s.setGravity(false);
                s.setInvulnerable(true);
                s.setSilent(true);
                s.setBasePlate(false);
                s.setArms(true);
                s.setSmall(false);
                s.setPersistent(false);
                if (s.getEquipment() != null) {
                    s.getEquipment().setItemInMainHand(sword);
                }
                s.setRightArmPose(new EulerAngle(Math.toRadians(plugin.poseX()),
                        Math.toRadians(plugin.poseY()), Math.toRadians(plugin.poseZ())));
            });
            return stand;
        } catch (Throwable t) {
            return null;
        }
    }

    private Block nearbyAnvil(Block block) {
        for (BlockFace face : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST,
                BlockFace.UP, BlockFace.DOWN}) {
            Block b = block.getRelative(face);
            if (b.getType() == Material.ANVIL) {
                return b;
            }
        }
        return null;
    }

    // ================================================================== 上砧：炽热之剑放到铁砧上

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPutOnAnvil(PlayerInteractEvent event) {

        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.ANVIL) {
            return;
        }

        Player player = event.getPlayer();
        Work work = workOf(player.getUniqueId());
        ItemStack hand = player.getInventory().getItemInMainHand();
        String kind = kindOf(hand);

        /*
         * 【0.5.5】只要是我们自己那座锻炉的铁砧，右键一律拦掉原版 GUI。
         * 另外：**手里拿着任何锻剑的东西（炽热剑 / 已锻剑 / 锤子）右键铁砧也一律拦**，
         * 这样就算 round 状态丢了、或者砧是别处捡的，也不会把东西塞进铁砧界面。
         */
        boolean holdingForge = QuenchItem.KIND_HOT.equals(kind)
                || QuenchItem.KIND_FORGED.equals(kind) || QuenchItem.KIND_HAMMER.equals(kind);
        boolean ours = holdingForge
                || (work != null && sameBlock(work.anvil, clicked))
                || sameBlock(roundAnvilOf(player), clicked);
        if (ours) {
            event.setCancelled(true);
        }

        /*
         * 【0.5.7】砧上只要有剑，**空手**右键铁砧就把剑取下来（不用蹲下）。
         * 手里拿着东西时不取（防止一边拿锤子一边误取），给个提示。
         */
        if (work != null && sameBlock(work.anvil, clicked)) {
            event.setCancelled(true);
            if (hand != null && hand.getType() != Material.AIR) {
                player.sendMessage("§c要空着手才能把" + nounOf(work.sword) + "取下来（现在手里拿着东西）。");
                return;
            }
            collect(player, work);
            return;
        }

        if (!QuenchItem.KIND_HOT.equals(kind)) {
            // 手里不是烧红的工件：GUI 已经拦掉了，这里只给个提示，别的什么都不做
            if (ours && QuenchItem.KIND_FORGED.equals(kind)) {
                String noun = nounOf(hand);
                player.sendMessage("§7这" + typeOf(hand).classifier() + noun
                        + "已经锻过了。想继续敲的话，先 §f把" + noun + "右键营火回炉§7。");
            }
            return;
        }

        // 一个人一次只能有一件工件
        closeWork(player.getUniqueId(), false);

        final ItemStack sword = hand.clone();
        sword.setAmount(1);
        hand.setAmount(hand.getAmount() - 1);
        player.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);

        // 【P4】上了砧它就是"已开始锻造的剑"，标记成 forged
        // 【P5】回炉的剑要保留等级/词条/进度，只有全新的剑胚才从头开始
        // 【1.2.0】类型在这里归一：老物品没写 forge_type 就按材质补上
        QuenchItemType type = typeOf(sword);
        ForgeItem.setStr(sword, plugin.keys().type, type.id());
        QuenchBlueprint blueprint = blueprintOf(sword);
        if (blueprint != null && blueprint.product() != null && sword.getType() != blueprint.product()) {
            // 蓝图指定了成品外观才换（内置剑蓝图没指定，保持原材质，和 1.1.0 一样）
            sword.setType(blueprint.product());
        }
        boolean fresh = !ForgeItem.hasInt(sword, kLevel);
        ForgeItem.setStr(sword, kKind, QuenchItem.KIND_FORGED);
        if (fresh) {
            ForgeItem.setInt(sword, kLevel, 0);
            ForgeItem.setInt(sword, kGood, 0);
        }
        // 每次上砧都是"重新起锤"：锤数、入神都清零，成功率回到该等级的值
        ForgeItem.setInt(sword, kHits, 0);
        ForgeItem.setInt(sword, kZen, 0);
        ForgeItem.setInt(sword, kZenGauge, 0);
        int startLevel = ForgeItem.integer(sword, kLevel, 0);
        ForgeItem.setInt(sword, kZenNeed, plugin.rollZenNeed(random));
        ForgeItem.setDecimal(sword, kRate, plugin.baseRate(startLevel));
        render(sword);

        Location at = standLocation(clicked, 1.0D, roundYaw(player));   // 铁砧面高度
        final Work made = new Work();
        made.player = player.getUniqueId();
        made.anvil = clicked.getLocation();
        made.sword = sword;
        made.stand = spawnFlatSword(at, sword, 90.0D);
        works.add(made);

        player.sendMessage("§6§l[锻剑] §r§7" + type.noun() + "已经放上铁砧，拿 §f锤子 §7左键敲它。");
        sound(player, made, Sound.BLOCK_ANVIL_PLACE, 0.8F, 1.1F);
        sendBar(player, "§e举锤敲击开始（成功率 "
                + String.format("%.1f", plugin.baseRate(startLevel)) + "%）");
    }

    /**
     * 【1.1.0】升级时随机换一把"外观"（材质变了但数据/词条/等级全保留）。
     *
     * <p>【1.2.0】候选外观来自工件类型：内置剑仍然是 石 / 铁 / 金 / 钻石 / 下界合金，
     * <b>不含木剑</b>，随机方式和 1.1.0 一模一样。</p>
     */
    private void randomizeAppearance(ItemStack item) {
        try {
            java.util.List<Material> pool = typeOf(item).appearances();
            if (pool == null || pool.isEmpty()) {
                return;
            }
            Material now = item.getType();
            Material next = now;
            for (int i = 0; i < 10 && next == now; i++) {
                next = pool.get(random.nextInt(pool.size()));
            }
            if (next != now) {
                item.setType(next);
            }
        } catch (Throwable ignored) {
        }
    }
    /** 【0.6.0】这一炉固定下来的朝向（放铁砧时记录，不随玩家实时转动）。 */
    /*
     * ============================================================
     *  ⚠️⚠️⚠️  死规定：下面这些朝向 / 偏移参数是服主一格一格试出来的  ⚠️⚠️⚠️
     *  要是敢乱碰这些参数，我就把你这条大肥鱼的鱼子酱挤出来。
     *  想改必须服主亲口说"改", 并且在游戏里用 tune 验证过再落代码。
     * ============================================================
     */    private float roundYaw(Player player) {
        QuenchPlugin.Round round = plugin.roundOf(player.getUniqueId());
        if (round == null || round.anvil == null) {
            return 0.0F;
        }
        // 【1.2.1】只认铁砧的长轴：砧只有两个朝向（前后），跟着砧走、不看玩家站位；
        // 玩家站哪一侧只决定翻不翻 180°，不会出现"四面八方"。
        try {
            Block anvil = round.anvil.getBlock();
            if (anvil.getBlockData() instanceof org.bukkit.block.data.Directional) {
                org.bukkit.block.BlockFace face =
                        ((org.bukkit.block.data.Directional) anvil.getBlockData()).getFacing();
                boolean alongX = face == org.bukkit.block.BlockFace.NORTH
                        || face == org.bukkit.block.BlockFace.SOUTH;
                double axisYaw = alongX ? 270.0D : 0.0D;
                double delta = alongX
                        ? player.getLocation().getX() - (anvil.getX() + 0.5D)
                        : player.getLocation().getZ() - (anvil.getZ() + 0.5D);
                if (delta < 0.0D) {
                    axisYaw += 180.0D;
                }
                return (float) (axisYaw + 180.0D);
            }
        } catch (Throwable ignored) {
        }
        return round.yaw;
    }
    /** 玩家这一炉的铁砧位置（没有就返回 null）。 */
    private org.bukkit.Location roundAnvilOf(Player player) {
        QuenchPlugin.Round round = plugin.roundOf(player.getUniqueId());
        return round == null ? null : round.anvil;
    }

    /**
     * 【0.5.1】剑"躺"在方块面上的位置。
     * 盔甲架的手臂在脚上方 {@link #SHOULDER} 处，所以把架子整体下沉，肩膀刚好落在 restY 高度。
     */
    private Location standLocation(Block block, double restY) {
        return standLocation(block, restY, (float) plugin.offsetYaw());
    }

    /**
     * 【0.6.0】带朝向的版本。朝向来自"放铁砧时的方向"（存在 Round 里），<b>不是实时的</b>：
     * 玩家之后怎么转视角、怎么走，剑都保持那一炉摆下去的方向。
     */
    private Location standLocation(Block block, double restY, float baseYaw) {

        double yaw = baseYaw + plugin.offsetYaw() + 180.0D;
        /*
         * 【0.5.4】剑挂在手臂上，离盔甲架中轴有 ~0.8 格。
         * 以前只转朝向 = 绕中轴甩圈，剑会被甩到砧外面去（服主实测：转完是直的，但跑到旁边了）。
         * 现在把"剑自己的中心"当作旋转中心：架子的位置减去旋转后的偏移，
         * 这样**无论转多少度，剑都待在方块中心**。
         */
        double rad = Math.toRadians(yaw);
        double cx = plugin.centerX();
        double cz = plugin.centerZ();
        double rotX = cx * Math.cos(rad) - cz * Math.sin(rad);
        double rotZ = cx * Math.sin(rad) + cz * Math.cos(rad);

        Location base = block.getLocation();
        // 【0.6.2】x/z 偏移改成"跟随炉子朝向"的本地坐标：不管玩家面朝哪边，
        // 同样的 x 值永远是同一个视觉方向（左/右一致），不会换个方向就反了。
        double ox = plugin.offsetX();
        double oz = plugin.offsetZ();
        double offX = ox * Math.cos(rad) - oz * Math.sin(rad);
        double offZ = ox * Math.sin(rad) + oz * Math.cos(rad);
        double x = base.getX() + 0.5D + offX - rotX;
        double y = base.getY() + restY - SHOULDER + plugin.offsetY();
        double z = base.getZ() + 0.5D + offZ - rotZ;

        Location at = new Location(block.getWorld(), x, y, z);
        at.setYaw((float) yaw);
        return at;
    }

    /** /forge tune 之后把砧上的剑按新位置重新摆一次。 */
    public void refreshStand(Player player) {
        Work work = workOf(player.getUniqueId());
        if (work == null || work.anvil == null) {
            return;
        }
        Block anvil = work.anvil.getBlock();
        if (work.stand != null && work.stand.isValid()) {
            work.stand.remove();
        }
        work.stand = spawnFlatSword(standLocation(anvil, 1.0D, roundYaw(player)), work.sword, 90.0D);
    }

    // ================================================================== 敲击

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHammer(PlayerInteractEvent event) {

        // 【0.3.0】锤击改成**左键**（有挥动动画），放置仍是右键
        if (event.getAction() != Action.LEFT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        ItemStack hand = event.getPlayer().getInventory().getItemInMainHand();
        if (!QuenchItem.KIND_HAMMER.equals(kindOf(hand))) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.ANVIL) {
            return;
        }

        Player player = event.getPlayer();

        Work work = workOf(player.getUniqueId());
        if (work == null || !sameBlock(work.anvil, clicked)) {
            player.sendMessage("§c铁砧上没有待锻的" + primaryNoun() + "。");
            return;
        }
        event.setCancelled(true);

        long now = System.currentTimeMillis();
        Long last = lastHitAt.get(player.getUniqueId());
        if (last != null && now - last.longValue() < 1000L) {
            return;   // 1 秒一锤
        }
        lastHitAt.put(player.getUniqueId(), now);

        hammer(player, work);
    }

    // ================================================================== F 键放弃

    /**
     * 【0.5.1】按 F 放弃这把剑（有罚款）。
     * 砧上有工件就放弃砧上那把，否则放弃手里那把已锻造的剑。
     * 跟锻剑无关时完全不拦，正常换手。
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {

        Player player = event.getPlayer();
        Work work = workOf(player.getUniqueId());
        ItemStack inHand = player.getInventory().getItemInMainHand();

        ItemStack target;
        if (work != null) {
            target = work.sword;
        } else if (QuenchItem.KIND_FORGED.equals(kindOf(inHand))) {
            target = inHand;
        } else {
            return;
        }

        event.setCancelled(true);
        abandon(player, work, target);
    }

    private void abandon(Player player, Work work, ItemStack sword) {

        int fine = Math.max(0, plugin.getConfig().getInt("abandon-fine", 200));

        if (work != null) {
            if (work.stand != null && work.stand.isValid()) {
                work.stand.remove();
            }
            works.remove(work);
        } else {
            removeOne(player, sword);
        }

        int after = Math.max(0, plugin.balanceOf(player.getName()) - fine);
        plugin.setBalanceOf(player.getName(), after);
        plugin.consumeOnce(plugin.roundOf(player.getUniqueId()), sword, "放弃");

        String noun = nounOf(sword);
        player.sendMessage("§6§l[锻剑] §r§7你把这" + typeOf(sword).classifier() + "敲不动的" + noun
                + "当废铁扔了，罚 §6" + fine + " §7旧币（余额 " + after + "）。");
        player.sendActionBar(net.kyori.adventure.text.Component.text("§8[锻剑] §c已放弃这"
                + typeOf(sword).classifier() + noun));
    }

    /** 从背包里拿走一个和 target 同款的物品（先看主手）。 */
    private void removeOne(Player player, ItemStack target) {
        org.bukkit.inventory.PlayerInventory inv = player.getInventory();
        ItemStack hand = inv.getItemInMainHand();
        if (matches(hand, target)) {
            int left = hand.getAmount() - 1;
            if (left <= 0) {
                inv.setItemInMainHand(null);
            } else {
                hand.setAmount(left);
                inv.setItemInMainHand(hand);
            }
            player.updateInventory();
            return;
        }
        ItemStack[] contents = inv.getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            if (!matches(contents[i], target)) {
                continue;
            }
            ItemStack item = contents[i];
            if (item.getAmount() <= 1) {
                inv.setItem(i, null);
            } else {
                item.setAmount(item.getAmount() - 1);
                inv.setItem(i, item);
            }
            player.updateInventory();
            return;
        }
    }

    private boolean matches(ItemStack candidate, ItemStack target) {
        return candidate != null && target != null
                && candidate.getType() != Material.AIR && candidate.isSimilar(target);
    }

    /** 一锤的全部判定。 */
    private void hammer(Player player, Work work) {

        ItemStack sword = work.sword;
        ItemMeta meta = sword.getItemMeta();
        if (meta == null) {
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();

        int level = intOf(pdc, kLevel, 0);
        int good = intOf(pdc, kGood, 0);
        int hits = intOf(pdc, kHits, 0) + 1;
        int zen = intOf(pdc, kZen, 0);
        int zenGauge = intOf(pdc, kZenGauge, 0);
        int zenNeed = intOf(pdc, kZenNeed, plugin.zenNeedMin());

        // 【1.2.0】等级上限 / 每级需要几次成功，都来自工件类型（内置剑 = 5 级 / 10 次，没变）
        QuenchItemType type = typeOf(sword);
        int maxLevel = type.maxLevel();
        int need = type.progressPerLevel();
        String noun = type.noun();
        String cls = type.classifier();

        // 【0.5.1】成功率是"这把剑"自己的状态，一锤一锤往下掉，不跨剑共享
        double rate = ForgeItem.decimal(sword, kRate, plugin.baseRate(level));

        /*
         * 【1.2.0】敲击前事件：附属包可以取消这一锤，或者改这次的成功率。
         * 没有附属监听时完全没副作用——判定和 1.1.0 一模一样。
         */
        QuenchHammerEvent beforeHit = new QuenchHammerEvent(player, sword, level, rate);
        Bukkit.getPluginManager().callEvent(beforeHit);
        if (beforeHit.isCancelled()) {
            return;
        }
        rate = beforeHit.getSuccessRate();

        boolean hitSuccess = random.nextDouble() * 100.0D < rate;

        if (hitSuccess) {
            double roll = random.nextDouble();
            double successShare = plugin.hitSuccessShare();
            double bigShare = plugin.hitBigShare();
            if (roll < successShare) {
                good += 1;
                flash(player, "§a✔ 这一锤漂亮 §8(+1)");
            } else if (roll < successShare + bigShare) {
                good += 3;
                flash(player, "§6✦ 大成功！" + noun + "身嗡鸣 §8(+3)");
                sound(player, work, Sound.BLOCK_ANVIL_USE, 1.0F, 1.4F);
            } else {
                flash(player, "§e… 没进也没退 §8(+0)");
            }
        } else {
            // 【0.5.2】失手：损坏 / 碎裂 / 无事，碎裂份额按当前等级给（低级高、高级低）
            double damage = plugin.damageShare(level);
            double shatter = plugin.breakShare(level);
            double roll = random.nextDouble();

            if (roll < damage) {
                if (good > 0) {
                    good -= 1;
                    flash(player, "§c✖ 锤偏了，" + noun + "身受损 §8(-1)");
                } else {
                    flash(player, "§c✖ 锤偏了 §8(本级还没攒下成功次数)");
                }
            } else if (roll < damage + shatter) {
                if (zen > 0) {
                    // 保护锤，这一锤算在"入神 4 锤"里，扣次数在下面统一做
                    flash(player, "§b✦ 入神护住了这" + cls + noun + " §8(碎裂被抵消)");
                } else {
                    flash(player, "§4✖✖ " + noun + "碎了！");
                    breakParticles(player, work, sword);
                    player.sendMessage("§4✖✖ §c" + noun + "碎了……这一" + cls + "没了。");
                    sound(player, work, Sound.BLOCK_ANVIL_BREAK, 1.0F, 0.8F);
                    sound(player, work, Sound.ENTITY_ITEM_BREAK, 1.0F, 0.9F);
                    breakWork(work, player);
                    // 【2026-12-04】碎一把 = 按这个等级的价格赔钱（服主要求：罚款太少，赚钱太容易）
                    try {
                        java.util.List<String> brokenTraits = ForgeItem.traitIds(sword, kTraits);
                        int worth = plugin.pricing() == null ? 0
                                : plugin.pricing().price(level, good, rate, brokenTraits, need);
                        if (worth > 0) {
                            int afterFine = Math.max(0, plugin.balanceOf(player.getName()) - worth);
                            plugin.setBalanceOf(player.getName(), afterFine);
                            player.sendMessage("§4✖✖ §c" + noun + "碎了，按 §fLv." + level
                                    + " §c的价钱赔 §6" + worth + " §c旧币（余额 " + afterFine + "）。");
                            sound(player, work, Sound.ENTITY_VILLAGER_NO, 1.0F, 0.8F);
                        }
                    } catch (Throwable ignored) {
                    }
                    // 【P5】刁难客人遇到碎剑：罚 1000
                    QuenchPlugin.Round round = plugin.roundOf(player.getUniqueId());
                    if (round != null && round.order != null
                            && round.order.demanding && !round.order.fulfilled) {
                        int fine = Math.max(0, plugin.getConfig().getInt("order-demanding-fine", 1000));
                        int after = Math.max(0, plugin.balanceOf(player.getName()) - fine);
                        plugin.setBalanceOf(player.getName(), after);
                        player.sendMessage("§c[客人] 刁难客人大怒：" + noun + "碎了，罚你 §6" + fine
                                + " §c旧币（余额 " + after + "）。");
                    }
                    // 【0.3.0】碎一把 = 这一炉少一把（回炉过的剑不重复扣）
                    plugin.consumeOnce(round, sword, "碎裂");
                    return;
                }
            } else {
                flash(player, "§7· 锤子滑开了，" + noun + "身纹丝不动 §8(无影响)");
            }
        }

        // 【0.5.5】每锤都出铁砧的声音（附魔/修理的那种敲击声）
        sound(player, work, Sound.BLOCK_ANVIL_LAND, 0.8F, 0.8F + random.nextFloat() * 0.3F);

        /*
         * 【0.5.1】入神：可以反复进。
         *   - 没在入神里时，每敲一锤 gauge +1；攒够 6~8 锤就进下一次入神；
         *   - 入神期间（zen > 0）敲的锤子**不算**进下一次的 gauge（服主要求）；
         *   - 入神一次给 4 锤保护，每次进之前重新抽 6~8。
         */
        if (zen > 0) {
            // 这一锤是入神保护期里的，不攒 gauge
            zen -= 1;
            if (zen == 0) {
                zenGauge = 0;
                zenNeed = plugin.rollZenNeed(random);
                flash(player, "§7入神结束，下一次还要敲 §f" + zenNeed + " §7锤");
            }
        } else {
            zenGauge += 1;
            if (zenGauge >= zenNeed) {
                zen = plugin.zenCharges();
                zenGauge = 0;
                zenNeed = plugin.rollZenNeed(random);
                flash(player, "§b§l[入神] §r§b接下来 " + zen + " 锤不会碎裂！");
                sound(player, work, Sound.BLOCK_BEACON_ACTIVATE, 0.7F, 1.4F);
            }
        }

        // 升级：攒够 need 次成功升 1 级
        boolean leveledUp = false;
        if (good >= need && level < maxLevel) {
            level += 1;
            good = 0;
            leveledUp = true;
            player.sendMessage("§6§l[锻剑] §r§6等级提升！现在是 §fLv." + level
                    + " §7（成功率恢复到 " + String.format("%.1f", plugin.baseRate(level)) + "%）");
            flash(player, "§6§l升级！§r §fLv." + level + " §8· 成功率 "
                    + String.format("%.1f", plugin.baseRate(level)) + "%");
            totemBurst(player, work);
            sound(player, work, Sound.ENTITY_PLAYER_LEVELUP, 0.8F, 1.2F);
        } else if (good >= need && level >= maxLevel) {
            good = need;
            player.sendMessage("§6§l[锻剑] §r§6满级了（Lv." + maxLevel + "），再敲也没用。");
        }

        // 【0.5.1】每锤掉 1.5~2 个点；升级则恢复（但不完全）到该等级的初始成功率
        if (leveledUp) {
            rate = plugin.baseRate(level);
        } else {
            double drop = plugin.rateDropMin() + random.nextDouble()
                    * Math.max(0.0D, plugin.rateDropMax() - plugin.rateDropMin());
            rate = Math.max(plugin.minRate(), rate - drop);
        }

        pdc.set(kLevel, PersistentDataType.INTEGER, level);
        pdc.set(kGood, PersistentDataType.INTEGER, good);
        pdc.set(kHits, PersistentDataType.INTEGER, hits);
        pdc.set(kZen, PersistentDataType.INTEGER, zen);
        pdc.set(kZenGauge, PersistentDataType.INTEGER, zenGauge);
        pdc.set(kZenNeed, PersistentDataType.INTEGER, zenNeed);
        sword.setItemMeta(meta);
        ForgeItem.setDecimal(sword, kRate, rate);

        // 【P4】每升 1 级按 trait-chance 概率给一个词条
        if (leveledUp) {
            maybeTrait(player, sword, type);
        }

        // 【1.1.0】升级随机换外观（除木剑外的所有剑）
        if (leveledUp) {
            randomizeAppearance(sword);
        }

        // 名字 / lore 跟着状态走（含词条与估价）
        render(sword);
        syncStand(work, sword);

        sendBar(player, barText(level, good, rate, zen, zenGauge, zenNeed, need));
    }

    /** 【P4】升级时抽词条（不重复；抽满了就跳过）。【P5】按订单倾斜到客人点名的词条。 */
    private void maybeTrait(Player player, ItemStack sword, QuenchItemType type) {

        if (!plugin.traits().shouldRoll(random)) {
            return;
        }
        List<String> owned = ForgeItem.traitIds(sword, kTraits);

        // 【P5】本单 80% 概率敲出客人点名的词条
        String wanted = null;
        QuenchPlugin.Round round = plugin.roundOf(player.getUniqueId());
        if (round != null && round.order != null && !round.order.fulfilled) {
            String missing = round.order.firstMissing(owned);
            if (missing != null && random.nextDouble() < round.order.matchChance) {
                wanted = missing;
            }
        }

        // 【1.2.0】只从"这个工件类型能出的词条"里抽（内置剑 = 全部 8 条，概率没变）
        QuenchTrait trait = wanted == null
                ? plugin.traits().roll(random, owned, type.id())
                : plugin.traits().byId(wanted);
        if (trait == null) {
            return;
        }
        if (!owned.contains(trait.id)) {
            owned.add(trait.id);
        }
        ForgeItem.setTraitIds(sword, kTraits, owned);

        int pct = (int) Math.round(trait.income * 100);
        player.sendMessage("§d§l[词条] §r" + trait.display() + " §7（收入 "
                + (pct >= 0 ? "+" : "") + pct + "%）"
                + (wanted != null ? " §8← 客人点名要的就是它" : ""));
    }

    /** 【1.2.1】碎裂粒子：和原版工具耐久耗尽碎掉一样。 */
    private void breakParticles(Player player, Work work, ItemStack item) {
        try {
            org.bukkit.Location at = work != null && work.anvil != null
                    ? work.anvil.clone().add(0.0D, 1.1D, 0.0D)
                    : player.getLocation().add(0.0D, 1.0D, 0.0D);
            ItemStack data = item == null ? new ItemStack(Material.IRON_SWORD) : item.clone();
            data.setAmount(1);
            at.getWorld().spawnParticle(org.bukkit.Particle.ITEM_CRACK, at, 24, 0.3D, 0.4D, 0.3D, 0.08D, data);
        } catch (Throwable ignored) {
        }
    }

    /** 统一刷新名字 / lore：等级、进度、成功率、各项概率、词条、行商估价。 */
    private void render(ItemStack sword) {

        ItemMeta meta = sword.getItemMeta();
        if (meta == null) {
            return;
        }
        int level = ForgeItem.integer(sword, kLevel, 0);
        int good = ForgeItem.integer(sword, kGood, 0);
        double rate = ForgeItem.decimal(sword, kRate, plugin.baseRate(level));
        List<String> traitIds = ForgeItem.traitIds(sword, kTraits);
        QuenchItemType type = typeOf(sword);
        int need = type.progressPerLevel();

        String prefix = plugin.traits().display(traitIds);
        // 【0.5.1】成功率直接标在剑名上，几把剑放一起也能一眼分出来
        meta.setDisplayName((prefix.isEmpty() ? "" : prefix + " ")
                + "§6§l" + titleOf(sword, level) + " §7Lv." + level + " §8· §a"
                + String.format("%.1f", rate) + "%");

        double miss = Math.max(0.0D, 100.0D - rate);
        double damage = plugin.damageShare(level);
        double shatter = plugin.breakShare(level);
        double nothing = plugin.missNothingShare();

        List<String> lore = new ArrayList<String>();
        lore.add("§7等级 §f" + level + " §8· §7本级进度 §f" + Math.min(good, need) + "/" + need);
        lore.add("");
        lore.add("§7下一锤成功率 §a" + String.format("%.1f", rate) + "%");
        lore.add("§8命中 §7" + fmt(rate) + "%§8：§a成功 " + fmt(rate * plugin.hitSuccessShare())
                + "% §8/ §6大成功 " + fmt(rate * plugin.hitBigShare())
                + "% §8/ §e不变 " + fmt(rate * (1.0D - plugin.hitSuccessShare() - plugin.hitBigShare())) + "%");
        lore.add("§8失手 §7" + fmt(miss) + "%§8：§c损坏 " + fmt(miss * damage)
                + "% §8/ §4碎裂 " + fmt(miss * shatter) + "% §8/ §7无事 "
                + fmt(miss * nothing) + "%");

        if (!traitIds.isEmpty()) {
            lore.add("");
            lore.add("§8——— 词条 ———");
            for (String id : traitIds) {
                QuenchTrait trait = plugin.traits().byId(id);
                if (trait == null) {
                    continue;
                }
                int pct = (int) Math.round(trait.income * 100);
                lore.add("§8· " + trait.display() + " §8(收入 " + (pct >= 0 ? "+" : "") + pct + "%)");
            }
        }
        lore.add("");
        lore.add("§8———");
        lore.add("§7行商估价 §a" + plugin.pricing().price(level, good, rate, traitIds, need) + " §7旧币");
        lore.add("§8手持按 Q 出售 · 按 F 放弃");

        meta.setLore(lore);
        sword.setItemMeta(meta);
    }

    /** 两/三位小数的百分比数字（不带 %）。 */
    private String fmt(double v) {
        return String.format("%.1f", Math.max(0.0D, v));
    }

    /** action bar：成功率 + 损坏/碎裂 + 进度/等级（+ 入神/放弃提示）。 */
    private String barText(int level, int good, double rate, int zen, int zenGauge, int zenNeed, int need) {

        double miss = Math.max(0.0D, 100.0D - rate);
        double damage = plugin.damageShare(level);
        double shatter = plugin.breakShare(level);

        StringBuilder sb = new StringBuilder();
        sb.append("§7成功率 §a").append(String.format("%.1f", rate)).append("%");
        sb.append(" §8| §7损坏 §c").append(fmt(miss * damage)).append("%");
        sb.append(" §8| §7碎裂 §4").append(fmt(miss * shatter)).append("%");
        sb.append(" §8| §7Lv.").append(level).append(" §f").append(Math.min(good, need)).append("/").append(need);

        if (zen > 0) {
            sb.append(" §8| §b入神 ").append(zen);
        } else {
            sb.append(" §8| §7入神 ").append(zenGauge).append("/").append(zenNeed);
        }
        if (rate < plugin.abandonHintRate()) {
            sb.append(" §8| §eF 放弃(罚").append(plugin.getConfig().getInt("abandon-fine", 200)).append(")");
        }
        return sb.toString();
    }

    /** 蹲下右键：把剑收进背包（收藏），罚 500，并算作处理掉这一把。 */
    private void collect(Player player, Work work) {

        if (work.stand != null && work.stand.isValid()) {
            work.stand.remove();
        }
        works.remove(work);

        // 【0.6.0】取下改成免费、也不计入"处理掉一把"：只是拿去水淬 / 回炉
        giveBack(player, work.sword);
        player.sendMessage("§6§l[锻剑] §r§7你把" + nounOf(work.sword)
                + "取了下来。§8下一步：§b右键水槽水淬§8，淬过才能卖/收藏。");
    }

    /**
     * 【1.2.0】工件称号：物品所在蓝图给了 displayName 就用它，否则用类型自己的称号表。
     * 内置的剑 = 1.1.0 那串称号（粗胚 · 未成之刃 …… ✦ 神话之剑 ✦），一字不差。
     */
    private String titleOf(ItemStack item, int level) {
        QuenchBlueprint blueprint = blueprintOf(item);
        if (blueprint != null && blueprint.displayName() != null
                && !blueprint.displayName().trim().isEmpty()) {
            return blueprint.displayName();
        }
        return typeOf(item).title(level);
    }

    /** 把成功率显示到"完美度"那条栏（action bar）。 */
    private void sendBar(Player player, String text) {
        player.sendActionBar(net.kyori.adventure.text.Component.text("§8[锻剑] " + text));
    }

    /**
     * 【0.5.5】屏幕中央的短提示（副标题）。
     * 敲击的每条结果都走这里，不再刷聊天栏——聊天栏留给"升级 / 碎裂 / 成交 / 罚款"这种大事。
     */
    private void flash(Player player, String text) {
        player.showTitle(net.kyori.adventure.title.Title.title(
                net.kyori.adventure.text.Component.empty(),
                net.kyori.adventure.text.Component.text(text),
                net.kyori.adventure.title.Title.Times.times(
                        java.time.Duration.ZERO,
                        java.time.Duration.ofMillis(700),
                        java.time.Duration.ofMillis(120))));
    }

    /** 【0.5.5】在铁砧那个位置放一声（周围的人都听得到）。 */
    private void sound(Player player, Work work, Sound sound, float volume, float pitch) {
        if (work == null || work.anvil == null || work.anvil.getWorld() == null) {
            return;
        }
        work.anvil.getWorld().playSound(work.anvil, sound, volume, pitch);
    }

    // ================================================================== 工件收尾

    private void syncStand(Work work, ItemStack sword) {
        try {
            if (work.stand != null && work.stand.isValid() && work.stand.getEquipment() != null) {
                work.stand.getEquipment().setItemInMainHand(sword.clone());
            }
        } catch (Throwable ignored) {
        }
    }

    private void breakWork(Work work, Player player) {
        if (work.stand != null && work.stand.isValid()) {
            work.stand.remove();
        }
        String noun = work.sword == null ? primaryNoun() : nounOf(work.sword);
        works.remove(work);
        player.sendActionBar(net.kyori.adventure.text.Component.text("§4[锻剑] " + noun + "碎了……这一炉结束了"));
    }

    /** 关闭某人的工件；giveBack=true 把剑还给他。 */
    private void closeWork(UUID playerId, boolean giveBack) {
        Iterator<Work> it = works.iterator();
        while (it.hasNext()) {
            Work w = it.next();
            if (!w.player.equals(playerId)) {
                continue;
            }
            if (w.stand != null && w.stand.isValid()) {
                w.stand.remove();
            }
            if (giveBack) {
                Player p = Bukkit.getPlayer(playerId);
                if (p != null && p.isOnline()) {
                    giveBack(p, w.sword);
                }
            }
            it.remove();
        }
    }

    private Work workOf(UUID id) {
        for (Work w : works) {
            if (w.player.equals(id)) {
                return w;
            }
        }
        return null;
    }

    // ================================================================== 清理 / 工具

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        String key = locKey(event.getBlock().getLocation());
        Long at = structureOwner.remove(key);
        if (at != null) {
            event.getPlayer().sendMessage("§7你的锻炉被拆了。");
        }
    }

    public void cleanup() {
        for (Work w : new ArrayList<Work>(works)) {
            if (w.stand != null && w.stand.isValid()) {
                w.stand.remove();
            }
        }
        works.clear();
    }

    private boolean sameBlock(Location a, Block b) {
        return a != null && b != null && a.getBlockX() == b.getX()
                && a.getBlockY() == b.getY() && a.getBlockZ() == b.getZ();
    }

    private String locKey(Location loc) {
        return loc.getWorld().getName() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
    }

    private String locKey(Block block) {
        return locKey(block.getLocation());
    }

    private String kindOf(ItemStack item) {
        return plugin.tagOf(item, kKind);
    }

    /** 【1.2.0】这件工件属于哪种类型（老物品没写 type 时按材质兜底成剑）。 */
    private QuenchItemType typeOf(ItemStack item) {
        return plugin.core().typeOf(item);
    }

    /** 类型的中文名词（剑 / 斧 / 头盔……），拼玩家文案用。 */
    private String nounOf(ItemStack item) {
        return typeOf(item).noun();
    }

    /** 这件东西用的是哪张蓝图（认不出返回 null）。 */
    private QuenchBlueprint blueprintOf(ItemStack item) {
        return plugin.core().blueprintOf(item);
    }

    /** 【1.2.0】主蓝图的中文名词（默认蓝图 = 剑）。 */
    private String primaryNoun() {
        QuenchBlueprint blueprint = plugin.core().blueprints().primary();
        return blueprint == null ? "剑" : blueprint.type().noun();
    }

    private String strOf(PersistentDataContainer pdc, NamespacedKey key) {
        String v = pdc.get(key, PersistentDataType.STRING);
        return v == null ? "" : v;
    }

    // ================================================================== 0.6.0 水淬 / 特效

    /** 升级时的不死图腾粒子（约 5 tick）。 */
    private void totemBurst(Player player, Work work) {
        Location at = (work != null && work.anvil != null)
                ? work.anvil.clone().add(0, 1.0, 0) : player.getLocation();
        new org.bukkit.scheduler.BukkitRunnable() {
            private int n;

            @Override
            public void run() {
                if (n++ >= 5) {
                    cancel();
                    return;
                }
                try {
                    at.getWorld().spawnParticle(org.bukkit.Particle.TOTEM,
                            at.getX(), at.getY(), at.getZ(), 30, 0.35D, 0.5D, 0.35D, 0.35D);
                } catch (Throwable ignored) {
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** 给 API 用：重新渲染主手物品。 */
    public void refreshItem(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();
        if (QuenchItem.KIND_FORGED.equals(kindOf(item))) {
            render(item);
            player.getInventory().setItemInMainHand(item);
        }
    }

    /**
     * 【2026-12-09 修】把一件东西还给玩家，<b>只给一次</b>。
     *
     * <p>原来水淬结束是这么写的：</p>
     * <pre>
     *   player.getInventory().addItem(sword);      // 塞进"第一个空位"（通常是 0 号格）
     *   player.getInventory().setItemInMainHand(sword);  // 又往当前手持格塞一把
     * </pre>
     * <p>只要玩家手持的不是 0 号格（几乎所有人都是），就会被<b>给两把</b> —— 实测 3/3 复现。
     * 现在只走一条路：</p>
     * <ul>
     *   <li>原来的手持格还空着 → 放回手持格（手感不变）；</li>
     *   <li>不然 → 正常进背包，<b>塞不下的掉在脚边</b>（以前 addItem 的剩余物是直接消失的）。</li>
     * </ul>
     */
    private void giveBack(Player player, ItemStack item, int preferredSlot) {
        if (player == null || item == null || item.getType() == Material.AIR) {
            return;
        }
        org.bukkit.inventory.PlayerInventory inv = player.getInventory();
        if (preferredSlot >= 0 && preferredSlot < 9) {
            ItemStack there = inv.getItem(preferredSlot);
            if (there == null || there.getType() == Material.AIR) {
                inv.setItem(preferredSlot, item);
                player.updateInventory();
                return;
            }
        }
        java.util.Map<Integer, ItemStack> left = inv.addItem(item);
        for (ItemStack rest : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rest);
        }
        player.updateInventory();
    }

    /** 没指定格子时：直接进背包，塞不下掉地上。 */
    private void giveBack(Player player, ItemStack item) {
        giveBack(player, item, -1);
    }

    /** 水淬：满水水槽 + 手持已敲好的剑右键。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onQuench(PlayerInteractEvent event) {

        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.WATER_CAULDRON) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!QuenchItem.KIND_FORGED.equals(kindOf(hand))) {
            return;
        }
        event.setCancelled(true);

        QuenchItemType type = typeOf(hand);
        String noun = type.noun();

        if (ForgeItem.integer(hand, kQuenched, 0) > 0) {
            player.sendMessage("§c这" + type.classifier() + noun + "已经水淬过了（每"
                    + type.classifier() + "只能淬一次）。");
            return;
        }
        int water = 0;
        try {
            if (clicked.getBlockData() instanceof org.bukkit.block.data.Levelled) {
                water = ((org.bukkit.block.data.Levelled) clicked.getBlockData()).getLevel();
            }
        } catch (Throwable ignored) {
        }
        if (water <= 0) {
            player.sendMessage("§c锅里的水已经用完了（这口锅加不了水）。");
            return;
        }
        try {
            org.bukkit.block.data.Levelled lv =
                    (org.bukkit.block.data.Levelled) clicked.getBlockData();
            lv.setLevel(Math.max(0, water - 1));
            clicked.setBlockData(lv);
        } catch (Throwable ignored) {
        }

        final ItemStack sword = hand.clone();
        sword.setAmount(1);
        final int handSlot = player.getInventory().getHeldItemSlot();
        hand.setAmount(hand.getAmount() - 1);
        player.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);

        Location at = quenchLocation(clicked, player);
        final ArmorStand stand = spawnQuenchSword(at, sword);
        clicked.getWorld().playSound(clicked.getLocation(), Sound.BLOCK_LAVA_EXTINGUISH, 1.0F, 1.0F);
        player.sendMessage("§7" + noun + "插进冷水里……§8（水 -1，2 秒后取出）");

        new org.bukkit.scheduler.BukkitRunnable() {
            @Override
            public void run() {
                if (stand != null && stand.isValid()) {
                    stand.remove();
                }
                if (!player.isOnline()) {
                    return;
                }
                if (random.nextDouble() < 0.10D) {
                    player.sendMessage("§4✖✖ 水淬失败，" + noun + "断了！");
                    clicked.getWorld().playSound(clicked.getLocation(),
                            Sound.ENTITY_ITEM_BREAK, 1.0F, 0.8F);
                    plugin.consumeOnce(plugin.roundOf(player.getUniqueId()), sword, "水淬断了");
                    return;
                }

                ForgeItem.setInt(sword, kQuenched, 1);

                int lv = ForgeItem.integer(sword, kLevel, 0);
                if (lv < type.maxLevel() && random.nextDouble() < 0.10D) {
                    ForgeItem.setInt(sword, kLevel, lv + 1);
                    ForgeItem.setInt(sword, kGood, 0);
                    ForgeItem.setDecimal(sword, kRate, plugin.baseRate(lv + 1));
                    player.sendMessage("§6✦ 水淬激发了" + noun + "身，等级 +1 → §fLv." + (lv + 1));
                }
                java.util.List<String> owned = ForgeItem.traitIds(sword, kTraits);
                if (owned.size() < plugin.traits().forType(type.id()).size() && random.nextDouble() < 0.10D) {
                    QuenchTrait extra = plugin.traits().roll(random, owned, type.id());
                    if (extra != null) {
                        owned.add(extra.id);
                        ForgeItem.setTraitIds(sword, kTraits, owned);
                        player.sendMessage("§d✦ 水淬激出了词条：§r" + extra.display());
                    }
                }

                render(sword);
                // 【2026-12-09 修】原来这里 addItem + setItemInMainHand 给两发 → 水淬刷剑。
                // 现在只走 giveBack：手持格还空就放回原位，否则进背包（塞不下掉地上）。
                giveBack(player, sword, handSlot);
                clicked.getWorld().playSound(clicked.getLocation(), Sound.BLOCK_LAVA_EXTINGUISH, 0.6F, 1.6F);
                // 【0.6.1】水淬成功：冒白/黑烟
                try {
                    clicked.getWorld().spawnParticle(org.bukkit.Particle.CAMPFIRE_COSY_SMOKE,
                            clicked.getX() + 0.5D, clicked.getY() + 0.9D, clicked.getZ() + 0.5D,
                            12, 0.15D, 0.1D, 0.15D, 0.01D);
                    clicked.getWorld().spawnParticle(org.bukkit.Particle.SMOKE_NORMAL,
                            clicked.getX() + 0.5D, clicked.getY() + 0.8D, clicked.getZ() + 0.5D,
                            20, 0.2D, 0.2D, 0.2D, 0.02D);
                } catch (Throwable ignored) {
                }
                player.sendMessage("§b§l[锻剑] §r§b水淬成功！§7现在可以按 Q 卖掉 / 收藏了。");
                flash(player, "§b水淬成功");
            }
        }.runTaskLater(plugin, 40L);
    }

    /** 【0.6.0】收藏：手持已水淬的剑，潜行右键 —— 剑归你、罚钱、算处理掉一把。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCollectSword(PlayerInteractEvent event) {

        if (!event.getPlayer().isSneaking()) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!QuenchItem.KIND_FORGED.equals(kindOf(hand))) {
            return;
        }
        if (ForgeItem.integer(hand, kQuenched, 0) <= 0) {
            event.setCancelled(true);
            player.sendMessage("§c先水淬，淬过才能收藏。");
            return;
        }
        event.setCancelled(true);

        int fine = Math.max(0, plugin.getConfig().getInt("collect-fine", 500));
        int after = Math.max(0, plugin.balanceOf(player.getName()) - fine);
        plugin.setBalanceOf(player.getName(), after);

        plugin.consumeOnce(plugin.roundOf(player.getUniqueId()), hand, "收藏");

        QuenchItemType type = typeOf(hand);
        String noun = type.noun();
        player.sendMessage("§6§l[锻剑] §r§a这" + type.classifier() + noun + "是你的了。§7收藏罚款 §6" + fine
                + " §7旧币（余额 " + after + "）。");
        flash(player, "§a收藏成功 §8-" + fine);
    }
    /** 【0.6.1】水淬时剑摆在锅正中间（不带那套给铁砧用的中心偏移）。 */
    private Location quenchLocation(Block cauldron, Player player) {
        // 【0.6.7】复用铁砧那套摆法（同样姿势/朝向/居中补偿），只把面高换成锅沿 0.9
        return standLocation(cauldron, 1.0D, roundYaw(player));
    }
    /** 剑尖朝下的水淬姿势（做不出很好的效果就用直立下垂）。 */
    private ArmorStand spawnQuenchSword(Location at, ItemStack sword) {
        try {
            return at.getWorld().spawn(at, ArmorStand.class, s -> {
                s.setVisible(false);
                s.setMarker(false);
                s.setGravity(false);
                s.setInvulnerable(true);
                s.setSilent(true);
                s.setBasePlate(false);
                s.setArms(true);
                s.setPersistent(false);
                if (s.getEquipment() != null) {
                    s.getEquipment().setItemInMainHand(sword);
                }
                // 【0.6.4】水淬剑自己的姿势，和铁砧那套完全分开
                s.setRightArmPose(new EulerAngle(Math.toRadians(plugin.poseX()),
                        Math.toRadians(plugin.poseY()), Math.toRadians(plugin.poseZ())));
            });
        } catch (Throwable t) {
            return null;
        }
    }

    /** 禁止用铲子熄灭我们的营火。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShovelCampfire(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.CAMPFIRE) {
            return;
        }
        ItemStack hand = event.getPlayer().getInventory().getItemInMainHand();
        if (hand != null && hand.getType().name().endsWith("_SHOVEL")) {
            QuenchPlugin.Round round = plugin.roundOf(event.getPlayer().getUniqueId());
            if (round != null && sameBlock(round.campfire, clicked)) {
                event.setCancelled(true);
                event.getPlayer().sendMessage("§7这炉火不能铲灭（整炉结束时会自己灭）。");
            }
        }
    }

    /** 禁止往我们的水槽里加水 / 舀水。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCauldronWater(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.WATER_CAULDRON) {
            return;
        }
        QuenchPlugin.Round round = plugin.roundOf(event.getPlayer().getUniqueId());
        if (round == null || !sameBlock(round.cauldron, clicked)) {
            return;
        }
        ItemStack hand = event.getPlayer().getInventory().getItemInMainHand();
        if (hand == null) {
            return;
        }
        Material m = hand.getType();
        if (m == Material.WATER_BUCKET || m == Material.BUCKET || m == Material.GLASS_BOTTLE) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("§7这口锅的水不能加也不能舀。");
        }
    }
    // ================================================================== 0.6.5 预览

    private ArmorStand previewStand;
    private org.bukkit.scheduler.BukkitTask previewTask;
    private boolean previewAnvilPose;

    /** /forge preview [anvil] —— 在眼前召唤一把"试试看"的剑，20 秒后消失。 */
    public void preview(Player player, String[] args) {
        if (args.length >= 2 && "off".equalsIgnoreCase(args[1])) {
            clearPreview();
            player.sendMessage("§7预览已关闭。");
            return;
        }
        previewAnvilPose = args.length >= 2 && "anvil".equalsIgnoreCase(args[1]);
        clearPreview();
        spawnPreview(player);
        player.sendMessage("§a[预览] 已召唤（" + (previewAnvilPose ? "铁砧姿势" : "水淬姿势")
                + "），20 秒后自动消失；期间 /forge tune 会实时重摆。");
    }

    private ItemStack previewSword() {
        ItemStack item = new ItemStack(Material.STONE_SWORD);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§7预览用" + primaryNoun());
            item.setItemMeta(meta);
        }
        return item;
    }

    private void spawnPreview(Player player) {
        try {
            Location at = player.getLocation().add(player.getLocation().getDirection().multiply(2.0D));
            at.add(0, 0.6D, 0);
            at.setYaw(player.getLocation().getYaw());
            final ArmorStand stand = at.getWorld().spawn(at, ArmorStand.class, s -> {
                s.setVisible(false);
                s.setGravity(false);
                s.setInvulnerable(true);
                s.setSilent(true);
                s.setBasePlate(false);
                s.setArms(true);
                s.setPersistent(false);
                if (s.getEquipment() != null) {
                    s.getEquipment().setItemInMainHand(previewSword());
                }
                if (previewAnvilPose) {
                    s.setRightArmPose(new EulerAngle(Math.toRadians(plugin.poseX()),
                            Math.toRadians(plugin.poseY()), Math.toRadians(plugin.poseZ())));
                } else {
                    s.setRightArmPose(new EulerAngle(Math.toRadians(plugin.quenchPoseX()),
                            Math.toRadians(plugin.quenchPoseY()), Math.toRadians(plugin.quenchPoseZ())));
                }
            });
            previewStand = stand;
            previewTask = new org.bukkit.scheduler.BukkitRunnable() {
                @Override
                public void run() {
                    if (stand != null && stand.isValid()) {
                        stand.remove();
                    }
                }
            }.runTaskLater(plugin, 400L);
        } catch (Throwable ignored) {
        }
    }

    /** 每次 tune 之后重摆预览。 */
    public void refreshPreview(Player player) {
        if (previewStand == null || !previewStand.isValid()) {
            return;
        }
        if (previewTask != null) {
            previewTask.cancel();
            previewTask = null;
        }
        previewStand.remove();
        spawnPreview(player);
    }

    private void clearPreview() {
        if (previewTask != null) {
            previewTask.cancel();
            previewTask = null;
        }
        if (previewStand != null) {
            if (previewStand.isValid()) {
                previewStand.remove();
            }
            previewStand = null;
        }
    }
    private int intOf(PersistentDataContainer pdc, NamespacedKey key, int def) {
        Integer v = pdc.get(key, PersistentDataType.INTEGER);
        return v == null ? def : v.intValue();
    }
}
