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

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 激活握手。
 *
 * <p>核心可以"待机"：没有附属玩法在跑时，它<b>不注册任何监听器</b>，
 * 世界里不会多出铁砧/营火，玩家右键也不会有任何反应——只记一条日志。</p>
 *
 * <p>两种激活方式：</p>
 * <ol>
 *   <li>附属插件在自己的 {@code onEnable} 里调 {@code QuenchAPI.get().activate(this)}；</li>
 *   <li>监听 {@code QuenchActivationEvent}（核心 onEnable 时同步抛出）并调 {@code event.activate(this)}。</li>
 * </ol>
 * <p>管理员自测用 {@code /forge activate}（归属记成 {@code selftest}）。</p>
 *
 * <p>要"必须有人激活才启用"，把 config.yml 的 {@code activation.required} 设成 true。
 * 默认 false = 核心自己就是完整玩法（和 1.1.0 的行为完全一致）。</p>
 */
public final class QuenchActivation {

    /** 管理员 /forge activate 的归属名。 */
    public static final String SELFTEST = "selftest";

    private final Set<String> owners = new LinkedHashSet<String>();
    private final Runnable onFirstActivate;

    private boolean booted;
    private boolean required;

    public QuenchActivation(Runnable onFirstActivate) {
        this.onFirstActivate = onFirstActivate;
    }

    /** 核心是否已经启用（至少有人激活过一次）。 */
    public boolean active() {
        return booted;
    }

    /** config.yml 的 {@code activation.required}：true = 必须有人激活才启用。 */
    public boolean required() {
        return required;
    }

    public void setRequired(boolean required) {
        this.required = required;
    }

    /**
     * 激活核心（可以重复调，同一个归属只记一次）。
     *
     * @param ownerId 归属（插件名 / {@link #SELFTEST}）
     * @return true = 这一下是"第一次激活"（核心刚刚启用）
     */
    public synchronized boolean activate(String ownerId) {
        String owner = ownerId == null || ownerId.trim().isEmpty() ? "addon" : ownerId.trim();
        owners.add(owner);
        if (booted) {
            return false;
        }
        booted = true;
        if (onFirstActivate != null) {
            onFirstActivate.run();
        }
        return true;
    }

    /** 撤掉某个归属（只影响名单，已经启用的核心不会因此关掉）。 */
    public synchronized boolean release(String ownerId) {
        return ownerId != null && owners.remove(ownerId.trim());
    }

    /** 当前激活方（不可变快照）。 */
    public synchronized Set<String> owners() {
        return Collections.unmodifiableSet(new LinkedHashSet<String>(owners));
    }

    public synchronized int ownerCount() {
        return owners.size();
    }

    /** 名字串，例如 {@code quench, MyAddon}。 */
    public synchronized String ownerText() {
        StringBuilder sb = new StringBuilder();
        for (String owner : owners) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(owner);
        }
        return sb.toString();
    }
}
