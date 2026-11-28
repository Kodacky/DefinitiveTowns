package com.definitivetowns.player;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.item.CustomItem;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.concurrent.ThreadLocalRandom;

/** Agility dodge and level requirements for custom weapons. */
public final class CombatListener implements Listener {
    private final DefinitiveTowns plugin;

    public CombatListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player attacker && plugin.isEnabled(Feature.CUSTOM_ITEMS)) {
            CustomItem weapon = plugin.items().of(attacker.getInventory().getItemInMainHand());
            if (weapon != null && weapon.requiredLevel() > plugin.profiles().get(attacker).level()) {
                e.setCancelled(true);
                plugin.messages().send(attacker, "items.level-too-low", "level", weapon.requiredLevel());
                return;
            }
        }
        if (e.getEntity() instanceof Player victim) {
            double chance = plugin.stats().dodgeChance(victim);
            if (chance > 0 && ThreadLocalRandom.current().nextDouble(100) < chance) {
                e.setCancelled(true);
                if (plugin.configs().levels().getBoolean("stats.agility.dodge-message", true)) {
                    plugin.messages().send(victim, "stats.dodged");
                }
                victim.playSound(victim.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.6f, 1.6f);
            }
        }
    }
}
