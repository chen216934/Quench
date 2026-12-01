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

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

/**
 * Quench 全部 PersistentDataContainer 键，集中一处，避免各插件/各类各建一份。
 *
 * <p>物品上的键：</p>
 * <ul>
 *   <li>{@link #kind} —— 发放物类型：anvil / hammer / sword / hotsword / forged</li>
 *   <li>{@link #round} —— 炉号（同一次领取的东西共用一个 UUID）</li>
 *   <li>{@link #owner} —— 领取人 UUID</li>
 *   <li>{@link #level} / {@link #good} / {@link #hits} / {@link #rate} / {@link #zen} ——
 *       这把剑的锻造状态</li>
 *   <li>{@link #traits} —— 词条 id 列表（英文逗号分隔）</li>
 *   <li>{@link #settled} —— 已经"处理掉"的炉号（收藏 / 售出后写入，防止重复扣次数）</li>
 * </ul>
 */
public final class ForgeKeys {

    public final NamespacedKey kind;
    public final NamespacedKey round;
    public final NamespacedKey owner;

    public final NamespacedKey level;
    public final NamespacedKey good;
    public final NamespacedKey hits;
    public final NamespacedKey rate;
    public final NamespacedKey zen;
    public final NamespacedKey zenArmed;
    public final NamespacedKey zenAt;

    public final NamespacedKey traits;
    public final NamespacedKey settled;
    /** 这把剑已经回炉重开过几次 */
    public final NamespacedKey reforge;
    /** 已经水淬过（1 = 淬过，才能卖/收藏） */
    public final NamespacedKey quenched;

    // ---- 1.2.0 通用锻造核心（附属兼容）----
    /** 工件类型 id（sword / axe / helmet …）；老物品没这个键，按材质兜底成 sword */
    public final NamespacedKey type;
    /** 用的是哪张蓝图（附属自定义"材料 → 成品"时写） */
    public final NamespacedKey blueprint;

    public ForgeKeys(Plugin plugin) {
        kind = new NamespacedKey(plugin, "forge_kind");
        round = new NamespacedKey(plugin, "forge_round");
        owner = new NamespacedKey(plugin, "forge_owner");

        level = new NamespacedKey(plugin, "forge_level");
        good = new NamespacedKey(plugin, "forge_good");
        hits = new NamespacedKey(plugin, "forge_hits");
        rate = new NamespacedKey(plugin, "forge_rate");
        zen = new NamespacedKey(plugin, "forge_zen");
        zenArmed = new NamespacedKey(plugin, "forge_zen_armed");
        zenAt = new NamespacedKey(plugin, "forge_zen_at");

        traits = new NamespacedKey(plugin, "forge_traits");
        settled = new NamespacedKey(plugin, "forge_settled");
        reforge = new NamespacedKey(plugin, "forge_reforge");
        quenched = new NamespacedKey(plugin, "forge_quenched");

        type = new NamespacedKey(plugin, "forge_type");
        blueprint = new NamespacedKey(plugin, "forge_blueprint");
    }
}
