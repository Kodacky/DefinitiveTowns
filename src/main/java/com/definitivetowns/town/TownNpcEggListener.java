package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Placing townsfolk eggs (bought in the Village NPC menu). The vanilla spawn egg never spawns anything. */
public final class TownNpcEggListener implements Listener {
    private final DefinitiveTowns plugin;

    public TownNpcEggListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) {
        ItemStack item = e.getItem();
        if (!plugin.townNpcs().isEgg(item)) return;
        e.setCancelled(true);
        e.setUseItemInHand(Event.Result.DENY);
        Block clicked = e.getClickedBlock();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || clicked == null || e.getHand() == null) return;
        Location loc = clicked.getRelative(e.getBlockFace()).getLocation().add(0.5, 0, 0.5);
        loc.setYaw(e.getPlayer().getLocation().getYaw() + 180f);
        loc.setPitch(0f);
        plugin.townNpcs().placeEgg(e.getPlayer(), e.getHand(), item, loc).send(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        ItemStack item = e.getHand() == EquipmentSlot.OFF_HAND
                ? e.getPlayer().getInventory().getItemInOffHand()
                : e.getPlayer().getInventory().getItemInMainHand();
        if (plugin.townNpcs().isEgg(item)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDispense(BlockDispenseEvent e) {
        if (plugin.townNpcs().isEgg(e.getItem())) e.setCancelled(true);
    }
}
