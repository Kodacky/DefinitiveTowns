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
 * Crop Growth upgrade: on a settlement's land each crop growth step has a "percent" chance to grow one stage
 * further (so +10% = about 10% faster crops).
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
        double bonus = plugin.villageUpgrades().cropBonus(town);
        if (bonus <= 0 || ThreadLocalRandom.current().nextDouble(100) >= bonus) return;
        Block block = e.getBlock();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (block.getBlockData() instanceof Ageable a && a.getAge() < a.getMaximumAge()) {
                a.setAge(a.getAge() + 1);
                block.setBlockData(a);
            }
        });
    }
}
