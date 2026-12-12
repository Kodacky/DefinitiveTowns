package com.definitivetowns.gui;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Typing into a sign (search, prices, amounts). Plain Spigot can only open the sign editor for a real sign, so a
 * sign is placed for a moment in an air block at the player's feet (or head), only the player edits it, and it is
 * removed as soon as they press Done (or after config.yml sign-input.timeout-seconds). The first line is the answer;
 * the other lines show the question (messages.yml lists). Without free air it falls back to typing in chat.
 */
public final class SignInput implements Listener {
    private record Pending(Location at, Consumer<String> handler, long expires) {
    }

    private final DefinitiveTowns plugin;
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

    public SignInput(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    /**
     * Opens a sign for the player. {@code linesKey} = messages.yml list of up to 3 hint lines shown under the
     * typing line; {@code chatKey} = the chat question used when no sign can be placed.
     */
    public void ask(Player p, String linesKey, String chatKey, Consumer<String> handler, Object... pairs) {
        if (!plugin.configs().main().getBoolean("sign-input.enabled", true)) {
            plugin.prompts().ask(p, chatKey, handler, pairs);
            return;
        }
        Block spot = free(p);
        if (spot == null) {
            plugin.prompts().ask(p, chatKey, handler, pairs);
            return;
        }
        clear(p.getUniqueId());
        p.closeInventory();
        Material signType = plugin.compat().material(plugin.configs().main().getString("sign-input.sign", "OAK_SIGN"), Material.OAK_SIGN);
        spot.setType(signType, false);
        if (spot.getState() instanceof Sign sign) {
            List<String> hint = plugin.messages().list(linesKey, pairs);
            var side = sign.getSide(Side.FRONT);
            side.setLine(0, "");
            for (int i = 0; i < 3; i++) side.setLine(i + 1, i < hint.size() ? hint.get(i) : "");
            sign.setWaxed(false);
            sign.update(true, false);
        }
        long seconds = Math.max(10, plugin.configs().main().getLong("sign-input.timeout-seconds", 60));
        long expires = System.currentTimeMillis() + seconds * 1000;
        pending.put(p.getUniqueId(), new Pending(spot.getLocation(), handler, expires));
        UUID id = p.getUniqueId();
        // the client must have the sign before the editor opens
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            Pending pd = pending.get(id);
            if (pd == null || pd.expires() != expires || !p.isOnline()) return;
            if (pd.at().getBlock().getState() instanceof Sign sign) p.openSign(sign, Side.FRONT);
            else clear(id);
        }, 2L);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            Pending pd = pending.get(id);
            if (pd != null && pd.expires() == expires) clear(id);
        }, seconds * 20L);
    }

    /** An air block where the sign can stand for a moment: the player's feet, else head. */
    private static Block free(Player p) {
        Block feet = p.getLocation().getBlock();
        if (feet.getType().isAir()) return feet;
        Block head = feet.getRelative(0, 1, 0);
        return head.getType().isAir() ? head : null;
    }

    private void clear(UUID id) {
        Pending pd = pending.remove(id);
        if (pd != null && pd.at().getBlock().getState() instanceof Sign) pd.at().getBlock().setType(Material.AIR, false);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSign(SignChangeEvent e) {
        Pending pd = pending.get(e.getPlayer().getUniqueId());
        if (pd == null || !pd.at().getBlock().equals(e.getBlock())) return;
        e.setCancelled(true);
        String text = e.getLine(0) == null ? "" : e.getLine(0).trim();
        clear(e.getPlayer().getUniqueId());
        Player p = e.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (text.isEmpty() || text.equalsIgnoreCase(plugin.configs().main().getString("chat-input.cancel-word", "cancel"))) {
                plugin.messages().send(p, "chat-input.cancelled");
            } else {
                pd.handler().accept(text);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        clear(e.getPlayer().getUniqueId());
    }

    /** Plugin stopping: no sign may stay in the world. */
    public void clearAll() {
        for (UUID id : List.copyOf(pending.keySet())) clear(id);
    }
}
