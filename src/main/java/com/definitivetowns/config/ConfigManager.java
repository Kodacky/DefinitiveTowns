package com.definitivetowns.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads every configuration file. "Settings" files get the bundled jar copy as defaults, so
 * a missing key falls back to the shipped value. "Content" files (items, quests, tiers, town-npcs) do not,
 * so that deleting an entry really removes it.
 */
public final class ConfigManager {
    public static final String MAIN = "config.yml";
    public static final String MESSAGES = "messages.yml";
    public static final String LEVELS = "levels.yml";
    public static final String MOBS = "mobs.yml";
    public static final String ITEMS = "items.yml";
    public static final String QUESTS = "quests.yml";
    public static final String TIERS = "tiers.yml";
    public static final String TOWN_NPCS = "town-npcs.yml";
    public static final String VILLAGE_UPGRADES = "village-upgrades.yml";
    public static final String NPC_QUESTS = "npc-quests.yml";
    public static final String CROPS = "crops.yml";
    public static final String CLASSES = "classes.yml";
    public static final String COMBAT = "combat.yml";
    public static final String STAFFS = "staffs.yml";
    public static final String DROPS = "drops.yml";
    public static final String NPC_SHOP = "npc-shop.yml";
    public static final String FORGE = "forge.yml";
    public static final String GEMS = "gems.yml";
    public static final String FLEA_MARKET = "flea-market.yml";

    /**
     * Files whose missing values are filled from the bundled copy (so new settings and new values of the
     * shipped townsfolk / village upgrades reach servers that keep an older file).
     */
    private static final Set<String> SETTINGS = Set.of(MAIN, MESSAGES, LEVELS, MOBS, TOWN_NPCS, VILLAGE_UPGRADES, CROPS, CLASSES, COMBAT, STAFFS, NPC_SHOP, FORGE, DROPS, GEMS, FLEA_MARKET);
    private static final String[] ALL = {MAIN, MESSAGES, LEVELS, MOBS, ITEMS, QUESTS, TIERS, TOWN_NPCS, VILLAGE_UPGRADES, NPC_QUESTS, CROPS, CLASSES, COMBAT, STAFFS, DROPS, NPC_SHOP, FORGE, GEMS, FLEA_MARKET};

    private final JavaPlugin plugin;
    private final Map<String, YamlConfiguration> configs = new HashMap<>();

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        configs.clear();
        for (String name : ALL) {
            File file = new File(plugin.getDataFolder(), name);
            if (!file.exists()) plugin.saveResource(name, false);
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
            if (SETTINGS.contains(name)) {
                InputStream in = plugin.getResource(name);
                if (in != null) {
                    YamlConfiguration defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
                    cfg.setDefaults(defaults);
                    // Bukkit's getX(path, fallback) never looks at defaults, so a setting added in a newer
                    // version (missing from the server's file) would silently read the fallback. Fill every
                    // missing value from the bundled file in memory (the server's file is not rewritten).
                    for (String key : defaults.getKeys(true)) {
                        if (!defaults.isConfigurationSection(key) && !cfg.isSet(key)) cfg.set(key, defaults.get(key));
                    }
                    migrate(name, cfg, defaults);
                }
            }
            configs.put(name, cfg);
        }
    }

    /**
     * Bundled values that changed: file, path, the old bundled value. When a server's file still has exactly the
     * old value (nobody edited it), the new bundled value is used instead (in memory; the file is not rewritten).
     * Values a server owner changed themselves are never touched.
     */
    private static final Object[][] MIGRATIONS = {
            // 0.28.4 / 0.28.5: village menu - black pane bottom-left of the lectern (30), blue pane left of the minecart (39)
            {MAIN, "village-main-menu.accent.slots", List.of(1, 7, 9, 10, 13, 16, 17, 21, 23, 28, 30, 31, 34, 36, 41, 44, 46, 47, 51, 52)},
            {MAIN, "village-main-menu.accent.slots", List.of(1, 7, 9, 10, 13, 16, 17, 21, 23, 28, 31, 34, 36, 41, 44, 46, 47, 51, 52)},
            // 0.28.15: Village NPC menu - a second row of townsfolk (General, Armorer, Wizard)
            {MAIN, "village-npc-menu.rows", 3},
            {MAIN, "village-npc-menu.corner.slots", List.of(0, 8, 18, 26)},
            {MAIN, "village-npc-menu.accent.slots", List.of(1, 7, 9, 12, 14, 17, 19, 25)},
            {MAIN, "village-npc-menu.townsfolk", "[{npc=miner, slot=11, material=WOODEN_PICKAXE, price=250}, "
                    + "{npc=lumberjack, slot=13, material=WOODEN_AXE, price=250}, {npc=banker, slot=15, material=GOLD_BLOCK, price=250}]"},
    };

    private void migrate(String name, YamlConfiguration cfg, YamlConfiguration defaults) {
        for (Object[] m : MIGRATIONS) {
            if (!m[0].equals(name)) continue;
            String path = (String) m[1];
            Object current = cfg.isList(path) ? cfg.getList(path) : cfg.get(path);
            if (current != null && String.valueOf(current).equals(String.valueOf(m[2])) && defaults.contains(path)) {
                cfg.set(path, defaults.get(path));
            }
        }
    }

    public YamlConfiguration get(String name) {
        return configs.computeIfAbsent(name, n -> new YamlConfiguration());
    }

    public YamlConfiguration main() { return get(MAIN); }
    public YamlConfiguration messages() { return get(MESSAGES); }
    public YamlConfiguration levels() { return get(LEVELS); }
    public YamlConfiguration mobs() { return get(MOBS); }
    public YamlConfiguration items() { return get(ITEMS); }
    public YamlConfiguration quests() { return get(QUESTS); }
    public YamlConfiguration tiers() { return get(TIERS); }
}
