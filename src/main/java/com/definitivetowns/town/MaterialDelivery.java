package com.definitivetowns.town;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/** Takes plain (unrenamed, non-custom) items out of a player's storage slots. */
public final class MaterialDelivery {
    /** Material rows a delivery GUI can show (the last row holds the buttons). */
    public static final int MAX_ROWS = 5;

    private MaterialDelivery() {
    }

    public static boolean plain(ItemStack it, Material m) {
        return it != null && it.getType() == m && it.isSimilar(new ItemStack(m));
    }

    /** Removes up to {@code max} items; {@code onlySlot} >= 0 limits it to that slot. Returns the amount removed. */
    public static int take(Player player, Material m, int max, int onlySlot) {
        PlayerInventory inv = player.getInventory();
        int left = max;
        for (int slot = 0; slot < 36 && left > 0; slot++) {
            if (onlySlot >= 0 && slot != onlySlot) continue;
            ItemStack it = inv.getItem(slot);
            if (!plain(it, m)) continue;
            int use = Math.min(left, it.getAmount());
            left -= use;
            if (use >= it.getAmount()) inv.setItem(slot, null);
            else {
                it.setAmount(it.getAmount() - use);
                inv.setItem(slot, it);
            }
        }
        return max - left;
    }
}
