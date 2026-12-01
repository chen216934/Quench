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

import com.skylegacy.quench.core.QuenchTrait;
import com.skylegacy.quench.core.QuenchTraitRegistry;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;

/**
 * P5 订单：一炉 = 一个客人。
 *
 * <p>需求（设计文档第 4 节）：</p>
 * <ul>
 *   <li>客人等级分布：<b>40% 1 级 / 20% 0 级 / 20% 2 级 / 剩下 20% 平分给 3、4、5 级</b>；</li>
 *   <li>卖出去的剑等级必须 <b>≥ 客人要求</b>；</li>
 *   <li><b>10%</b> 概率是<b>刁难客人</b>：要更多词条 + 等级要求 +1，出问题（碎剑 / 品质不合格）<b>罚 1000</b>；</li>
 *   <li>本单里敲出客人指定词条的概率 <b>80%</b>（只对这一单生效）；</li>
 *   <li>词条不合适 → <b>半价收购</b>；<b>50% 概率直接不收</b>且<b>亏 200</b>。</li>
 * </ul>
 */
public final class ForgeOrder {

    /** 客人要的等级下限。 */
    public int requiredLevel;

    /** 客人点名要的词条 id（普通客人 1 个，刁难客人 2 个）。 */
    public final List<String> requiredTraits = new ArrayList<String>();

    /** 是不是刁难客人。 */
    public boolean demanding;

    /** 本单敲出指定词条的概率。 */
    public double matchChance = 0.8D;

    /** 客人已经买走一把了（订单结束，剩下的剑按行商价卖）。 */
    public boolean fulfilled;

    // ================================================================== 生成

    public static ForgeOrder generate(QuenchTraitRegistry traits, FileConfiguration config, Random random) {

        ForgeOrder order = new ForgeOrder();

        order.matchChance = clamp(config.getDouble("order-match-chance", 0.8D));
        order.requiredLevel = pickLevel(config, random);
        order.demanding = random.nextDouble() < clamp(config.getDouble("order-demanding-chance", 0.1D));

        int count = order.demanding ? 2 : 1;
        order.requiredTraits.addAll(pickTraits(traits, random, count));

        // 刁难客人：等级要求再抬一级
        if (order.demanding) {
            order.requiredLevel = Math.min(5, order.requiredLevel + 1);
        }
        return order;
    }

    /** 等级按权重抽：默认 [20,40,20,7,7,6]，即 20/40/20/其余评分。 */
    private static int pickLevel(FileConfiguration config, Random random) {

        List<Integer> weights = new ArrayList<Integer>();
        try {
            weights = config.getIntegerList("order-level-weights");
        } catch (Throwable ignored) {
        }
        if (weights == null || weights.size() < 6) {
            weights = new ArrayList<Integer>();
            weights.add(20);
            weights.add(40);
            weights.add(20);
            weights.add(7);
            weights.add(7);
            weights.add(6);
        }

        int total = 0;
        for (int i = 0; i < 6; i++) {
            Integer w = weights.get(i);
            total += w == null ? 0 : Math.max(0, w.intValue());
        }
        if (total <= 0) {
            return 0;
        }
        int roll = random.nextInt(total);
        int acc = 0;
        for (int i = 0; i < 6; i++) {
            Integer w = weights.get(i);
            acc += w == null ? 0 : Math.max(0, w.intValue());
            if (roll < acc) {
                return i;
            }
        }
        return 0;
    }

    /** 客人要的词条只从正面词条里点（客人不会点名要"碎裂的"）。 */
    private static List<String> pickTraits(QuenchTraitRegistry traits, Random random, int count) {

        List<QuenchTrait> positive = new ArrayList<QuenchTrait>();
        List<QuenchTrait> all = new ArrayList<QuenchTrait>();
        for (QuenchTrait trait : traits.all()) {
            all.add(trait);
            if (!trait.negative()) {
                positive.add(trait);
            }
        }
        if (positive.isEmpty()) {
            positive = all;
        }

        List<String> picked = new ArrayList<String>();
        List<QuenchTrait> pool = new ArrayList<QuenchTrait>(positive);
        while (picked.size() < count && !pool.isEmpty()) {
            QuenchTrait trait = pool.remove(random.nextInt(pool.size()));
            picked.add(trait.id);
        }
        return picked;
    }

    // ================================================================== 判定

    /** 等级够 + 客人点名的词条全都有。 */
    public boolean matches(int level, Collection<String> traitIds) {
        if (level < requiredLevel) {
            return false;
        }
        return traitIds != null && traitIds.containsAll(requiredTraits);
    }

    /** 还差哪个词条（用来提示玩家）。 */
    public List<String> missingTraits(Collection<String> traitIds) {
        List<String> missing = new ArrayList<String>();
        for (String id : requiredTraits) {
            if (traitIds == null || !traitIds.contains(id)) {
                missing.add(id);
            }
        }
        return missing;
    }

    /** 客人要的第一个"这把剑还没有的"词条（敲击时 80% 倾斜用）。 */
    public String firstMissing(Collection<String> traitIds) {
        for (String id : requiredTraits) {
            if (traitIds == null || !traitIds.contains(id)) {
                return id;
            }
        }
        return null;
    }

    // ================================================================== 显示

    public String summary(QuenchTraitRegistry traits) {
        return summary(traits, "剑");
    }

    /**
     * 客人的要求（{@code noun} 是工件名词：剑 / 斧 / 头盔……，内置玩法传"剑"）。
     */
    public String summary(QuenchTraitRegistry traits, String noun) {

        String thing = noun == null || noun.trim().isEmpty() ? "剑" : noun.trim();

        StringBuilder sb = new StringBuilder();
        sb.append("§7客人要 §fLv.").append(requiredLevel).append("+ §7的").append(thing);

        StringBuilder names = new StringBuilder();
        for (String id : requiredTraits) {
            QuenchTrait trait = traits.byId(id);
            String name = trait == null ? id : trait.display();
            if (names.length() > 0) {
                names.append("§7、");
            }
            names.append(name);
        }
        if (names.length() > 0) {
            sb.append("，并且带 §f").append(names).append("§7 词条");
        }
        if (demanding) {
            sb.append(" §c§l[刁难客人]");
        }
        if (fulfilled) {
            sb.append(" §a(已成交)");
        }
        return sb.toString();
    }

    private static double clamp(double v) {
        return Math.max(0.0D, Math.min(1.0D, v));
    }
}
