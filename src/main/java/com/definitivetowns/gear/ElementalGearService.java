package com.definitivetowns.gear;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.config.ConfigManager;
import com.definitivetowns.forge.ForgeService;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Elemental gear (elemental-gear.yml): Flaming Sword, Treecapitator... crafted from a forged diamond / netherite item.
 * The item is changed, not replaced: rarity, gems, enchantments and wear stay. An item that is shown as another
 * material (golden Flaming Sword) remembers its real one, and every number is read from that ({@link #statsType}).
 */
public final class ElementalGearService {
    /** One entry of elemental-gear.yml. {@code look} = material prefix or null, {@code color} = a staff's bolt or null. */
    public record Def(String id, String type, String look, String effect, Color color) {
        boolean staff() {
            return type.equals("STAFF");
        }
    }

    private static final Set<String> TOOLS = Set.of("PICKAXE", "AXE", "SHOVEL");

    private final DefinitiveTowns plugin;
    private final NamespacedKey gearKey;
    private final NamespacedKey realKey;
    private final Map<String, Def> gear = new LinkedHashMap<>();
    private final Map<NamespacedKey, Def> recipes = new LinkedHashMap<>();
    /** resolved item tags of the effects, forgotten on reload */
    private final Map<String, Set<Material>> materials = new HashMap<>();

    public ElementalGearService(DefinitiveTowns plugin) {
        this.plugin = plugin;
        this.gearKey = plugin.keys().key("elemental_gear");
        this.realKey = plugin.keys().key("real_material");
    }

    private YamlConfiguration cfg() {
        return plugin.configs().get(ConfigManager.ELEMENTAL_GEAR);
    }

    // ------------------------------------------------------------------ loading

    public void load() {
        unload();
        gear.clear();
        materials.clear();
        ConfigurationSection root = cfg().getConfigurationSection("gear");
        if (!plugin.isEnabled(Feature.ELEMENTAL_GEAR) || root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null || !s.getBoolean("enabled", true)) continue;
            Color color = null;
            try {
                if (s.isSet("color")) color = Color.fromRGB(Integer.parseInt(String.valueOf(s.get("color")).replace("#", ""), 16));
            } catch (IllegalArgumentException e) {
                warn(id, "color must be six hex digits");
            }
            String look = s.getString("look");
            Def d = new Def(id, s.getString("type", "").toUpperCase(Locale.ROOT), look == null ? null : look.toUpperCase(Locale.ROOT),
                    s.getString("effect", ""), color);
            if (d.staff() && !plugin.isEnabled(Feature.MAGIC)) continue;
            List<Material> bases = baseMaterials(d);
            if (bases.isEmpty()) {
                warn(id, "no item for type " + d.type());
                continue;
            }
            gear.put(id, d);
            addRecipe(d, bases, s.getConfigurationSection("recipe"));
        }
        plugin.getLogger().info("Loaded " + gear.size() + " pieces of elemental gear.");
    }

    public void unload() {
        for (NamespacedKey k : recipes.keySet()) Bukkit.removeRecipe(k);
        recipes.clear();
    }

    private void warn(String id, String problem) {
        plugin.getLogger().warning("elemental-gear.yml " + id + ": " + problem);
    }

    /** diamond, netherite: the materials (or staffs) this gear can be made of. */
    public List<String> bases() {
        return cfg().getStringList("bases").stream().map(b -> b.toLowerCase(Locale.ROOT)).toList();
    }

    private List<Material> baseMaterials(Def d) {
        List<Material> out = new ArrayList<>();
        for (String base : bases()) {
            var staff = d.staff() ? plugin.staffs().get(base) : null;
            Material m = d.staff() ? (staff == null ? null : staff.material()) : plugin.compat().material(base + "_" + d.type());
            if (m != null && !out.contains(m)) out.add(m);
        }
        return out;
    }

    /**
     * The recipe only knows materials; {@link GearCraftListener} checks the rarity and puts in the real result. What the
     * recipe itself gives is a powerless picture (for the recipe book), because crafter blocks on hybrid servers skip
     * the Bukkit event and would hand it out for any diamond sword.
     */
    private void addRecipe(Def d, List<Material> bases, ConfigurationSection r) {
        if (r == null) return;
        NamespacedKey key = plugin.keys().key("gear_" + d.id());
        RecipeChoice item = new RecipeChoice.MaterialChoice(bases);
        ItemStack picture = picture(d, bases.get(0));
        try {
            Recipe recipe;
            List<String> shape = r.getStringList("shape");
            if (!shape.isEmpty()) {
                ShapedRecipe shaped = new ShapedRecipe(key, picture);
                shaped.shape(shape.toArray(new String[0]));
                shaped.setIngredient('X', item);
                ConfigurationSection keys = r.getConfigurationSection("keys");
                if (keys != null) for (String k : keys.getKeys(false)) shaped.setIngredient(k.charAt(0), choice(keys.getString(k)));
                recipe = shaped;
            } else {
                ShapelessRecipe shapeless = new ShapelessRecipe(key, picture);
                shapeless.addIngredient(item);
                for (String with : r.getStringList("with")) shapeless.addIngredient(choice(with));
                recipe = shapeless;
            }
            if (Bukkit.addRecipe(recipe)) recipes.put(key, d);
        } catch (IllegalArgumentException | IllegalStateException e) {
            warn(d.id(), "bad recipe: " + e.getMessage());
        }
    }

    private RecipeChoice choice(String spec) {
        Set<Material> found = plugin.compat().materials(spec);
        if (found.isEmpty()) throw new IllegalArgumentException("unknown item " + spec);
        return new RecipeChoice.MaterialChoice(new ArrayList<>(found));
    }

    private ItemStack picture(Def d, Material base) {
        ItemStack it = new ItemStack(look(d, base));
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(name(d));
        meta.setLore(List.of(plugin.messages().get("elemental-gear.needs-rarity", "rarity", rarityName(minRarity()))));
        meta.setEnchantmentGlintOverride(true);
        it.setItemMeta(meta);
        return it;
    }

    // ------------------------------------------------------------------ lookups

    public Collection<Def> all() {
        return Collections.unmodifiableCollection(gear.values());
    }

    public Def get(String id) {
        return gear.get(id);
    }

    /** The gear a crafting recipe makes, or null when it is none of ours. */
    Def byRecipe(Recipe r) {
        return r instanceof Keyed k ? recipes.get(k.getKey()) : null;
    }

    Set<NamespacedKey> recipeKeys() {
        return recipes.keySet();
    }

    private String tag(ItemStack it, NamespacedKey key) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    /** The elemental gear an item is, or null. */
    public Def of(ItemStack it) {
        String id = tag(it, gearKey);
        return id == null ? null : gear.get(id);
    }

    /** Whether an item's effect is this one. */
    public boolean has(ItemStack it, String effect) {
        Def d = of(it);
        return d != null && d.effect().equals(effect);
    }

    /** All four armour pieces worn carry this effect. */
    public boolean fullSet(LivingEntity e, String effect) {
        EntityEquipment eq = e.getEquipment();
        if (eq == null) return false;
        for (ItemStack it : eq.getArmorContents()) if (!has(it, effect)) return false;
        return true;
    }

    /** The material whose numbers count: the real one of an item that only looks like another. */
    public Material statsType(ItemStack it) {
        Material real = plugin.compat().material(tag(it, realKey));
        return real == null ? it.getType() : real;
    }

    public String statsName(ItemStack it) {
        return statsType(it).name();
    }

    /** Whether an item only looks like its material. */
    boolean disguised(ItemStack it) {
        return tag(it, realKey) != null;
    }

    public String name(Def d) {
        return plugin.messages().get("elemental-gear.items." + d.id() + ".name");
    }

    /** The bolt colour of a staff. */
    public Color color(ItemStack it, Color fallback) {
        Def d = of(it);
        return d == null || d.color() == null ? fallback : d.color();
    }

    // ------------------------------------------------------------------ effect values

    /** diamond / netherite: what the gear was made of. */
    private String base(ItemStack it) {
        var staff = plugin.staffs().of(it);
        if (staff != null) return staff.id().toLowerCase(Locale.ROOT);
        String name = statsName(it);
        int split = name.lastIndexOf('_');
        return (split < 0 ? name : name.substring(0, split)).toLowerCase(Locale.ROOT);
    }

    /** A value of an effect for this item: one number, one per base, or one per base and rarity. */
    public double value(ItemStack it, String effect, String key) {
        String path = "effects." + effect + "." + key;
        if (cfg().isConfigurationSection(path)) path += "." + base(it);
        if (cfg().isConfigurationSection(path)) {
            String rarity = plugin.forge().rarityId(it);
            path += "." + (cfg().isSet(path + "." + rarity) ? rarity : minRarity());
        }
        return cfg().getDouble(path, 0);
    }

    public ConfigurationSection effect(String effect) {
        ConfigurationSection s = cfg().getConfigurationSection("effects." + effect);
        return s == null ? cfg().createSection("effects." + effect) : s;
    }

    /** Whether a material is the one named in the config (material, modded id or item tag). */
    boolean matches(String spec, Material m) {
        return materials.computeIfAbsent(spec, k -> plugin.compat().materials(k)).contains(m);
    }

    /** The tooltip lines of an item's effect (with a blank line before), empty for ordinary items. */
    public List<String> effectLines(ItemStack it) {
        Def d = of(it);
        if (d == null) return List.of();
        String e = d.effect();
        // every effect uses the placeholders it needs (messages.yml elemental-gear.effects)
        String percent = switch (e) {
            case "burned-set" -> num(it, e, "fire-resistance-percent");
            case "frozen-set" -> num(it, e, "avoid-freeze-percent");
            default -> num(it, e, "percent");
        };
        List<String> out = new ArrayList<>();
        out.add("");
        out.addAll(plugin.messages().list("elemental-gear.effects." + e, "percent", percent, "chance", num(it, e, "chance"),
                "damage", num(it, e, "damage"), "ticks", num(it, e, "ticks"),
                "seconds", num(it, e, e.equals("freeze") ? "seconds" : "tick-seconds")));
        return out;
    }

    private String num(ItemStack it, String effect, String key) {
        return Text.num(value(it, effect, key));
    }

    // ------------------------------------------------------------------ making it

    String minRarity() {
        return cfg().getString("min-rarity", "legendary").toLowerCase(Locale.ROOT);
    }

    String rarityName(String rarity) {
        return plugin.messages().get("forge.rarity-names." + rarity);
    }

    /** Whether this gear can be made of the item, whatever its rarity. */
    boolean fits(Def d, ItemStack it) {
        if (it == null || it.getType().isAir() || tag(it, gearKey) != null || plugin.items().of(it) != null) return false;
        var staff = plugin.staffs().of(it);
        if (d.staff() != (staff != null)) return false;
        return bases().contains(base(it)) && (d.staff() || it.getType().name().endsWith("_" + d.type()));
    }

    boolean rareEnough(ItemStack it) {
        return plugin.forge().rarity(it) >= ForgeService.RARITIES.indexOf(minRarity());
    }

    private Material look(Def d, Material base) {
        return d.look() == null || d.staff() ? base : plugin.compat().material(d.look() + "_" + d.type(), base);
    }

    /** The item turned into this gear; the one given is not changed. */
    public ItemStack make(Def d, ItemStack from) {
        Material real = from.getType();
        Material look = look(d, real);
        ItemMeta meta = from.getItemMeta();
        if (look != real) {
            // the new look must not bring its own durability, attributes, mining speed or fire damage
            if (!meta.hasAttributeModifiers()) meta.setAttributeModifiers(real.getDefaultAttributeModifiers(real.getEquipmentSlot()));
            meta = Bukkit.getItemFactory().asMetaFor(meta, look);
            if (meta instanceof Damageable wear && !wear.hasMaxDamage()) wear.setMaxDamage((int) real.getMaxDurability());
            if (TOOLS.contains(d.type())) plugin.compat().mineLike(meta, real);
            if (real.name().startsWith("NETHERITE_")) meta.setFireResistant(true);
            meta.getPersistentDataContainer().set(realKey, PersistentDataType.STRING, plugin.compat().key(real));
        }
        meta.setDisplayName(name(d));
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(gearKey, PersistentDataType.STRING, d.id());
        ItemStack out = new ItemStack(look);
        out.setItemMeta(meta);
        if (d.staff() || plugin.itemLore() != null) {
            plugin.forge().refresh(out);
        } else { // no tooltips of ours without custom health: at least tell what it does
            List<String> lines = effectLines(out);
            meta.setLore(lines.subList(1, lines.size()));
            out.setItemMeta(meta);
        }
        return out;
    }

    /** A fresh piece (admin command): made of diamond / netherite, with a rarity index. */
    public ItemStack create(Def d, String base, int rarity) {
        var staff = d.staff() ? plugin.staffs().get(base) : null;
        Material m = d.staff() ? null : plugin.compat().material(base + "_" + d.type());
        if (staff == null && m == null) return null;
        ItemStack it = staff != null ? plugin.staffs().item(staff) : new ItemStack(m);
        plugin.forge().setRarity(it, rarity);
        return make(d, it);
    }
}
