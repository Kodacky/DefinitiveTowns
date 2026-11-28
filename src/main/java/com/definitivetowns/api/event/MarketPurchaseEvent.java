package com.definitivetowns.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;

/** Fired before a market purchase is executed. */
public final class MarketPurchaseEvent extends DtEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player buyer;
    private final String itemKey;
    private final int amount;
    private final double totalPrice;

    public MarketPurchaseEvent(Player buyer, String itemKey, int amount, double totalPrice) {
        this.buyer = buyer;
        this.itemKey = itemKey;
        this.amount = amount;
        this.totalPrice = totalPrice;
    }

    public Player getBuyer() { return buyer; }
    public String getItemKey() { return itemKey; }
    public int getAmount() { return amount; }
    public double getTotalPrice() { return totalPrice; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
