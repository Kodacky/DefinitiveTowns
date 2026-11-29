package com.definitivetowns.mob;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;

import java.util.Locale;

public final class MobListener implements Listener {
    private final DefinitiveTowns plugin;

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
        if (level > 0) plugin.mobs().apply(entity, level);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        int level = plugin.mobs().levelOfDamager(e.getDamager());
        if (level > 1) e.setDamage(e.getDamage() * plugin.mobs().damageMultiplier(level));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent e) {
        int level = plugin.mobs().level(e.getEntity());
        Player killer = e.getEntity().getKiller();
        if (level <= 0 || killer == null) return;
        double money = plugin.mobs().moneyReward(level);
        com.definitivetowns.town.Town town = plugin.towns().townOf(killer.getUniqueId());
        if (town != null) money *= 1 + plugin.townUpgrades().effect(town, "bounty-bonus", 0) / 100.0; // Better Bounties
        if (money > 0 && plugin.economy().deposit(killer, money)) {
            plugin.messages().send(killer, "mobs.money-reward", "amount", plugin.economy().format(money), "level", level);
        }
    }
}
