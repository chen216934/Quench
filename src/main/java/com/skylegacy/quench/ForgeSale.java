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

import com.skylegacy.quench.core.QuenchItem;
import com.skylegacy.quench.core.QuenchItemType;
import com.skylegacy.quench.core.QuenchTrait;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.List;
import java.util.Random;

/**
 * Q 键售卖：P4 行商价 + P5 客人订单判定。
 *
 * <p>规则：</p>
 * <ul>
 *   <li>手持<b>已锻造</b>的剑按 Q → 直接结算（不弹界面）；</li>
 *   <li>这一炉<b>有客人订单还没成交</b>时，先按订单判：</li>
 *   <ul>
 *     <li>等级够 + 客人点名的词条都有 → 客人收下，<b>订单价 = 行商价 ×(1+{@code order-bonus})</b>；</li>
 *     <li>等级不够 → 客人不收（剑留着），提示可以回炉重开；</li>
 *     <li>等级够但词条不对 → 50% <b>半价</b>收 / 50% <b>不收还让你亏 200</b>；</li>
 *     <li><b>刁难客人</b>遇到不合格 → 直接罚 {@code order-demanding-fine}（1000），剑不收。</li>
 *   </ul>
 *   <li>订单成交（或没有订单）以后，剩下的剑按行商价卖；</li>
 *   <li>还没锻造的（剑胚 / 炽热之剑）按 Q → <b>不收</b>（物品留在包里），有 50% 概率被讹一笔；</li>
 *   <li>铁砧 / 锤子按 Q → 直接拦住，让玩家用 {@code /forge cancel} 退掉。</li>
 * </ul>
 */
public final class ForgeSale implements Listener {

    private final QuenchPlugin plugin;
    private final ForgeKeys keys;
    private final Random random = new Random();

    public ForgeSale(QuenchPlugin plugin) {
        this.plugin = plugin;
        this.keys = plugin.keys();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onDrop(PlayerDropItemEvent event) {

        ItemStack stack = event.getItemDrop() == null ? null : event.getItemDrop().getItemStack();
        String kind = ForgeItem.str(stack, keys.kind);
        if (kind == null) {
            return;   // 不是锻剑的东西，不管（普通剑想扔就扔）
        }

        /*
         * 【与 SkySkill 等"剑类保护"插件共存】
         * 那些插件常常在 NORMAL/HIGH 上"见到剑就取消丢弃"，而锻剑的卖法就是按 Q 丢出去。
         * 这里提前到 LOWEST 跑，抢在它们前面把这次丢弃处理掉。
         *
         * 【千万别在这里提前 consumeDropped()！】
         * 取消丢弃时，原版是从这个 Item 实体里把东西塞回背包的 ——
         * 提前把实体内容改成 AIR，再 setCancelled(true)，东西就直接没了（锤子/铁砧一丢就消失）。
         * 只有真的"收走/卖掉"那条路，才由 payForSword → consumeDropped 去清。
         */
        Player player = event.getPlayer();

        if (QuenchItem.KIND_FORGED.equals(kind)) {
            event.setCancelled(true);
            sell(player, stack, event);
            return;
        }

        if (QuenchItem.KIND_BLANK.equals(kind) || QuenchItem.KIND_HOT.equals(kind)) {
            event.setCancelled(true);
            rejectRaw(player, stack, kind);
            return;
        }

        if (QuenchItem.KIND_ANVIL.equals(kind) || QuenchItem.KIND_HAMMER.equals(kind)) {
            event.setCancelled(true);
            player.sendMessage("§c这是锻剑的家当，别扔。§7不想锻了用 §f/forge cancel §7退掉这一炉。");
        }
    }

    /**
     * 【1.2.1】登录清孤儿：**没有进行中的炉，却还带着锤子/铁砧** → 一定是上次没收场留下的。
     *
     * <p>锤子是无限耐久的，留着就等于白送一件装备；铁砧同理。
     * 这一炉真的还在（roundOf != null）就一分钟都不动。</p>
     */
    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent event) {

        Player player = event.getPlayer();

        if (plugin.roundOf(player.getUniqueId()) != null) {
            return;
        }

        int removed = purgeTools(player);

        if (removed > 0) {
            player.sendMessage("§7[锻剑] 收走了 §f" + removed
                    + " §7件上一炉遗留的锻剑工具（目前没有进行中的炉）。");
        }
    }

    /** 把玩家身上所有锤子 / 铁砧收走（返回收了几件）。 */
    private int purgeTools(Player player) {

        int removed = 0;
        ItemStack[] contents = player.getInventory().getContents();

        for (int i = 0; i < contents.length; i++) {

            ItemStack item = contents[i];

            if (item == null || item.getType() == Material.AIR) {
                continue;
            }

            String kind = ForgeItem.str(item, keys.kind);

            if (QuenchItem.KIND_HAMMER.equals(kind) || QuenchItem.KIND_ANVIL.equals(kind)) {
                player.getInventory().setItem(i, null);
                removed++;
            }
        }

        if (removed > 0) {
            player.updateInventory();
        }

        return removed;
    }

    // ================================================================== 卖

    private void sell(Player player, ItemStack sword, PlayerDropItemEvent event) {

        int level = ForgeItem.integer(sword, keys.level, 0);
        int good = ForgeItem.integer(sword, keys.good, 0);
        double rate = ForgeItem.decimal(sword, keys.rate, plugin.baseRate(level));
        List<String> traitIds = ForgeItem.traitIds(sword, keys.traits);

        // 【1.2.0】类型 / 每级需要次数来自工件本身（内置剑 = 剑 / 10 次，价格公式没变）
        QuenchItemType type = plugin.core().typeOf(sword);
        int need = type.progressPerLevel();

        // 【0.6.0】没水淬过不能卖
        if (ForgeItem.integer(sword, keys.quenched, 0) <= 0) {
            player.sendMessage("§c[锻剑] 这" + type.classifier() + type.noun()
                    + "还没水淬，先拿去炼药锅淬一下再卖。");
            return;
        }
        int market = plugin.pricing().price(level, good, rate, traitIds, need);

        QuenchPlugin.Round round = plugin.roundOf(player.getUniqueId());
        ForgeOrder order = round == null ? null : round.order;

        if (order != null && !order.fulfilled) {
            sellToCustomer(player, sword, level, traitIds, market, order, event, type);
            return;
        }
        sellToMarket(player, sword, level, traitIds, market, event, type);
    }

    /** 有订单：按客人要求判。 */
    private void sellToCustomer(Player player, ItemStack sword, int level,
                                List<String> traitIds, int market, ForgeOrder order,
                                PlayerDropItemEvent event, QuenchItemType type) {

        String noun = type.noun();

        // ---- 合格：客人收下，还加价
        if (order.matches(level, traitIds)) {
            double bonus = Math.max(0.0D, plugin.getConfig().getDouble("order-bonus", 0.2D));
            int price = Math.max(1, (int) Math.round(market * (1.0D + bonus)));
            if (!payForSword(player, sword, price, event)) {
                return;
            }
            order.fulfilled = true;
            player.sendMessage("§6§l[客商] §r§a客人验过货，很满意：" + order.summary(plugin.traits()));
            player.sendMessage("§7成交价 §e" + price + " §7旧币（订单加成 §a+"
                    + Math.round(bonus * 100) + "%§7，行商价本来只有 §f" + market + "§7）");
            player.sendMessage("§8当前余额 " + plugin.balanceOf(player.getName()) + " 旧币");
            return;
        }

        // ---- 刁难客人：品质不合格直接罚
        if (order.demanding) {
            int fine = Math.max(0, plugin.getConfig().getInt("order-demanding-fine", 1000));
            int after = Math.max(0, plugin.balanceOf(player.getName()) - fine);
            plugin.setBalanceOf(player.getName(), after);
            player.sendMessage("§c§l[客商] §r§c刁难客人当场翻脸：" + whyNot(order, level, traitIds));
            player.sendMessage("§c" + noun + "他不收（还在你手上），另外罚你 §6" + fine
                    + " §c旧币（余额 " + after + "）。");
            return;
        }

        // ---- 等级不够：不收，工件留着
        if (level < order.requiredLevel) {
            player.sendMessage("§c[客商] 客人要 §fLv." + order.requiredLevel + "§c 以上的" + noun + "，"
                    + "你这" + type.classifier() + "只有 §fLv." + level + "§c，他不要。§8（" + noun + "还在你手上）");
            player.sendMessage("§7可以 §f把" + noun + "右键营火回炉重开一次§7，继续敲高等级。");
            return;
        }

        // ---- 等级够、词条不对：50% 半价收 / 50% 不收还亏 200
        if (random.nextDouble() < 0.5D) {
            int half = Math.max(1, market / 2);
            if (!payForSword(player, sword, half, event)) {
                return;
            }
            order.fulfilled = true;
            player.sendMessage("§e[客商] 客人嫌词条不对（" + whyNot(order, level, traitIds)
                    + "），勉强 §f半价 §e收了：§6" + half + " §e旧币。");
            return;
        }
        int loss = Math.max(0, plugin.getConfig().getInt("order-reject-loss", 200));
        int after = Math.max(0, plugin.balanceOf(player.getName()) - loss);
        plugin.setBalanceOf(player.getName(), after);
        player.sendMessage("§c[客商] 客人嫌词条不对（" + whyNot(order, level, traitIds)
                + "），扭头就走，还让你白赔 §6" + loss + " §c旧币（余额 " + after + "）。");
        player.sendMessage("§8" + noun + "还在你手上，可以回炉重开一次再试试。");
    }

    /** 没订单 / 订单已成交：按行商价卖。 */
    private void sellToMarket(Player player, ItemStack sword, int level,
                              List<String> traitIds, int market, PlayerDropItemEvent event,
                              QuenchItemType type) {

        String noun = type.noun();
        if (market <= 0) {
            player.sendMessage("§7[锻剑] 这" + type.classifier() + noun + "太糙了，行商连 §f0 §7旧币都不肯出。"
                    + "§8（没卖掉，" + noun + "还在你手上）");
            return;
        }
        if (!payForSword(player, sword, market, event)) {
            return;
        }
        String traits = plugin.traits().display(traitIds);
        player.sendMessage("§6§l[锻剑] §r§a卖掉了！§7Lv." + level + " §f" + market + " §7旧币"
                + (traits.isEmpty() ? "" : "  §8[" + traits + "§8]"));
        player.sendMessage("§8当前余额 " + plugin.balanceOf(player.getName()) + " 旧币");
    }

    /**
     * 收走剑 + 加钱 + 算处理掉一把。
     *
     * 【0.5.8】玩家按 Q 时，物品**已经先从背包里拿走了**（PlayerDropItemEvent 的时机），
     * 所以不能再"从背包里删一个"——那样永远找不到。正确做法是把掉落物本身清空：
     * 事件已 cancel，原版会拿掉落物的当前内容塞回背包，塞的是空气 = 剑真的没了。
     */
    private boolean payForSword(Player player, ItemStack sword, int price, PlayerDropItemEvent event) {

        // 【1.0.0】售出前事件：附属包可以取消或改价（没人监听时完全无副作用）
        try {
            com.skylegacy.quench.event.QuenchSellEvent sell =
                    new com.skylegacy.quench.event.QuenchSellEvent(
                            player, sword, ForgeItem.integer(sword, keys.level, 0), price);
            org.bukkit.Bukkit.getPluginManager().callEvent(sell);
            if (sell.isCancelled()) {
                return false;
            }
            price = sell.getPrice();
        } catch (Throwable ignored) {
        }

        if (!consumeDropped(event)) {
            player.sendMessage("§c[锻剑] 这把剑没能卖出去，再试一次。");
            return false;
        }
        plugin.addBalance(player.getName(), price);
        player.sendActionBar(net.kyori.adventure.text.Component.text(
                "§8[锻剑] §a售出 §f" + price + " §7旧币"));

        // 售出算"处理掉一把"（回炉/收藏过的剑不会重复扣名额）
        QuenchPlugin.Round round = plugin.roundOf(player.getUniqueId());
        if (round != null) {
            plugin.consumeOnce(round, sword, "售出");
        }
        return true;
    }

    /** 把这一次掉落的物品清空（= 被收走/卖掉），并保证原版不会把东西塞回来。 */
    private boolean consumeDropped(PlayerDropItemEvent event) {

        if (event == null) {
            return false;
        }
        try {
            org.bukkit.entity.Item drop = event.getItemDrop();
            if (drop == null) {
                return false;
            }
            drop.setItemStack(new ItemStack(Material.AIR));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 一句话说清楚差在哪（给客人台词用）。 */
    private String whyNot(ForgeOrder order, int level, List<String> traitIds) {

        if (level < order.requiredLevel) {
            return "等级 Lv." + level + " 不够（他要 Lv." + order.requiredLevel + "）";
        }
        List<String> missing = order.missingTraits(traitIds);
        if (!missing.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String id : missing) {
                QuenchTrait trait = plugin.traits().byId(id);
                String name = trait == null ? id : trait.display();
                if (sb.length() > 0) {
                    sb.append("§c、");
                }
                sb.append(name);
            }
            return "缺 §c" + sb.toString() + "§c 词条";
        }
        return "不合他的口味";
    }

    // ================================================================== 未锻造的剑（不收 + 可能罚款）

    private void rejectRaw(Player player, ItemStack stack, String kind) {

        boolean hot = QuenchItem.KIND_HOT.equals(kind);
        String noun = plugin.core().typeOf(stack).noun();
        player.sendMessage(hot
                ? "§c[锻剑] 还是块烧红的铁，人家不收。§7先放到铁砧上敲出来再说。"
                : "§c[锻剑] 这只是块" + noun + "胚，人家不收。§7先放营火烧红、再上铁砧锻打。");

        double chance = plugin.getConfig().getDouble("unsold-fine-chance", 0.5D);
        if (chance <= 0.0D || random.nextDouble() >= chance) {
            return;
        }
        int fine = Math.max(0, plugin.getConfig().getInt("unsold-fine", 200));
        if (fine <= 0) {
            return;
        }
        int balance = plugin.balanceOf(player.getName());
        int after = Math.max(0, balance - fine);
        plugin.setBalanceOf(player.getName(), after);
        player.sendMessage("§e行商嫌你拿废铁糊弄他，罚你 §6" + fine + " §e旧币（余额 " + after + "）。");
    }

    // ================================================================== 背包操作

    /** 从背包里拿走一个和 target 同款的物品（先看主手）。 */
    private boolean takeOne(Player player, ItemStack target) {

        PlayerInventory inv = player.getInventory();

        ItemStack hand = inv.getItemInMainHand();
        if (matches(hand, target)) {
            setAmount(player, hand, hand.getAmount() - 1, true);
            return true;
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
            return true;
        }
        return false;
    }

    private void setAmount(Player player, ItemStack hand, int amount, boolean mainHand) {
        PlayerInventory inv = player.getInventory();
        if (amount <= 0) {
            if (mainHand) {
                inv.setItemInMainHand(new ItemStack(Material.AIR));
            }
        } else {
            hand.setAmount(amount);
            if (mainHand) {
                inv.setItemInMainHand(hand);
            }
        }
        player.updateInventory();
    }

    private boolean matches(ItemStack candidate, ItemStack target) {
        if (candidate == null || candidate.getType() == Material.AIR || target == null) {
            return false;
        }
        return candidate.isSimilar(target);
    }
}
