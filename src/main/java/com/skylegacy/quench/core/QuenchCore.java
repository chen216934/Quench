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

import com.skylegacy.quench.ForgeKeys;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/**
 * 通用锻造核心：类型 / 词条 / 蓝图 / 激活 四张注册表的容器。
 *
 * <p>1.1.0 之前这些判定全写死在"剑"上，散落在 ForgeGame / ForgeSale / QuenchAPI 里。
 * 现在集中到这里，附属包只要拿到 {@code QuenchAPI.get()} 就能往里注册东西，
 * <b>而核心自己那一套数值和流程一点没动</b>。</p>
 *
 * <p>{@link #get()} 是本插件这一份核心的静态入口（{@link com.skylegacy.quench.QuenchItem}
 * 这类静态工具用它），插件关掉后返回 null。</p>
 */
public final class QuenchCore {

    private static volatile QuenchCore current;

    private final ForgeKeys keys;
    private final QuenchItemTypeRegistry itemTypes;
    private final QuenchTraitRegistry traits;
    private final QuenchBlueprintRegistry blueprints;
    private final QuenchActivation activation;

    /** 各等级的基础成功率（由 QuenchPlugin 注入，读 config.yml 的 success-bonus）。 */
    private java.util.function.IntToDoubleFunction baseRate =
            level -> Math.max(1.0D, Math.min(100.0D, 100.0D - Math.min(5, Math.max(0, level)) * 10.0D + 10.0D));

    public QuenchCore(ForgeKeys keys, Runnable onFirstActivate) {
        this.keys = keys;
        this.itemTypes = new QuenchItemTypeRegistry();
        this.traits = new QuenchTraitRegistry();
        this.blueprints = new QuenchBlueprintRegistry();
        this.blueprints.builtin(this.itemTypes);
        this.activation = new QuenchActivation(onFirstActivate);
    }

    /** 本插件这一份核心（{@code QuenchItem} 之类静态工具用；没启用时是 null）。 */
    public static QuenchCore get() {
        return current;
    }

    /** 由 QuenchPlugin 在 onEnable 里调。 */
    public static void install(QuenchCore core) {
        current = core;
    }

    /** 由 QuenchPlugin 在 onDisable 里调。 */
    public static void uninstall() {
        current = null;
    }

    // ================================================================== 读

    public ForgeKeys keys() {
        return keys;
    }

    public QuenchItemTypeRegistry itemTypes() {
        return itemTypes;
    }

    public QuenchTraitRegistry traits() {
        return traits;
    }

    public QuenchBlueprintRegistry blueprints() {
        return blueprints;
    }

    public QuenchActivation activation() {
        return activation;
    }

    // ================================================================== 便捷

    /** 注入"该等级的基础成功率"（QuenchPlugin 读 config 用）。 */
    public void baseRate(java.util.function.IntToDoubleFunction provider) {
        if (provider != null) {
            this.baseRate = provider;
        }
    }

    /** 该等级的基础成功率（百分比）。 */
    public double baseRate(int level) {
        return baseRate.applyAsDouble(level);
    }

    /** 按 id 取类型（找不到退成剑）。 */
    public QuenchItemType typeById(String id) {
        return itemTypes.byIdOrSword(id);
    }

    /**
     * 一件物品属于哪种工件类型：
     * 先看 PDC 里的 {@code forge_type}，没有就按材质猜，再没有就当剑（老物品）。
     */
    public QuenchItemType typeOf(ItemStack item) {
        String id = com.skylegacy.quench.ForgeItem.str(item, keys.type);
        if (id != null && !id.isEmpty()) {
            return itemTypes.byIdOrSword(id);
        }
        QuenchItemType guessed = itemTypes.byMaterial(item == null ? null : item.getType());
        return guessed == null ? itemTypes.sword() : guessed;
    }

    /** {@link #typeOf} 的 id 版本（一定非 null）。 */
    public String typeIdOf(ItemStack item) {
        QuenchItemType type = typeOf(item);
        return type == null ? "sword" : type.id();
    }

    /**
     * 这件物品属于哪张蓝图：
     * 先看 PDC 里的 {@code forge_blueprint}（发放时写死，最准），没有就按材质猜。
     *
     * @return 认不出返回 null
     */
    public QuenchBlueprint blueprintOf(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) {
            return null;
        }
        String id = com.skylegacy.quench.ForgeItem.str(item, keys.blueprint);
        if (id != null && !id.isEmpty()) {
            QuenchBlueprint tagged = blueprints.byId(id);
            if (tagged != null) {
                return tagged;
            }
        }
        return blueprints.byInput(item.getType());
    }
}
