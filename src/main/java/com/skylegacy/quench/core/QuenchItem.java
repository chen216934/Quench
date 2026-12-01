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
package com.skylegacy.quench.core;

import com.skylegacy.quench.ForgeItem;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * 一件工件的<b>读写句柄</b>：把散在物品 PDC 上的那几个键包成有名字的方法。
 *
 * <pre>
 * QuenchItem item = QuenchItem.of(stack);
 * if (item != null &amp;&amp; item.forged()) {
 *     int level = item.level();
 *     item.setLevel(level + 1);       // 等级、进度、成功率一起改好
 * }
 * </pre>
 *
 * <p>PDC 里那几个"kind"还是 1.1.0 的老字符串（{@code sword} / {@code hotsword} / {@code forged}），
 * 这里只是给它们起了别名，<b>不改存储格式</b>——1.1.0 发出去的剑照样认。</p>
 */
public final class QuenchItem {

    /** 发放物类型：铁砧。 */
    public static final String KIND_ANVIL = "anvil";
    /** 发放物类型：锤子。 */
    public static final String KIND_HAMMER = "hammer";
    /** 未锻造的胚子（历史值就是 "sword"，别改，老物品靠它认）。 */
    public static final String KIND_BLANK = "sword";
    /** 烧红了的胚子。 */
    public static final String KIND_HOT = "hotsword";
    /** 已经上过砧的成品/半成品。 */
    public static final String KIND_FORGED = "forged";

    private final QuenchCore core;
    private final ItemStack stack;

    private QuenchItem(QuenchCore core, ItemStack stack) {
        this.core = core;
        this.stack = stack;
    }

    // ================================================================== 静态入口

    /** 包成句柄；不是锻剑产出的物品、或者插件没启用时返回 null。 */
    public static QuenchItem of(ItemStack stack) {
        QuenchCore core = QuenchCore.get();
        if (core == null || stack == null || stack.getType() == Material.AIR) {
            return null;
        }
        String kind = ForgeItem.str(stack, core.keys().kind);
        if (kind == null || kind.isEmpty()) {
            return null;
        }
        return new QuenchItem(core, stack);
    }

    /** 是不是锻剑产出的东西（铁砧 / 锤子 / 胚子 / 炽热 / 成品）。 */
    public static boolean is(ItemStack stack) {
        return of(stack) != null;
    }

    /** 直接读 kind（不是锻剑的东西返回 null）。 */
    public static String kindOf(ItemStack stack) {
        QuenchCore core = QuenchCore.get();
        if (core == null || stack == null || stack.getType() == Material.AIR) {
            return null;
        }
        return ForgeItem.str(stack, core.keys().kind);
    }

    // ================================================================== 读

    /** 底层物品（就是传进来的那一份，不是 clone）。 */
    public ItemStack stack() {
        return stack;
    }

    public Material material() {
        return stack.getType();
    }

    public String kind() {
        return ForgeItem.str(stack, core.keys().kind);
    }

    public boolean anvil() {
        return KIND_ANVIL.equals(kind());
    }

    public boolean hammer() {
        return KIND_HAMMER.equals(kind());
    }

    /** 还没动过的胚子。 */
    public boolean blank() {
        return KIND_BLANK.equals(kind());
    }

    /** 烧红了、还没上砧。 */
    public boolean hot() {
        return KIND_HOT.equals(kind());
    }

    /** 上过砧了（可以水淬 / 卖 / 收藏 / 回炉）。 */
    public boolean forged() {
        return KIND_FORGED.equals(kind());
    }

    /** 已经结算过（卖过或收藏过），算玩家私产。 */
    public boolean settled() {
        String settled = ForgeItem.str(stack, core.keys().settled);
        return settled != null && !settled.isEmpty();
    }

    /** 水淬过（淬过才能卖/收藏）。 */
    public boolean quenched() {
        return ForgeItem.integer(stack, core.keys().quenched, 0) > 0;
    }

    /** 这一炉的炉号。 */
    public String roundId() {
        return ForgeItem.str(stack, core.keys().round);
    }

    /** 领取人 UUID。 */
    public String ownerId() {
        return ForgeItem.str(stack, core.keys().owner);
    }

    /** 工件类型（老物品没写 type 时按材质猜，再猜不到当剑）。 */
    public QuenchItemType type() {
        return core.typeOf(stack);
    }

    public String typeId() {
        return core.typeIdOf(stack);
    }

    /** 类型的中文名词（剑 / 斧 / 头盔……），拼玩家文案用。 */
    public String noun() {
        return type().noun();
    }

    /** 属于哪张蓝图（认不出返回 null）。 */
    public QuenchBlueprint blueprint() {
        return core.blueprintOf(stack);
    }

    public int level() {
        return ForgeItem.integer(stack, core.keys().level, 0);
    }

    /** 本级已经攒的成功次数。 */
    public int progress() {
        return ForgeItem.integer(stack, core.keys().good, 0);
    }

    /** 已经敲过几锤。 */
    public int hits() {
        return ForgeItem.integer(stack, core.keys().hits, 0);
    }

    /** 下一锤的成功率（百分比）。 */
    public double rate() {
        return ForgeItem.decimal(stack, core.keys().rate, core.baseRate(level()));
    }

    /** 词条 id 列表。 */
    public List<String> traits() {
        return ForgeItem.traitIds(stack, core.keys().traits);
    }

    /** 回炉重开过几次。 */
    public int reforgeCount() {
        return ForgeItem.integer(stack, core.keys().reforge, 0);
    }

    // ================================================================== 写

    public QuenchItem setKind(String kind) {
        ForgeItem.setStr(stack, core.keys().kind, kind);
        return this;
    }

    /** 写死这一件属于哪个类型（上砧时会把老物品补齐）。 */
    public QuenchItem setType(QuenchItemType type) {
        if (type != null) {
            ForgeItem.setStr(stack, core.keys().type, type.id());
        }
        return this;
    }

    public QuenchItem setTypeId(String typeId) {
        if (typeId != null && !typeId.trim().isEmpty()) {
            ForgeItem.setStr(stack, core.keys().type, typeId.trim().toLowerCase(java.util.Locale.ROOT));
        }
        return this;
    }

    /** 改等级（顺带把本级的成功次数清零）。 */
    public QuenchItem setLevel(int level) {
        int lv = Math.max(0, Math.min(type().maxLevel(), level));
        ForgeItem.setInt(stack, core.keys().level, lv);
        ForgeItem.setInt(stack, core.keys().good, 0);
        return this;
    }

    public QuenchItem setProgress(int progress) {
        ForgeItem.setInt(stack, core.keys().good, Math.max(0, progress));
        return this;
    }

    public QuenchItem setHits(int hits) {
        ForgeItem.setInt(stack, core.keys().hits, Math.max(0, hits));
        return this;
    }

    public QuenchItem setTraits(List<String> ids) {
        ForgeItem.setTraits(stack, core.keys().traits, ids);
        return this;
    }

    public QuenchItem setQuenched(boolean quenched) {
        ForgeItem.setInt(stack, core.keys().quenched, quenched ? 1 : 0);
        return this;
    }

    /** 标记"这把已经结算过"（写炉号；空串 = 清掉）。 */
    public QuenchItem setSettled(String roundId) {
        ForgeItem.setStr(stack, core.keys().settled, roundId == null ? "" : roundId);
        return this;
    }

    @Override
    public String toString() {
        return "QuenchItem(" + kind() + " " + typeId() + " Lv." + level() + " " + material() + ")";
    }
}
