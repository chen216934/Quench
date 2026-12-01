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
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 蓝图：把「材料 → 成品」这一步交给附属包定义。
 *
 * <p>核心自己的玩法是硬编码的一条链：领胚子 → 营火烧红 → 上砧敲 → 水淬 → 卖。
 * 蓝图描述的是<b>这条链的入口</b>：
 * <ul>
 *   <li>{@link #blank()} —— {@code /forge} 发下来的胚子是什么材质（内置 = 石剑，和 1.1.0 一样）；</li>
 *   <li>{@link #materials()} —— 哪些材料算"这炉的东西"（{@link #accepts(Material)}）；</li>
 *   <li>{@link #product()} —— 上砧后换成的成品外观（null = 不换，内置就是这样）；</li>
 *   <li>{@link #type()} —— 它属于哪一类工件（决定称号、升级外观、能出哪些词条）；</li>
 *   <li>{@link #displayName()} —— 成品名字（null = 用类型的称号表）。</li>
 * </ul>
 *
 * <pre>
 * QuenchItemType greatsword = ...;                       // 自己注册的类型
 * QuenchAPI.get().registerBlueprint(QuenchBlueprint.builder("greatsword", greatsword)
 *         .materials(Material.IRON_SWORD)
 *         .blank(Material.STONE_SWORD)
 *         .product(Material.IRON_SWORD)
 *         .displayName("§6§l裁决巨剑")
 *         .build());
 * </pre>
 *
 * <p>附属也可以用 {@code QuenchAPI.get().setPrimaryBlueprint("greatsword")} 把 {@code /forge}
 * 发的胚子换成自己的（不设就还是剑）。</p>
 */
public final class QuenchBlueprint {

    private final String id;
    private final QuenchItemType type;
    private final String displayName;
    private final List<Material> materials;
    private final Material blank;
    private final Material product;

    private String owner = QuenchItemType.BUILTIN_OWNER;

    private QuenchBlueprint(Builder builder) {
        this.id = builder.id;
        this.type = builder.type;
        this.displayName = builder.displayName;
        this.materials = Collections.unmodifiableList(new ArrayList<Material>(builder.materials));
        this.blank = builder.blank;
        this.product = builder.product;
    }

    // ================================================================== 读

    /** 蓝图 id（存进物品 PDC 的就是它）。 */
    public String id() {
        return id;
    }

    /** 属于哪种工件类型。 */
    public QuenchItemType type() {
        return type;
    }

    public String typeId() {
        return type.id();
    }

    /** 成品名字（可能为 null = 用类型的称号表）。 */
    public String displayName() {
        return displayName;
    }

    /** 第 level 级显示的名字。 */
    public String title(int level) {
        if (displayName != null && !displayName.trim().isEmpty()) {
            return displayName;
        }
        return type.title(level);
    }

    /** 这一炉的胚子材质（{@code /forge} 发下来的就是它）。 */
    public Material blank() {
        return blank;
    }

    /** 上砧后换成的成品外观（null = 保持原材质，内置就是这样）。 */
    public Material product() {
        return product;
    }

    /** 哪些材料算这个蓝图的东西。 */
    public List<Material> materials() {
        return materials;
    }

    /** 这个材质能不能投进这个蓝图。 */
    public boolean accepts(Material material) {
        return material != null && (materials.contains(material) || material == blank);
    }

    public String owner() {
        return owner;
    }

    QuenchBlueprint attachOwner(String owner) {
        this.owner = owner == null || owner.isEmpty() ? "addon" : owner;
        return this;
    }

    @Override
    public String toString() {
        return "QuenchBlueprint(" + id + " -> " + type.id() + ")";
    }

    // ================================================================== 造

    public static Builder builder(String id, QuenchItemType type) {
        return new Builder(id, type);
    }

    public static final class Builder {

        private final String id;
        private final QuenchItemType type;
        private String displayName;
        private final List<Material> materials = new ArrayList<Material>();
        private Material blank;
        private Material product;

        private Builder(String id, QuenchItemType type) {
            String clean = id == null ? "" : id.trim().toLowerCase(java.util.Locale.ROOT);
            if (clean.isEmpty()) {
                throw new IllegalArgumentException("蓝图 id 不能为空");
            }
            if (type == null) {
                throw new IllegalArgumentException("蓝图 " + clean + " 必须指定工件类型");
            }
            this.id = clean;
            this.type = type;
        }

        public Builder displayName(String displayName) {
            this.displayName = displayName;
            return this;
        }

        public Builder materials(Material... materials) {
            if (materials != null) {
                this.materials.addAll(Arrays.asList(materials));
            }
            return this;
        }

        public Builder blank(Material blank) {
            this.blank = blank;
            return this;
        }

        public Builder product(Material product) {
            this.product = product;
            return this;
        }

        public QuenchBlueprint build() {
            if (blank == null) {
                if (!materials.isEmpty()) {
                    blank = materials.get(0);
                } else if (!type.appearances().isEmpty()) {
                    blank = type.appearances().get(0);
                } else {
                    throw new IllegalArgumentException("蓝图 " + id + " 没有胚子材质");
                }
            }
            if (materials.isEmpty()) {
                materials.addAll(type.blanks());
            }
            if (!materials.contains(blank)) {
                materials.add(blank);
            }
            if (product != null && !materials.contains(product)) {
                materials.add(product);
            }
            return new QuenchBlueprint(this);
        }
    }
}
