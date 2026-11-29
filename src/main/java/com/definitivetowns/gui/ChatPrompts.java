package com.definitivetowns.gui;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * "Type it in chat" input for GUIs (e.g. a custom money amount). The next chat line of the player is
 * swallowed and handed to the callback on the main thread. Typing the cancel word (config.yml
 * {@code chat-input.cancel-word}) or waiting {@code chat-input.timeout-seconds} aborts.
 */
public final class ChatPrompts implements Listener {
    private record Prompt(long expires, Consumer<String> handler) {
    }

    private final DefinitiveTowns plugin;
    private final Map<UUID, Prompt> prompts = new ConcurrentHashMap<>();

    public ChatPrompts(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    /** Closes the GUI, sends the question (messages.yml key) and waits for the answer. */
    public void ask(Player player, String messageKey, Consumer<String> handler, Object... pairs) {
        long seconds = Math.max(5, plugin.configs().main().getLong("chat-input.timeout-seconds", 30));
        long expires = System.currentTimeMillis() + seconds * 1000L;
        prompts.put(player.getUniqueId(), new Prompt(expires, handler));
        player.closeInventory();
        Object[] all = new Object[pairs.length + 4];
        System.arraycopy(pairs, 0, all, 0, pairs.length);
        all[pairs.length] = "seconds";
        all[pairs.length + 1] = seconds;
        all[pairs.length + 2] = "cancel";
        all[pairs.length + 3] = cancelWord();
        plugin.messages().send(player, messageKey, all);
        UUID id = player.getUniqueId();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            Prompt p = prompts.get(id);
            if (p != null && p.expires() == expires) {
                prompts.remove(id);
                Player online = plugin.getServer().getPlayer(id);
                if (online != null) plugin.messages().send(online, "chat-input.expired");
            }
        }, seconds * 20L);
    }

    private String cancelWord() {
        return plugin.configs().main().getString("chat-input.cancel-word", "cancel");
    }

    @SuppressWarnings("deprecation") // AsyncPlayerChatEvent is the chat event available on plain Spigot
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Prompt p = prompts.get(e.getPlayer().getUniqueId());
        if (p == null || p.expires() < System.currentTimeMillis()) return;
        prompts.remove(e.getPlayer().getUniqueId());
        e.setCancelled(true);
        String text = e.getMessage().trim();
        Player player = e.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (text.equalsIgnoreCase(cancelWord())) plugin.messages().send(player, "chat-input.cancelled");
            else p.handler().accept(text);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        prompts.remove(e.getPlayer().getUniqueId());
    }

    /**
     * Reads a money amount typed by a player: "1500", "1,500", "1.500,50", "$2k", "1.5m". Returns -1 when invalid.
     */
    public static double parseMoney(String raw) {
        String s = raw.trim().toLowerCase(java.util.Locale.ROOT).replace("$", "").replace(" ", "").replace("_", "");
        double mult = 1;
        if (s.endsWith("k")) { mult = 1_000; s = s.substring(0, s.length() - 1); }
        else if (s.endsWith("m")) { mult = 1_000_000; s = s.substring(0, s.length() - 1); }
        if (s.contains(",") && s.contains(".")) {
            // the later separator is the decimal one
            if (s.lastIndexOf(',') > s.lastIndexOf('.')) s = s.replace(".", "").replace(',', '.');
            else s = s.replace(",", "");
        } else if (s.contains(",")) {
            s = s.matches("\\d{1,3}(,\\d{3})+") ? s.replace(",", "") : s.replace(',', '.');
        }
        try {
            double v = Double.parseDouble(s) * mult;
            return v > 0 && Double.isFinite(v) ? Math.floor(v * 100) / 100 : -1;
        } catch (NumberFormatException ex) {
            return -1;
        }
    }
}
