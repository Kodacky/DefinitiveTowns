package com.definitivetowns.mods;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.EntityType;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Mod support. On a modded (Arclight) server it scans the mods folder and the Bukkit registries for
 * non-vanilla items and entities, so other modules (market, mob scaling, custom items, quests) can use them
 * automatically. Configure under config.yml {@code mod-support}.
 */
public final class ModRegistry {
    private final DefinitiveTowns plugin;
    private final Map<String, ModInfo> mods = new LinkedHashMap<>();
    private final Set<Material> moddedMaterials = new HashSet<>();
    private final Set<EntityType> moddedEntities = new HashSet<>();

    public ModRegistry(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public void scan() {
        mods.clear();
        moddedMaterials.clear();
        moddedEntities.clear();
        var cfg = plugin.configs().main();
        if (!plugin.platform().isModded() && !cfg.getBoolean("mod-support.scan-on-bukkit", false)) {
            plugin.getLogger().info("Mod support: plain Bukkit platform, mod scan skipped.");
            return;
        }
        if (!cfg.getBoolean("mod-support.auto-scan", true)) return;
        Set<String> blacklist = new HashSet<>();
        for (String b : cfg.getStringList("mod-support.blacklist")) blacklist.add(b.toLowerCase(Locale.ROOT));

        if (cfg.getBoolean("mod-support.scan-mods-folder", true)) {
            File folder = new File(plugin.getServer().getWorldContainer(), cfg.getString("mod-support.mods-folder", "mods"));
            if (folder.isDirectory()) {
                for (ModInfo info : ModScanner.scanFolder(folder, plugin.getLogger())) {
                    if (!blacklist.contains(info.id().toLowerCase(Locale.ROOT))) mods.put(info.id(), info);
                }
            }
        }
        if (cfg.getBoolean("mod-support.scan-registries", true)) {
            for (Material m : Material.values()) {
                if (isLegacy(m)) continue;
                String ns = namespace(m);
                if (ns != null && !ns.equals(NamespacedKey.MINECRAFT) && !blacklist.contains(ns)) {
                    moddedMaterials.add(m);
                    mods.putIfAbsent(ns, new ModInfo(ns, ns, "?", "unknown", "registry"));
                }
            }
            for (EntityType t : EntityType.values()) {
                String ns = namespace(t);
                if (ns != null && !ns.equals(NamespacedKey.MINECRAFT) && !blacklist.contains(ns)) {
                    moddedEntities.add(t);
                    mods.putIfAbsent(ns, new ModInfo(ns, ns, "?", "unknown", "registry"));
                }
            }
        }
        plugin.getLogger().info("Mod support: " + mods.size() + " mods, " + moddedMaterials.size()
                + " modded items, " + moddedEntities.size() + " modded entities registered.");
    }

    @SuppressWarnings("deprecation")
    private static boolean isLegacy(Material m) {
        try {
            return m.isLegacy();
        } catch (Throwable t) {
            return false;
        }
    }

    private static String namespace(Material m) {
        try {
            return m.getKey().getNamespace();
        } catch (Throwable t) {
            return null;
        }
    }

    private static String namespace(EntityType t) {
        try {
            NamespacedKey k = t.getKey();
            return k == null ? null : k.getNamespace();
        } catch (Throwable e) {
            return null;
        }
    }

    /** Whether a module may use modded content: config.yml mod-support.integrations.&lt;module&gt;. */
    public boolean integration(String module) {
        return plugin.configs().main().getBoolean("mod-support.integrations." + module, true);
    }

    public boolean isModded(Material m) {
        return m != null && moddedMaterials.contains(m);
    }

    public boolean isModded(EntityType t) {
        return t != null && moddedEntities.contains(t);
    }

    public Collection<ModInfo> mods() {
        return Collections.unmodifiableCollection(mods.values());
    }

    public List<Material> moddedMaterials() {
        return new ArrayList<>(moddedMaterials);
    }

    public List<EntityType> moddedEntities() {
        return new ArrayList<>(moddedEntities);
    }
}
