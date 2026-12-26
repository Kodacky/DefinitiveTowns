package com.definitivetowns;

/**
 * Every top-level functionality of the plugin. Each one can be switched on/off in
 * config.yml under {@code modules.<key>}. Changing a module requires a server restart.
 */
public enum Feature {
    TOWNS("towns"),
    TOWN_FOUNDING("town-founding"),
    TOWN_TIERS("town-tiers"),
    TOWN_UPGRADES("town-upgrades"),
    CHUNK_SHOP("chunk-shop"),
    PLOTS("plots"),
    PERSONAL_BANK("personal-bank"),
    DEATH_PENALTY("death-penalty"),
    CUSTOM_HEALTH("custom-health"),
    TIMED_CROPS("timed-crops"),
    MAGIC("magic"),
    FORGE("forge"),
    ELEMENTAL_GEAR("elemental-gear"),
    CLAIMS("claims"),
    TREASURY("treasury"),
    CASH("cash"),
    NPCS("npcs"),
    QUESTS("quests"),
    LEVELS("levels"),
    CUSTOM_ITEMS("custom-items"),
    MOB_SCALING("mob-scaling"),
    MOB_DROPS("mob-drops"),
    FLEA_MARKET("flea-market"),
    MOD_SUPPORT("mod-support"),
    PLACEHOLDERAPI("placeholderapi"),
    JOURNEYMAP("journeymap");

    private final String key;

    Feature(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
