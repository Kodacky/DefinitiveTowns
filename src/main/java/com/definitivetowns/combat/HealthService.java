package com.definitivetowns.combat;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Custom health (config.yml {@code health}): the plugin keeps every living entity's HP itself, so pools can be far
 * bigger than vanilla allows (vanilla max health caps at 1024). Vanilla hearts only mirror the share of HP left.
 *
 * <ul>
 *   <li>Max HP = vanilla max health (incl. level / stat bonuses) x {@code hp-per-vanilla-point}.</li>
 *   <li>Damage taken: {@link DamageService} (combat.yml).</li>
 *   <li>Healing = vanilla healing x {@code heal-per-vanilla-point}.</li>
 * </ul>
 * These three formulas are the single place to change when the combat system gets its own rules.
 *
 * <p>Stored on the entity: the HP and the vanilla health that showed it. When vanilla health changed by other
 * means (commands, mods, potions without an event) the HP follows the new share of hearts.</p>
 */
public final class HealthService {
    private final DefinitiveTowns plugin;
    private final NamespacedKey hpKey;
    private final NamespacedKey shownKey;

    public HealthService(DefinitiveTowns plugin) {
        this.plugin = plugin;
        this.hpKey = plugin.keys().key("custom_hp");
        this.shownKey = plugin.keys().key("custom_hp_shown");
    }

    public boolean enabled() {
        return plugin.isEnabled(Feature.CUSTOM_HEALTH);
    }

    /** Entities whose health the plugin tracks (not armour stands, plugin NPCs or mobs from mods - Pokemon keep theirs). */
    public boolean tracks(LivingEntity e) {
        return enabled() && !(e instanceof ArmorStand) && !plugin.npcs().isNpc(e) && !plugin.mobs().modded(e);
    }

    /** The HP we stored last, or {@code def}. */
    public double storedHp(LivingEntity e, double def) {
        Double v = e.getPersistentDataContainer().get(hpKey, PersistentDataType.DOUBLE);
        return v == null ? def : v;
    }

    private double scale(String key) {
        YamlConfiguration c = plugin.configs().main();
        return Math.max(0.0001, c.getDouble("health." + key, 5));
    }

    public double vanillaMax(LivingEntity e) {
        Attribute a = plugin.compat().attribute("max_health");
        AttributeInstance inst = a == null ? null : e.getAttribute(a);
        return inst == null || inst.getValue() <= 0 ? 20 : inst.getValue();
    }

    // ------------------------------------------------------------------ formulas

    /**
     * Max HP. Players: (config.yml health.player-base-hp (100) + Strength HP + class HP) x class HP %; their hearts
     * stay at 10 and only show the share left. Mobs: vanilla max health (with level bonuses) x hp-per-vanilla-point,
     * less the share their armour stops.
     */
    public double max(LivingEntity e) {
        if (e instanceof org.bukkit.entity.Player p) return plugin.stats().maxHealth(p);
        double stored = plugin.mobs().storedMaxHp(e); // scaled mobs (level, rank)
        return stored > 0 ? stored : vanillaMax(e) * scale("hp-per-vanilla-point") * (1 - plugin.mobs().armor(e) / 100.0);
    }

    /** Healing, from a vanilla heal amount. */
    public double healFromVanilla(double vanillaHeal) {
        return Math.max(0, vanillaHeal) * scale("heal-per-vanilla-point");
    }

    // ------------------------------------------------------------------ state

    public double hp(LivingEntity e) {
        double max = max(e);
        double v = e.getHealth();
        PersistentDataContainer pdc = e.getPersistentDataContainer();
        Double stored = pdc.get(hpKey, PersistentDataType.DOUBLE);
        Double shown = pdc.get(shownKey, PersistentDataType.DOUBLE);
        if (stored == null || shown == null || Math.abs(shown - v) > 0.001) {
            return Math.max(0, Math.min(max, max * v / vanillaMax(e)));
        }
        return Math.max(0, Math.min(max, stored));
    }

    /** Vanilla health that shows this HP (never 0 while the entity lives). */
    public double vanillaFor(LivingEntity e, double hp) {
        double vMax = vanillaMax(e);
        if (hp <= 0) return 0;
        return Math.min(vMax, Math.max(0.01, vMax * hp / max(e)));
    }

    void store(LivingEntity e, double hp, double shownVanilla) {
        PersistentDataContainer pdc = e.getPersistentDataContainer();
        pdc.set(hpKey, PersistentDataType.DOUBLE, hp);
        pdc.set(shownKey, PersistentDataType.DOUBLE, shownVanilla);
    }

    /** Heals by custom HP (stat regen etc.); no vanilla event. */
    public void heal(LivingEntity e, double amount) {
        if (amount <= 0 || e.isDead()) return;
        double max = max(e);
        double hp = Math.min(max, hp(e) + amount);
        e.setHealth(vanillaFor(e, hp));
        store(e, hp, e.getHealth());
    }

    /** Sets HP directly (commands, future combat code). 0 or less kills. */
    public void set(LivingEntity e, double hp) {
        double clamped = Math.max(0, Math.min(max(e), hp));
        e.setHealth(vanillaFor(e, clamped));
        store(e, clamped, e.getHealth());
    }
}
