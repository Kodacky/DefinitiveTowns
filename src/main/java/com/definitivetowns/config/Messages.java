package com.definitivetowns.config;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Text;
import org.bukkit.command.CommandSender;

import java.util.List;

/** Reads messages.yml. Every player-facing text lives there. */
public final class Messages {
    private final DefinitiveTowns plugin;

    public Messages(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    /** Server copy first, then the jar's bundled default (so keys added in updates still work). */
    public String raw(String key) {
        // getString(key) without a fallback argument consults the bundled defaults; getString(key, x) would not
        String value = plugin.configs().messages().getString(key);
        return value != null ? value : "&cMissing message: " + key;
    }

    /** True when messages.yml (or the bundled default) has this key. */
    public boolean has(String key) {
        return plugin.configs().messages().contains(key);
    }

    public String get(String key, Object... pairs) {
        String prefix = plugin.configs().messages().getString("prefix");
        if (prefix == null) prefix = "";
        return Text.color(Text.replace(raw(key), pairs).replace("%prefix%", prefix));
    }

    public List<String> list(String key, Object... pairs) {
        return Text.color(Text.replace(plugin.configs().messages().getStringList(key), pairs));
    }

    public void send(CommandSender to, String key, Object... pairs) {
        String msg = get(key, pairs);
        if (!msg.isBlank()) to.sendMessage(msg);
    }
}
