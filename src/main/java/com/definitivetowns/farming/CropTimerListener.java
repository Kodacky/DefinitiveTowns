package com.definitivetowns.farming;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Directional;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Timed crops: cancels vanilla's random growth of timed crops (and starts timing them), keeps bone meal working,
 * and starts timing crops the moment they are planted.
 */
public final class CropTimerListener implements Listener {
    private final DefinitiveTowns plugin;
    /** "world:x:z" columns being bone-mealed -> game time until which their growth is allowed */
    private final Map<String, Long> boneMeal = new HashMap<>();

    public CropTimerListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private CropTimerService timer() {
        return plugin.cropTimer();
    }

    private static String column(Block b) {
        return b.getWorld().getName() + ':' + b.getX() + ':' + b.getZ();
    }

    private boolean boneMealed(Block b) {
        Long until = boneMeal.get(column(b));
        if (until == null) return false;
        if (b.getWorld().getGameTime() > until) {
            boneMeal.remove(column(b));
            return false;
        }
        return true;
    }

    private void markBoneMeal(Block b) {
        if (boneMeal.size() > 1000) boneMeal.clear();
        boneMeal.put(column(b), b.getWorld().getGameTime() + 2);
    }

    /** Vanilla random growth of a timed crop: cancelled, the crop is timed instead. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent e) {
        Block b = e.getBlock();
        Material newType = e.getNewState().getType();
        CropTimerService t = timer();
        Block crop = null;
        CropTimerService.Rule r = t.rule(newType);
        if (r != null && r.kind() == CropTimerService.Kind.RIPEN && b.getType() == newType) crop = b;
        else if (r != null && r.kind() == CropTimerService.Kind.STACK && b.getRelative(BlockFace.DOWN).getType() == newType) crop = b.getRelative(BlockFace.DOWN);
        else {
            CropTimerService.Rule own = t.rule(b.getType());
            if (own != null && own.transform() == newType) crop = b; // torchflower crop -> torchflower
        }
        if (crop == null) return; // e.g. a stem growing its pumpkin / melon: vanilla
        if (boneMealed(b)) {
            t.recheck(crop); // bone meal: let it grow, the timer continues from the new stage
            return;
        }
        e.setCancelled(true);
        t.track(crop);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null || e.getItem() == null) return;
        if (e.getItem().getType() == Material.BONE_MEAL) markBoneMeal(e.getClickedBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent e) {
        if (e.getItem().getType() != Material.BONE_MEAL || !(e.getBlock().getBlockData() instanceof Directional d)) return;
        markBoneMeal(e.getBlock().getRelative(d.getFacing()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFertilize(BlockFertilizeEvent e) {
        timer().recheck(e.getBlock());
        for (BlockState s : e.getBlocks()) timer().recheck(s.getBlock());
    }

    /** Planting starts the timer at once. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        timer().track(e.getBlockPlaced());
    }

    /** Villagers planting (and harvesting) crops. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent e) {
        if (timer().rule(e.getTo()) == null) return;
        Block b = e.getBlock();
        plugin.getServer().getScheduler().runTask(plugin, () -> timer().track(b));
    }

    /** Picking sweet berries sets the bush back: the timer continues from there. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHarvest(PlayerHarvestBlockEvent e) {
        Block b = e.getHarvestedBlock();
        plugin.getServer().getScheduler().runTask(plugin, () -> timer().recheck(b));
    }
}
