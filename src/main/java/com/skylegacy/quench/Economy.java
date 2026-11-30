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

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 经济适配层。
 *
 * <p>优先级：<b>Vault</b>（如果装了 Vault 且有任意经济实现）→ <b>计分板</b>（objective，默认 money）
 * → <b>无</b>。</p>
 *
 * <p>要求（服主）：</p>
 * <ul>
 *   <li>读不到任何经济 → <b>静默不生效</b>，只给一条提示，不刷屏；</li>
 *   <li>探测结果<b>落盘</b>（{@code economy.yml}），下次启动不再重复探测，避免性能损耗；</li>
 *   <li>只有 {@code /forge reload} 或改配置文件才会重新探测，并且<b>跳过已经确认不存在的</b>。</li>
 * </ul>
 */
public final class Economy {

    /** 经济实现。 */
    public interface Provider {
        String id();

        int get(String playerName);

        void set(String playerName, int value);
    }

    /** 没有可用的经济：全部静默，不扣钱也不加钱。 */
    public static final class None implements Provider {
        @Override
        public String id() {
            return "none";
        }

        @Override
        public int get(String playerName) {
            return 0;
        }

        @Override
        public void set(String playerName, int value) {
        }
    }

    // ================================================================== 计分板

    public static final class ScoreboardProvider implements Provider {

        private final QuenchPlugin plugin;

        public ScoreboardProvider(QuenchPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public String id() {
            return "scoreboard";
        }

        private Objective objective() {
            Scoreboard sb = Bukkit.getScoreboardManager() == null
                    ? null : Bukkit.getScoreboardManager().getMainScoreboard();
            if (sb == null) {
                return null;
            }
            String name = plugin.getConfig().getString("currency-objective", "money");
            Objective obj = sb.getObjective(name);
            if (obj == null) {
                // 目标不存在：自己建一个（免得永远读不到）
                try {
                    obj = sb.registerNewObjective(name, "dummy", name);
                } catch (Throwable ignored) {
                    return null;
                }
            }
            return obj;
        }

        @Override
        public int get(String playerName) {
            try {
                Objective obj = objective();
                if (obj == null) {
                    return 0;
                }
                org.bukkit.scoreboard.Score score = obj.getScore(playerName);
                return score.isScoreSet() ? score.getScore() : 0;
            } catch (Throwable t) {
                return 0;
            }
        }

        @Override
        public void set(String playerName, int value) {
            try {
                Objective obj = objective();
                if (obj == null) {
                    return;
                }
                obj.getScore(playerName).setScore(Math.max(0, value));
            } catch (Throwable ignored) {
            }
        }
    }

    // ================================================================== Vault（反射，不硬依赖）

    public static final class VaultProvider implements Provider {

        private final Object economy;
        private final Method getBalancePlayer;
        private final Method depositPlayer;
        private final Method withdrawPlayer;

        private VaultProvider(Object economy) throws Exception {
            this.economy = economy;
            Class<?> clazz = economy.getClass();
            Class<?> offlinePlayer = Class.forName("org.bukkit.OfflinePlayer");

            // 优先用 double 版本的重载
            this.getBalancePlayer = pick(clazz, "getBalance", offlinePlayer);
            this.depositPlayer = pick(clazz, "depositPlayer", offlinePlayer, double.class);
            this.withdrawPlayer = pick(clazz, "withdrawPlayer", offlinePlayer, double.class);

            if (getBalancePlayer == null || depositPlayer == null || withdrawPlayer == null) {
                throw new NoSuchMethodException("Vault Economy 方法签名不匹配");
            }
            getBalancePlayer.setAccessible(true);
            depositPlayer.setAccessible(true);
            withdrawPlayer.setAccessible(true);
        }

        private static Method pick(Class<?> clazz, String name, Class<?>... params) {
            try {
                return clazz.getMethod(name, params);
            } catch (Throwable t) {
                return null;
            }
        }

        @Override
        public String id() {
            return "vault";
        }

        private OfflinePlayer of(String name) {
            return Bukkit.getOfflinePlayer(name);
        }

        @Override
        public int get(String playerName) {
            try {
                Object v = getBalancePlayer.invoke(economy, of(playerName));
                return v instanceof Number ? (int) Math.floor(((Number) v).doubleValue()) : 0;
            } catch (Throwable t) {
                return 0;
            }
        }

        @Override
        public void set(String playerName, int value) {
            try {
                int now = get(playerName);
                double delta = value - now;
                if (delta > 0) {
                    depositPlayer.invoke(economy, of(playerName), delta);
                } else if (delta < 0) {
                    withdrawPlayer.invoke(economy, of(playerName), -delta);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    // ================================================================== 解析

    private final QuenchPlugin plugin;
    private final File stateFile;

    private Provider provider = new None();
    /** 已经确认不存在的实现 id，下次启动直接跳过。 */
    private final List<String> skipped = new ArrayList<String>();
    private boolean warned;

    public Economy(QuenchPlugin plugin) {
        this.plugin = plugin;
        this.stateFile = new File(plugin.getDataFolder(), "economy.yml");
    }

    public Provider provider() {
        return provider;
    }

    public String providerId() {
        return provider.id();
    }

    public boolean available() {
        return !(provider instanceof None);
    }

    /** 启动时调用：按落盘的状态决定要不要真的探测。 */
    public void load() {

        YamlConfiguration yml = YamlConfiguration.loadConfiguration(stateFile);

        skipped.clear();
        for (String s : yml.getStringList("skipped")) {
            if (s != null && !s.isEmpty()) {
                skipped.add(s);
            }
        }

        String saved = yml.getString("provider", "");
        if ("none".equals(saved)) {
            // 上次已经确认过没有经济：不再探测，直接静默
            provider = new None();
            warnOnce();
            return;
        }

        detect(false);
    }

    /**
     * 重新探测。
     *
     * @param force true = 清空"已知不存在"列表再试（{@code /forge reload} 用）
     */
    public void detect(boolean force) {

        if (force) {
            skipped.clear();
        }

        // 1) Vault
        if (!skipped.contains("vault")) {
            Provider vault = tryVault();
            if (vault != null) {
                provider = vault;
                save("vault");
                plugin.getLogger().info("经济：使用 Vault（" + plugin.getConfig().getString("currency-objective", "money") + " 不再使用）");
                return;
            }
            skipped.add("vault");
        }

        // 2) 计分板
        if (!skipped.contains("scoreboard")) {
            String objective = plugin.getConfig().getString("currency-objective", "money");
            Scoreboard sb = Bukkit.getScoreboardManager() == null
                    ? null : Bukkit.getScoreboardManager().getMainScoreboard();
            boolean has = sb != null && sb.getObjective(objective) != null;
            if (has) {
                provider = new ScoreboardProvider(plugin);
                save("scoreboard");
                plugin.getLogger().info("经济：使用计分板 objective「" + objective + "」");
                return;
            }
            skipped.add("scoreboard");
        }

        // 3) 都没有
        provider = new None();
        save("none");
        warnOnce();
    }

    private Provider tryVault() {

        try {
            Class<?> economyClass = Class.forName("net.milkbowl.vault.economy.Economy");
            Object registration = Bukkit.getServicesManager().getRegistration((Class) economyClass);
            if (registration == null) {
                return null;
            }
            Object econ = registration.getClass().getMethod("getProvider").invoke(registration);
            if (econ == null) {
                return null;
            }
            return new VaultProvider(econ);
        } catch (Throwable t) {
            return null;
        }
    }

    private void save(String id) {
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("provider", id);
        yml.set("skipped", skipped);
        yml.set("checked-at", System.currentTimeMillis());
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            yml.save(stateFile);
        } catch (Throwable t) {
            plugin.getLogger().warning("保存 economy.yml 失败: " + t.getMessage());
        }
    }

    /** 只在控制台/管理员那里提示一次，不刷玩家屏。 */
    private void warnOnce() {

        if (warned) {
            return;
        }
        warned = true;

        String msg = "没有找到可用的经济（Vault / 计分板 objective「"
                + plugin.getConfig().getString("currency-objective", "money")
                + "」都不存在）：所有扣钱/加钱操作会【静默跳过】，不影响敲剑玩法。"
                + " 装好经济后执行 /forge reload 重新探测。";

        plugin.getLogger().warning(msg);

        for (org.bukkit.entity.Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("quench.admin")) {
                p.sendMessage("§e[Quench] §7" + msg);
            }
        }
    }

    /** 给 /forge economy 看的简报。 */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append("§7当前经济：§f").append(provider.id());
        if (!skipped.isEmpty()) {
            sb.append(" §8（已跳过：").append(String.join(", ", skipped)).append("）");
        }
        return sb.toString();
    }

    /** 允许外部（附属包）注入自己的经济实现。 */
    public void install(Provider custom) {
        if (custom == null) {
            return;
        }
        this.provider = custom;
        save("custom:" + custom.id());
        plugin.getLogger().info("经济：已由外部接管（" + custom.id() + "）");
    }

    /** 便利：给 OfflinePlayer 用。 */
    public static OfflinePlayer offline(String name) {
        return Bukkit.getOfflinePlayer(name);
    }

    static void noop() {
        // 保留占位，避免 import 被误删
    }

    Plugin self() {
        return plugin;
    }
}
