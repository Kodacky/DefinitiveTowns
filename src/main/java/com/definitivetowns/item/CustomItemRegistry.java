package com.definitivetowns.item;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.player.Stat;
import com.definitivetowns.util.ItemBuilder;
import com.definitivetowns.util.Text;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Loads custom armours, weapons and tools from items.yml. */
public final class CustomItemRegistry {
    private final DefinitiveTowns plugin;
    private final Map<String, CustomItem> items = new LinkedHashMap<>();

    public CustomItemRegistry(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public void load() {
        items.clear();
        if (!plugin.isEnabled(Feature.CUSTOM_ITEMS)) return;
        ConfigurationSection root = plugin.configs().items().getConfigurationSection("items");
        if (root == null) return;
        for (String rawId : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(rawId);
            if (s == null) continue;
            String id = rawId.toLowerCase(Locale.ROOT);
            try {
                items.put(id, build(id, s));
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Custom item '" + id + "' is invalid: " + e.getMessage());
            }
        }
        plugin.getLogger().info("Loaded " + items.size() + " custom items.");
    }

    private CustomItem build(String id, ConfigurationSection s) {
        Material material = plugin.compat().material(s.getString("material"));
        if (material == null) throw new IllegalArgumentException("unknown material " + s.getString("material"));
        if (plugin.mods().isModded(material) && !plugin.mods().integration("custom-items")) {
            throw new IllegalArgumentException("modded base materials are disabled (mod-support.integrations.custom-items)");
        }
        CustomItem.Category category = CustomItem.Category.valueOf(s.getString("category", "MISC").toUpperCase(Locale.ROOT));
        int requiredLevel = s.getInt("required-level", 0);

        Map<Stat, Integer> bonus = new EnumMap<>(Stat.class);
        ConfigurationSection st = s.getConfigurationSection("stats");
        if (st != null) {
            for (String k : st.getKeys(false)) {
                Stat stat = Stat.parse(k);
                if (stat != null) bonus.put(stat, st.getInt(k));
            }
        }

        List<String> lore = new java.util.ArrayList<>(s.getStringList("lore"));
        if (requiredLevel > 0) lore.add(Text.replace(plugin.messages().raw("items.lore-required-level"), "level", requiredLevel));
        for (Map.Entry<Stat, Integer> e : bonus.entrySet()) {
            lore.add(Text.replace(plugin.messages().raw("items.lore-stat"), "stat", Text.pretty(e.getKey().name()), "value", e.getValue()));
        }

        ItemStack item = new ItemBuilder(material)
                .name(s.getString("name", id))
                .lore(lore)
                .modelData(s.getInt("custom-model-data", 0))
                .glow(s.getBoolean("glow", false))
                .build();
        ItemMeta meta = item.getItemMeta();
        if (meta == null) throw new IllegalArgumentException("material has no item meta");
        meta.setUnbreakable(s.getBoolean("unbreakable", false));

        ConfigurationSection attrs = s.getConfigurationSection("attributes");
        if (attrs != null) {
            int i = 0;
            for (String name : attrs.getKeys(false)) {
                Attribute attribute = plugin.compat().attribute(name);
                if (attribute == null) continue;
                ConfigurationSection a = attrs.getConfigurationSection(name);
                double amount = a != null ? a.getDouble("amount") : attrs.getDouble(name);
                String op = a != null ? a.getString("operation", "ADD_NUMBER") : "ADD_NUMBER";
                String slot = a != null ? a.getString("slot", defaultSlot(category, material)) : defaultSlot(category, material);
                EquipmentSlotGroup group = EquipmentSlotGroup.getByName(slot.toLowerCase(Locale.ROOT));
                if (group == null) group = EquipmentSlotGroup.ANY;
                meta.addAttributeModifier(attribute, new AttributeModifier(plugin.keys().key("item/" + id + "/" + (i++)),
                        amount, AttributeModifier.Operation.valueOf(op.toUpperCase(Locale.ROOT)), group));
            }
        }
        ConfigurationSection ench = s.getConfigurationSection("enchantments");
        if (ench != null) {
            for (String name : ench.getKeys(false)) {
                Enchantment en = plugin.compat().enchantment(name);
                if (en != null) meta.addEnchant(en, ench.getInt(name, 1), true);
                else plugin.getLogger().warning("Custom item '" + id + "': unknown enchantment " + name);
            }
        }
        for (String flag : s.getStringList("flags")) {
            try {
                meta.addItemFlags(ItemFlag.valueOf(flag.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                plugin.getLogger().warning("Custom item '" + id + "': unknown flag " + flag);
            }
        }
        meta.getPersistentDataContainer().set(plugin.keys().customItem, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        return new CustomItem(id, category, requiredLevel, bonus, item);
    }

    private static String defaultSlot(CustomItem.Category category, Material m) {
        if (category != CustomItem.Category.ARMOR) return "mainhand";
        String n = m.name();
        if (n.endsWith("_HELMET") || n.endsWith("_HEAD") || n.endsWith("_SKULL")) return "head";
        if (n.endsWith("_CHESTPLATE") || n.equals("ELYTRA")) return "chest";
        if (n.endsWith("_LEGGINGS")) return "legs";
        if (n.endsWith("_BOOTS")) return "feet";
        return "armor";
    }

    public CustomItem get(String id) {
        return id == null ? null : items.get(id.toLowerCase(Locale.ROOT));
    }

    public Collection<CustomItem> all() {
        return Collections.unmodifiableCollection(items.values());
    }

    public String idOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(plugin.keys().customItem, PersistentDataType.STRING);
    }

    public CustomItem of(ItemStack item) {
        return get(idOf(item));
    }

    public int statBonus(ItemStack item, Stat stat) {
        CustomItem ci = of(item);
        return ci == null ? 0 : ci.statBonus().getOrDefault(stat, 0);
    }

    public ItemStack create(String id, int amount) {
        CustomItem ci = get(id);
        return ci == null ? null : ci.create(amount);
    }
}
