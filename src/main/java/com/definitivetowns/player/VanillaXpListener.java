package com.definitivetowns.player;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.entity.ThrownExpBottle;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.ExpBottleEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/**
 * Replaces vanilla experience with the plugin level (levels.yml {@code vanilla-xp}).
 * <ul>
 *   <li>CONVERT (default): experience orbs (mobs, ores, smelting, breeding, fishing, bottles, trading) are
 *   turned into plugin XP at {@code orb-rate}. XP that mods / plugins / {@code /xp} give directly is caught
 *   by {@link LevelService#watch(Player)} and converted at {@code other-rate}.</li>
 *   <li>DISABLE: vanilla experience gives nothing and drops no XP.</li>
 * </ul>
 * The XP bar always shows the plugin level. Enchanting tables and anvils spend levels from that bar, so the
 * bar is put back right after: they never reduce the plugin level.
 */
public final class VanillaXpListener implements Listener {
    private static final String PLACED = XpSourceListener.PLACED;
    private final DefinitiveTowns plugin;

    public VanillaXpListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private boolean convert() {
        return plugin.levels().vanillaMode() == LevelService.VanillaMode.CONVERT;
    }

    /** levels.yml vanilla-xp.spawn-orbs: false = no orb ever spawns; their XP goes straight to the player. */
    private boolean noOrbs() {
        return !plugin.configs().levels().getBoolean("vanilla-xp.spawn-orbs", false);
    }

    /** Gives XP that would have dropped as orbs directly to the player (CONVERT mode). */
    private void credit(Player p, int amount) {
        if (p != null && amount > 0 && convert()) {
            plugin.levels().addXp(p, amount * plugin.configs().levels().getDouble("vanilla-xp.orb-rate", 1.0));
        }
    }

    /** Catch-all: orbs from any source (other plugins, mods, trading) are never spawned. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onOrbSpawn(EntitySpawnEvent e) {
        if (e.getEntity() instanceof ExperienceOrb && noOrbs()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent e) {
        if (!noOrbs() && convert()) return;
        if (e.getBreeder() instanceof Player p) credit(p, e.getExperience());
        e.setExperience(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBottle(ExpBottleEvent e) {
        if (!noOrbs() && convert()) return;
        ThrownExpBottle bottle = e.getEntity();
        if (bottle.getShooter() instanceof Player p) credit(p, e.getExperience());
        e.setExperience(0);
    }

    /** Experience orbs: the only vanilla XP path that fires an event. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onExp(PlayerExpChangeEvent e) {
        int amount = e.getAmount();
        e.setAmount(0); // vanilla XP itself never changes; the bar is ours
        if (amount > 0 && convert()) {
            plugin.levels().addXp(e.getPlayer(), amount * plugin.configs().levels().getDouble("vanilla-xp.orb-rate", 1.0));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(EntityDeathEvent e) {
        if (e instanceof PlayerDeathEvent) return;
        if (noOrbs()) credit(e.getEntity().getKiller(), e.getDroppedExp());
        if (noOrbs() || !convert()) e.setDroppedExp(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent e) {
        // the shown level is the plugin level: dropping orbs for it would create XP out of nothing
        e.setDroppedExp(0);
        e.setKeepLevel(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        boolean placed = e.getBlock().hasMetadata(PLACED)
                && plugin.configs().levels().getBoolean("xp-sources.ignore-player-placed", true);
        if (placed) e.setExpToDrop(0);
        if (noOrbs()) credit(e.getPlayer(), e.getExpToDrop());
        if (noOrbs() || !convert()) e.setExpToDrop(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFurnace(FurnaceExtractEvent e) {
        if (noOrbs()) credit(e.getPlayer(), e.getExpToDrop());
        if (noOrbs() || !convert()) e.setExpToDrop(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFish(PlayerFishEvent e) {
        if (noOrbs()) credit(e.getPlayer(), e.getExpToDrop());
        if (noOrbs() || !convert()) e.setExpToDrop(0);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        InventoryType type = e.getInventory().getType();
        if (type == InventoryType.ENCHANTING && plugin.configs().levels().getBoolean("vanilla-xp.block-enchanting-table", false)) {
            e.setCancelled(true);
            plugin.messages().send(p, "level.enchanting-disabled");
        } else if (type == InventoryType.ANVIL && plugin.configs().levels().getBoolean("vanilla-xp.block-anvil", false)) {
            e.setCancelled(true);
            plugin.messages().send(p, "level.anvil-disabled");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEnchant(EnchantItemEvent e) {
        resync(e.getEnchanter());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAnvilClick(InventoryClickEvent e) {
        InventoryType t = e.getInventory().getType();
        if ((t == InventoryType.ANVIL || t == InventoryType.GRINDSTONE || t == InventoryType.SMITHING)
                && e.getWhoClicked() instanceof Player p) resync(p);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        resync(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        resync(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onGameMode(PlayerGameModeChangeEvent e) {
        resync(e.getPlayer());
    }

    /** Puts the plugin level back on the XP bar next tick (spent levels are not counted as gained XP). */
    private void resync(Player p) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) plugin.levels().syncDisplay(p);
        });
    }
}
