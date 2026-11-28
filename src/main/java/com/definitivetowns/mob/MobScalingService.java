package com.definitivetowns.mob;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Text;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.persistence.PersistentDataType;

import java.util.concurrent.ThreadLocalRandom;

/** Mob levels that grow with distance from the world centre (default 0,0). Settings in mobs.yml. */
public final class MobScalingService {
    private final DefinitiveTowns plugin;

    public MobScalingService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private YamlConfiguration cfg() {
        return plugin.configs().mobs();
    }

    /** Base level for a location, before random variance. 0 when the world is not scaled. */
    public int levelAt(Location loc) {
        if (loc.getWorld() == null) return 0;
        YamlConfiguration c = cfg();
        String world = loc.getWorld().getName();
        if (!c.getStringList("worlds").isEmpty() && !c.getStringList("worlds").contains(world)) return 0;
        ConfigurationSection w = c.getConfigurationSection("world-overrides." + world);
        double cx = w != null ? w.getDouble("center-x", 0) : c.getDouble("center-x", 0);
        double cz = w != null ? w.getDouble("center-z", 0) : c.getDouble("center-z", 0);
        double perLevel = w != null ? w.getDouble("blocks-per-level", c.getDouble("blocks-per-level", 200)) : c.getDouble("blocks-per-level", 200);
        int levelOffset = w != null ? w.getInt("level-offset", 0) : 0;
        double dist = Math.hypot(loc.getX() - cx, loc.getZ() - cz) - c.getDouble("safe-radius", 0);
        int level = 1 + levelOffset + (int) Math.floor(Math.max(0, dist) / Math.max(1, perLevel));
        return Math.max(1, Math.min(c.getInt("max-level", 100), level));
    }

    public boolean shouldScale(LivingEntity e) {
        if (e instanceof Player || plugin.npcs().isNpc(e) || e.getScoreboardTags().contains(com.definitivetowns.npc.NpcManager.NPC_TAG)) return false;
        YamlConfiguration c = cfg();
        String key = plugin.compat().key(e.getType());
        for (String ex : c.getStringList("excluded-types")) if (plugin.compat().matches(ex, e.getType())) return false;
        boolean modded = plugin.mods().isModded(e.getType());
        if (modded) return plugin.mods().integration("mob-scaling");
        if (c.getBoolean("hostile-only", true)) return e instanceof Enemy;
        return !key.isEmpty();
    }

    public void apply(LivingEntity e, int baseLevel) {
        YamlConfiguration c = cfg();
        int variance = c.getInt("level-variance", 2);
        int level = baseLevel + (variance > 0 ? ThreadLocalRandom.current().nextInt(-variance, variance + 1) : 0);
        level = Math.max(1, Math.min(c.getInt("max-level", 100), level));
        e.getPersistentDataContainer().set(plugin.keys().mobLevel, PersistentDataType.INTEGER, level);

        double healthBonus = (level - 1) * c.getDouble("health-per-level", 0.05);
        Attribute maxHealth = plugin.compat().attribute("max_health");
        AttributeInstance inst = maxHealth == null ? null : e.getAttribute(maxHealth);
        if (inst != null && healthBonus > 0) {
            for (AttributeModifier m : new java.util.ArrayList<>(inst.getModifiers())) {
                if (plugin.keys().mobHealth.equals(m.getKey())) inst.removeModifier(m);
            }
            inst.addModifier(new AttributeModifier(plugin.keys().mobHealth, healthBonus,
                    AttributeModifier.Operation.ADD_SCALAR, EquipmentSlotGroup.ANY));
            e.setHealth(inst.getValue());
        }
        if (c.getBoolean("name-tag.enabled", true)) {
            String name = Text.replace(c.getString("name-tag.format", "&7[Lv.%level%] &f%name%"),
                    "level", level, "name", Text.pretty(e.getType().name()));
            e.setCustomName(Text.color(name));
            e.setCustomNameVisible(c.getBoolean("name-tag.always-visible", false));
            e.setRemoveWhenFarAway(true);
        }
    }

    /** Stored level of a mob, 0 if unscaled. Works with projectile shooters via {@link #levelOfDamager}. */
    public int level(Entity e) {
        Integer l = e.getPersistentDataContainer().get(plugin.keys().mobLevel, PersistentDataType.INTEGER);
        return l == null ? 0 : l;
    }

    public int levelOfDamager(Entity damager) {
        if (damager instanceof org.bukkit.entity.Projectile p && p.getShooter() instanceof Entity shooter) return level(shooter);
        return level(damager);
    }

    public double damageMultiplier(int level) {
        return 1 + Math.max(0, level - 1) * cfg().getDouble("damage-per-level", 0.03);
    }

    public double xpReward(int level) {
        return cfg().getDouble("rewards.xp-base", 5) + level * cfg().getDouble("rewards.xp-per-level", 1.5);
    }

    public double moneyReward(int level) {
        return cfg().getDouble("rewards.money-base", 0) + level * cfg().getDouble("rewards.money-per-level", 0);
    }
}
