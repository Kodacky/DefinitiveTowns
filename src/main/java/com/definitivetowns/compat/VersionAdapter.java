package com.definitivetowns.compat;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * The single place for API calls that changed between Minecraft versions.
 * Everything is looked up by registry key, so the same jar works on 1.21.1 (where attributes are
 * named "generic.max_health") and on 1.21.3+ (where they are named "max_health").
 * When upgrading to a newer Minecraft version, start here.
 */
public final class VersionAdapter {
    private final Logger logger;
    private final Map<String, Optional<Attribute>> attributes = new HashMap<>();

    public VersionAdapter(Logger logger) {
        this.logger = logger;
    }

    /** @param name attribute name without prefix, e.g. "max_health", "attack_damage", "movement_speed" */
    public Attribute attribute(String name) {
        String base = name.toLowerCase(Locale.ROOT)
                .replace("minecraft:", "").replace("generic.", "").replace("player.", "");
        return attributes.computeIfAbsent(base, n -> {
            for (String candidate : new String[]{n, "generic." + n, "player." + n}) {
                NamespacedKey key = NamespacedKey.fromString("minecraft:" + candidate);
                if (key == null) continue;
                Attribute a = Registry.ATTRIBUTE.get(key);
                if (a != null) return Optional.of(a);
            }
            logger.warning("Unknown attribute '" + name + "' on this server version.");
            return Optional.empty();
        }).orElse(null);
    }

    public Enchantment enchantment(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        NamespacedKey key = NamespacedKey.fromString(n.contains(":") ? n : "minecraft:" + n);
        return key == null ? null : Registry.ENCHANTMENT.get(key);
    }

    /** Accepts "DIAMOND_SWORD", "minecraft:diamond_sword" and modded keys like "create:wrench". */
    public Material material(String name) {
        if (name == null || name.isBlank()) return null;
        Material m = Material.matchMaterial(name.trim());
        if (m != null) return m;
        NamespacedKey key = NamespacedKey.fromString(name.trim().toLowerCase(Locale.ROOT));
        return key == null ? null : Registry.MATERIAL.get(key);
    }

    /**
     * A material spec: "OAK_LOG", "minecraft:oak_log", a modded key, or an item tag "#minecraft:logs_that_burn"
     * (every item in the tag, modded ones included). Empty when nothing matches.
     */
    public java.util.Set<Material> materials(String spec) {
        if (spec == null || spec.isBlank()) return java.util.Set.of();
        String s = spec.trim();
        if (s.startsWith("#")) {
            NamespacedKey key = NamespacedKey.fromString(s.substring(1).toLowerCase(Locale.ROOT));
            if (key == null) return java.util.Set.of();
            org.bukkit.Tag<Material> tag = org.bukkit.Bukkit.getTag(org.bukkit.Tag.REGISTRY_ITEMS, key, Material.class);
            return tag == null ? java.util.Set.of() : java.util.Set.copyOf(tag.getValues());
        }
        Material m = material(s);
        return m == null ? java.util.Set.of() : java.util.Set.of(m);
    }

    /**
     * Makes a tool of any look mine like {@code tool} (e.g. a golden pickaxe like a netherite one): vanilla's speed for
     * its material and the blocks it can harvest (item "tool" component, 1.20.5+).
     */
    public void mineLike(org.bukkit.inventory.meta.ItemMeta meta, Material tool) {
        String name = tool.name().toLowerCase(Locale.ROOT);
        int split = name.lastIndexOf('_');
        Float speed = split < 0 ? null : TOOL_SPEED.get(name.substring(0, split));
        if (speed == null) return;
        org.bukkit.Tag<Material> mines = blockTag("mineable/" + name.substring(split + 1));
        org.bukkit.Tag<Material> tooHard = blockTag("incorrect_for_" + name.substring(0, split) + "_tool");
        if (mines == null) return;
        var component = meta.getTool();
        component.setRules(java.util.List.of());
        component.setDefaultMiningSpeed(1);
        component.setDamagePerBlock(1);
        if (tooHard != null) component.addRule(tooHard, null, false);
        component.addRule(mines, speed, true);
        meta.setTool(component);
    }

    /** Vanilla mining speeds; the API doesn't tell them. */
    private static final Map<String, Float> TOOL_SPEED = Map.of("wooden", 2f, "stone", 4f, "iron", 6f, "golden", 12f, "diamond", 8f, "netherite", 9f);

    private static org.bukkit.Tag<Material> blockTag(String name) {
        return org.bukkit.Bukkit.getTag(org.bukkit.Tag.REGISTRY_BLOCKS, NamespacedKey.minecraft(name), Material.class);
    }

    /** Coloured dust particle: "DUST" since 1.20.5, "REDSTONE" before. */
    public org.bukkit.Particle dustParticle() {
        for (String n : new String[]{"DUST", "REDSTONE"}) {
            try {
                return org.bukkit.Particle.valueOf(n);
            } catch (IllegalArgumentException ignored) {
                // try the older name
            }
        }
        return null;
    }

    public Material material(String name, Material fallback) {
        Material m = material(name);
        return m == null ? fallback : m;
    }

    public EntityType entityType(String name) {
        if (name == null || name.isBlank()) return null;
        try {
            return EntityType.valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            NamespacedKey key = NamespacedKey.fromString(name.trim().toLowerCase(Locale.ROOT));
            return key == null ? null : Registry.ENTITY_TYPE.get(key);
        }
    }

    public String key(Material material) {
        try {
            return material.getKey().toString();
        } catch (Throwable t) {
            return material.name();
        }
    }

    public String key(EntityType type) {
        try {
            NamespacedKey k = type.getKey();
            return k == null ? type.name() : k.toString();
        } catch (Throwable t) {
            return type.name();
        }
    }

    /** True when the name (enum name, short key or namespaced key) refers to this material. ANY/empty matches all. */
    public boolean matches(String target, Material material) {
        if (target == null || target.isBlank() || target.equalsIgnoreCase("ANY")) return true;
        String k = key(material);
        return target.equalsIgnoreCase(material.name()) || target.equalsIgnoreCase(k)
                || ("minecraft:" + target).equalsIgnoreCase(k);
    }

    public boolean matches(String target, EntityType type) {
        if (target == null || target.isBlank() || target.equalsIgnoreCase("ANY")) return true;
        String k = key(type);
        return target.equalsIgnoreCase(type.name()) || target.equalsIgnoreCase(k)
                || ("minecraft:" + target).equalsIgnoreCase(k);
    }
}
