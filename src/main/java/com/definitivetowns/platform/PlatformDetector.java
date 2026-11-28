package com.definitivetowns.platform;

import org.bukkit.Bukkit;

import java.util.Locale;
import java.util.logging.Logger;

public final class PlatformDetector {
    private static final String[] HYBRID_CLASSES = {
            "io.izzel.arclight.api.Arclight",
            "io.izzel.arclight.common.mod.ArclightMod",
            "net.minecraftforge.fml.loading.FMLLoader",
            "net.neoforged.fml.loading.FMLLoader",
            "net.fabricmc.loader.api.FabricLoader"
    };
    private static final String[] HYBRID_NAMES = {"arclight", "mohist", "magma", "ketting", "youer", "banner", "cardboard"};

    private PlatformDetector() {
    }

    /** @param mode value of config.yml {@code platform.mode}: AUTO, BUKKIT or ARCLIGHT */
    public static Platform detect(String mode, Logger log) {
        String m = mode == null ? "AUTO" : mode.trim().toUpperCase(Locale.ROOT);
        Platform result = switch (m) {
            case "BUKKIT" -> Platform.BUKKIT;
            case "ARCLIGHT", "MODDED", "HYBRID" -> Platform.ARCLIGHT;
            default -> isHybrid() ? Platform.ARCLIGHT : Platform.BUKKIT;
        };
        log.info("Platform: " + result + " (mode " + m + ", server " + Bukkit.getName() + " " + Bukkit.getVersion() + ")");
        return result;
    }

    public static boolean isHybrid() {
        for (String cls : HYBRID_CLASSES) {
            try {
                Class.forName(cls, false, PlatformDetector.class.getClassLoader());
                return true;
            } catch (Throwable ignored) {
                // not present
            }
        }
        String id = (Bukkit.getName() + " " + Bukkit.getVersion()).toLowerCase(Locale.ROOT);
        for (String n : HYBRID_NAMES) if (id.contains(n)) return true;
        return false;
    }
}
