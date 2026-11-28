package com.definitivetowns.api.event;

import com.definitivetowns.town.Town;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Fired after a town is disbanded (its claims are already removed). */
public final class TownDisbandEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Town town;

    public TownDisbandEvent(Town town) {
        this.town = town;
    }

    public Town getTown() { return town; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
