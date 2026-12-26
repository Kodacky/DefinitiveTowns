package com.definitivetowns.player;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.util.Result;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Turns stat points into gameplay values (levels.yml stats):
 * <ul>
 *   <li>Strength: +10 HP (custom health) and +10% attack damage per point</li>
 *   <li>Intelligence: +10 mana pool and +10% spell power per point</li>
 *   <li>Agility: +5% movement speed and +0.25% dodge chance per point</li>
 *   <li>Health regen: +0.25 HP / s per point; Mana regen: +0.5 mana / s per point</li>
 * </ul>
 * Attack damage and speed are attribute modifiers (scaled); HP is added to the custom health pool, so the
 * hearts never grow - they show the share of HP left.
 */
public final class StatService {
    private final DefinitiveTowns plugin;
    private final Map<UUID, String> applied = new HashMap<>();

    public StatService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private double cfg(Stat stat, String key, double def) {
        return plugin.configs().levels().getDouble("stats." + stat.key() + "." + key, def);
    }

    public int maxPoints(Stat stat) {
        return (int) cfg(stat, "max", 100);
    }

    /** Allocated points plus bonuses from equipped custom items and the visit boost of a town. */
    public int effective(Player p, Stat stat) {
        if (!plugin.isEnabled(Feature.LEVELS)) return 0;
        return plugin.profiles().get(p).stat(stat) + bonusPoints(p, stat);
    }

    /** Points on top of the allocated ones: equipped custom items and the visit boost of a town (laws.yml). */
    public int bonusPoints(Player p, Stat stat) {
        return itemBonus(p, stat) + plugin.visitBoosts().of(p).points(stat);
    }

    private int itemBonus(Player p, Stat stat) {
        if (!plugin.isEnabled(Feature.CUSTOM_ITEMS)) return 0;
        int bonus = 0;
        PlayerInventory inv = p.getInventory();
        for (ItemStack armor : inv.getArmorContents()) bonus += plugin.items().statBonus(armor, stat);
        bonus += plugin.items().statBonus(inv.getItemInMainHand(), stat);
        bonus += plugin.items().statBonus(inv.getItemInOffHand(), stat);
        return bonus;
    }

    private double cls(Player p, String key) {
        return plugin.classes().bonus(p, key);
    }

    /** Max HP of a player: (base + Strength + class flat HP + visit boost) x (1 + class HP %). */
    public double maxHealth(Player p) {
        double base = plugin.configs().main().getDouble("health.player-base-hp", 100) + bonusHealth(p) + cls(p, "hp-flat")
                + plugin.visitBoosts().of(p).health();
        return Math.max(1, base * (1 + cls(p, "hp-percent") / 100.0));
    }

    /** Extra HP from Strength (custom health points). */
    public double bonusHealth(Player p) { return effective(p, Stat.STRENGTH) * cfg(Stat.STRENGTH, "hp-per-point", 10); }

    /** Attack damage % per Strength point (levels.yml attack-damage-percent; older files: attack-percent-per-point). */
    public double attackPercentPerPoint() {
        return cfg(Stat.STRENGTH, "attack-damage-percent", cfg(Stat.STRENGTH, "attack-percent-per-point", 10));
    }

    /** Spell power % per Intelligence point (levels.yml spell-damage-percent). */
    public double spellPercentPerPoint() {
        return cfg(Stat.INTELLIGENCE, "spell-damage-percent", cfg(Stat.INTELLIGENCE, "spell-power-percent-per-point", 10));
    }

    /** A stats.<stat> value of levels.yml for menus. */
    public double setting(Stat stat, String key, double fallback) {
        return cfg(stat, key, fallback);
    }

    /** Extra attack damage from Strength as a share (0.375 = +37.5%). */
    public double attackBonus(Player p) {
        return (effective(p, Stat.STRENGTH) * attackPercentPerPoint() + cls(p, "attack-percent")) / 100.0;
    }

    /** Extra movement speed from Agility as a share (0.25 = +25%). */
    public double speedBonus(Player p) {
        return Math.min(cfg(Stat.AGILITY, "max-speed-percent", 100) / 100.0,
                effective(p, Stat.AGILITY) * cfg(Stat.AGILITY, "speed-percent-per-point", 5) / 100.0) + cls(p, "speed-percent") / 100.0;
    }

    /** Dodge chance in percent (0-100). */
    public double dodgeChance(Player p) {
        return Math.min(cfg(Stat.AGILITY, "max-dodge", 40), effective(p, Stat.AGILITY) * cfg(Stat.AGILITY, "dodge-per-point", 0.25) + cls(p, "dodge-percent"));
    }

    public double maxMana(Player p) {
        return (plugin.configs().levels().getDouble("mana.base", 100)
                + effective(p, Stat.INTELLIGENCE) * cfg(Stat.INTELLIGENCE, "mana-pool-per-point", 10)
                + plugin.visitBoosts().of(p).mana()) * (1 + cls(p, "mana-pool-percent") / 100.0);
    }

    /** Multiplier for spell / magic damage (API for future magic content): 1.375 = +37.5%. */
    public double magicDamageMultiplier(Player p) {
        return 1 + (effective(p, Stat.INTELLIGENCE) * spellPercentPerPoint() + cls(p, "spell-power-percent")) / 100.0;
    }

    /** HP per second (custom health points). */
    public double healthRegen(Player p) {
        return (cfg(Stat.HEALTH_REGEN, "base", 0) + effective(p, Stat.HEALTH_REGEN) * cfg(Stat.HEALTH_REGEN, "hp-per-second-per-point", 0.25))
                * (1 + (cls(p, "health-regen-percent") + plugin.visitBoosts().of(p).regenPercent()) / 100.0);
    }

    /** Mana per second. */
    public double manaRegen(Player p) {
        return (cfg(Stat.MANA_REGEN, "base", 1) + effective(p, Stat.MANA_REGEN) * cfg(Stat.MANA_REGEN, "mana-per-second-per-point", 0.5))
                * (1 + (cls(p, "mana-regen-percent") + plugin.visitBoosts().of(p).regenPercent()) / 100.0);
    }

    /** Class extras (share, 0.5 = +50%). */
    public double armorBonus(Player p) { return cls(p, "armor-percent") / 100.0; }
    public double miningSpeedBonus(Player p) { return cls(p, "mining-speed-percent") / 100.0; }
    public double bowDamageBonus(Player p) { return cls(p, "bow-damage-percent") / 100.0; }
    /** Share sooner a bow reaches full power (0.25 = -25% reload time). */
    public double bowDrawBonus(Player p) { return Math.min(0.9, cls(p, "bow-draw-percent") / 100.0); }
    public double luckBonus(Player p) { return cls(p, "luck-percent") / 100.0; }
    public double summonPowerBonus(Player p) { return cls(p, "summon-power-percent") / 100.0; }

    /** Armour value (attribute, armour items and class bonus included). */
    public double armor(Player p) {
        var a = plugin.compat().attribute("armor");
        var inst = a == null ? null : p.getAttribute(a);
        return inst == null ? 0 : inst.getValue();
    }

    /** Re-applies attribute modifiers when values changed (or always, when forced). */
    public void apply(Player p, boolean force) {
        // with custom health the HP goes to the custom pool: the hearts stay at 10 and show the share left
        boolean custom = plugin.health().tracks(p);
        double health = custom ? 0 : (bonusHealth(p) + plugin.visitBoosts().of(p).health()) / Math.max(0.0001, plugin.configs().main().getDouble("health.hp-per-vanilla-point", 5));
        double damage = attackBonus(p);
        double speed = speedBonus(p);
        double armor = armorBonus(p);
        double mining = miningSpeedBonus(p);
        String sig = health + ";" + damage + ";" + speed + ";" + armor + ";" + mining;
        if (!force && sig.equals(applied.get(p.getUniqueId()))) return;
        applied.put(p.getUniqueId(), sig);
        setModifier(p, "max_health", plugin.keys().statHealth, health, AttributeModifier.Operation.ADD_NUMBER);
        setModifier(p, "attack_damage", plugin.keys().statDamage, damage, AttributeModifier.Operation.ADD_SCALAR);
        setModifier(p, "movement_speed", plugin.keys().statSpeed, speed, AttributeModifier.Operation.ADD_SCALAR);
        setModifier(p, "armor", plugin.keys().key("class_armor"), armor, AttributeModifier.Operation.ADD_SCALAR);
        setModifier(p, "block_break_speed", plugin.keys().key("class_mining_speed"), mining, AttributeModifier.Operation.ADD_SCALAR);
        Attribute maxHealth = plugin.compat().attribute("max_health");
        AttributeInstance inst = maxHealth == null ? null : p.getAttribute(maxHealth);
        if (inst != null && p.getHealth() > inst.getValue()) p.setHealth(inst.getValue());
    }

    public void forget(UUID uuid) {
        applied.remove(uuid);
    }

    private void setModifier(Player p, String attributeName, NamespacedKey key, double amount, AttributeModifier.Operation op) {
        Attribute attribute = plugin.compat().attribute(attributeName);
        if (attribute == null) return;
        AttributeInstance inst = p.getAttribute(attribute);
        if (inst == null) return;
        for (AttributeModifier m : new ArrayList<>(inst.getModifiers())) {
            if (key.equals(m.getKey())) inst.removeModifier(m);
        }
        if (amount != 0) inst.addModifier(new AttributeModifier(key, amount, op, EquipmentSlotGroup.ANY));
    }

    public Result allocate(Player p, Stat stat, int points) {
        if (!plugin.isEnabled(Feature.LEVELS)) return Result.fail("module-disabled");
        PlayerProfile profile = plugin.profiles().get(p);
        if (points <= 0) return Result.fail("invalid-amount");
        if (profile.unspentPoints() < points) return Result.fail("stats.not-enough-points", "points", profile.unspentPoints());
        if (profile.stat(stat) + points > maxPoints(stat)) return Result.fail("stats.max-reached", "max", maxPoints(stat));
        profile.setUnspentPoints(profile.unspentPoints() - points);
        profile.setStat(stat, profile.stat(stat) + points);
        apply(p, true);
        return Result.ok("stats.allocated", "stat", stat.key(), "points", points, "value", profile.stat(stat));
    }
}
