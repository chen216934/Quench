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
import java.util.Map;

/**
 * 工件类型注册表。
 *
 * <p>内置 10 个类型（剑 / 斧 / 镐 / 锹 / 锄 / 头盔 / 胸甲 / 护腿 / 靴子 / 盾牌），
 * id 和材质表跟 1.1.0 写死在代码里的那一套<b>完全一致</b>：
 * 剑的外观仍是 石 / 铁 / 金 / 钻石 / 下界合金，<b>不含木剑</b>，称号也没变。</p>
 *
 * <p>附属包注册自己的类型：{@link #register(QuenchItemType)}（id 撞车会返回 false，不静默覆盖）。
 * 附属插件关掉时用 {@link #unregisterOwner(String)} 收走它注册的东西。</p>
 */
public final class QuenchItemTypeRegistry {

    private final Map<String, QuenchItemType> byId = new LinkedHashMap<String, QuenchItemType>();

    public QuenchItemTypeRegistry() {
        registerBuiltins();
    }

    // ================================================================== 内置

    private void registerBuiltins() {
        // 剑：和 1.1.0 一模一样（外观不含木剑、称号不变）
        registerInternal(QuenchItemType.builder("sword", "剑")
                .classifier("把")
                .maxLevel(5)
                .blanks(Material.WOODEN_SWORD, Material.STONE_SWORD, Material.IRON_SWORD,
                        Material.GOLDEN_SWORD, Material.DIAMOND_SWORD, Material.NETHERITE_SWORD)
                .appearances(Material.STONE_SWORD, Material.IRON_SWORD, Material.GOLDEN_SWORD,
                        Material.DIAMOND_SWORD, Material.NETHERITE_SWORD)
                .titles("粗胚 · 未成之刃", "寻常 · 新锻之剑", "精良 · 寒芒长剑",
                        "史诗 · 千锤利刃", "传说 · 无名神兵", "✦ 神话之剑 ✦")
                .build());

        tool("axe", "斧", Material.WOODEN_AXE, Material.STONE_AXE, Material.IRON_AXE,
                Material.GOLDEN_AXE, Material.DIAMOND_AXE, Material.NETHERITE_AXE);
        tool("pickaxe", "镐", Material.WOODEN_PICKAXE, Material.STONE_PICKAXE, Material.IRON_PICKAXE,
                Material.GOLDEN_PICKAXE, Material.DIAMOND_PICKAXE, Material.NETHERITE_PICKAXE);
        tool("shovel", "锹", Material.WOODEN_SHOVEL, Material.STONE_SHOVEL, Material.IRON_SHOVEL,
                Material.GOLDEN_SHOVEL, Material.DIAMOND_SHOVEL, Material.NETHERITE_SHOVEL);
        tool("hoe", "锄", Material.WOODEN_HOE, Material.STONE_HOE, Material.IRON_HOE,
                Material.GOLDEN_HOE, Material.DIAMOND_HOE, Material.NETHERITE_HOE);

        armor("helmet", "头盔", Material.LEATHER_HELMET, Material.CHAINMAIL_HELMET,
                Material.IRON_HELMET, Material.GOLDEN_HELMET, Material.DIAMOND_HELMET,
                Material.NETHERITE_HELMET);
        armor("chestplate", "胸甲", Material.LEATHER_CHESTPLATE, Material.CHAINMAIL_CHESTPLATE,
                Material.IRON_CHESTPLATE, Material.GOLDEN_CHESTPLATE, Material.DIAMOND_CHESTPLATE,
                Material.NETHERITE_CHESTPLATE);
        armor("leggings", "护腿", Material.LEATHER_LEGGINGS, Material.CHAINMAIL_LEGGINGS,
                Material.IRON_LEGGINGS, Material.GOLDEN_LEGGINGS, Material.DIAMOND_LEGGINGS,
                Material.NETHERITE_LEGGINGS);
        armor("boots", "靴子", Material.LEATHER_BOOTS, Material.CHAINMAIL_BOOTS,
                Material.IRON_BOOTS, Material.GOLDEN_BOOTS, Material.DIAMOND_BOOTS,
                Material.NETHERITE_BOOTS);

        registerInternal(QuenchItemType.builder("shield", "盾牌")
                .classifier("面")
                .blanks(Material.SHIELD)
                .appearances(Material.SHIELD)
                .build());
    }

    /** 工具类：木/石/铁/金/钻石/下界合金，外观跳过木。 */
    private void tool(String id, String noun, Material wooden, Material stone, Material iron,
                      Material golden, Material diamond, Material netherite) {
        registerInternal(QuenchItemType.builder(id, noun)
                .classifier("把")
                .blanks(wooden, stone, iron, golden, diamond, netherite)
                .appearances(stone, iron, golden, diamond, netherite)
                .build());
    }

    /** 盔甲类：皮革/锁链/铁/金/钻石/下界合金，外观跳过皮革。 */
    private void armor(String id, String noun, Material leather, Material chainmail, Material iron,
                       Material golden, Material diamond, Material netherite) {
        registerInternal(QuenchItemType.builder(id, noun)
                .classifier("件")
                .blanks(leather, chainmail, iron, golden, diamond, netherite)
                .appearances(chainmail, iron, golden, diamond, netherite)
                .build());
    }

    private void registerInternal(QuenchItemType type) {
        type.attachOwner(QuenchItemType.BUILTIN_OWNER);
        byId.put(type.id(), type);
    }

    // ================================================================== 注册 / 查

    /** 注册一个类型（归属记成 addon）。 */
    public boolean register(QuenchItemType type) {
        return register(type, "addon");
    }

    /**
     * 带归属地注册一个类型（推荐附属这样调，方便 {@link #unregisterOwner(String)} 收场）。
     *
     * @return false = id 已经被占（内置 id 不给覆盖，附属想改就用自己的 id）
     */
    public boolean register(QuenchItemType type, String owner) {
        if (type == null || byId.containsKey(type.id())) {
            return false;
        }
        byId.put(type.id(), type.attachOwner(owner));
        return true;
    }

    /** 收走某个附属注册的全部类型，返回收走几个（内置的不动）。 */
    public int unregisterOwner(String owner) {
        if (owner == null || owner.isEmpty() || QuenchItemType.BUILTIN_OWNER.equals(owner)) {
            return 0;
        }
        int removed = 0;
        java.util.Iterator<Map.Entry<String, QuenchItemType>> it = byId.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, QuenchItemType> entry = it.next();
            if (owner.equals(entry.getValue().owner())) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    /** 按 id 找（找不到返回 null）。 */
    public QuenchItemType byId(String id) {
        return id == null ? null : byId.get(id.trim().toLowerCase(java.util.Locale.ROOT));
    }

    /** 按 id 找，找不到就用剑（老物品的兜底）。 */
    public QuenchItemType byIdOrSword(String id) {
        QuenchItemType type = byId(id);
        return type == null ? sword() : type;
    }

    /** 内置的剑类型（永远存在）。 */
    public QuenchItemType sword() {
        return byId.get("sword");
    }

    /** 按材质反推类型（老物品没写 type 时用；认不出返回 null）。 */
    public QuenchItemType byMaterial(Material material) {
        if (material == null) {
            return null;
        }
        for (QuenchItemType type : byId.values()) {
            if (type.matches(material)) {
                return type;
            }
        }
        return null;
    }

    /** 全部类型（内置在前）。 */
    public List<QuenchItemType> all() {
        return new ArrayList<QuenchItemType>(byId.values());
    }

    public int size() {
        return byId.size();
    }

    /** 某个归属注册了几个（内置用 {@link QuenchItemType#BUILTIN_OWNER}）。 */
    public int countByOwner(String owner) {
        int n = 0;
        for (QuenchItemType type : byId.values()) {
            if (owner == null ? type.owner() == null : owner.equals(type.owner())) {
                n++;
            }
        }
        return n;
    }
}
