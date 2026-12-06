package com.definitivetowns.forge;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Ascension Stars: a small chance to drop from mobs killed by a player (forge.yml star.drop-chance), and they can
 * never be used in crafting (no beacons from them - they are nether stars underneath).
 */
public final class ForgeListener implements Listener {
    private final DefinitiveTowns plugin;

    public ForgeListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        Player killer = dead.getKiller();
        if (killer == null || dead instanceof Player || plugin.npcs().isNpc(dead)) return;
        var forge = plugin.forge();
        int level = plugin.mobs().level(dead);
        if (forge.onlyLevelledMobs() && level <= 0) return;
        String rank = plugin.mobs().rank(dead).name().toLowerCase(Locale.ROOT);
        if (ThreadLocalRandom.current().nextDouble(100) >= forge.dropChance(rank)) return;
        e.getDrops().add(forge.star(1));
        plugin.messages().send(killer, "forge.star.dropped");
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
