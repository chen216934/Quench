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

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.ItemStack;

/**
 * 每一锤<b>判定之前</b>触发。附属包可以取消这一锤，或者改这次的成功率。
 */
public class QuenchHammerEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final ItemStack sword;
    private final int level;

    private double successRate;
    private boolean cancelled;

    public QuenchHammerEvent(Player player, ItemStack sword, int level, double successRate) {
        this.player = player;
        this.sword = sword;
        this.level = level;
        this.successRate = successRate;
    }

    public Player getPlayer() {
        return player;
    }

    public ItemStack getSword() {
        return sword;
    }

    public int getLevel() {
        return level;
    }

    /** 这一次的成功率（0~100）。 */
    public double getSuccessRate() {
        return successRate;
    }

    public void setSuccessRate(double rate) {
        this.successRate = Math.max(0.0D, Math.min(100.0D, rate));
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
