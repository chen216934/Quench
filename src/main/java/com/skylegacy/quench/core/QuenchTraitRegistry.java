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

import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 词条注册表（1.1.0 的 {@code ForgeTraits} 就是它的前身）。
 *
 * <ul>
 *   <li><b>内置词条</b>：config.yml 的 {@code traits} 段，归属 {@code builtin}，
 *       每次 {@code /forge reload} 重建——8 条、5 正 3 负、收入修正，全部和 1.1.0 一样；</li>
 *   <li><b>附属词条</b>：{@link #register(QuenchTrait, String)} 运行时加，归属是插件名，
 *       reload 不会把它们冲掉，插件关掉时用 {@link #unregisterOwner(String)} 收走；</li>
 *   <li>抽词条时可以按工件类型过滤（{@link QuenchTrait#appliesTo(String)}）。</li>
 * </ul>
 *
 * <p>抽法完全沿用 1.1.0：升级时按 {@code trait-chance} 掷一次，抽到"正面"的概率是
 * {@code trait-positive-weight}，一把工件不重复抽同一个词条。</p>
 */
public final class QuenchTraitRegistry {

    private final Map<String, QuenchTrait> byId = new LinkedHashMap<String, QuenchTrait>();

    private double chance = 0.6D;
    private double positiveWeight = 0.7D;

    // ================================================================== 加载内置

    /** 从 config.yml 重建内置词条池（附属注册的词条不受影响）。 */
    public void load(FileConfiguration config) {
        removeOwner(QuenchTrait.BUILTIN_OWNER);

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
            registerInternal(new QuenchTrait(id, name, color, income, strings(map.get("types"))),
                    QuenchTrait.BUILTIN_OWNER);
        }

        if (countByOwner(QuenchTrait.BUILTIN_OWNER) == 0) {
            // 配置文件缺 traits 段时的兜底（= 需求文档里的 8 个词条）
            addDefault("shiny", "闪亮的", "§d", 0.15D);
            addDefault("sharp", "锋利的", "§c", 0.20D);
            addDefault("hard", "坚硬的", "§7", 0.10D);
            addDefault("precious", "珍贵的", "§6", 0.10D);
            addDefault("flawless", "无瑕的", "§f", 0.25D);
            addDefault("cracked", "碎裂的", "§4", -0.30D);
            addDefault("rusty", "生锈的", "§8", -0.20D);
            addDefault("dull", "迟钝的", "§2", -0.15D);
        }
    }

    private void addDefault(String id, String name, String color, double income) {
        registerInternal(new QuenchTrait(id, name, color, income), QuenchTrait.BUILTIN_OWNER);
    }

    // ================================================================== 注册 / 注销

    /** 运行时注册一个词条（归属 addon）。 */
    public boolean register(QuenchTrait trait) {
        return register(trait, "addon");
    }

    /**
     * 带归属地注册一个词条。
     *
     * @return false = id 已经被占了（内置的 8 条不许顶掉，附属换个 id 或者先注销）
     */
    public boolean register(QuenchTrait trait, String owner) {
        if (trait == null || byId.containsKey(trait.id)) {
            return false;
        }
        registerInternal(trait, owner);
        return true;
    }

    private void registerInternal(QuenchTrait trait, String owner) {
        byId.put(trait.id, trait.attachOwner(owner));
    }

    /** 收走某个归属的全部词条，返回收走几条（内置的不动）。 */
    public int unregisterOwner(String owner) {
        if (owner == null || owner.isEmpty() || QuenchTrait.BUILTIN_OWNER.equals(owner)) {
            return 0;
        }
        return removeOwner(owner);
    }

    private int removeOwner(String owner) {
        if (owner == null || owner.isEmpty()) {
            return 0;
        }
        int removed = 0;
        java.util.Iterator<Map.Entry<String, QuenchTrait>> it = byId.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, QuenchTrait> entry = it.next();
            if (owner.equals(entry.getValue().owner())) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    // ================================================================== 查

    public QuenchTrait byId(String id) {
        return id == null ? null : byId.get(id.trim().toLowerCase(java.util.Locale.ROOT));
    }

    public List<QuenchTrait> all() {
        return new ArrayList<QuenchTrait>(byId.values());
    }

    /** 某个工件类型能抽到的词条。 */
    public List<QuenchTrait> forType(String typeId) {
        List<QuenchTrait> out = new ArrayList<QuenchTrait>();
        for (QuenchTrait trait : byId.values()) {
            if (trait.appliesTo(typeId)) {
                out.add(trait);
            }
        }
        return out;
    }

    public int size() {
        return byId.size();
    }

    public int countByOwner(String owner) {
        int n = 0;
        for (QuenchTrait trait : byId.values()) {
            if (owner == null ? trait.owner() == null : owner.equals(trait.owner())) {
                n++;
            }
        }
        return n;
    }

    /** 升级时是否该给词条。 */
    public boolean shouldRoll(Random random) {
        return chance > 0.0D && random.nextDouble() < chance;
    }

    /** 抽一条对任何类型都生效的词条（老接口，等价于 typeId = null）。 */
    public QuenchTrait roll(Random random, Collection<String> owned) {
        return roll(random, owned, null);
    }

    /**
     * 抽一个词条：优先正面（{@code trait-positive-weight}），已带的不再抽到，
     * 只从 {@code typeId} 能用的词条里抽。
     *
     * @return 抽不到（池子空 / 全带满了 / 这个类型没词条）返回 null
     */
    public QuenchTrait roll(Random random, Collection<String> owned, String typeId) {
        List<QuenchTrait> positive = new ArrayList<QuenchTrait>();
        List<QuenchTrait> negative = new ArrayList<QuenchTrait>();
        for (QuenchTrait trait : byId.values()) {
            if (owned != null && owned.contains(trait.id)) {
                continue;
            }
            if (!trait.appliesTo(typeId)) {
                continue;
            }
            if (trait.negative()) {
                negative.add(trait);
            } else {
                positive.add(trait);
            }
        }
        List<QuenchTrait> from = random.nextDouble() < positiveWeight ? positive : negative;
        if (from.isEmpty()) {
            from = positive.isEmpty() ? negative : positive;
        }
        if (from.isEmpty()) {
            return null;
        }
        return from.get(random.nextInt(from.size()));
    }

    public double chance() {
        return chance;
    }

    public double positiveWeight() {
        return positiveWeight;
    }

    /** 一组词条 id 的收入总修正（0.10 = +10%）。 */
    public double incomeOf(Collection<String> ids) {
        double sum = 0.0D;
        if (ids == null) {
            return sum;
        }
        for (String id : ids) {
            QuenchTrait trait = byId(id);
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
            QuenchTrait trait = byId(id);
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

    // ================================================================== 杂项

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

    /** config 里可选的 {@code types: [sword]}`（只对这几种工件生效）。 */
    private static List<String> strings(Object value) {
        List<String> out = new ArrayList<String>();
        if (value instanceof Collection<?>) {
            for (Object item : (Collection<?>) value) {
                String s = text(item);
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
        } else {
            String s = text(value);
            if (!s.isEmpty()) {
                for (String part : s.split(",")) {
                    if (!part.trim().isEmpty()) {
                        out.add(part.trim());
                    }
                }
            }
        }
        return out;
    }
}
