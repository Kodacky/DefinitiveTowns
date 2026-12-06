package com.definitivetowns.combat;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Text;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows our numbers on vanilla weapons and armour (combat.yml): "Damage: 35-50" / "Armour: 45" in the lore
 * (messages.yml item-lore), and hides vanilla's "+8 Attack Damage" lines that no longer apply. Items are updated
 * when a player joins, picks something up, switches the held item or closes / clicks an inventory. The lines we
 * add are remembered, so they are replaced (never doubled) when the numbers change. Custom items keep theirs.
 */
public final class ItemLoreListener implements Listener {
    private final DefinitiveTowns plugin;
    private final NamespacedKey linesKey;

    public ItemLoreListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
        this.linesKey = plugin.keys().key("stat_lore_lines");
    }

    private void refreshLater(Player p) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) refresh(p);
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        refreshLater(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p) refreshLater(p);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent e) {
        refreshLater(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p) refreshLater(p);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getPlayer() instanceof Player p) refreshLater(p);
    }

    /** Updates every weapon / armour piece in the player's inventory. */
    public void refresh(Player p) {
        if (!plugin.configs().main().getBoolean("item-lore.enabled", true)) return;
        ItemStack[] contents = p.getInventory().getContents();
        boolean changed = false;
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (it == null || it.getType().isAir() || plugin.items().of(it) != null) continue;
            if (apply(it)) changed = true;
        }
        if (changed) p.getInventory().setContents(contents);
    }

    /** Writes our lines into one item; true when it changed. */
    private boolean apply(ItemStack it) {
        List<String> lines = lines(it.getType());
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return false;
        int previous = meta.getPersistentDataContainer().getOrDefault(linesKey, PersistentDataType.INTEGER, 0);
        if (lines.isEmpty() && previous == 0) return false;
        List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        // our lines are always the first ones
        List<String> old = lore.subList(0, Math.min(previous, lore.size()));
        if (old.equals(lines)) return false;
        old.clear();
        lore.addAll(0, lines);
        meta.setLore(lore.isEmpty() ? null : lore);
        meta.getPersistentDataContainer().set(linesKey, PersistentDataType.INTEGER, lines.size());
        if (!lines.isEmpty()) {
            // vanilla's attribute lines would show the old numbers: keep the attributes, hide the lines
            if (meta.getAttributeModifiers() == null || meta.getAttributeModifiers().isEmpty()) {
                meta.setAttributeModifiers(it.getType().getDefaultAttributeModifiers(it.getType().getEquipmentSlot()));
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        }
        it.setItemMeta(meta);
        return true;
    }

    private List<String> lines(Material type) {
        var combat = plugin.configs().get("combat.yml");
        var msg = plugin.messages();
        List<String> out = new ArrayList<>();
        String name = type.name();
        List<Integer> melee = combat.getIntegerList("weapons." + name);
        if (melee.size() >= 2) out.add(Text.color(msg.get("item-lore.damage", "min", melee.get(0), "max", melee.get(1))));
        List<Integer> ranged = combat.getIntegerList("ranged." + name);
        if (ranged.size() >= 2) out.add(Text.color(msg.get("item-lore.ranged", "min", ranged.get(0), "max", ranged.get(1))));
        double armor = combat.getDouble("armor." + name, 0);
        if (armor > 0) out.add(Text.color(msg.get("item-lore.armor", "armor", Text.num(armor))));
        return out;
    }
}
