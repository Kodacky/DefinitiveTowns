package com.definitivetowns.forge;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.ItemBuilder;
import com.definitivetowns.util.Result;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Locale;

/**
 * Rarity upgrades (forge.yml, modules.forge): a weapon's rarity rises Common -> Uncommon -> Rare -> Epic ->
 * Legendary (-> Mythical in a Town whose laws allow it, {@link #maxRarity}) at a townsfolk's forge (anvil in a Miner's / Lumberjack's menu) for money and Ascension Stars. Every step
 * raises the damage by its percent of the damage so far (compounding: +10% then +15% of that...). The rarity is
 * stored on the item (PDC item_rarity). Ascension Stars are nether stars that drop from mobs (drops.yml) and can't be crafted with.
 */
public final class ForgeService {
    public static final List<String> RARITIES = List.of("common", "uncommon", "rare", "epic", "legendary", "mythical");

    private final DefinitiveTowns plugin;
    private final NamespacedKey rarityKey;
    private final NamespacedKey starKey;
    private final NamespacedKey gemKey;
    private final NamespacedKey socketsKey;

    /** A gem (gems.yml): socketed into weapons at the forge. */
    public record Gem(String id, String category, Material material, int modelData, boolean glow, double damagePercent, double defensePercent) {
    }

    private final java.util.Map<String, Gem> gems = new java.util.LinkedHashMap<>();

    public ForgeService(DefinitiveTowns plugin) {
        this.plugin = plugin;
        this.rarityKey = plugin.keys().key("item_rarity");
        this.starKey = plugin.keys().key("ascension_star");
        this.gemKey = plugin.keys().key("gem");
        this.socketsKey = plugin.keys().key("item_gems");
    }

    /** Reads gems.yml. */
    public void load() {
        gems.clear();
        ConfigurationSection root = plugin.configs().get("gems.yml").getConfigurationSection("gems");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection g = root.getConfigurationSection(id);
            if (g == null) continue;
            gems.put(id, new Gem(id, g.getString("category", "damage").toLowerCase(Locale.ROOT),
                    // "icon" replaced "material" (0.27.4), so changed looks reach servers that already have gems.yml
                    plugin.compat().material(g.getString("icon", g.getString("material")), Material.AMETHYST_SHARD),
                    g.getInt("custom-model-data", 0), g.getBoolean("glow", false), g.getDouble("damage-percent", 0), g.getDouble("defense-percent", 0)));
        }
    }

    // ------------------------------------------------------------------ gems

    public Gem gem(String id) {
        return gems.get(id);
    }

    public java.util.Collection<Gem> gems() {
        return gems.values();
    }

    public ItemStack gemItem(Gem g, int amount) {
        var msg = plugin.messages();
        List<String> lore = new java.util.ArrayList<>(msg.list("gems." + g.id() + ".lore"));
        lore.add("");
        if (g.damagePercent() != 0) lore.add(msg.get("gems.stat-damage", "percent", com.definitivetowns.util.Text.num(g.damagePercent())));
        if (g.defensePercent() != 0) lore.add(msg.get("gems.stat-defense", "percent", com.definitivetowns.util.Text.num(g.defensePercent())));
        lore.add(msg.get("gems.fits", "items", fitsText(g)));
        lore.addAll(msg.list("gems.use"));
        ItemStack it = new ItemBuilder(g.material()).name(msg.get("gems." + g.id() + ".name")).lore(lore)
                .modelData(g.modelData()).glow(g.glow()).flags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_ATTRIBUTES).build();
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(gemKey, PersistentDataType.STRING, g.id());
            it.setItemMeta(meta);
        }
        it.setAmount(Math.max(1, amount));
        return it;
    }

    /** The gem an item is, or null. */
    public Gem gemOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        String id = it.getItemMeta().getPersistentDataContainer().get(gemKey, PersistentDataType.STRING);
        return id == null ? null : gems.get(id);
    }

    /** Gem sockets of a rarity (forge.yml gem-sockets). */
    public int sockets(int rarity) {
        return Math.max(0, cfg().getInt("gem-sockets." + RARITIES.get(Math.max(0, Math.min(RARITIES.size() - 1, rarity))), rarity));
    }

    public int sockets(ItemStack it) {
        return sockets(rarity(it));
    }

    /** Gem ids socketed in an item, bottom socket first (unknown ids are kept but count for nothing). */
    public List<String> socketed(ItemStack it) {
        // always a new, changeable list: callers add / remove gems and write it back
        List<String> out = new java.util.ArrayList<>();
        if (it == null || !it.hasItemMeta()) return out;
        String raw = it.getItemMeta().getPersistentDataContainer().get(socketsKey, PersistentDataType.STRING);
        if (raw == null || raw.isEmpty()) return out;
        out.addAll(List.of(raw.split(",")));
        return out;
    }

    public void setSocketed(ItemStack it, List<String> ids) {
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return;
        if (ids.isEmpty()) meta.getPersistentDataContainer().remove(socketsKey);
        else meta.getPersistentDataContainer().set(socketsKey, PersistentDataType.STRING, String.join(",", ids));
        it.setItemMeta(meta);
    }

    /** Extra damage in percent from the socketed gems (they add up). */
    public double gemDamagePercent(ItemStack it) {
        double sum = 0;
        for (String id : socketed(it)) {
            Gem g = gems.get(id);
            if (g != null) sum += g.damagePercent();
        }
        return sum;
    }

    /**
     * A damage line of a tooltip: min-max with the rarity; with gems the numbers turn green and the gems' share is
     * added: "16.5 - 27.5 +(1.5-2.5)". {@code key} = messages.yml line, {@code key}-with-gems when gems add damage (the gems' share in gold).
     */
    public String damageLine(String key, double min, double max, ItemStack it) {
        var msg = plugin.messages();
        double rarity = it == null ? 1 : multiplier(it);
        double gem = it == null ? 0 : gemDamagePercent(it) / 100.0;
        String dmin = com.definitivetowns.combat.ItemLoreListener.dmg(min * rarity * (1 + gem));
        String dmax = com.definitivetowns.combat.ItemLoreListener.dmg(max * rarity * (1 + gem));
        if (gem == 0) return msg.get(key, "min", dmin, "max", dmax);
        return msg.get(key + "-with-gems", "min", dmin, "max", dmax,
                "gem_min", com.definitivetowns.combat.ItemLoreListener.dmg(min * rarity * gem),
                "gem_max", com.definitivetowns.combat.ItemLoreListener.dmg(max * rarity * gem));
    }

    /**
     * One tooltip line per socket (as many as the rarity opens): "◇ - Empty Socket" or "❖ - Ruby" with the ❖ in the
     * gem's category colour (messages.yml gems.socket-empty / socket-gem). Empty when the item has no sockets.
     */
    public List<String> socketLines(ItemStack it) {
        if (it == null || !plugin.isEnabled(com.definitivetowns.Feature.FORGE)) return List.of();
        int sockets = sockets(it);
        List<String> in = socketed(it);
        var msg = plugin.messages();
        List<String> out = new java.util.ArrayList<>();
        for (int i = 0; i < Math.max(sockets, in.size()); i++) {
            Gem g = i < in.size() ? gems.get(in.get(i)) : null;
            out.add(g == null ? msg.get("gems.socket-empty", "symbol", msg.raw("gems.empty-symbol"))
                    : msg.get("gems.socket-gem", "symbol", symbol(g), "gem", msg.get("gems." + g.id() + ".name")));
        }
        return out;
    }

    // ------------------------------------------------------------------ what fits where

    /** Kinds of an item for gems.yml categories: weapon, tool, armor, staff. */
    public java.util.Set<String> kinds(ItemStack it) {
        java.util.Set<String> k = new java.util.HashSet<>();
        if (it == null) return k;
        if (plugin.staffs() != null && plugin.staffs().of(it) != null) {
            k.add("staff");
            k.add("weapon");
            return k;
        }
        String n = it.getType().name();
        if (n.endsWith("_SWORD") || n.endsWith("_AXE") || n.equals("BOW") || n.equals("CROSSBOW") || n.equals("TRIDENT") || n.equals("MACE")) k.add("weapon");
        if (n.endsWith("_PICKAXE") || n.endsWith("_SHOVEL") || n.endsWith("_HOE") || n.endsWith("_AXE")) k.add("tool");
        if (plugin.configs().get("combat.yml").getDouble("armor." + n, 0) > 0) k.add("armor");
        if (k.isEmpty() && (plugin.configs().get("combat.yml").isList("weapons." + n) || plugin.configs().get("combat.yml").isList("ranged." + n))) k.add("weapon");
        return k;
    }

    private List<String> allowedKinds(Gem g) {
        return plugin.configs().get("gems.yml").getStringList("categories." + g.category() + ".items");
    }

    /** Whether a gem may be set into an item (gems.yml categories.<category>.items). */
    public boolean fits(Gem g, ItemStack it) {
        java.util.Set<String> kinds = kinds(it);
        for (String a : allowedKinds(g)) if (kinds.contains(a.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    /** "weapons", "armour and shields"... for messages. */
    public String fitsText(Gem g) {
        var msg = plugin.messages();
        List<String> names = new java.util.ArrayList<>();
        for (String a : allowedKinds(g)) names.add(msg.raw("gems.kinds." + a.toLowerCase(Locale.ROOT)));
        return String.join(msg.raw("gems.kinds-separator"), names);
    }

    /** A gem's tooltip symbol: the ❖ in its category's colour (messages.yml gems.category-symbols). */
    public String symbol(Gem g) {
        var msg = plugin.messages();
        String key = "gems.category-symbols." + g.category();
        return msg.has(key) ? msg.raw(key) : msg.raw("gems.category-symbols.damage");
    }

    /** Everything that raises a weapon's damage: rarity, then gems on top of it. */
    public double damageMultiplier(ItemStack it) {
        if (!plugin.isEnabled(com.definitivetowns.Feature.FORGE) || it == null || it.getType().isAir()) return 1;
        return multiplier(it) * (1 + gemDamagePercent(it) / 100.0);
    }

    private org.bukkit.configuration.file.YamlConfiguration cfg() {
        return plugin.configs().get("forge.yml");
    }

    // ------------------------------------------------------------------ rarity

    /** Rarity index of an item: 0 = common ... 5 = mythical. Staffs start at their staffs.yml rarity. */
    public int rarity(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return 0;
        Integer r = it.getItemMeta().getPersistentDataContainer().get(rarityKey, PersistentDataType.INTEGER);
        if (r != null) return Math.max(0, Math.min(RARITIES.size() - 1, r));
        var staff = plugin.staffs() == null ? null : plugin.staffs().of(it);
        if (staff != null) return Math.max(0, RARITIES.indexOf(staff.rarity().toLowerCase(Locale.ROOT)));
        return 0;
    }

    public String rarityId(ItemStack it) {
        return RARITIES.get(rarity(it));
    }

    /** One upgrade step (to rarity index 1-5). */
    private ConfigurationSection step(int toRarity) {
        return cfg().getConfigurationSection("upgrades." + RARITIES.get(toRarity));
    }

    public double stepPercent(int toRarity) {
        ConfigurationSection s = step(toRarity);
        return s == null ? 0 : s.getDouble("damage-percent", 0);
    }

    public double stepMoney(int toRarity) {
        ConfigurationSection s = step(toRarity);
        return s == null ? 0 : s.getDouble("money", 0);
    }

    /** Armour gained by a step (forge.yml upgrades.<rarity>.armor-percent; armour pieces). */
    public double stepArmorPercent(int toRarity) {
        ConfigurationSection s = step(toRarity);
        return s == null ? 0 : s.getDouble("armor-percent", s.getDouble("damage-percent", 0));
    }

    public boolean isArmor(ItemStack it) {
        return it != null && plugin.configs().get("combat.yml").getDouble("armor." + it.getType().name(), 0) > 0;
    }

    /** What a step raises on this item in percent: armour for armour pieces, damage for the rest. */
    public double stepPercent(ItemStack it, int toRarity) {
        return isArmor(it) ? stepArmorPercent(toRarity) : stepPercent(toRarity);
    }

    /** Armour multiplier of an armour piece: rarity steps (compounding), then defence gems on top. */
    public double armorMultiplier(ItemStack it) {
        if (!plugin.isEnabled(com.definitivetowns.Feature.FORGE) || it == null || it.getType().isAir()) return 1;
        double m = 1;
        for (int i = 1; i <= rarity(it) && i < RARITIES.size(); i++) m *= 1 + stepArmorPercent(i) / 100.0;
        return m * (1 + gemDefensePercent(it) / 100.0);
    }

    public double gemDefensePercent(ItemStack it) {
        double sum = 0;
        for (String id : socketed(it)) {
            Gem g = gems.get(id);
            if (g != null) sum += g.defensePercent();
        }
        return sum;
    }

    /** The armour line of a tooltip, green with the gems' share when defence gems add some. */
    public String armorLine(double armor, ItemStack it) {
        var msg = plugin.messages();
        double rarity = 1;
        for (int i = 1; i <= rarity(it) && i < RARITIES.size(); i++) rarity *= 1 + stepArmorPercent(i) / 100.0;
        double gem = gemDefensePercent(it) / 100.0;
        String total = com.definitivetowns.combat.ItemLoreListener.dmg(armor * rarity * (1 + gem));
        if (gem == 0) return msg.get("item-tooltip.armor", "armor", total);
        return msg.get("item-tooltip.armor-with-gems", "armor", total, "gem", com.definitivetowns.combat.ItemLoreListener.dmg(armor * rarity * gem));
    }

    public int stepStars(int toRarity) {
        ConfigurationSection s = step(toRarity);
        return s == null ? 0 : s.getInt("stars", 0);
    }

    /** Damage multiplier of a rarity: every step's percent of the damage so far (1.1 x 1.15 x ...). */
    public double multiplier(int rarity) {
        double m = 1;
        for (int i = 1; i <= rarity && i < RARITIES.size(); i++) m *= 1 + stepPercent(i) / 100.0;
        return m;
    }

    /** Damage multiplier of an item (1 = common / not upgraded). */
    public double multiplier(ItemStack it) {
        if (!plugin.isEnabled(com.definitivetowns.Feature.FORGE) || it == null || it.getType().isAir()) return 1;
        int base = 0;
        var staff = plugin.staffs() == null ? null : plugin.staffs().of(it);
        if (staff != null) base = Math.max(0, RARITIES.indexOf(staff.rarity().toLowerCase(Locale.ROOT)));
        // a staff that is born rare only gains from the steps above its own rarity
        return multiplier(rarity(it)) / multiplier(base);
    }

    /**
     * Whether this townsfolk works this item at their forge (town-npcs.yml {@code forge}: materials, modded keys,
     * #tags, patterns like "*_PICKAXE", or "staffs"). An NPC without a forge list forges nothing.
     */
    public boolean forges(com.definitivetowns.town.TownNpcService.Def d, ItemStack it) {
        if (d == null || it == null) return false;
        Material m = it.getType();
        for (String spec : d.forge()) {
            if (spec.equalsIgnoreCase("staffs")) {
                if (plugin.staffs() != null && plugin.staffs().of(it) != null) return true;
            } else if (spec.contains("*")) {
                if (m.name().matches(spec.toUpperCase(Locale.ROOT).replace("*", ".*"))) return true;
            } else if (plugin.compat().materials(spec).contains(m)) {
                return true;
            }
        }
        return false;
    }

    /** Weapons with our damage numbers (combat.yml weapons / ranged, staffs), not custom items or forge.yml exclude. */
    public boolean upgradeable(ItemStack it) {
        if (it == null || it.getType().isAir() || it.getAmount() != 1) return false;
        if (plugin.staffs() != null && plugin.staffs().of(it) != null) return true;
        if (plugin.items().of(it) != null) return false;
        for (String ex : cfg().getStringList("exclude")) if (plugin.compat().matches(ex, it.getType())) return false;
        var combat = plugin.configs().get("combat.yml");
        String name = it.getType().name();
        return combat.isList("weapons." + name) || combat.isList("ranged." + name) || combat.getDouble("armor." + name, 0) > 0;
    }

    // ------------------------------------------------------------------ Ascension Stars

    public ItemStack star(int amount) {
        var msg = plugin.messages();
        ItemStack it = new ItemBuilder(plugin.compat().material(cfg().getString("star.material"), Material.NETHER_STAR))
                .name(msg.get("forge.star.name")).lore(msg.list("forge.star.lore"))
                .modelData(cfg().getInt("star.custom-model-data", 0)).flags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build();
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(starKey, PersistentDataType.BYTE, (byte) 1);
            it.setItemMeta(meta);
        }
        it.setAmount(Math.max(1, amount));
        return it;
    }

    public boolean isStar(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(starKey, PersistentDataType.BYTE);
    }

    public int stars(Player p) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) if (isStar(it)) n += it.getAmount();
        return n;
    }

    private void takeStars(Player p, int amount) {
        ItemStack[] contents = p.getInventory().getStorageContents();
        int left = amount;
        for (int i = 0; i < contents.length && left > 0; i++) {
            if (!isStar(contents[i])) continue;
            int take = Math.min(left, contents[i].getAmount());
            left -= take;
            if (take >= contents[i].getAmount()) contents[i] = null;
            else contents[i].setAmount(contents[i].getAmount() - take);
        }
        p.getInventory().setStorageContents(contents);
    }

    // ------------------------------------------------------------------ upgrading

    /** Highest rarity index the forges of a town reach: forge.yml max-rarity plus the town's laws (forge-rarity). */
    public int maxRarity(com.definitivetowns.town.Town town) {
        int base = RARITIES.indexOf(cfg().getString("max-rarity", "legendary").toLowerCase(Locale.ROOT));
        return Math.max(0, Math.min(RARITIES.size() - 1, base + (int) plugin.laws().effect(town, "forge-rarity")));
    }

    /** Raises the rarity of an item (held in the forge menu of a town) by one step; the item is changed in place. */
    public Result upgrade(Player p, com.definitivetowns.town.Town town, ItemStack it) {
        if (it == null || !upgradeable(it)) return Result.fail("forge.not-upgradeable");
        int rarity = rarity(it);
        if (rarity >= maxRarity(town)) {
            return Result.fail("forge.rarity-limit", "rarity", plugin.messages().get("forge.rarity-names." + RARITIES.get(rarity)));
        }
        int to = rarity + 1;
        double money = stepMoney(to);
        int stars = stepStars(to);
        if (stars(p) < stars) return Result.fail("forge.not-enough-stars", "stars", stars, "have", stars(p));
        if (money > 0 && !plugin.economy().has(p, money)) return Result.fail("forge.not-enough-money", "money", plugin.economy().format(money));
        if (money > 0 && !plugin.economy().withdraw(p, money)) return Result.fail("forge.not-enough-money", "money", plugin.economy().format(money));
        takeStars(p, stars);
        setRarity(it, to);
        p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_ANVIL_USE, 0.8f, 1.1f);
        return Result.ok(isArmor(it) ? "forge.upgraded-armor" : "forge.upgraded", "item", name(it),
                "rarity", plugin.messages().get("forge.rarity-names." + RARITIES.get(to)),
                "percent", com.definitivetowns.util.Text.num(stepPercent(it, to)));
    }

    /** Writes a rarity (index) on an item and updates its tooltip. */
    public void setRarity(ItemStack it, int rarity) {
        ItemMeta meta = it.getItemMeta();
        meta.getPersistentDataContainer().set(rarityKey, PersistentDataType.INTEGER, rarity);
        it.setItemMeta(meta);
        refresh(it);
    }

    /** Rebuilds an item's tooltip after its rarity or gems changed. */
    public void refresh(ItemStack it) {
        var staff = plugin.staffs() == null ? null : plugin.staffs().of(it);
        if (staff != null) plugin.staffs().relore(it, staff);
        else if (plugin.itemLore() != null) plugin.itemLore().apply(it);
    }

    public String name(ItemStack it) {
        ItemMeta meta = it.getItemMeta();
        if (meta != null && meta.hasDisplayName()) return meta.getDisplayName();
        return com.definitivetowns.util.Text.pretty(it.getType().name());
    }

    /** A preview of the item one rarity higher (for the forge menu), or null at the top. */
    public ItemStack preview(ItemStack it) {
        int rarity = rarity(it);
        if (rarity >= RARITIES.size() - 1) return null;
        ItemStack copy = it.clone();
        setRarity(copy, rarity + 1);
        return copy;
    }
}
