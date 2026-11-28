package com.definitivetowns.market;

import org.bukkit.inventory.ItemStack;

/** Aggregated market view of one item ("ticker"): best price, total stock and price trend. */
public record MarketEntry(
        String itemKey,
        ItemStack icon,
        double bestPrice,
        int stock,
        int sellers,
        double averagePrice,
        double lastPrice,
        double trendPercent
) {
}
