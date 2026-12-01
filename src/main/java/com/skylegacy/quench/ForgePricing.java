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

import com.skylegacy.quench.core.QuenchTraitRegistry;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.Collection;

/**
 * P4 售价计算：价格按 <b>等级 + 本级进度 + 最后一次成功率 + 词条</b> 浮动。
 *
 * <p>公式：</p>
 * <pre>
 *   品质 q      = 0.65 × (本级成功次数 / 每级需要次数) + 0.35 × (最后一次成功率 / 100)
 *   基础价 base = 该等级区间最低 + (区间最高 - 最低) × q
 *   最终价      = base × (1 + 词条收入修正合计)
 * </pre>
 *
 * <p>每级需要次数对内置剑是 10（= 1.1.0 的数值，没变）；附属自定义的工件类型可以带自己的
 * {@code progressPerLevel}，传进来即可。价格区间仍按等级 0~5 取（{@code price-ranges}）。</p>
 *
 * <p>等级区间（旧币，全部可在 config.yml 的 {@code price-ranges} 改）：</p>
 * <pre>
 *   Lv.0   0 ~ 200      Lv.3   500 ~ 1000
 *   Lv.1 200 ~ 500      Lv.4  1000 ~ 5000
 *   Lv.2 500 ~ 800      Lv.5  5000 ~ 10000
 * </pre>
 */
public final class ForgePricing {

    private static final int[] DEFAULT_MIN = {0, 200, 500, 500, 1000, 5000};
    private static final int[] DEFAULT_MAX = {200, 500, 800, 1000, 5000, 10000};

    private final int[] min = new int[6];
    private final int[] max = new int[6];

    private final QuenchTraitRegistry traits;

    public ForgePricing(QuenchTraitRegistry traits, FileConfiguration config) {
        this.traits = traits;
        load(config);
    }

    public void load(FileConfiguration config) {
        for (int level = 0; level <= 5; level++) {
            int lo = DEFAULT_MIN[level];
            int hi = DEFAULT_MAX[level];
            if (config != null) {
                java.util.List<Integer> pair = null;
                try {
                    pair = config.getIntegerList("price-ranges." + level);
                } catch (Throwable ignored) {
                }
                if (pair != null && pair.size() >= 2 && pair.get(0) != null && pair.get(1) != null) {
                    lo = Math.max(0, pair.get(0).intValue());
                    hi = Math.max(lo, pair.get(1).intValue());
                }
            }
            min[level] = lo;
            max[level] = hi;
        }
    }

    public int minOf(int level) {
        return min[clampLevel(level)];
    }

    public int maxOf(int level) {
        return max[clampLevel(level)];
    }

    /** 品质 0~1（等级进度 65% + 最后一次成功率 35%），每级按 10 次成功算。 */
    public double quality(int level, int good, double rate) {
        return quality(level, good, rate, 10);
    }

    /** 品质 0~1（等级进度 65% + 最后一次成功率 35%）。 */
    public double quality(int level, int good, double rate, int progressPerLevel) {
        int need = progressPerLevel <= 0 ? 10 : progressPerLevel;
        double progress = clamp01(Math.min(need, Math.max(0, good)) / (double) need);
        double success = clamp01(Math.min(100.0D, Math.max(0.0D, rate)) / 100.0D);
        return 0.65D * progress + 0.35D * success;
    }

    /** 词条收入倍率（1.0 = 不变）。 */
    public double incomeMultiplier(Collection<String> traitIds) {
        double mul = 1.0D + (traits == null ? 0.0D : traits.incomeOf(traitIds));
        return Math.max(0.10D, Math.min(10.0D, mul));
    }

    /** 一把剑的售价（旧币，>= 0）。 */
    public int price(int level, int good, double rate, Collection<String> traitIds) {
        return price(level, good, rate, traitIds, 10);
    }

    /** 一件工件的售价（旧币，>= 0）。 */
    public int price(int level, int good, double rate, Collection<String> traitIds, int progressPerLevel) {
        int lv = clampLevel(level);
        double base = min[lv] + (max[lv] - min[lv]) * quality(lv, good, rate, progressPerLevel);
        double value = base * incomeMultiplier(traitIds);
        if (value < 0.0D) {
            return 0;
        }
        return (int) Math.min(9999999.0D, Math.round(value));
    }

    private static int clampLevel(int level) {
        return Math.max(0, Math.min(5, level));
    }

    private static double clamp01(double v) {
        return Math.max(0.0D, Math.min(1.0D, v));
    }
}
