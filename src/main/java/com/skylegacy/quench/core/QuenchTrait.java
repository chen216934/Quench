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

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 一个词条。
 *
 * <p>1.1.0 里词条只有"名字 + 颜色 + 收入修正"三样，玩法效果全由核心的售卖价承担；
 * 现在是<b>运行时注册</b>的：config.yml 里那 8 条仍然照旧由核心加载（归属 = {@code builtin}），
 * 附属包可以再注册自己的词条（归属 = 插件名），并在自己的监听器里实现额外效果。</p>
 *
 * <pre>
 * QuenchTrait soul = new QuenchTrait("soul", "噬魂的", "§5", 0.25D);
 * QuenchAPI.get().registerTrait(soul);          // 只有剑能出：new QuenchTrait(..., "sword")
 * </pre>
 *
 * <p>{@code income} 是售价修正的比例：{@code 0.10} = 收入 +10%，{@code -0.30} = 收入 -30%。
 * 一把工件不会重复抽到同一个词条。</p>
 */
public final class QuenchTrait {

    /** 内置（config.yml 里那 8 条）的归属。 */
    public static final String BUILTIN_OWNER = "builtin";

    /** 词条 id（小写，存进物品 PDC 的就是它）。 */
    public final String id;
    /** 显示名（例如 {@code 闪亮的}）。 */
    public final String name;
    /** 颜色码（例如 {@code §d}，可以空）。 */
    public final String color;
    /** 售价修正（0.10 = +10%）。 */
    public final double income;

    /** 只对哪些工件类型生效；空 = 所有类型。 */
    private final Set<String> appliesTo;

    private String owner = BUILTIN_OWNER;

    public QuenchTrait(String id, String name, String color, double income) {
        this(id, name, color, income, null);
    }

    /**
     * @param appliesTo 只对这些工件类型生效（{@link QuenchItemType#id()}），空/null = 全部
     */
    public QuenchTrait(String id, String name, String color, double income, Collection<String> appliesTo) {
        String clean = id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("词条 id 不能为空");
        }
        this.id = clean;
        this.name = name == null || name.trim().isEmpty() ? clean : name.trim();
        this.color = color == null ? "" : color;
        this.income = income;
        Set<String> set = new LinkedHashSet<String>();
        if (appliesTo != null) {
            for (String type : appliesTo) {
                if (type != null && !type.trim().isEmpty()) {
                    set.add(type.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        this.appliesTo = Collections.unmodifiableSet(set);
    }

    /** 负面词条（收入为负）。 */
    public boolean negative() {
        return income < 0.0D;
    }

    /** 显示用（颜色 + 名字）。 */
    public String display() {
        return color + name;
    }

    /** 收入修正的百分比整数（+15 / -30）。 */
    public int incomePercent() {
        return (int) Math.round(income * 100.0D);
    }

    /** {@code +15%} / {@code -30%}。 */
    public String incomeText() {
        int pct = incomePercent();
        return (pct >= 0 ? "+" : "") + pct + "%";
    }

    /** 只对哪些类型生效（空 = 全部）。 */
    public Set<String> appliesTo() {
        return appliesTo;
    }

    /** 这个类型能不能抽到这条词条。 */
    public boolean appliesTo(String typeId) {
        if (appliesTo.isEmpty()) {
            return true;
        }
        return typeId != null && appliesTo.contains(typeId.trim().toLowerCase(Locale.ROOT));
    }

    /** 归属：{@code builtin} = config.yml 自带的，其余是附属注册的。 */
    public String owner() {
        return owner;
    }

    QuenchTrait attachOwner(String owner) {
        this.owner = owner == null || owner.isEmpty() ? "addon" : owner;
        return this;
    }

    @Override
    public String toString() {
        return "QuenchTrait(" + id + " " + display() + " " + incomeText() + ")";
    }
}
