package com.definitivetowns.player;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.metadata.FixedMetadataValue;

/** Grants plugin XP for kills and mining (levels.yml {@code xp-sources}). */
public final class XpSourceListener implements Listener {
    static final String PLACED = "dt_player_placed";
    private final DefinitiveTowns plugin;

    public XpSourceListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        Player killer = dead.getKiller();
        if (killer == null || dead instanceof Player || plugin.npcs().isNpc(dead)) return;
        var c = plugin.configs().levels();
        if (!c.getBoolean("xp-sources.mob-kill.enabled", true)) return;
        double xp = c.getDouble("xp-sources.mob-kill.base", 5);
        if (plugin.isEnabled(Feature.MOB_SCALING)) {
            int level = plugin.mobs().level(dead);
            if (level > 0) xp = plugin.mobs().xpReward(dead, level, plugin.profiles().get(killer).level());
        }
        plugin.levels().addXp(killer, xp);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (plugin.configs().levels().getBoolean("xp-sources.ignore-player-placed", true)) {
            e.getBlock().setMetadata(PLACED, new FixedMetadataValue(plugin, true));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (e.getBlock().hasMetadata(PLACED)) {
            e.getBlock().removeMetadata(PLACED, plugin);
            return;
        }
        var blocks = plugin.configs().levels().getConfigurationSection("xp-sources.blocks");
        if (blocks == null) return;
        for (String key : blocks.getKeys(false)) {
            if (plugin.compat().matches(key, e.getBlock().getType())) {
                plugin.levels().addXp(e.getPlayer(), blocks.getDouble(key));
                return;
            }
        }
    }
}
