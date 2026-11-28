package com.definitivetowns.hook;

import com.definitivetowns.DefinitiveTowns;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * PlaceholderAPI expansion: {@code %dtowns_<identifier>%}. Only loaded when PlaceholderAPI is installed;
 * always go through {@link #registerSafely(DefinitiveTowns)} so this class is never touched otherwise.
 */
public final class PapiExpansion extends PlaceholderExpansion {
    private final DefinitiveTowns plugin;

    private PapiExpansion(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public static boolean registerSafely(DefinitiveTowns plugin) {
        try {
            return new PapiExpansion(plugin).register();
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not register PlaceholderAPI expansion: " + t.getMessage());
            return false;
        }
    }

    @Override
    public String getIdentifier() {
        return "dtowns";
    }

    @Override
    public String getAuthor() {
        return "DefinitiveTowns";
    }

    @Override
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public List<String> getPlaceholders() {
        List<String> list = new ArrayList<>();
        for (String id : PlaceholderService.IDENTIFIERS) list.add("%dtowns_" + id + "%");
        return list;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        return plugin.placeholders().resolve(player, params);
    }
}
