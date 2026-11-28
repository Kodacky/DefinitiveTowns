package com.definitivetowns.market;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;

/** Keeps market stock up to date and unregisters destroyed market chests. */
public final class MarketListener implements Listener {
    private final DefinitiveTowns plugin;

    public MarketListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        MarketChest mc = plugin.market().chestOf(e.getInventory());
        if (mc != null) plugin.market().refreshChest(mc);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        MarketChest mc = plugin.market().chestAt(e.getBlock().getLocation());
        if (mc == null) return;
        plugin.market().removeChest(mc);
        plugin.messages().send(e.getPlayer(), "market.chest-removed");
    }
}
