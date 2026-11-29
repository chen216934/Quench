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

import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * P4 词条池。
 *
 * <p>需求：共 8 个词条（5 正 3 负），每次<b>升级</b>按 {@code trait-chance} 概率抽一个；
 * 一把剑可以带多个词条，不重复。</p>
 *
 * <p>收入修正：{@code income} 是比例，+0.10 = 收入 +10%，-0.30 = 收入 -30%（「碎裂的」）。</p>
 */
public final class ForgeTraits {

    public static final class Trait {
        public final String id;
        public final String name;
        public final String color;
        public final double income;

        Trait(String id, String name, String color, double income) {
            this.id = id;
            this.name = name;
            this.color = color == null ? "" : color;
            this.income = income;
        }

        public boolean negative() {
            return income < 0.0D;
        }

        /** 显示用（颜色 + 名字）。 */
        public String display() {
            return color + name;
        }
    }

    private final List<Trait> pool = new ArrayList<Trait>();
    private final Map<String, Trait> byId = new LinkedHashMap<String, Trait>();

    private double chance = 0.6D;
    private double positiveWeight = 0.7D;

    public ForgeTraits(FileConfiguration config) {
        load(config);
    }

    public void load(FileConfiguration config) {
        pool.clear();
        byId.clear();

        chance = clamp(config == null ? 0.6D : config.getDouble("trait-chance", 0.6D));
        positiveWeight = clamp(config == null ? 0.7D : config.getDouble("trait-positive-weight", 0.7D));

        List<Map<?, ?>> raw = config == null ? new ArrayList<Map<?, ?>>() : config.getMapList("traits");
        for (Map<?, ?> map : raw) {
            if (map == null) {
                continue;
            }
            String id = text(map.get("id"));
            if (id.isEmpty()) {
                continue;
            }
            String name = text(map.get("name"));
            if (name.isEmpty()) {
                name = id;
            }
            String color = text(map.get("color"));
            double income = number(map.get("income"));
            add(new Trait(id, name, color, income));
        }

        if (pool.isEmpty()) {
            // 配置文件缺 traits 段时的兜底（= 需求文档里的 8 个词条）
            add(new Trait("shiny", "闪亮的", "§d", 0.15D));
            add(new Trait("sharp", "锋利的", "§c", 0.20D));
            add(new Trait("hard", "坚硬的", "§7", 0.10D));
            add(new Trait("precious", "珍贵的", "§6", 0.10D));
            add(new Trait("flawless", "无瑕的", "§f", 0.25D));
            add(new Trait("cracked", "碎裂的", "§4", -0.30D));
            add(new Trait("rusty", "生锈的", "§8", -0.20D));
            add(new Trait("dull", "迟钝的", "§2", -0.15D));
        }
    }

    private void add(Trait trait) {
        if (byId.containsKey(trait.id)) {
            return;
        }
        pool.add(trait);
        byId.put(trait.id, trait);
    }

    /** 升级时是否该给词条。 */
    public boolean shouldRoll(Random random) {
        return chance > 0.0D && random.nextDouble() < chance;
    }

    /**
     * 抽一个词条：优先正面（{@code trait-positive-weight}），已带的不再抽到。
     *
     * @param owned 这把剑已经有的词条 id
     * @return 抽不到（池子空 / 全带满了）返回 null
     */
    public Trait roll(Random random, Collection<String> owned) {
        List<Trait> positive = new ArrayList<Trait>();
        List<Trait> negative = new ArrayList<Trait>();
        for (Trait trait : pool) {
            if (owned != null && owned.contains(trait.id)) {
                continue;
            }
            if (trait.negative()) {
                negative.add(trait);
            } else {
                positive.add(trait);
            }
        }
        List<Trait> from = random.nextDouble() < positiveWeight ? positive : negative;
        if (from.isEmpty()) {
            from = positive.isEmpty() ? negative : positive;
        }
        if (from.isEmpty()) {
            return null;
        }
        return from.get(random.nextInt(from.size()));
    }

    public Trait byId(String id) {
        return id == null ? null : byId.get(id);
    }

    public List<Trait> all() {
        return new ArrayList<Trait>(pool);
    }

    public double chance() {
        return chance;
    }

    /** 一组词条 id 的收入总修正（0.10 = +10%）。 */
    public double incomeOf(Collection<String> ids) {
        double sum = 0.0D;
        if (ids == null) {
            return sum;
        }
        for (String id : ids) {
            Trait trait = byId(id);
            if (trait != null) {
                sum += trait.income;
            }
        }
        return sum;
    }

    /** 名字串，如「§d闪亮的 §6珍贵的」（没有词条返回空串）。 */
    public String display(Collection<String> ids) {
        StringBuilder sb = new StringBuilder();
        if (ids == null) {
            return "";
        }
        for (String id : ids) {
            Trait trait = byId(id);
            if (trait == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(trait.display());
        }
        return sb.toString();
    }

    private static double clamp(double v) {
        return Math.max(0.0D, Math.min(1.0D, v));
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static double number(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        if (value == null) {
            return 0.0D;
        }
        try {
            return Double.parseDouble(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0.0D;
        }
    }
}
