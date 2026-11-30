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

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

/**
 * 对外 API —— 附属包只依赖这一个类就能读/写剑的数据、算价格。
 *
 * <pre>
 * QuenchAPI api = QuenchAPI.get();
 * if (api != null &amp;&amp; api.isQuenchSword(item)) {
 *     int level = api.getLevel(item);
 *     api.setLevel(item, 5);
 *     api.addTrait(item, "precious");
 *     int price = api.getPrice(item);
 * }
 * </pre>
 *
 * <p>所有方法对 null / 非锻剑物品都是安全的（返回 0 / false / 空列表，不抛异常）。</p>
 */
public final class QuenchAPI {

    private static QuenchAPI instance;

    private final QuenchPlugin plugin;

    private QuenchAPI(QuenchPlugin plugin) {
        this.plugin = plugin;
    }

    static void install(QuenchPlugin plugin) {
        instance = new QuenchAPI(plugin);
    }

    static void uninstall() {
        instance = null;
    }

    /** 没装 / 没启用时返回 null，调用方要判空。 */
    public static QuenchAPI get() {
        return instance;
    }

    /** @deprecated 用 {@link #get()}；保留给老附属包。 */
    @Deprecated
    public static QuenchAPI of() {
        return instance;
    }

    // ================================================================== 判定

    /** 这件东西是不是锻剑系统产出的剑（剑胚 / 炽热剑 / 已锻剑）。 */
    public boolean isQuenchSword(ItemStack item) {
        String kind = ForgeItem.str(item, plugin.keys().kind);
        return "sword".equals(kind) || "hotsword".equals(kind) || "forged".equals(kind);
    }

    /** 已经上砧敲过（可以水淬 / 售卖）。 */
    public boolean isForged(ItemStack item) {
        return "forged".equals(ForgeItem.str(item, plugin.keys().kind));
    }

    /** 已经水淬过（可以卖 / 收藏）。 */
    public boolean isQuenched(ItemStack item) {
        return ForgeItem.integer(item, plugin.keys().quenched, 0) > 0;
    }

    // ================================================================== 等级

    public int getLevel(ItemStack item) {
        return ForgeItem.integer(item, plugin.keys().level, 0);
    }

    public void setLevel(ItemStack item, int level) {
        int lv = Math.max(0, Math.min(5, level));
        ForgeItem.setInt(item, plugin.keys().level, lv);
        ForgeItem.setInt(item, plugin.keys().good, 0);
        ForgeItem.setInt(item, plugin.keys().rate, (int) Math.round(plugin.baseRate(lv)));
    }

    /** 本级已攒的成功次数（0~10）。 */
    public int getProgress(ItemStack item) {
        return ForgeItem.integer(item, plugin.keys().good, 0);
    }

    /** 这把剑当前的成功率（百分比）。 */
    public double getRate(ItemStack item) {
        int level = getLevel(item);
        return ForgeItem.decimal(item, plugin.keys().rate, plugin.baseRate(level));
    }

    // ================================================================== 词条

    /** 词条 id 列表（shiny / sharp / …）。 */
    public List<String> getTraits(ItemStack item) {
        return ForgeItem.traitIds(item, plugin.keys().traits);
    }

    /** 加一个词条（不重复；id 不存在时返回 false）。 */
    public boolean addTrait(ItemStack item, String traitId) {
        if (plugin.traits().byId(traitId) == null) {
            return false;
        }
        List<String> owned = getTraits(item);
        if (owned.contains(traitId)) {
            return false;
        }
        owned.add(traitId);
        ForgeItem.setTraitIds(item, plugin.keys().traits, owned);
        return true;
    }

    /** 清空词条。 */
    public void clearTraits(ItemStack item) {
        ForgeItem.setTraits(item, plugin.keys().traits, new ArrayList<String>());
    }

    // ================================================================== 价格

    /** 行商价（不含订单加成）。 */
    public int getPrice(ItemStack item) {
        int level = getLevel(item);
        int good = getProgress(item);
        double rate = getRate(item);
        return plugin.pricing().price(level, good, rate, getTraits(item));
    }

    // ================================================================== 杂项

    public Plugin getPlugin() {
        return plugin;
    }

    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    /** 当前经济实现的 id：vault / scoreboard / none / custom:xxx。 */
    public String getEconomyProviderId() {
        return plugin.economy().providerId();
    }

    /** 以名字读余额（读不到返回 0）。 */
    public int getBalance(String playerName) {
        return plugin.balanceOf(playerName);
    }

    public void setBalance(String playerName, int value) {
        plugin.setBalanceOf(playerName, value);
    }

    /** 让某个玩家重新渲染主手剑的 lore / 名字（附属包改了数据之后调用）。 */
    public void refresh(Player player) {
        plugin.game().refreshItem(player);
    }

    static void noop() {
        // 占位
    }

    static void touch() {
        Bukkit.getServer();
    }
}
