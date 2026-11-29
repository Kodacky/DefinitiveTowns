package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Surveyor's Rod: click the ground to (de)select a chunk, right-click the air for the bill. */
public final class ChunkWandListener implements Listener {
    private final DefinitiveTowns plugin;

    public ChunkWandListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !plugin.chunkShop().isWand(e.getItem())) return;
        e.setCancelled(true);
        Action a = e.getAction();
        if ((a == Action.RIGHT_CLICK_BLOCK || a == Action.LEFT_CLICK_BLOCK) && e.getClickedBlock() != null) {
            plugin.chunkShop().toggle(e.getPlayer(), e.getClickedBlock().getLocation()).send(e.getPlayer());
        } else if (a == Action.RIGHT_CLICK_AIR) {
            plugin.chunkShop().summary(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent e) {
        if (plugin.chunkShop().isWand(e.getPlayer().getInventory().getItemInMainHand())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.chunkShop().forget(e.getPlayer().getUniqueId());
    }
}
