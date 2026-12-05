package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.claim.Claim;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockGrowEvent;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Crop Growth upgrade: crops on the settlement's own land (its town land, no one else's) need "percent" less time
 * to grow fully. A crop growing faster by 1 / (1 - percent) gets that many stages per vanilla growth step on
 * average: -50% time = 2 stages per step, -10% time = 1.11.
 */
public final class CropGrowthListener implements Listener {
    private final DefinitiveTowns plugin;

    public CropGrowthListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent e) {
        if (!(e.getNewState().getBlockData() instanceof Ageable)) return;
        Claim c = plugin.claims().at(e.getBlock().getLocation());
        if (c == null || !c.townLand() || c.townId() == null) return;
        Town town = plugin.towns().byId(c.townId());
        if (town == null) return;
        double reduction = Math.min(0.95, plugin.villageUpgrades().cropBonus(town) / 100.0);
        if (reduction <= 0) return;
        double extra = reduction / (1 - reduction); // extra stages per vanilla step
        int stages = (int) Math.floor(extra) + (ThreadLocalRandom.current().nextDouble() < extra - Math.floor(extra) ? 1 : 0);
        if (stages <= 0) return;
        Block block = e.getBlock();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (block.getBlockData() instanceof Ageable a && a.getAge() < a.getMaximumAge()) {
                a.setAge(Math.min(a.getMaximumAge(), a.getAge() + stages));
                block.setBlockData(a);
            }
        });
    }
}
