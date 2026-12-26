package com.definitivetowns.util;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

/** All persistent-data / attribute-modifier keys used by the plugin. */
public final class Keys {
    public final NamespacedKey npcId;
    public final NamespacedKey cashValue;
    public final NamespacedKey cashSerial;
    public final NamespacedKey customItem;
    public final NamespacedKey mobLevel;
    public final NamespacedKey statHealth;
    public final NamespacedKey statDamage;
    public final NamespacedKey statSpeed;
    public final NamespacedKey mobHealth;
    public final NamespacedKey townEgg;
    public final NamespacedKey chunkWand;
    public final NamespacedKey npcEgg;
    public final NamespacedKey forgeItem;
    private final Plugin plugin;

    public Keys(Plugin plugin) {
        this.plugin = plugin;
        npcId = key("npc_id");
        cashValue = key("cash_value");
        cashSerial = key("cash_serial");
        customItem = key("custom_item");
        mobLevel = key("mob_level");
        statHealth = key("stat_strength_health");
        statDamage = key("stat_strength_damage");
        statSpeed = key("stat_agility_speed");
        mobHealth = key("mob_level_health");
        townEgg = key("town_egg");
        chunkWand = key("chunk_wand");
        npcEgg = key("npc_egg");
        forgeItem = key("forge_item");
    }

    public NamespacedKey key(String path) {
        return new NamespacedKey(plugin, path.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9._/-]", "_"));
    }
}
