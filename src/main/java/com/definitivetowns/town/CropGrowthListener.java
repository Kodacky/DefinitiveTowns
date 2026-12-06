package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.claim.Claim;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockSpreadEvent;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Crop Growth upgrade: plants on the settlement's own land (its town land, no one else's) need "percent" less
 * time to grow. Growing faster by 1 / (1 - percent) means that many growth steps per vanilla step on average:
 * -50% time = 2 steps, -10% time = 1.11. Three kinds of plants (village-upgrades.yml):
 * <ul>
 *   <li>{@code crop-growth-blocks} - crops whose "age" is their ripeness (wheat, berries, most modded crops):
 *       they get extra ripeness stages.</li>
 *   <li>{@code crop-growth-stacking} - plants that grow by adding a block on top (sugar cane, cactus, bamboo),
 *       with their highest column: they get extra blocks on top.</li>
 *   <li>{@code crop-growth-spreading} - plants that spread to nearby blocks (mushrooms): they spread more often,
 *       following the vanilla rules (dark enough spot they can stand on, at most 5 in a 9x3x9 area).</li>
 * </ul>
 * Kelp, cave / weeping / twisting vines, chorus flowers and pitcher crops are never touched: their age is how
 * much longer they may grow (or they are two blocks), so raising it would stop them. {@code crop-growth-exclude}
 * keeps any other block out.
 */
public final class CropGrowthListener implements Listener {
    private final DefinitiveTowns plugin;

    public CropGrowthListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private YamlConfiguration cfg() {
        return plugin.configs().get("village-upgrades.yml");
    }

    /** Crop Growth percent on this block's land (0 = none). */
    private double bonusPercent(Location loc) {
        Claim c = plugin.claims().at(loc);
        if (c == null || !c.townLand() || c.townId() == null) return 0;
        Town town = plugin.towns().byId(c.townId());
        return town == null ? 0 : plugin.villageUpgrades().cropBonus(town);
    }

    /** Growth steps to add for one vanilla step with this Crop Growth percent (0 = none). */
    private static int stepsFor(double percent) {
        double reduction = Math.min(0.95, percent / 100.0);
        if (reduction <= 0) return 0;
        double extra = reduction / (1 - reduction);
        return (int) Math.floor(extra) + (ThreadLocalRandom.current().nextDouble() < extra - Math.floor(extra) ? 1 : 0);
    }

    // ------------------------------------------------------------------ ripening crops and stacking plants

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent e) {
        Material type = e.getNewState().getType();
        if (excluded(type)) return;
        // timed crops (crops.yml): the timer applies Crop Growth itself (this only runs for bone meal there)
        if (plugin.cropTimer().enabled() && (plugin.cropTimer().rule(type) != null
                || plugin.cropTimer().rule(e.getBlock().getType()) != null)) return;
        Integer maxHeight = stackHeight(type);
        boolean ripening = maxHeight == null && e.getNewState().getBlockData() instanceof Ageable && listed("crop-growth-blocks", type);
        if (maxHeight == null && !ripening) return;
        double percent = bonusPercent(e.getBlock().getLocation());
        int steps = stepsFor(percent);
        // /dt admin crops: count vanilla and bonus steps, time the stages
        plugin.cropWatch().record(e.getBlock(), type, (int) Math.round(percent), steps, ripening);
        if (steps <= 0) return;
        Block block = e.getBlock();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (block.getType() != type) return;
            if (ripening) {
                if (block.getBlockData() instanceof Ageable a && a.getAge() < a.getMaximumAge()) {
                    a.setAge(Math.min(a.getMaximumAge(), a.getAge() + steps));
                    block.setBlockData(a);
                }
            } else {
                stack(block, type, maxHeight, steps);
            }
        });
    }

    /** Adds up to {@code steps} blocks on top of a column of {@code type}, never above its highest column. */
    private void stack(Block grown, Material type, int maxHeight, int steps) {
        Block top = grown;
        while (top.getRelative(BlockFace.UP).getType() == type) top = top.getRelative(BlockFace.UP);
        int height = 0;
        for (Block b = top; b.getType() == type && height <= maxHeight; b = b.getRelative(BlockFace.DOWN)) height++;
        for (int i = 0; i < steps && height < maxHeight; i++) {
            Block above = top.getRelative(BlockFace.UP);
            if (!above.getType().isAir() || above.getY() >= above.getWorld().getMaxHeight() - 1) return;
            BlockData data = type.createBlockData();
            if (!data.isSupported(above)) return; // e.g. a cactus next to a block would break
            above.setBlockData(data);
            top = above;
            height++;
        }
    }

    // ------------------------------------------------------------------ spreading plants

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) {
        Material type = e.getSource().getType();
        if (excluded(type) || !listed("crop-growth-spreading", type)) return;
        double percent = bonusPercent(e.getSource().getLocation());
        int steps = stepsFor(percent);
        plugin.cropWatch().record(e.getSource(), type, (int) Math.round(percent), steps, false);
        if (steps <= 0) return;
        Block source = e.getSource();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            for (int i = 0; i < steps && source.getType() == type; i++) spreadOnce(source, type);
        });
    }

    /** Vanilla mushroom spreading: at most 5 within 4 blocks (1 up / down), a random free spot it can stand on nearby. */
    private void spreadOnce(Block source, Material type) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int nearby = 0;
        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    if (source.getRelative(dx, dy, dz).getType() == type && ++nearby >= 5) return;
                }
            }
        }
        BlockData data = type.createBlockData();
        Block from = source;
        Block to = source.getRelative(r.nextInt(3) - 1, r.nextInt(2) - r.nextInt(2), r.nextInt(3) - 1);
        for (int i = 0; i < 4; i++) {
            if (to.getType().isAir() && data.isSupported(to)) from = to;
            to = from.getRelative(r.nextInt(3) - 1, r.nextInt(2) - r.nextInt(2), r.nextInt(3) - 1);
        }
        if (to.getType().isAir() && data.isSupported(to) && sameLand(source, to)) to.setBlockData(data);
    }

    /** Spreading stays on the land of the settlement that owns the source. */
    private boolean sameLand(Block a, Block b) {
        Claim ca = plugin.claims().at(a.getLocation());
        Claim cb = plugin.claims().at(b.getLocation());
        return ca != null && cb != null && ca.townLand() && cb.townLand() && ca.townId() != null && ca.townId().equals(cb.townId());
    }

    // ------------------------------------------------------------------ config

    /** A listed block: its name, its namespaced key, or "namespace:*" for every block of a mod. */
    private boolean listed(String path, Material type) {
        return matchesAny(cfg().getStringList(path), type);
    }

    private boolean excluded(Material type) {
        String name = type.name();
        if (name.contains("KELP") || name.contains("VINES") || name.startsWith("CHORUS_") || name.startsWith("PITCHER_")) return true;
        return matchesAny(cfg().getStringList("crop-growth-exclude"), type);
    }

    private boolean matchesAny(List<String> entries, Material type) {
        String key = plugin.compat().key(type).toLowerCase(Locale.ROOT);
        for (String entry : entries) {
            String en = entry.trim().toLowerCase(Locale.ROOT);
            if (en.endsWith(":*")) {
                if (key.startsWith(en.substring(0, en.length() - 1))) return true;
            } else if (plugin.compat().matches(entry, type)) {
                return true;
            }
        }
        return false;
    }

    /** Highest column of a stacking plant (crop-growth-stacking), or null when it isn't one. */
    private Integer stackHeight(Material type) {
        ConfigurationSection s = cfg().getConfigurationSection("crop-growth-stacking");
        if (s == null) return null;
        for (String k : s.getKeys(false)) if (plugin.compat().matches(k, type)) return Math.max(1, s.getInt(k));
        return null;
    }
}
