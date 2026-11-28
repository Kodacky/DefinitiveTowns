package com.definitivetowns.quest;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.PlayerFishEvent;

/** Feeds gameplay events into quest objectives. */
public final class QuestListener implements Listener {
    private final DefinitiveTowns plugin;

    public QuestListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer != null && !plugin.npcs().isNpc(e.getEntity())) {
            plugin.quests().progressEntity(killer, Quest.ObjectiveType.KILL_ENTITY, e.getEntityType(), 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        plugin.quests().progressMaterial(e.getPlayer(), Quest.ObjectiveType.BREAK_BLOCK, e.getBlock().getType(), 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        plugin.quests().progressMaterial(e.getPlayer(), Quest.ObjectiveType.PLACE_BLOCK, e.getBlock().getType(), 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH && e.getCaught() instanceof Item item) {
            plugin.quests().progressMaterial(e.getPlayer(), Quest.ObjectiveType.FISH, item.getItemStack().getType(), 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        if (e.getWhoClicked() instanceof Player p && e.getCurrentItem() != null) {
            plugin.quests().progressMaterial(p, Quest.ObjectiveType.CRAFT, e.getRecipe().getResult().getType(),
                    e.getRecipe().getResult().getAmount());
        }
    }
}
