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
        // class bow damage (Huntsman)
        if (e.getDamager() instanceof org.bukkit.entity.AbstractArrow arrow && arrow.getShooter() instanceof Player shooter) {
            double bonus = plugin.stats().bowDamageBonus(shooter);
            if (bonus != 0) e.setDamage(e.getDamage() * (1 + bonus));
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

    /** Faster bow draw (Huntsman): full power is reached sooner - a partly drawn shot is scaled up. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShoot(org.bukkit.event.entity.EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getBow() == null || e.getBow().getType() != org.bukkit.Material.BOW) return;
        double draw = plugin.stats().bowDrawBonus(p);
        float force = e.getForce();
        if (draw <= 0 || force <= 0 || force >= 1) return;
        double scaled = Math.min(1, force / (1 - draw));
        e.getProjectile().setVelocity(e.getProjectile().getVelocity().multiply(scaled / force));
        if (scaled >= 1 && e.getProjectile() instanceof org.bukkit.entity.AbstractArrow a) a.setCritical(true);
    }
}
