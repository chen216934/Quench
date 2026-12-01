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

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 蓝图注册表。
 *
 * <p>内置只有一张：{@code sword}（石剑胚 → 剑），和 1.1.0 的发放完全一致。
 * 附属 {@link #register(QuenchBlueprint, String)} 自己的蓝图，再用
 * {@link #setPrimary(String)} 决定 {@code /forge} 发哪一种胚子。</p>
 */
public final class QuenchBlueprintRegistry {

    private final Map<String, QuenchBlueprint> byId = new LinkedHashMap<String, QuenchBlueprint>();

    /** {@code /forge} 发的那一种（默认内置剑）。 */
    private String primaryId = "sword";

    /** 建内置蓝图（核心启动时调一次）。 */
    public void builtin(QuenchItemTypeRegistry types) {
        QuenchItemType sword = types == null ? null : types.sword();
        if (sword == null) {
            return;
        }
        byId.clear();
        primaryId = "sword";
        registerInternal(QuenchBlueprint.builder("sword", sword)
                .blank(Material.STONE_SWORD)
                .materials(Material.WOODEN_SWORD, Material.STONE_SWORD, Material.IRON_SWORD,
                        Material.GOLDEN_SWORD, Material.DIAMOND_SWORD, Material.NETHERITE_SWORD)
                .build(), QuenchItemType.BUILTIN_OWNER);
    }

    // ================================================================== 注册 / 查

    public boolean register(QuenchBlueprint blueprint) {
        return register(blueprint, "addon");
    }

    /** 带归属地注册（推荐附属这样调，方便 {@link #unregisterOwner(String)} 收场）。 */
    public boolean register(QuenchBlueprint blueprint, String owner) {
        if (blueprint == null || byId.containsKey(blueprint.id())) {
            return false;
        }
        registerInternal(blueprint, owner);
        return true;
    }

    private void registerInternal(QuenchBlueprint blueprint, String owner) {
        byId.put(blueprint.id(), blueprint.attachOwner(owner));
    }

    /** 收走某个归属的全部蓝图，返回收走几张（内置的不动）。 */
    public int unregisterOwner(String owner) {
        if (owner == null || owner.isEmpty() || QuenchItemType.BUILTIN_OWNER.equals(owner)) {
            return 0;
        }
        int removed = 0;
        java.util.Iterator<Map.Entry<String, QuenchBlueprint>> it = byId.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, QuenchBlueprint> entry = it.next();
            if (owner.equals(entry.getValue().owner())) {
                if (entry.getKey().equals(primaryId)) {
                    primaryId = "sword";
                }
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    public QuenchBlueprint byId(String id) {
        return id == null ? null : byId.get(id.trim().toLowerCase(Locale.ROOT));
    }

    public List<QuenchBlueprint> all() {
        return new ArrayList<QuenchBlueprint>(byId.values());
    }

    /** 这个材料属于哪张蓝图（认不出返回 null）。 */
    public QuenchBlueprint byInput(Material material) {
        if (material == null) {
            return null;
        }
        for (QuenchBlueprint blueprint : byId.values()) {
            if (blueprint.accepts(material)) {
                return blueprint;
            }
        }
        return null;
    }

    /** 这个工件类型有哪些蓝图。 */
    public List<QuenchBlueprint> byType(String typeId) {
        List<QuenchBlueprint> out = new ArrayList<QuenchBlueprint>();
        for (QuenchBlueprint blueprint : byId.values()) {
            if (typeId == null ? blueprint.typeId() == null : typeId.equals(blueprint.typeId())) {
                out.add(blueprint);
            }
        }
        return out;
    }

    // ================================================================== 主蓝图

    /** {@code /forge} 发的那一种（没有就退成内置剑）。 */
    public QuenchBlueprint primary() {
        QuenchBlueprint blueprint = byId.get(primaryId);
        if (blueprint != null) {
            return blueprint;
        }
        blueprint = byId.get("sword");
        if (blueprint != null) {
            return blueprint;
        }
        return byId.isEmpty() ? null : byId.values().iterator().next();
    }

    public String primaryId() {
        return primary() == null ? null : primary().id();
    }

    /** 换 {@code /forge} 发的蓝图；id 不存在返回 false。 */
    public boolean setPrimary(String id) {
        QuenchBlueprint blueprint = byId(id);
        if (blueprint == null) {
            return false;
        }
        primaryId = blueprint.id();
        return true;
    }

    public int size() {
        return byId.size();
    }

    public int countByOwner(String owner) {
        int n = 0;
        for (QuenchBlueprint blueprint : byId.values()) {
            if (owner == null ? blueprint.owner() == null : owner.equals(blueprint.owner())) {
                n++;
            }
        }
        return n;
    }
}
