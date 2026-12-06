package com.definitivetowns.player;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Text;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

/** Level and class in front of every chat message (config.yml chat-prefix, text: messages.yml chat.prefix). */
public final class ChatPrefixListener implements Listener {
    private final DefinitiveTowns plugin;

    public ChatPrefixListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @SuppressWarnings("deprecation") // AsyncPlayerChatEvent is the chat event available on plain Spigot
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent e) {
        if (!plugin.configs().main().getBoolean("chat-prefix.enabled", true)) return;
        var prof = plugin.profiles().get(e.getPlayer().getUniqueId());
        String prefix = Text.color(plugin.messages().raw("chat.prefix")
                .replace("%level%", String.valueOf(prof.level()))
                .replace("%class%", plugin.classes().displayName(e.getPlayer())));
        e.setFormat(prefix.replace("%", "%%") + e.getFormat());
    }
}
