package com.definitivetowns.mob;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.util.Text;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Mob levels on spawn, kill rewards (XP + coins with one chat line, mobs.yml kill-rewards) and the "an Elite / a Boss
 * stirs nearby" notice (mobs.yml rank-announcements) - without coordinates, players have to look for it.
 */
public final class MobListener implements Listener {
    private final DefinitiveTowns plugin;
    /** player + rank -> server time (ms) of the last notice, so Elites don't spam the chat */
    private final Map<String, Long> lastNotice = new HashMap<>();

    public MobListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        LivingEntity entity = e.getEntity();
        String reason = e.getSpawnReason().name();
        for (String r : plugin.configs().mobs().getStringList("ignored-spawn-reasons")) {
            if (r.toUpperCase(Locale.ROOT).equals(reason)) return;
        }
        if (!plugin.mobs().shouldScale(entity)) return;
        int level = plugin.mobs().levelAt(e.getLocation());
        if (level <= 0) return;
        plugin.mobs().apply(entity, level);
        MobScalingService.Rank rank = plugin.mobs().rank(entity);
        if (rank != MobScalingService.Rank.NORMAL) announce(entity, rank);
    }

    /** Tells players near a new Elite / Boss that something strong is around (no coordinates). */
    private void announce(LivingEntity mob, MobScalingService.Rank rank) {
        var c = plugin.configs().mobs();
        String path = "rank-announcements." + rank.name().toLowerCase(Locale.ROOT) + ".";
        if (!c.getBoolean("rank-announcements.enabled", true) || !c.getBoolean(path + "enabled", true)) return;
        double radius = c.getDouble(path + "radius", rank == MobScalingService.Rank.BOSS ? 128 : 64);
        long cooldown = (long) (c.getDouble(path + "cooldown-seconds", rank == MobScalingService.Rank.BOSS ? 0 : 60) * 1000);
        long now = System.currentTimeMillis();
        String name = plugin.mobs().chatName(mob);
        for (Player p : mob.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(mob.getLocation()) > radius * radius) continue;
            String key = p.getUniqueId() + ":" + rank;
            Long last = lastNotice.get(key);
            if (last != null && now - last < cooldown) continue;
            lastNotice.put(key, now);
            plugin.messages().send(p, "mobs.nearby-" + rank.name().toLowerCase(Locale.ROOT), "mob", name);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        int level = plugin.mobs().level(dead);
        Player killer = dead.getKiller();
        if (level <= 0 || killer == null) return;
        double xp = 0;
        var levels = plugin.configs().levels();
        if (plugin.isEnabled(Feature.LEVELS) && levels.getBoolean("xp-sources.mob-kill.enabled", true)) {
            xp = plugin.levels().addXp(killer, plugin.mobs().xpReward(dead, level, plugin.profiles().get(killer).level()));
        }
        double money = plugin.mobs().moneyReward(dead, level);
        com.definitivetowns.town.Town town = plugin.towns().townOf(killer.getUniqueId());
        if (town != null) money *= 1 + plugin.townUpgrades().effect(town, "bounty-bonus", 0) / 100.0; // Better Bounties
        if (money <= 0 || !plugin.economy().deposit(killer, money)) money = 0;
        if (!plugin.configs().mobs().getBoolean("kill-rewards.chat-message", true) || (xp <= 0 && money <= 0)) return;
        MobScalingService.Rank rank = plugin.mobs().rank(dead);
        String key = rank == MobScalingService.Rank.NORMAL ? "mobs.kill-reward" : "mobs.kill-reward-" + rank.name().toLowerCase(Locale.ROOT);
        plugin.messages().send(killer, key, "mob", plugin.mobs().chatName(dead), "xp", Text.num(Math.round(xp * 10) / 10.0),
                "money", plugin.economy().format(money));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        String id = e.getPlayer().getUniqueId().toString();
        lastNotice.keySet().removeIf(k -> k.startsWith(id));
    }

    /** Elites / Bosses that were saved with their chunk get their particles back. */
    @EventHandler
    public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        for (org.bukkit.entity.Entity en : e.getEntities()) if (en instanceof LivingEntity le) plugin.mobs().track(le);
    }
}
