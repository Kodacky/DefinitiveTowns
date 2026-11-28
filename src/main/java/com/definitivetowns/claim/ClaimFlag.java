package com.definitivetowns.claim;

import org.bukkit.Material;

import java.util.Locale;

/** Per-claim toggles. Defaults come from config.yml {@code claims.default-flags}. */
public enum ClaimFlag {
    PVP(Material.IRON_SWORD),
    MOB_SPAWNING(Material.ZOMBIE_HEAD),
    EXPLOSIONS(Material.TNT),
    FIRE_SPREAD(Material.FLINT_AND_STEEL),
    PUBLIC_BUILD(Material.BRICKS),
    PUBLIC_CONTAINERS(Material.CHEST),
    PUBLIC_INTERACT(Material.OAK_DOOR);

    private final Material icon;

    ClaimFlag(Material icon) {
        this.icon = icon;
    }

    public Material icon() {
        return icon;
    }

    /** Key used in config files, e.g. "public-build". */
    public String configKey() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public static ClaimFlag parse(String s) {
        for (ClaimFlag f : values()) {
            if (f.name().equalsIgnoreCase(s) || f.configKey().equalsIgnoreCase(s)) return f;
        }
        return null;
    }
}
