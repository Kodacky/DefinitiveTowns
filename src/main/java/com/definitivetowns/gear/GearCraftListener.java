package com.definitivetowns.gear;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Text;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

/** Crafting elemental gear: only from a forged item, which is turned into it with everything it has. */
public final class GearCraftListener implements Listener {
    private final DefinitiveTowns plugin;

    public GearCraftListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    /** The recipes are in everyone's recipe book. */
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        e.getPlayer().discoverRecipes(plugin.gear().recipeKeys());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepare(PrepareItemCraftEvent e) {
        var gear = plugin.gear();
        var def = gear.byRecipe(e.getRecipe());
        if (def == null) return;
        ItemStack result = null;
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (!gear.fits(def, it)) continue;
            if (gear.rareEnough(it)) result = gear.make(def, it);
            else if (e.getView().getPlayer() instanceof Player p) {
                Text.actionBar(p, plugin.messages().get("elemental-gear.needs-rarity", "rarity", gear.rarityName(gear.minRarity())));
            }
            break;
        }
        e.getInventory().setResult(result);
    }

    /** The crafter block can't check the item. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent e) {
        if (plugin.gear().byRecipe(e.getRecipe()) != null) e.setCancelled(true);
    }

    /** A diamond look is no diamond: a smithing table would turn it into netherite and break its numbers. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onSmith(PrepareSmithingEvent e) {
        for (ItemStack it : e.getInventory().getStorageContents()) {
            if (it != null && plugin.gear().disguised(it)) {
                e.setResult(null);
                return;
            }
        }
    }
}
