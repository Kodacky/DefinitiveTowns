package com.definitivetowns.market;

import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** A seller's price for one item type. Stock is read from the seller's market chests. */
public final class MarketOffer {
    private final UUID seller;
    private final String itemKey;
    private final ItemStack template;
    private double price;

    public MarketOffer(UUID seller, String itemKey, ItemStack template, double price) {
        this.seller = seller;
        this.itemKey = itemKey;
        this.template = template.clone();
        this.template.setAmount(1);
        this.price = price;
    }

    public UUID seller() { return seller; }
    public String itemKey() { return itemKey; }
    public ItemStack template() { return template.clone(); }
    public double price() { return price; }
    public void setPrice(double price) { this.price = price; }

    public boolean matches(ItemStack item) {
        return item != null && template.isSimilar(item);
    }
}
