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
 *
 * <p>Only blocks listed in village-upgrades.yml {@code crop-growth-blocks}: for them "age" means ripeness. For
 * other growing blocks age means something else - kelp, cave / weeping / twisting vines and chorus flowers stop
 * growing for good at their highest age, two-block crops (pitcher) and many modded crops get stuck - so raising
 * it would stop them instead of speeding them up.</p>
 */
public final class CropGrowthListener implements Listener {
    private final DefinitiveTowns plugin;

    public CropGrowthListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent e) {
        if (!(e.getNewState().getBlockData() instanceof Ageable) || !speedsUp(e.getNewState().getType())) return;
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
            if (block.getType() == e.getNewState().getType() && block.getBlockData() instanceof Ageable a && a.getAge() < a.getMaximumAge()) {
                a.setAge(Math.min(a.getMaximumAge(), a.getAge() + stages));
                block.setBlockData(a);
            }
        });
    }

    private boolean speedsUp(org.bukkit.Material type) {
        for (String entry : plugin.configs().get("village-upgrades.yml").getStringList("crop-growth-blocks")) {
            if (plugin.compat().matches(entry, type)) return true;
        }
        return false;
    }
}
