package com.definitivetowns.api.event;

import com.definitivetowns.town.Town;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;

/** Fired before a town upgrade is bought from the treasury. */
public final class UpgradePurchaseEvent extends DtEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final Town town;
    private final String upgradeId;
    private final int newLevel;
    private final double cost;

    public UpgradePurchaseEvent(Player player, Town town, String upgradeId, int newLevel, double cost) {
        this.player = player;
        this.town = town;
        this.upgradeId = upgradeId;
        this.newLevel = newLevel;
        this.cost = cost;
    }

    public Player getPlayer() { return player; }
    public Town getTown() { return town; }
    public String getUpgradeId() { return upgradeId; }
    public int getNewLevel() { return newLevel; }
    public double getCost() { return cost; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
