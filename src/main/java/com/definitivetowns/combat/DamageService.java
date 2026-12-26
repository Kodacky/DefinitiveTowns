package com.definitivetowns.combat;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Trident;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Our damage numbers (combat.yml). Players hit with weapon ranges (min-max), attack charge and criticals like
 * vanilla; mobs hit with their vanilla damage scaled by level and rank; the environment takes a share of max HP.
 * Defence is hyperbolic. {@link HealthListener} turns the result into HP and lets vanilla show the hit.
 */
public final class DamageService {
    private final DefinitiveTowns plugin;
    /** player -> game time of the last attack / item switch (vanilla attack strength restarts then) */
    private final Map<UUID, Long> lastReset = new HashMap<>();
    /** Whether the last computed player hit was a critical (for the damage number). */
    private boolean lastCritical;
    /** Damage of the magic bolt being applied right now (-1 = none), see {@link #magicHit}. */
    private double pendingMagic = -1;
    /** The staff that shot the bolt being applied right now. */
    private ItemStack pendingStaff;
    /** Last tick of burning / poison being applied right now (-1 = none), see {@link #overTime}. */
    private double pendingTick = -1;
    final NamespacedKey shotWeapon;
    final NamespacedKey shotPower;
    /** forge damage multiplier of the bow / crossbow that shot */
    final NamespacedKey shotRarity;

    public DamageService(DefinitiveTowns plugin) {
        this.plugin = plugin;
        shotWeapon = plugin.keys().key("shot_weapon");
        shotPower = plugin.keys().key("shot_power");
        shotRarity = plugin.keys().key("shot_rarity");
    }

    private YamlConfiguration cfg() {
        return plugin.configs().get("combat.yml");
    }

    // ------------------------------------------------------------------ attack charge

    /** Vanilla restarts a player's attack charge after an attack and when the held item changes. */
    public void resetCharge(Player p) {
        lastReset.put(p.getUniqueId(), p.getWorld().getGameTime());
    }

    public void forget(UUID id) {
        lastReset.remove(id);
    }

    /** Attack charge 0..1, as vanilla counts it (ticks since the last reset / attack delay). */
    private double charge(Player p) {
        Long last = lastReset.get(p.getUniqueId());
        if (last == null) return 1;
        Attribute a = plugin.compat().attribute("attack_speed");
        AttributeInstance inst = a == null ? null : p.getAttribute(a);
        double speed = inst == null ? 4 : Math.max(0.1, inst.getValue());
        double delay = 20.0 / speed;
        return Math.max(0, Math.min(1, (p.getWorld().getGameTime() - last + 0.5) / delay));
    }

    @SuppressWarnings("deprecation") // isOnGround is the only check Spigot has; vanilla uses the same flag
    private static boolean critical(Player p, double charge) {
        return charge > 0.9 && p.getFallDistance() > 0 && !p.isOnGround() && !p.isClimbing() && !p.isInWater()
                && !p.hasPotionEffect(PotionEffectType.BLINDNESS) && !p.isInsideVehicle() && !p.isSprinting();
    }

    // ------------------------------------------------------------------ main

    /** Damage the victim takes (before HP), or 0 when a shield blocked it. */
    @SuppressWarnings("deprecation") // per-modifier damage: the only way to see a shield block on Spigot
    public boolean lastCritical() {
        return lastCritical;
    }

    public double compute(EntityDamageEvent e, LivingEntity victim) {
        lastCritical = false;
        if (pendingTick >= 0) return pendingTick;
        if (e.isApplicable(EntityDamageEvent.DamageModifier.BLOCKING)
                && -e.getDamage(EntityDamageEvent.DamageModifier.BLOCKING) >= e.getDamage(EntityDamageEvent.DamageModifier.BASE) - 1e-6) {
            return 0; // shield took it all
        }
        double vanilla = e.getDamage(EntityDamageEvent.DamageModifier.BASE);
        Entity damager = e instanceof EntityDamageByEntityEvent by ? by.getDamager() : null;
        Entity source = damager instanceof Projectile pr && pr.getShooter() instanceof Entity shooter ? shooter : damager;
        double damage;
        int attackerLevel;
        if (source instanceof Player attacker && pendingMagic >= 0) {
            attackerLevel = plugin.profiles().get(attacker).level();
            damage = pendingMagic * gapDealt(attackerLevel, victim); // a staff bolt: already rolled with spell power
        } else if (source instanceof Player attacker) {
            attackerLevel = plugin.profiles().get(attacker).level();
            damage = playerDamage(attacker, damager, e, vanilla) * gapDealt(attackerLevel, victim);
        } else if (source instanceof LivingEntity mob) {
            attackerLevel = Math.max(1, plugin.mobs().level(mob));
            damage = mobDamage(mob, vanilla, attackerLevel) * (victim instanceof Player p ? gapTaken(p, attackerLevel) : 1);
        } else {
            return environment(e, victim, vanilla);
        }
        if (e instanceof EntityDamageByEntityEvent by) damage *= plugin.statuses().hitFactor(victim, by);
        damage *= 1 - reduction(victim, attackerLevel);
        damage *= resistance(victim);
        return Math.max(0, damage);
    }

    // ------------------------------------------------------------------ level gap

    /** Share of a player's damage that counts against a mob above their level (combat.yml level-gap); 1 for everyone else. */
    public double gapDealt(int playerLevel, LivingEntity victim) {
        if (victim instanceof Player) return 1;
        double less = levelsAbove(plugin.mobs().level(victim), playerLevel) * cfg().getDouble("level-gap.dealt-less-percent", 5);
        return Math.min(1, Math.max(cfg().getDouble("level-gap.dealt-at-least-percent", 5), 100 - less) / 100.0);
    }

    /** What the hits of a mob above the player's level are multiplied by. */
    public double gapTaken(Player victim, int mobLevel) {
        double more = levelsAbove(mobLevel, plugin.profiles().get(victim).level()) * cfg().getDouble("level-gap.taken-more-percent", 5);
        return Math.max(1, Math.min(cfg().getDouble("level-gap.taken-at-most-percent", 200), 100 + more) / 100.0);
    }

    private int levelsAbove(int mobLevel, int playerLevel) {
        return Math.max(0, mobLevel - playerLevel - Math.max(0, cfg().getInt("level-gap.free-levels", 3)));
    }

    /** Fire, lava and the like (names: CAMPFIRE is newer than some servers). */
    public static boolean fire(EntityDamageEvent.DamageCause cause) {
        return FIRE.contains(cause.name());
    }

    private static final java.util.Set<String> FIRE = java.util.Set.of("FIRE", "FIRE_TICK", "LAVA", "HOT_FLOOR", "CAMPFIRE");

    /** Share of fire that hurts: less for Elites and Bosses (combat.yml fire-on-mobs), whose health it takes a share of. */
    public double fireShare(LivingEntity e) {
        return switch (plugin.mobs().standing(e)) {
            case NORMAL -> 1;
            case ELITE -> cfg().getDouble("fire-on-mobs.elite-percent", 33) / 100.0;
            case BOSS -> cfg().getDouble("fire-on-mobs.boss-percent", 10) / 100.0;
        };
    }

    private double environment(EntityDamageEvent e, LivingEntity victim, double vanilla) {
        if (!cfg().getBoolean("environment-percent-of-max-hp", true)) return vanilla * plugin.configs().main().getDouble("health.hp-per-vanilla-point", 5);
        double damage = vanilla * plugin.health().max(victim) / 20.0 * resistance(victim);
        if (!(victim instanceof Player) && fire(e.getCause())) {
            damage *= fireShare(victim) * (1 - reduction(victim, Math.max(1, plugin.mobs().level(victim))));
        }
        return damage;
    }

    /**
     * A magic hit (staff bolt) from a player: goes through the normal damage event (claims, PvP rules, knockback,
     * the hit flash) with this damage; armour blocks it like a physical hit.
     */
    public void magicHit(Player caster, LivingEntity target, double damage, ItemStack staff) {
        pendingMagic = damage;
        pendingStaff = staff;
        try {
            // no custom HP (e.g. a Pokemon): a vanilla-sized hit
            target.damage(plugin.health().tracks(target) ? 1 : Math.max(0.5, damage / 5.0), caster);
        } finally {
            pendingMagic = -1;
            pendingStaff = null;
        }
    }

    /** Whether the hit being applied right now is a bolt, burning or poison: started earlier, not swung now. */
    public boolean startedEarlier() {
        return pendingMagic >= 0 || pendingTick >= 0;
    }

    /** The weapon a player's hit was made with: the staff of a bolt or the item swung; null for sweeps, arrows, burning... */
    public ItemStack weapon(EntityDamageByEntityEvent e) {
        if (pendingTick >= 0 || !(e.getDamager() instanceof Player p)) return null;
        if (pendingMagic >= 0) return pendingStaff;
        ItemStack hand = p.getInventory().getItemInMainHand();
        // hitting with a staff itself is no spell
        return e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK && plugin.staffs().of(hand) == null ? hand : null;
    }

    /**
     * One tick of burning or poison: takes exactly this much HP (armour is the caller's business), without knockback or invulnerability. The tick that kills
     * is a real hit by {@code owner} (when online), so XP, money, drops and quests count.
     */
    public void overTime(Player owner, LivingEntity target, double damage) {
        if (damage <= 0) return;
        var health = plugin.health();
        boolean tracked = health.tracks(target);
        double hp = tracked ? health.hp(target) : target.getHealth();
        if (damage < hp) {
            if (tracked) {
                health.set(target, hp - damage);
                plugin.mobs().refreshName(target, hp - damage);
                plugin.indicators().show(target, -damage, false);
            } else {
                target.setHealth(hp - damage);
            }
            target.playHurtAnimation(0);
            return;
        }
        pendingTick = damage;
        try {
            target.setNoDamageTicks(0);
            double vanilla = tracked ? 1 : hp * 100; // untracked: vanilla armour must not save it
            if (owner == null) target.damage(vanilla);
            else target.damage(vanilla, owner);
        } finally {
            pendingTick = -1;
        }
    }

    // ------------------------------------------------------------------ attackers

    private double playerDamage(Player p, Entity damager, EntityDamageEvent e, double vanilla) {
        var stats = plugin.stats();
        if (damager == p) { // melee
            double charge = charge(p);
            boolean crit = critical(p, charge);
            lastCritical = crit;
            resetCharge(p);
            ItemStack hand = p.getInventory().getItemInMainHand();
            double dmg = roll(meleeRange(p, hand)) * (0.2 + charge * charge * 0.8);
            // forge rarity (not for a staff used as a club: that's fist damage)
            if (plugin.staffs().of(hand) == null) dmg *= plugin.forge().damageMultiplier(hand);
            if (crit) dmg *= cfg().getDouble("critical-multiplier", 1.5);
            if (hand.getType() == Material.MACE) dmg += maceBonus(p, vanilla, charge, crit);
            dmg *= 1 + stats.attackBonus(p);
            if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) dmg *= cfg().getDouble("sweep-percent", 25) / 100.0;
            return dmg;
        }
        if (damager instanceof Trident t) return roll(range("ranged.TRIDENT", 40, 55)) * plugin.forge().damageMultiplier(t.getItem());
        if (damager instanceof AbstractArrow arrow) {
            String weapon = arrow.getPersistentDataContainer().getOrDefault(shotWeapon, PersistentDataType.STRING, "BOW");
            double power = arrow.getPersistentDataContainer().getOrDefault(shotPower, PersistentDataType.DOUBLE, 1.0);
            int[] r = range("ranged." + weapon, 25, 40);
            double rarity = arrow.getPersistentDataContainer().getOrDefault(shotRarity, PersistentDataType.DOUBLE, 1.0);
            return roll(r) * power * rarity * (1 + stats.bowDamageBonus(p));
        }
        return vanilla * 5; // snowballs, eggs, potions...
    }

    /** Mace: its smash (falling) bonus stays, x5 like everything else. */
    private double maceBonus(Player p, double vanilla, double charge, boolean crit) {
        Attribute a = plugin.compat().attribute("attack_damage");
        AttributeInstance inst = a == null ? null : p.getAttribute(a);
        double plain = (inst == null ? 6 : inst.getValue()) * (0.2 + charge * charge * 0.8) * (crit ? 1.5 : 1);
        return Math.max(0, vanilla - plain) * 5;
    }

    private double mobDamage(LivingEntity mob, double vanilla, int level) {
        var c = cfg();
        double scale = c.getDouble("mob-damage-curve.damage-scale", 5) * plugin.mobs().damageMultiplier(level);
        return vanilla * scale * plugin.mobs().rankDamage(mob);
    }

    // ------------------------------------------------------------------ weapons

    /** Min-max of the item in hand (combat.yml weapons); unlisted items: vanilla attack damage x 5 +/- 20%. */
    public int[] meleeRange(Player p, ItemStack hand) {
        // a staff is no club: hitting with it deals fist damage
        String key = hand == null || hand.getType().isAir() || plugin.staffs().of(hand) != null ? "HAND" : plugin.gear().statsName(hand);
        if (cfg().isList("weapons." + key)) return range("weapons." + key, 4, 6);
        if (!plugin.compat().key(hand.getType()).startsWith("minecraft:") || plugin.items().of(hand) != null) {
            Attribute a = plugin.compat().attribute("attack_damage");
            AttributeInstance inst = a == null ? null : p.getAttribute(a);
            double base = inst == null ? 1 : inst.getValue() / (1 + plugin.stats().attackBonus(p));
            double avg = Math.max(1, base * 5);
            return new int[]{(int) Math.round(avg * 0.8), (int) Math.round(avg * 1.2)};
        }
        return range("other-item", 4, 6);
    }

    private int[] range(String path, int defMin, int defMax) {
        List<Integer> l = cfg().getIntegerList(path);
        if (l.size() < 2) return new int[]{defMin, defMax};
        return new int[]{Math.min(l.get(0), l.get(1)), Math.max(l.get(0), l.get(1))};
    }

    private static int roll(int[] r) {
        return r[0] + ThreadLocalRandom.current().nextInt(r[1] - r[0] + 1);
    }

    // ------------------------------------------------------------------ defence

    /** Armour points of the worn pieces (combat.yml armor), +class bonus for players. */
    private double defense(LivingEntity e) {
        EntityEquipment eq = e.getEquipment();
        if (eq == null) return 0;
        double d = 0;
        for (ItemStack it : eq.getArmorContents()) {
            if (it != null && !it.getType().isAir()) d += cfg().getDouble("armor." + plugin.gear().statsName(it), 0) * plugin.forge().armorMultiplier(it);
        }
        if (e instanceof Player p) d *= 1 + plugin.stats().armorBonus(p);
        return d;
    }

    /**
     * Share of a hit that armour stops. Worn pieces are hyperbolic: D / (D + K), K grows with the attacker's level. A
     * mob's own armour (mobs.yml armor-levels) is a layer of its own that stops the same share from everyone.
     */
    public double reduction(LivingEntity victim, int attackerLevel) {
        double d = defense(victim);
        double k = cfg().getDouble("defense.base-k", 100) + cfg().getDouble("defense.k-per-level", 8) * (attackerLevel - 1);
        double worn = d <= 0 ? 0 : d / (d + Math.max(1, k));
        return 1 - (1 - worn) * (1 - plugin.mobs().armor(victim) / 100.0);
    }

    /** Resistance potion: -20% per level, like vanilla. */
    private static double resistance(LivingEntity victim) {
        PotionEffect r = victim.getPotionEffect(PotionEffectType.RESISTANCE);
        return r == null ? 1 : Math.max(0, 1 - 0.2 * (r.getAmplifier() + 1));
    }
}
