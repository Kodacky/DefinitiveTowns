package com.definitivetowns.combat;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;

/**
 * Turns vanilla damage and healing into custom HP ({@link HealthService}). Runs last (HIGHEST) so every other
 * damage change (mob levels, dodge, claim protection) is already applied; the vanilla hit then only moves the
 * hearts to the new share of HP, so knockback, sounds and death work as usual. After a death, a totem or a
 * respawn the stored HP no longer matches the hearts, so it simply follows them again.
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
        double before = living.getHealth();
        double hp = hs.hp(living) - plugin.damage().compute(e, living); // our damage (combat.yml), vanilla's is replaced
        // the vanilla damage that leaves exactly the hearts showing the new HP (a bit more on death)
        double target = hs.vanillaFor(living, hp);
        double vanillaDamage = hp <= 0 ? before + 1 : Math.max(0, before - target);
        for (EntityDamageEvent.DamageModifier m : EntityDamageEvent.DamageModifier.values()) {
            if (m != EntityDamageEvent.DamageModifier.BASE && e.isApplicable(m)) e.setDamage(m, 0);
        }
        e.setDamage(EntityDamageEvent.DamageModifier.BASE, vanillaDamage);
        hs.store(living, Math.max(0, hp), hp <= 0 ? 0 : (float) (before - vanillaDamage));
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
        hs.store(living, hp, (float) Math.min(before + amount, target));
    }
}
