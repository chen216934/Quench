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
import com.skylegacy.quench.core.QuenchTrait;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * 对外 API —— 附属包只依赖这一个类就能读/写工件数据、算价格、注册自己的类型/词条/蓝图。
 *
 * <pre>
 * QuenchAPI api = QuenchAPI.get();
 * if (api == null) { return; }                 // 没装 / 没启用
 * api.activate(this);                          // 【1.2.0】握手：告诉核心"我在跑，可以开工了"
 *
 * QuenchItem item = api.item(stack);
 * if (item != null &amp;&amp; item.forged()) {
 *     int level = item.level();
 *     api.setLevel(stack, level + 1);
 *     api.addTrait(stack, "precious");
 *     int price = api.getPrice(stack);
 * }
 * </pre>
 *
 * <p>1.2.0 起核心是"通用锻造"的：剑 / 斧 / 头盔……都是 {@link QuenchItemType}，
 * 词条（{@link QuenchTrait}）和蓝图（{@link QuenchBlueprint}）都能在运行时注册。
 * 内置玩法（剑）的数值和文案<b>一点没变</b>。</p>
 *
 * <p>所有方法对 null / 非锻剑物品都是安全的（返回 0 / false / 空列表，不抛异常）。</p>
 */
public final class QuenchAPI {

    private static QuenchAPI instance;

    private final QuenchPlugin plugin;
    private final QuenchCore core;

    private QuenchAPI(QuenchPlugin plugin) {
        this.plugin = plugin;
        this.core = plugin.core();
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

    // ================================================================== 激活握手

    /** 核心启用了吗（待机状态 = false，这时候世界里不会有锻炉）。 */
    public boolean isActive() {
        return core.activation().active();
    }

    /**
     * 以插件身份激活核心（在附属的 {@code onEnable} 里调）。
     *
     * @return true = 这一下把核心叫醒了（之前是待机）
     */
    public boolean activate(Plugin owner) {
        return core.activation().activate(owner == null ? "addon" : owner.getName());
    }

    /** 以任意名字激活核心（自测 / 内部用）。 */
    public boolean activate(String ownerId) {
        return core.activation().activate(ownerId);
    }

    /** 已经激活过核心的归属。 */
    public Set<String> activeOwners() {
        return core.activation().owners();
    }

    /** 核心是不是"必须有人激活才启用"（config.yml 的 activation.required）。 */
    public boolean isActivationRequired() {
        return core.activation().required();
    }

    // ================================================================== 注册表

    public QuenchItemType itemType(ItemStack item) {
        return core.typeOf(item);
    }

    /** 所有工件类型（内置 10 个 + 附属注册的）。 */
    public List<QuenchItemType> itemTypes() {
        return core.itemTypes().all();
    }

    public QuenchItemType itemType(String id) {
        return core.itemTypes().byId(id);
    }

    /** 注册一个自定义工件类型；返回 false = id 被占了。 */
    public boolean registerItemType(QuenchItemType type) {
        return registerItemType(null, type);
    }

    /**
     * 带归属地注册一个自定义工件类型。<b>推荐带上自己的 Plugin</b>：
     * 插件关掉时用 {@link #unregisterAll(Plugin)} 一次全收走。
     */
    public boolean registerItemType(Plugin owner, QuenchItemType type) {
        return core.itemTypes().register(type, ownerName(owner));
    }

    /** 所有词条（内置 8 条 + 附属注册的）。 */
    public List<QuenchTrait> traits() {
        return core.traits().all();
    }

    public QuenchTrait trait(String id) {
        return core.traits().byId(id);
    }

    /** 运行时注册一个词条；返回 false = id 被占了。 */
    public boolean registerTrait(QuenchTrait trait) {
        return registerTrait(null, trait);
    }

    /** 带归属地注册一个词条（推荐带上自己的 Plugin，方便 {@link #unregisterAll(Plugin)}）。 */
    public boolean registerTrait(Plugin owner, QuenchTrait trait) {
        return core.traits().register(trait, ownerName(owner));
    }

    /** 所有蓝图（内置 1 张 + 附属注册的）。 */
    public List<QuenchBlueprint> blueprints() {
        return core.blueprints().all();
    }

    public QuenchBlueprint blueprint(String id) {
        return core.blueprints().byId(id);
    }

    /** 注册一张"材料 → 成品"的蓝图；返回 false = id 被占了。 */
    public boolean registerBlueprint(QuenchBlueprint blueprint) {
        return registerBlueprint(null, blueprint);
    }

    /** 带归属地注册一张蓝图（推荐带上自己的 Plugin，方便 {@link #unregisterAll(Plugin)}）。 */
    public boolean registerBlueprint(Plugin owner, QuenchBlueprint blueprint) {
        return core.blueprints().register(blueprint, ownerName(owner));
    }

    /** {@code /forge} 发的是哪张蓝图。 */
    public QuenchBlueprint primaryBlueprint() {
        return core.blueprints().primary();
    }

    /** 换 {@code /forge} 发的蓝图（下一炉生效）；返回 false = 蓝图不存在。 */
    public boolean setPrimaryBlueprint(String blueprintId) {
        return core.blueprints().setPrimary(blueprintId);
    }

    /** 撤掉某个附属注册的东西（插件 onDisable 里调，免得重载后留下脏数据）。 */
    public void unregisterAll(Plugin owner) {
        if (owner == null) {
            return;
        }
        String name = owner.getName();
        core.itemTypes().unregisterOwner(name);
        core.traits().unregisterOwner(name);
        core.blueprints().unregisterOwner(name);
    }

    /** 注册归属名：给了 Plugin 用插件名，没给就用 addon。 */
    private static String ownerName(Plugin owner) {
        return owner == null ? "addon" : owner.getName();
    }

    // ================================================================== 判定

    /** 这件东西是不是锻剑系统产出的工件（胚子 / 炽热 / 已锻 / 铁砧 / 锤子都算）。 */
    public boolean isQuenchItem(ItemStack item) {
        return QuenchItem.is(item);
    }

    /** @deprecated 用 {@link #isQuenchItem(ItemStack)}；剑只是其中一种类型了。 */
    @Deprecated
    public boolean isQuenchSword(ItemStack item) {
        return isQuenchItem(item);
    }

    /** 包成读写句柄；不是锻剑的东西返回 null。 */
    public QuenchItem item(ItemStack item) {
        return QuenchItem.of(item);
    }

    /** 已经上砧敲过（可以水淬 / 售卖）。 */
    public boolean isForged(ItemStack item) {
        return QuenchItem.KIND_FORGED.equals(ForgeItem.str(item, plugin.keys().kind));
    }

    /** 已经水淬过（可以卖 / 收藏）。 */
    public boolean isQuenched(ItemStack item) {
        return ForgeItem.integer(item, plugin.keys().quenched, 0) > 0;
    }

    // ================================================================== 等级

    public int getLevel(ItemStack item) {
        return ForgeItem.integer(item, plugin.keys().level, 0);
    }

    /** 改等级（顺带清空本级进度，并把成功率恢复成该等级的基础值）。 */
    public void setLevel(ItemStack item, int level) {
        int max = core.typeOf(item).maxLevel();
        int lv = Math.max(0, Math.min(max, level));
        ForgeItem.setInt(item, plugin.keys().level, lv);
        ForgeItem.setInt(item, plugin.keys().good, 0);
        ForgeItem.setDecimal(item, plugin.keys().rate, plugin.baseRate(lv));
    }

    /** 本级已攒的成功次数。 */
    public int getProgress(ItemStack item) {
        return ForgeItem.integer(item, plugin.keys().good, 0);
    }

    /** 这件工件当前的成功率（百分比）。 */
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
        if (core.traits().byId(traitId) == null) {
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
        int progressMax = core.typeOf(item).progressPerLevel();
        return plugin.pricing().price(level, good, rate, getTraits(item), progressMax);
    }

    // ================================================================== 杂项

    /** 核心的注册表容器（高级用法：直接拿注册表）。 */
    public QuenchCore core() {
        return core;
    }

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

    /** 让某个玩家重新渲染主手工件的 lore / 名字（附属包改了数据之后调用）。 */
    public void refresh(Player player) {
        if (player == null || plugin.game() == null) {
            return;
        }
        plugin.game().refreshItem(player);
    }

    /** 某个类型能抽到的词条 id。 */
    public List<String> traitsFor(QuenchItemType type) {
        if (type == null) {
            return Collections.emptyList();
        }
        List<String> ids = new ArrayList<String>();
        for (QuenchTrait trait : core.traits().forType(type.id())) {
            ids.add(trait.id);
        }
        return ids;
    }
}
