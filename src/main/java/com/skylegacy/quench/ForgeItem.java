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

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 物品 PDC 的读写小工具（空物品 / 没 meta 一律安全返回默认值）。 */
public final class ForgeItem {

    private ForgeItem() {
    }

    public static ItemMeta meta(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) {
            return null;
        }
        return item.getItemMeta();
    }

    public static PersistentDataContainer pdc(ItemStack item) {
        ItemMeta meta = meta(item);
        return meta == null ? null : meta.getPersistentDataContainer();
    }

    public static String str(ItemStack item, NamespacedKey key) {
        PersistentDataContainer pdc = pdc(item);
        if (pdc == null) {
            return null;
        }
        return pdc.get(key, PersistentDataType.STRING);
    }

    public static int integer(ItemStack item, NamespacedKey key, int def) {
        PersistentDataContainer pdc = pdc(item);
        if (pdc == null) {
            return def;
        }
        Integer value = pdc.get(key, PersistentDataType.INTEGER);
        return value == null ? def : value.intValue();
    }

    public static void setStr(ItemStack item, NamespacedKey key, String value) {
        ItemMeta meta = meta(item);
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, value);
        item.setItemMeta(meta);
    }

    public static void setInt(ItemStack item, NamespacedKey key, int value) {
        ItemMeta meta = meta(item);
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, value);
        item.setItemMeta(meta);
    }

    /** 这个键存过没有（用来区分"新剑胚"和"回炉的老剑"）。 */
    public static boolean hasInt(ItemStack item, NamespacedKey key) {
        PersistentDataContainer pdc = pdc(item);
        return pdc != null && pdc.has(key, PersistentDataType.INTEGER);
    }

    public static double decimal(ItemStack item, NamespacedKey key, double def) {
        PersistentDataContainer pdc = pdc(item);
        if (pdc == null) {
            return def;
        }
        Double value = pdc.get(key, PersistentDataType.DOUBLE);
        return value == null ? def : value.doubleValue();
    }

    public static void setDecimal(ItemStack item, NamespacedKey key, double value) {
        ItemMeta meta = meta(item);
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().set(key, PersistentDataType.DOUBLE, value);
        item.setItemMeta(meta);
    }

    /** 词条 id 列表（PDC 里存成 "shiny,sharp"）。 */
    public static List<String> traitIds(ItemStack item, NamespacedKey key) {
        String raw = str(item, key);
        if (raw == null || raw.trim().isEmpty()) {
            return new ArrayList<String>();
        }
        List<String> out = new ArrayList<String>();
        for (String part : raw.split(",")) {
            String id = part.trim();
            if (!id.isEmpty() && !out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    public static void setTraitIds(ItemStack item, NamespacedKey key, List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (String id : ids) {
            if (id == null || id.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(id);
        }
        setStr(item, key, sb.toString());
    }

    /** {@link #setTraitIds} 的别名：允许传空列表 = 清空词条（给 API 用）。 */
    public static void setTraits(ItemStack item, NamespacedKey key, List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            setStr(item, key, "");
            return;
        }
        setTraitIds(item, key, ids);
    }

    public static List<String> emptyIfNull(List<String> list) {
        return list == null ? Collections.<String>emptyList() : list;
    }
}
