package com.definitivetowns.player;

import org.bukkit.Material;

import java.util.Locale;

/** Upgradeable player stats. Values per point are configured in levels.yml {@code stats.<key>}. */
public enum Stat {
    /** Max HP + melee damage. */
    STRENGTH(Material.IRON_SWORD),
    /** Max mana + magic damage. */
    INTELLIGENCE(Material.ENCHANTED_BOOK),
    /** Movement speed + dodge chance. */
    AGILITY(Material.FEATHER),
    HEALTH_REGEN(Material.GOLDEN_APPLE),
    MANA_REGEN(Material.LAPIS_LAZULI);

    private final Material icon;

    Stat(Material icon) {
        this.icon = icon;
    }

    public Material icon() {
        return icon;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public static Stat parse(String s) {
        for (Stat st : values()) if (st.name().equalsIgnoreCase(s) || st.key().equalsIgnoreCase(s)) return st;
        return null;
    }
}
