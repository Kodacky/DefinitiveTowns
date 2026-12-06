package com.definitivetowns.magic;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Right-click with a staff casts its bolt. Holding right-click sends a click every few ticks, so the staff keeps
 * firing at its own speed. Right-clicking a door, chest or other usable block uses the block instead (sneak to
 * cast anyway).
 */
public final class StaffListener implements Listener {
    private final DefinitiveTowns plugin;

    public StaffListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        var staff = plugin.staffs().of(e.getItem());
        if (staff == null) return;
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null
                && e.getClickedBlock().getType().isInteractable() && !e.getPlayer().isSneaking()) return;
        e.setUseItemInHand(Event.Result.DENY);
        plugin.staffs().cast(e.getPlayer(), staff);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.staffs().forget(e.getPlayer().getUniqueId());
    }
}
