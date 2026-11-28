package com.definitivetowns.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;

/** Fired before a town is created. Cancel to prevent it. */
public final class TownCreateEvent extends DtEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player founder;
    private final String townName;

    public TownCreateEvent(Player founder, String townName) {
        this.founder = founder;
        this.townName = townName;
    }

    public Player getFounder() { return founder; }
    public String getTownName() { return townName; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
