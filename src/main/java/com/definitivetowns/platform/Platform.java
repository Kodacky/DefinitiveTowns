package com.definitivetowns.platform;

public enum Platform {
    /** Spigot / Paper / any plain Bukkit implementation. */
    BUKKIT(false),
    /** Arclight or another Forge/NeoForge/Fabric + Bukkit hybrid. Enables mod scanning. */
    ARCLIGHT(true);

    private final boolean modded;

    Platform(boolean modded) {
        this.modded = modded;
    }

    public boolean isModded() {
        return modded;
    }
}
