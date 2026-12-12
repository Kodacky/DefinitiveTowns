package com.definitivetowns.forge;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Ascension Stars can never be used in crafting (no beacons from them - they are nether stars underneath).
 * Their drop chance is in drops.yml.
 */
public final class ForgeListener implements Listener {
    private final DefinitiveTowns plugin;

    public ForgeListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (plugin.forge().isStar(it)) {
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
                if (plugin.forge().isStar(it)) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
    }
}
