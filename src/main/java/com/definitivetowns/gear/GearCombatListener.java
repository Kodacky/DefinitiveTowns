package com.definitivetowns.gear;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.combat.DamageService;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntitySpellCastEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.ThreadLocalRandom;

/** Elemental weapons, armour sets and what frozen creatures can't do. */
public final class GearCombatListener implements Listener {
    private final DefinitiveTowns plugin;

    public GearCombatListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    /** A hit that really landed (claims, dodging and shields are done by now). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity target) || target instanceof ArmorStand) return;
        if (e.getFinalDamage() <= 0 || plugin.npcs().isNpc(target)) return;
        var gear = plugin.gear();
        ItemStack weapon = plugin.damage().weapon(e);
        var def = gear.of(weapon);
        if (def == null) return;
        String effect = def.effect();
        switch (effect) {
            case "burn" -> plugin.statuses().burn(p, target, gear.value(weapon, effect, "percent"),
                    (int) gear.value(weapon, effect, "seconds"));
            case "poison" -> plugin.statuses().poison(p, target, gear.value(weapon, effect, "damage") * (1 + plugin.stats().attackBonus(p)),
                    (int) gear.value(weapon, effect, "seconds"));
            case "freeze" -> {
                if (chance(gear.value(weapon, effect, "chance")) && !avoidsFreeze(target)) {
                    plugin.statuses().freeze(target, gear.value(weapon, effect, "seconds"));
                }
            }
            default -> { }
        }
    }

    private static boolean chance(double percent) {
        return ThreadLocalRandom.current().nextDouble(100) < percent;
    }

    private boolean avoidsFreeze(LivingEntity e) {
        return plugin.gear().fullSet(e, "frozen-set") && chance(plugin.gear().effect("frozen-set").getDouble("avoid-freeze-percent", 100));
    }

    /** Fire hurts the frozen more; armour sets against the world's fire and powder snow. Before HealthListener turns the damage into HP. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onElement(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof LivingEntity living)) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.FREEZE) {
            if (avoidsFreeze(living)) e.setCancelled(true);
        } else if (DamageService.fire(e.getCause())) {
            double factor = plugin.statuses().fireFactor(living);
            if (factor != 1) e.setDamage(e.getDamage() * factor);
        }
    }

    /** Fire attacks on a frozen creature without our HP (a Pokemon, or custom health off); the rest: DamageService. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFireAttack(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof LivingEntity living) || plugin.health().tracks(living)) return;
        double factor = plugin.statuses().hitFactor(living, e);
        if (factor != 1) e.setDamage(e.getDamage() * factor);
    }

    // ------------------------------------------------------------------ frozen

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFrozenAttack(EntityDamageByEntityEvent e) {
        // arrows and bolts already in the air still hit, burning goes on
        if (plugin.damage().startedEarlier()) return;
        if (e.getDamager() instanceof LivingEntity && plugin.statuses().frozen(e.getDamager())
                && e.getCause() != EntityDamageEvent.DamageCause.THORNS) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFrozenShot(ProjectileLaunchEvent e) {
        if (e.getEntity().getShooter() instanceof Entity shooter && plugin.statuses().frozen(shooter)) e.setCancelled(true);
    }

    /** A frozen creeper can't go off. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFrozenBlast(ExplosionPrimeEvent e) {
        if (plugin.statuses().frozen(e.getEntity())) e.setCancelled(true);
    }

    /** No escape for endermen and shulkers. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFrozenTeleport(EntityTeleportEvent e) {
        if (plugin.statuses().frozen(e.getEntity())) e.setCancelled(true);
    }

    /** Evokers and illusioners. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFrozenSpell(EntitySpellCastEvent e) {
        if (plugin.statuses().frozen(e.getEntity())) e.setCancelled(true);
    }

    /** Looking around and falling stay possible. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFrozenMove(PlayerMoveEvent e) {
        Location from = e.getFrom(), to = e.getTo();
        if (to == null || !plugin.statuses().frozen(e.getPlayer())) return;
        if (from.getX() == to.getX() && from.getZ() == to.getZ() && to.getY() <= from.getY()) return;
        Location stay = to.clone();
        stay.setX(from.getX());
        stay.setZ(from.getZ());
        stay.setY(Math.min(from.getY(), to.getY()));
        e.setTo(stay);
    }
}
