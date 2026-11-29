package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Map;

/** Takes requirement items / money from a player. */
public final class MaterialDelivery {
    /** Material rows a delivery GUI can show (the last row holds the buttons). */
    public static final int MAX_ROWS = 5;

    private MaterialDelivery() {
    }

    public static boolean plain(ItemStack it, Material m) {
        return it != null && it.getType() == m && it.isSimilar(new ItemStack(m));
    }

    /**
     * Removes up to {@code max} items the requirement accepts from the storage slots ({@code onlySlot} >= 0:
     * only that slot). Adds what was taken per material to {@code taken} (for refunds). Returns the total.
     */
    public static int take(Player player, MaterialRequirement req, int max, int onlySlot, Map<String, Integer> taken) {
        PlayerInventory inv = player.getInventory();
        int left = max;
        for (int slot = 0; slot < 36 && left > 0; slot++) {
            if (onlySlot >= 0 && slot != onlySlot) continue;
            ItemStack it = inv.getItem(slot);
            if (!req.accepts(it)) continue;
            int use = Math.min(left, it.getAmount());
            left -= use;
            if (taken != null) taken.merge(it.getType().name(), use, Integer::sum);
            if (use >= it.getAmount()) inv.setItem(slot, null);
            else {
                it.setAmount(it.getAmount() - use);
                inv.setItem(slot, it);
            }
        }
        return max - left;
    }

    /** Withdraws up to {@code max} whole money units the player can afford. Returns the amount taken. */
    public static int takeMoney(DefinitiveTowns plugin, Player player, int max) {
        if (!plugin.economy().available()) return 0;
        int amount = (int) Math.min(max, Math.floor(plugin.economy().balance(player)));
        if (amount <= 0) return 0;
        return plugin.economy().withdraw(player, amount) ? amount : 0;
    }
}
