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
 * 工件<b>类型</b>：剑 / 斧 / 镐 / 锹 / 锄 / 头盔 / 胸甲 / 护腿 / 靴子 / 盾牌……
 *
 * <p>这里只描述「这一类东西叫什么名字、升级时能变成哪些外观、几级封顶」，
 * <b>不含任何玩法数值</b>——成功率、碎裂率、词条概率对所有类型共用 config.yml 里那一套。</p>
 *
 * <p>内置的 10 个类型由 {@link QuenchItemTypeRegistry} 注册；附属包可以：
 * <pre>
 * QuenchItemType greatsword = QuenchItemType.builder("greatsword", "巨剑")
 *         .classifier("把")
 *         .maxLevel(5)
 *         .appearances(Material.STONE_SWORD, Material.IRON_SWORD, Material.DIAMOND_SWORD)
 *         .titles("粗胚", "寻常", "精良", "史诗", "传说", "神话")
 *         .build();
 * QuenchAPI.get().registerItemType(greatsword);
 * </pre>
 * 不注册也能用：物品上没写 type 的老物品一律按 {@code sword} 处理。</p>
 */
public final class QuenchItemType {

    /** 内置类型的归属（= 本插件自己），{@code /forge status} 里用来区分内置/附属。 */
    public static final String BUILTIN_OWNER = "quench";

    /** 默认每级需要的成功锤数（和 1.1.0 完全一致）。 */
    public static final int DEFAULT_PROGRESS_PER_LEVEL = 10;

    private final String id;
    private final String noun;
    private final String classifier;
    private final int maxLevel;
    private final int progressPerLevel;
    private final List<Material> blanks;
    private final List<Material> appearances;
    private final List<String> titles;

    /** 归属：内置 = {@link #BUILTIN_OWNER}，附属 = 插件名。注册时由注册表写入。 */
    private String owner = BUILTIN_OWNER;

    private QuenchItemType(Builder builder) {
        this.id = builder.id;
        this.noun = builder.noun;
        this.classifier = builder.classifier;
        this.maxLevel = builder.maxLevel;
        this.progressPerLevel = builder.progressPerLevel;
        this.blanks = Collections.unmodifiableList(new ArrayList<Material>(builder.blanks));
        this.appearances = Collections.unmodifiableList(new ArrayList<Material>(builder.appearances));
        this.titles = Collections.unmodifiableList(new ArrayList<String>(builder.titles));
    }

    // ================================================================== 读

    /** 类型 id（小写，例如 {@code sword}）。物品 PDC 里存的就是它。 */
    public String id() {
        return id;
    }

    /** 中文名词（{@code 剑} / {@code 头盔}），拼进玩家看到的话里。 */
    public String noun() {
        return noun;
    }

    /** 量词（{@code 把} / {@code 件}）。 */
    public String classifier() {
        return classifier;
    }

    /** "一把剑" / "一件头盔"。 */
    public String counted(int amount) {
        return amount + " " + classifier + noun;
    }

    /** 等级上限（默认 5，和 1.1.0 一致）。 */
    public int maxLevel() {
        return maxLevel;
    }

    /** 升一级要攒几次"成功"（默认 10）。 */
    public int progressPerLevel() {
        return progressPerLevel;
    }

    /** 可作为胚子/材料的材质（含木、皮革这种最差档，只用于"这是不是这一类东西"的判断）。 */
    public List<Material> blanks() {
        return blanks;
    }

    /** 升级时随机换外观的候选（默认不含最差档，例如剑不含木剑）。 */
    public List<Material> appearances() {
        return appearances;
    }

    /** Lv.0 ~ Lv.{@link #maxLevel()} 的称号（不够长时用最后一条补齐）。 */
    public List<String> titles() {
        return titles;
    }

    /** 第 level 级的称号（自动夹在 0 ~ maxLevel）。 */
    public String title(int level) {
        int lv = Math.max(0, Math.min(maxLevel, level));
        if (titles.isEmpty()) {
            return noun;
        }
        return titles.get(Math.min(lv, titles.size() - 1));
    }

    /** 这个材质算不算这个类型（胚子或外观任一命中即可）。 */
    public boolean matches(Material material) {
        if (material == null) {
            return false;
        }
        return blanks.contains(material) || appearances.contains(material);
    }

    /** 归属（内置 = quench）。 */
    public String owner() {
        return owner;
    }

    QuenchItemType attachOwner(String owner) {
        this.owner = owner == null || owner.isEmpty() ? "addon" : owner;
        return this;
    }

    @Override
    public String toString() {
        return "QuenchItemType(" + id + ")";
    }

    // ================================================================== 造

    public static Builder builder(String id, String noun) {
        return new Builder(id, noun);
    }

    /** 流动 Builder（附属包唯一的构造入口）。 */
    public static final class Builder {

        private final String id;
        private String noun;
        private String classifier = "件";
        private int maxLevel = 5;
        private int progressPerLevel = DEFAULT_PROGRESS_PER_LEVEL;
        private final List<Material> blanks = new ArrayList<Material>();
        private final List<Material> appearances = new ArrayList<Material>();
        private final List<String> titles = new ArrayList<String>();

        private Builder(String id, String noun) {
            String clean = id == null ? "" : id.trim().toLowerCase(java.util.Locale.ROOT);
            if (clean.isEmpty()) {
                throw new IllegalArgumentException("item type id 不能为空");
            }
            this.id = clean;
            this.noun = noun == null || noun.trim().isEmpty() ? clean : noun.trim();
        }

        public Builder noun(String noun) {
            if (noun != null && !noun.trim().isEmpty()) {
                this.noun = noun.trim();
            }
            return this;
        }

        public Builder classifier(String classifier) {
            if (classifier != null && !classifier.trim().isEmpty()) {
                this.classifier = classifier.trim();
            }
            return this;
        }

        public Builder maxLevel(int maxLevel) {
            this.maxLevel = Math.max(1, Math.min(32, maxLevel));
            return this;
        }

        public Builder progressPerLevel(int progressPerLevel) {
            this.progressPerLevel = Math.max(1, Math.min(1000, progressPerLevel));
            return this;
        }

        /** 胚子材质（可以比外观多，例如木剑只能当胚子）。 */
        public Builder blanks(Material... materials) {
            if (materials != null) {
                for (Material m : materials) {
                    if (m != null && !blanks.contains(m)) {
                        blanks.add(m);
                    }
                }
            }
            return this;
        }

        /** 升级时随机换的外观。 */
        public Builder appearances(Material... materials) {
            if (materials != null) {
                for (Material m : materials) {
                    if (m != null && !appearances.contains(m)) {
                        appearances.add(m);
                    }
                }
            }
            return this;
        }

        public Builder titles(String... titles) {
            if (titles != null) {
                this.titles.clear();
                this.titles.addAll(Arrays.asList(titles));
            }
            return this;
        }

        public Builder titles(List<String> titles) {
            if (titles != null) {
                this.titles.clear();
                this.titles.addAll(titles);
            }
            return this;
        }

        public QuenchItemType build() {
            if (appearances.isEmpty()) {
                throw new IllegalArgumentException("item type " + id + " 至少要有一个外观材质");
            }
            // 没给胚子就等同于外观
            if (blanks.isEmpty()) {
                blanks.addAll(appearances);
            }
            if (titles.isEmpty()) {
                titles.addAll(genericTitles(noun, maxLevel));
            }
            QuenchItemType type = new QuenchItemType(this);
            return type;
        }

        /** 附属包没写称号时给一串通用称号（内置的剑不用这个，它有自己那一套）。 */
        private static List<String> genericTitles(String noun, int maxLevel) {
            String[] base = {
                    "粗胚 · 未成" + noun,
                    "寻常 · 新锻" + noun,
                    "精良 · 精工" + noun,
                    "史诗 · 千锤" + noun,
                    "传说 · 无名" + noun,
                    "✦ 神话之" + noun + " ✦"
            };
            List<String> out = new ArrayList<String>();
            for (int i = 0; i <= maxLevel; i++) {
                out.add(base[Math.min(i, base.length - 1)]);
            }
            return out;
        }
    }
}
