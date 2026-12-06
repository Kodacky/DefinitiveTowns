package com.definitivetowns.combat;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;

/**
 * Turns vanilla damage and healing into custom HP ({@link HealthService}). Runs last (HIGHEST) so every other
 * damage change (dodge, claim protection) is already applied. The vanilla hit only moves the hearts to the new
 * share of HP, so knockback, the hit flash, sounds and death stay vanilla.
 *
 * <p>Hybrid servers (Arclight) may ignore the damage written into the Bukkit event and apply vanilla's own damage.
 * So the result never depends on it: a hit that must not kill can't kill (the hearts are raised first when needed)
 * and one tick later the hearts are set to exactly the share of HP left. After a death, a totem or a respawn the
 * stored HP no longer matches the hearts, so it simply follows them again.</p>
 */
public final class HealthListener implements Listener {
    private final DefinitiveTowns plugin;

    public HealthListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @SuppressWarnings("deprecation") // per-modifier damage is the only Spigot way to set the final damage exactly
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof LivingEntity living)) return;
        HealthService hs = plugin.health();
        if (!hs.tracks(living)) return;
        double custom = plugin.damage().compute(e, living); // our damage (combat.yml), vanilla's is replaced
        boolean critical = plugin.damage().lastCritical();
        double vanillaFinal = e.getFinalDamage();
        double hp = hs.hp(living) - custom;
        double target = hs.vanillaFor(living, hp);
        double vMax = hs.vanillaMax(living);
        if (hp > 0 && vanillaFinal >= living.getHealth() - 0.01) {
            // vanilla's own damage would kill: raise the hearts first so only our HP decides
            living.setHealth(Math.min(vMax, vanillaFinal + target + 0.01));
        } else if (hp <= 0 && vanillaFinal > 0) {
            // our HP is gone: any vanilla damage must kill
            living.setHealth(Math.min(living.getHealth(), Math.max(0.01, vanillaFinal / 2)));
        }
        double before = living.getHealth();
        double vanillaDamage = hp <= 0 ? before + 1 : Math.max(0, before - target);
        for (EntityDamageEvent.DamageModifier m : EntityDamageEvent.DamageModifier.values()) {
            if (m != EntityDamageEvent.DamageModifier.BASE && e.isApplicable(m)) e.setDamage(m, 0);
        }
        e.setDamage(EntityDamageEvent.DamageModifier.BASE, vanillaDamage);
        hs.store(living, Math.max(0, hp), hp <= 0 ? 0 : target);
        if (hp > 0) correctLater(living, hp);
        plugin.mobs().refreshName(living, Math.max(0, hp));
        if (custom > 0 && attackerIsPlayer(e)) plugin.indicators().show(living, custom, critical);
    }

    private static boolean attackerIsPlayer(EntityDamageEvent e) {
        if (!(e instanceof EntityDamageByEntityEvent by)) return false;
        return by.getDamager() instanceof Player || (by.getDamager() instanceof Projectile p && p.getShooter() instanceof Player);
    }

    /** One tick later the hearts show exactly the share of HP (in case the server applied vanilla's damage). */
    private void correctLater(LivingEntity living, double hp) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!living.isValid() || living.isDead()) return;
            HealthService hs = plugin.health();
            double now = hs.storedHp(living, hp); // our HP (healing in between already stored); the hearts may lie
            double want = hs.vanillaFor(living, now);
            if (Math.abs(living.getHealth() - want) > 0.001) living.setHealth(want);
            hs.store(living, now, living.getHealth());
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onRegain(EntityRegainHealthEvent e) {
        if (!(e.getEntity() instanceof LivingEntity living)) return;
        HealthService hs = plugin.health();
        if (!hs.tracks(living)) return;
        double before = living.getHealth();
        double max = hs.max(living);
        double hp = Math.min(max, hs.hp(living) + hs.healFromVanilla(e.getAmount()));
        double target = hs.vanillaFor(living, hp);
        double amount = Math.max(0, target - before);
        e.setAmount(amount);
        hs.store(living, hp, target);
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!living.isValid() || living.isDead()) return;
            double want = hs.vanillaFor(living, Math.min(hs.max(living), hp));
            if (Math.abs(living.getHealth() - want) > 0.001) living.setHealth(want);
            hs.store(living, Math.min(hs.max(living), hp), living.getHealth());
            plugin.mobs().refreshName(living, hp);
        });
    }
}
