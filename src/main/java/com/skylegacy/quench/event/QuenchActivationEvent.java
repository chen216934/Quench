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
package com.skylegacy.quench.event;

import com.skylegacy.quench.core.QuenchActivation;
import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;

import java.util.Set;

/**
 * 核心启动时（{@code QuenchPlugin#onEnable} 里，同步）抛出一次：附属玩法在这里"握手"。
 *
 * <pre>
 * &#64;EventHandler
 * public void onQuenchActivation(QuenchActivationEvent event) {
 *     event.activate(this);            // 我会往核心注册东西，请把玩法开起来
 * }
 * </pre>
 *
 * <p>如果附属是 {@code depend: [Quench]}（Quench 先启用），它会错过这一发事件——
 * 那种情况在附属自己的 {@code onEnable} 里调 {@code QuenchAPI.get().activate(this)} 就行，
 * 效果完全一样（核心会当场从待机切到运行）。</p>
 *
 * <p>把 config.yml 的 {@code activation.required} 设成 true 之后，<b>没收过激活的核心不会启用玩法</b>；
 * 默认 false（核心自己就是完整玩法，和 1.1.0 一致）。</p>
 */
public class QuenchActivationEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Plugin plugin;
    private final QuenchActivation activation;

    public QuenchActivationEvent(Plugin plugin, QuenchActivation activation) {
        super(!Bukkit.isPrimaryThread());
        this.plugin = plugin;
        this.activation = activation;
    }

    /** 核心插件本体。 */
    public Plugin getPlugin() {
        return plugin;
    }

    /** 激活状态机（一般不用直接碰）。 */
    public QuenchActivation getActivation() {
        return activation;
    }

    /** 以插件身份激活核心；返回 true = 这一下把核心叫醒了。 */
    public boolean activate(Plugin owner) {
        return activation.activate(owner == null ? "addon" : owner.getName());
    }

    /** 以任意名字激活核心。 */
    public boolean activate(String ownerId) {
        return activation.activate(ownerId);
    }

    /** 核心现在启用了吗（监听顺序靠后的附属能看到前面的激活结果）。 */
    public boolean isActive() {
        return activation.active();
    }

    /** 已经激活过核心的归属。 */
    public Set<String> getActivators() {
        return activation.owners();
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
