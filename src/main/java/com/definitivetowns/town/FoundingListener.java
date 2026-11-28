package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Town name chat prompt and Town Manager egg placement. */
public final class FoundingListener implements Listener {
    private final DefinitiveTowns plugin;

    public FoundingListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @SuppressWarnings("deprecation") // AsyncPlayerChatEvent is the chat event available on plain Spigot
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        if (!plugin.founding().awaitingName(p.getUniqueId())) return;
        e.setCancelled(true);
        String text = e.getMessage();
        plugin.getServer().getScheduler().runTask(plugin, () -> plugin.founding().handleNameInput(p, text));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) {
        ItemStack item = e.getItem();
        if (!plugin.founding().isEgg(item)) return;
        // never let the vanilla spawn egg spawn anything
        e.setCancelled(true);
        e.setUseItemInHand(Event.Result.DENY);
        Block clicked = e.getClickedBlock();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || clicked == null || e.getHand() == null) return;
        Location loc = clicked.getRelative(e.getBlockFace()).getLocation().add(0.5, 0, 0.5);
        loc.setYaw(e.getPlayer().getLocation().getYaw() + 180f);
        loc.setPitch(0f);
        plugin.founding().placeEgg(e.getPlayer(), e.getHand(), item, loc).send(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        ItemStack item = e.getHand() == EquipmentSlot.OFF_HAND
                ? e.getPlayer().getInventory().getItemInOffHand()
                : e.getPlayer().getInventory().getItemInMainHand();
        if (plugin.founding().isEgg(item)) e.setCancelled(true); // spawn eggs make babies when used on mobs
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDispense(BlockDispenseEvent e) {
        if (plugin.founding().isEgg(e.getItem())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.founding().cancelPrompt(e.getPlayer().getUniqueId());
    }
}
