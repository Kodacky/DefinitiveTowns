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
    public static final String LAWS = "laws.yml";
    public static final String ELEMENTAL_GEAR = "elemental-gear.yml";

    /**
     * Files whose missing values are filled from the bundled copy (so new settings and new values of the
     * shipped townsfolk / village upgrades reach servers that keep an older file).
     */
    private static final Set<String> SETTINGS = Set.of(MAIN, MESSAGES, LEVELS, MOBS, TOWN_NPCS, VILLAGE_UPGRADES, CROPS, CLASSES, COMBAT, STAFFS, NPC_SHOP, FORGE, DROPS, GEMS, FLEA_MARKET, LAWS, ELEMENTAL_GEAR);
    private static final String[] ALL = {MAIN, MESSAGES, LEVELS, MOBS, ITEMS, QUESTS, TIERS, TOWN_NPCS, VILLAGE_UPGRADES, NPC_QUESTS, CROPS, CLASSES, COMBAT, STAFFS, DROPS, NPC_SHOP, FORGE, GEMS, FLEA_MARKET, LAWS, ELEMENTAL_GEAR};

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
                        if (!defaults.isConfigurationSection(key) && !cfg.isSet(key) && !replaced(cfg, key)) cfg.set(key, defaults.get(key));
                    }
                    renameRoles(cfg);
                    migrate(name, cfg, defaults);
                }
            }
            configs.put(name, cfg);
        }
    }

    /** Whether the server's file has a plain value where the bundled one has a section ("diamond: 5" instead of one value per rarity). */
    private static boolean replaced(YamlConfiguration cfg, String key) {
        for (int dot = key.lastIndexOf('.'); dot > 0; dot = key.lastIndexOf('.', dot - 1)) {
            String parent = key.substring(0, dot);
            if (cfg.isSet(parent)) return !cfg.isConfigurationSection(parent);
        }
        return false;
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
            // 0.28.16: the Mayor's menu and the Laws, Agility 5% speed, the settings menu is called House Rules
            {MAIN, "town-main-menu.accent.slots",
                    "[1, 7, 9, 10, 13, 16, 17, 21, 23, 28, 31, 34, 36, 39, 41, 44, 46, 47, 51, 52]"},
            {MAIN, "town-main-menu.npcs.slot", 30},
            {MAIN, "town-main-menu.diplomacy.slot", 32},
            {MESSAGES, "help",
                    "[&8&m-------&r &6Definitive Towns &8- &eThe Adventurer's Guide &8&m-------, &e/%label% create ["
                            + "cancel] &7- found a village with a Mayor, &e/%label% menu &7- open the Village Management Menu,"
                            + " &e/%label% bank [deposit|withdraw <amount>|collect] &7- your personal account, &e/%label% town"
                            + " <create|invite|join|leave|kick|promote|demote|transfer|deposit|withdraw|info|list|bank|disband"
                            + ">, &e/%label% claim [menu|remove|trust|untrust|flag|list] &7- claim the land beneath your feet,"
                            + " &e/%label% plot <info|buy|sell <price> [size]|unsell> &7- plots of settlement land, &e/%label%"
                            + " chunkwand [buy|clear] &7- the Surveyor's Rod, &e/%label% upgrades &7- the old upgrade tree, &e"
                            + "/%label% stats [add <stat> [points]] &7- your level and powers, &e/%label% cash <withdraw|depos"
                            + "it|townwithdraw|towndeposit> &7- coin bills, &e/%label% market &7- the Flea Market, &e/%label% "
                            + "quests [group] &7- tasks from the quest board, &7Keepers of the realm: &e/%label% npc, item, ad"
                            + "min, mods, reload]"},
            {MESSAGES, "claim.flag-locked", "%prefix%&cThe realm's laws fix &e%flag%&c; it can't be changed."},
            {MESSAGES, "claim.unknown-flag", "%prefix%&cNo law named &e%flag% &cexists."},
            {MESSAGES, "founding.found-retry",
                    "%prefix%&cThe village can't be raised yet. Deal with the problem, then press the green button i"
                            + "n the Mayor again."},
            {MESSAGES, "village-upgrades.village-only",
                    "%prefix%&cCrop Growth was the Village's own blessing - a Town has no use for it."},
            {MESSAGES, "diplomacy.no-politics",
                    "%prefix%&cOnly a Town sends envoys - grow your village into a Town first."},
            {MESSAGES, "diplomacy.other-no-politics",
                    "%prefix%&e%town% &chas no envoys to receive yours - it is not a Town yet."},
            {MESSAGES, "gui.stats.stat-lore",
                    "[&7Points: &f%points%&7/&f%max% &8(+%bonus% from gear), &7Click +1, Shift-click +5]"},
            {MESSAGES, "gui.claim.flag-on", "[&aIn force, &7Click to change the law]"},
            {MESSAGES, "gui.claim.flag-off", "[&cNot in force, &7Click to change the law]"},
            {MESSAGES, "gui.town-menu.title", "&8%town%"},
            {MESSAGES, "gui.town-menu.sign-lore",
                    "[&7Welcome to the Town Management Menu., &7Using the options below, you can oversee, &7nearly e"
                            + "very aspect of your town, from, &7banking to diplomacy.]"},
            {MESSAGES, "gui.town-menu.diplomacy-name", "&cDiplomacy"},
            {MESSAGES, "gui.town-menu.diplomacy-locked-lore",
                    "[&7Peace, trade treaties and wars, &7with other towns., , &c&lLocked &8- needs an upgrade]"},
            {MESSAGES, "gui.settings-menu.title", "&8Laws of %town%"},
            {MESSAGES, "gui.settings-menu.sign-name", "&6&lLaws of %town%"},
            {MESSAGES, "gui.settings-menu.sign-lore",
                    "[&7A wise ruler writes wise laws., &7Decide who may fight, build and open, &7doors within your "
                            + "walls, guard your, &7homes against fire and blast, or give, &7your village a new name. And shou"
                            + "ld, &7all be lost, let it fade into legend.]"},
            {MESSAGES, "gui.settings-menu.hint-toggle", "&eClick to change this law"},
            {MESSAGES, "gui.settings-menu.hint-no-permission", "&7Only the leader and managers may change laws"},
            {LEVELS, "stats.agility.speed-percent-per-point", 1},
            // 0.28.19: townsfolk have their own upgrades instead of tiers
            {MAIN, "village-npc-menu.townsfolk",
                    "[{npc=miner, slot=11, material=WOODEN_PICKAXE, price=250}, {npc=lumberjack, slot=13, material=W"
                            + "OODEN_AXE, price=250}, {npc=banker, slot=15, material=GOLD_BLOCK, price=250}, {npc=general, slo"
                            + "t=20, material=NETHERITE_SWORD, price=250}, {npc=armorer, slot=22, material=NETHERITE_CHESTPLAT"
                            + "E, price=250}, {npc=wizard, slot=24, material=BREEZE_ROD, price=250}]"},
            {MESSAGES, "laws.counting_house.lore",
                    "[&7Your Banker may be trained again., &8» &fUnlocks the Banker upgrades]"},
            {MESSAGES, "town-npcs.no-permission-upgrade",
                    "%prefix%&cOnly the leader and managers may train the townsfolk."},
            {MESSAGES, "gui.town-menu.npcs-lore",
                    "[&7The folk who keep your town alive:, &7hire them, call them to their posts, &7and train them."
                            + ", , &eClick to manage your townsfolk]"},
            {MESSAGES, "gui.village-upgrades-menu.npcs-lore",
                    "[&7Train and equip the folk who serve, &7your village., , &eClick to view the townsfolk upgrade"
                            + "s]"},
            {MESSAGES, "gui.npc-upgrade-menu.title", "&8Training of %npc%"},
            {MESSAGES, "gui.npc-upgrade-menu.mastered", "&6✦ Fully trained"},
            {MESSAGES, "gui.npc-upgrade-menu.status-owned", "&a✔ Trained"},
            {MESSAGES, "gui.npc-upgrade-menu.status-buy", "&eClick to train"},
            {MESSAGES, "gui.npc-upgrade-menu.status-locked", "&7Train the tier before first"},
            {MESSAGES, "gui.npc-upgrade-menu.status-no-permission",
                    "&7Only the leader and managers may train townsfolk"},
            {MESSAGES, "gui.npc-upgrade-menu.locked-click",
                    "%prefix%&cTrain %npc% &cto Tier %tier% &cfirst - the tiers go in order."},
            {MESSAGES, "gui.class-menu.upgrades-name", "&b&lTraining"},
            {MESSAGES, "gui.class-menu.upgrades-lore",
                    "[&7Raise this townsfolk's rank and strength., &7Tier: &e%tier%&7/&e%max%, , &eClick to view the"
                            + " upgrades]"},
            {MESSAGES, "gui.npc-sell-menu.sign-bonus", "&aTier bonus: &f+%bonus%% &7on every price"},
            {MESSAGES, "gui.banker-menu.sign-lore",
                    "[&7\"Gold sleeps safest behind my counter., &7Deposit, withdraw, and should you prove, &7worthy,"
                            + " I'll have work for you too.\", , &7Tier: &e%tier%&7/&e%max%, &7Health: &c%health% ❤]"},
            {MESSAGES, "gui.banker-menu.upgrades-lore",
                    "[&7Raise the banker's rank and strength., &7Tier: &e%tier%&7/&e%max%, , &eClick to view the upg"
                            + "rades]"},
            {MESSAGES, "gui.banker-menu.upgrades-lore-locked",
                    "[&7Raise the banker's rank and strength., &7Tier: &e%tier%&7/&e%max%, , &c&lLocked &8- needs a "
                            + "law of your Town]"},
            {TOWN_NPCS, "npcs.banker.icon", "EMERALD"},
            {TOWN_NPCS, "npcs.banker.health", "[100000, 125000, 150000, 250000, 500000]"},
            // 0.28.21: the title names the leader
            {MESSAGES, "gui.town-menu.title", "&8Mayor of %town%"},
            // 0.28.23: burning and poison are told per second
            {MESSAGES, "elemental-gear.effects.burn", "[&6☄ &7Burns for &f%percent%% &7health, &7  %ticks% times, every &f%seconds%s]"},
            {MESSAGES, "elemental-gear.effects.poison",
                    "[&2☠ &7Poisons for &f%damage% &7damage &8(+ Strength), &7  %ticks% times, ignores armour]"},
            // 0.28.24: mobs have armour, fire goes through it and hurts frozen enemies more
            {MESSAGES, "elemental-gear.effects.burn",
                    "[&6☄ &7Burns for &f%percent%% &7health per second, &7  for &f%seconds% &7seconds]"},
            {MESSAGES, "elemental-gear.effects.freeze", "[&b❄ &f%chance%% &7chance to freeze, &7  the enemy for &f%seconds%s]"},
            {MESSAGES, "admin.mob-info",
                    "%prefix%&e%mob% &7Lv.&f%level% &7%rank% &8| &c❤ %health%/%max_health% &8| &7hits for &f%damage% &7before "
                            + "armour &8| &7its armour &f%defense% &8| &7your armour stops &f%taken%%"},
            // 0.28.25: the house rules say Allowed / Not allowed, burning is weaker
            {MESSAGES, "gui.settings-menu.state-on", "&aIn force"},
            {MESSAGES, "gui.settings-menu.state-off", "&cNot in force"},
            {MESSAGES, "gui.claim.flag-on", "[&aIn force, &7Click to change the rule]"},
            {MESSAGES, "gui.claim.flag-off", "[&cNot in force, &7Click to change the rule]"},
            {MESSAGES, "gui.settings-menu.flags.pvp.lore", "[&7When in force, blades may be drawn, &7and blood spilled within your walls.]"},
            {MESSAGES, "gui.settings-menu.flags.mob-spawning.lore", "[&7When in force, monsters may rise, &7and roam upon your land.]"},
            {MESSAGES, "gui.settings-menu.flags.fire-spread.lore", "[&7When in force, flames leap freely, &7from roof to roof.]"},
            {MESSAGES, "gui.settings-menu.flags.explosions.lore", "[&7When in force, TNT and creepers, &7may tear your land apart.]"},
            {MESSAGES, "gui.settings-menu.flags.public-build.lore", "[&7When in force, any traveller may, &7build and break on your land.]"},
            {MESSAGES, "gui.settings-menu.flags.public-interact.lore", "[&7When in force, strangers may use, &7your doors, buttons and levers.]"},
            {MESSAGES, "gui.settings-menu.flags.public-containers.lore", "[&7When in force, anyone may open, &7your chests and barrels.]"},
            {ELEMENTAL_GEAR, "effects.burn.percent.diamond.legendary", 3},
            {ELEMENTAL_GEAR, "effects.burn.percent.diamond.mythical", 7},
            {ELEMENTAL_GEAR, "effects.burn.percent.netherite.legendary", 5},
            {ELEMENTAL_GEAR, "effects.burn.percent.netherite.mythical", 10},
            // 0.28.26: the level gap
            {MESSAGES, "admin.mob-info",
                    "%prefix%&e%mob% &7Lv.&f%level% &7%rank% &8| &c❤ %health%/%max_health% &8| &7hits for &f%damage% &7before "
                            + "armour &8| &7its armour stops &f%stopped%% &8| &7your armour stops &f%taken%%"},
            // 0.28.27: the add menu of the Flea Market has a back arrow
            {MESSAGES, "gui.flea-market.add-item-lore",
                    "[&7You carry: &f%have%, &7Lowest offer: &6%best%, &7Highest buy order: &6%bid%, , &7Your price: &6%price%, "
                            + "&7Amount: &f%amount%, , &7Mode: &a&lSell Offer, &8Right-click anywhere: switch to Buy Order, , &eClick to go back]"},
            {MESSAGES, "gui.flea-market.add-buy-item-lore",
                    "[&7You carry: &f%have%, &7Lowest offer: &6%best%, &7Highest buy order: &6%bid%, , &7Your price: &6%price%, "
                            + "&7Amount: &f%amount%, , &7Mode: &6&lBuy Order, &8Right-click anywhere: switch to Sell Offer, , &eClick to go back]"},
    };

    /**
     * The Town Manager became the Mayor (0.28.16) and a settlement's assistants are its managers (0.28.25): older files,
     * edited texts included, follow in memory.
     */
    private static void renameRoles(YamlConfiguration cfg) {
        for (String key : cfg.getKeys(true)) {
            if (cfg.isString(key)) {
                cfg.set(key, renameRoles(cfg.getString(key)));
            } else if (cfg.isList(key)) {
                String all = String.valueOf(cfg.getList(key));
                if (!renameRoles(all).equals(all)) cfg.set(key, cfg.getStringList(key).stream().map(ConfigManager::renameRoles).toList());
            }
        }
    }

    private static String renameRoles(String text) {
        return text.replace("Town Manager", "Mayor").replace("managers (the leader and assistants)", "people (the leader and managers)")
                .replace("and assistants", "and managers");
    }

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
