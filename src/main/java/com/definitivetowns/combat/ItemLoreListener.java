package com.definitivetowns.combat;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Text;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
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
    public boolean apply(ItemStack it) {
        if (plugin.staffs() != null && plugin.staffs().of(it) != null) return false; // staffs build their own tooltip
        List<String> lines = lines(it);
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

    /** Kinds of items we describe, by the end of their id. */
    private static final String[] KINDS = {"SWORD", "AXE", "PICKAXE", "SHOVEL", "HOE", "HELMET", "CHESTPLATE", "LEGGINGS", "BOOTS"};
    private static final String[] TIERS = {"WOODEN", "STONE", "IRON", "GOLDEN", "DIAMOND", "NETHERITE", "LEATHER", "CHAINMAIL", "TURTLE"};

    /**
     * The tooltip of a vanilla weapon / armour piece (messages.yml item-tooltip):
     * <pre>
     *   Iron Sword - kind line (dark grey)
     *
     *   ⚔ Damage: 25 - 35
     *   ⚡ Speed: Quick
     *
     *   "Forged by a village smith."
     *
     *   COMMON
     * </pre>
     * Vanilla items are always Common; the rarity line is ready for our own items.
     */
    private List<String> lines(ItemStack item) {
        Material type = plugin.gear().statsType(item); // elemental gear may look like gold, its numbers stay
        var special = plugin.gear().of(item);
        // forge upgrades (forge.yml): the rarity raises the damage
        var forge = plugin.forge();
        String rarity = forge.rarityId(item);
        var combat = plugin.configs().get("combat.yml");
        var msg = plugin.messages();
        String name = type.name();
        List<String> stats = new ArrayList<>();
        List<Integer> melee = combat.getIntegerList("weapons." + name);
        if (melee.size() >= 2) {
            stats.add(forge.damageLine("item-tooltip.damage", melee.get(0), melee.get(1), item));
            String speed = speed(type);
            if (speed != null) stats.add(msg.get("item-tooltip.speed", "speed", msg.get("item-tooltip.speeds." + speed)));
        }
        List<Integer> ranged = combat.getIntegerList("ranged." + name);
        if (ranged.size() >= 2) stats.add(forge.damageLine("item-tooltip.ranged", ranged.get(0), ranged.get(1), item));
        double armor = combat.getDouble("armor." + name, 0);
        if (armor > 0) stats.add(forge.armorLine(armor, item));
        if (stats.isEmpty()) return List.of();

        String kind = kind(name);
        String tier = tier(name);
        List<String> out = new ArrayList<>();
        out.add(msg.get("item-tooltip.kind", "kind", msg.get("item-tooltip.kinds." + kind.toLowerCase(java.util.Locale.ROOT))));
        out.add("");
        out.addAll(stats);
        out.addAll(plugin.gear().effectLines(item));
        List<String> sockets = forge.socketLines(item);
        if (!sockets.isEmpty()) {
            out.add("");
            out.addAll(sockets);
        }
        List<String> flavor = msg.list(special != null ? "elemental-gear.items." + special.id() + ".flavor" : "item-tooltip.flavor." + name.toLowerCase(java.util.Locale.ROOT));
        if (flavor.isEmpty() && tier != null) flavor = msg.list("item-tooltip.flavor." + tier.toLowerCase(java.util.Locale.ROOT) + "-" + (armor > 0 ? "armor" : "weapon"));
        if (!flavor.isEmpty()) {
            out.add("");
            out.addAll(flavor);
        }
        out.add("");
        out.add(msg.get("item-tooltip.rarity." + rarity));
        List<String> colored = new ArrayList<>();
        for (String line : out) colored.add(Text.color(line));
        return colored;
    }

    /** 16.5, 25, 18.2 - one decimal only when needed. */
    public static String dmg(double v) {
        double r = Math.round(v * 10) / 10.0;
        return r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r);
    }

    private static String kind(String name) {
        for (String k : KINDS) if (name.endsWith("_" + k)) return k;
        return name; // BOW, CROSSBOW, TRIDENT, MACE, TURTLE_HELMET...
    }

    private static String tier(String name) {
        for (String t : TIERS) if (name.startsWith(t + "_")) return t;
        return null;
    }

    /** Quick / steady / heavy from the item's vanilla attack speed. */
    private String speed(Material type) {
        Attribute a = plugin.compat().attribute("attack_speed");
        if (a == null) return null;
        double mod = 0;
        for (var m : type.getDefaultAttributeModifiers(org.bukkit.inventory.EquipmentSlot.HAND).get(a)) mod += m.getAmount();
        if (mod == 0) return null;
        double speed = 4 + mod;
        return speed >= 1.5 ? "quick" : speed >= 1.0 ? "steady" : "heavy";
    }
}
