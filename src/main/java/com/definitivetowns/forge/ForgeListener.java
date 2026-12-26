package com.definitivetowns.forge;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Ascension Stars and gems can never be used in crafting, placed or used on creatures (no beacons from them - they are nether stars underneath).
 * Their drop chance is in drops.yml. Also returns weapons that were lying in the forge at a crash or a death.
 */
public final class ForgeListener implements Listener {
    private final DefinitiveTowns plugin;

    public ForgeListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    /** A weapon left in the forge by a server crash comes back. */
    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) {
        com.definitivetowns.gui.ForgeMenu.restore(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(org.bukkit.event.entity.PlayerDeathEvent e) {
        com.definitivetowns.gui.ForgeMenu.died(e);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (plugin.forge().isStar(it) || plugin.forge().gemOf(it) != null) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    /** The crafter block (1.21) crafts on its own. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafter(org.bukkit.event.block.CrafterCraftEvent e) {
        if (e.getBlock().getState() instanceof org.bukkit.block.Crafter crafter) {
            for (ItemStack it : crafter.getInventory().getContents()) {
                if (plugin.forge().isStar(it) || plugin.forge().gemOf(it) != null) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
    }

    /** Gems are dye, redstone, candles... underneath: they can't be placed or used. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlace(org.bukkit.event.block.BlockPlaceEvent e) {
        if (plugin.forge().gemOf(e.getItemInHand()) != null || plugin.forge().isStar(e.getItemInHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(org.bukkit.event.player.PlayerInteractEvent e) {
        if (plugin.forge().gemOf(e.getItem()) != null) e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onUseOnEntity(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        var hand = e.getPlayer().getInventory().getItem(e.getHand());
        if (plugin.forge().gemOf(hand) != null || plugin.forge().isStar(hand)) e.setCancelled(true);
    }
}
