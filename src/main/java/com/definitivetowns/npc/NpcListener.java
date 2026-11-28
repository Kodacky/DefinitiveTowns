package com.definitivetowns.npc;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class NpcListener implements Listener {
    private final DefinitiveTowns plugin;

    public NpcListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEntityEvent e) {
        String id = plugin.npcs().idOf(e.getRightClicked());
        if (id == null) return;
        e.setCancelled(true); // never open villager trades etc.
        if (e.getHand() != EquipmentSlot.HAND) return;
        NpcData npc = plugin.npcs().get(id);
        if (npc != null) plugin.npcs().open(e.getPlayer(), npc);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractAt(PlayerInteractAtEntityEvent e) {
        if (plugin.npcs().isNpc(e.getRightClicked())) e.setCancelled(true); // armour stands
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent e) {
        if (plugin.npcs().isNpc(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        var entities = new java.util.ArrayList<>(e.getEntities());
        // spawn on the next tick, never while the server is still adding the chunk's entities
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (e.getChunk().isLoaded()) plugin.npcs().handleChunk(e.getChunk(), entities);
        });
    }
}
