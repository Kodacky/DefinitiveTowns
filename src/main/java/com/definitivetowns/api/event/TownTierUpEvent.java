package com.definitivetowns.api.event;

import com.definitivetowns.town.Town;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;

/** Fired before a town moves up a tier (e.g. Village to Town). Cancel to prevent it. */
public final class TownTierUpEvent extends DtEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final Town town;
    private final int newTier;

    public TownTierUpEvent(Player player, Town town, int newTier) {
        this.player = player;
        this.town = town;
        this.newTier = newTier;
    }

    public Player getPlayer() { return player; }
    public Town getTown() { return town; }
    public int getNewTier() { return newTier; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
