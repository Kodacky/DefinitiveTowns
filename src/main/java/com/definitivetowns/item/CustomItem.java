package com.definitivetowns.item;

import com.definitivetowns.player.Stat;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

/**
 * A custom armour piece / weapon / tool from items.yml.
 *
 * @param template   fully built item (name, lore, attributes, enchantments, id tag)
 * @param statBonus  plugin stat points granted while equipped / held
 */
public record CustomItem(
        String id,
        Category category,
        int requiredLevel,
        Map<Stat, Integer> statBonus,
        ItemStack template
) {
    public enum Category {WEAPON, ARMOR, TOOL, MISC}

    public ItemStack create(int amount) {
        ItemStack item = template.clone();
        item.setAmount(Math.max(1, Math.min(amount, item.getMaxStackSize())));
        return item;
    }
}
