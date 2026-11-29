package com.definitivetowns.market;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.api.event.MarketPurchaseEvent;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.storage.YamlFile;
import com.definitivetowns.town.Town;
import com.definitivetowns.util.Result;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Player-driven stock market. Sellers add containers to their pool and set a unit price per item type.
 * Buyers purchase from the cheapest sellers; items are taken straight out of the sellers' containers.
 * Every trade is recorded so the market can show average price and trend per item.
 */
public final class MarketService {
    private final DefinitiveTowns plugin;
    private final Map<String, MarketChest> chests = new LinkedHashMap<>();
    private final Map<UUID, Map<String, MarketOffer>> offers = new HashMap<>();
    /** chest key -> item key -> amount (cached, refreshed while the chunk is loaded) */
    private final Map<String, Map<String, Integer>> stockCache = new HashMap<>();
    private final Map<String, Deque<Double>> history = new HashMap<>();
    private YamlFile file;

    public MarketService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private YamlConfiguration cfg() {
        return plugin.configs().market();
    }

    // ------------------------------------------------------------------ persistence

    public void load() {
        file = plugin.storage().file("market-data.yml");
        chests.clear();
        offers.clear();
        history.clear();
        stockCache.clear();
        YamlConfiguration c = file.cfg();
        ConfigurationSection cs = c.getConfigurationSection("chests");
        if (cs != null) {
            for (String k : cs.getKeys(false)) {
                ConfigurationSection s = cs.getConfigurationSection(k);
                if (s == null) continue;
                try {
                    MarketChest mc = new MarketChest(UUID.fromString(s.getString("owner", "")), s.getString("world"),
                            s.getInt("x"), s.getInt("y"), s.getInt("z"));
                    chests.put(mc.key(), mc);
                } catch (IllegalArgumentException ignored) {
                    plugin.getLogger().warning("Skipping corrupt market chest " + k);
                }
            }
        }
        ConfigurationSection os = c.getConfigurationSection("offers");
        if (os != null) {
            for (String k : os.getKeys(false)) {
                ConfigurationSection s = os.getConfigurationSection(k);
                if (s == null) continue;
                ItemStack template = s.getItemStack("item");
                if (template == null) continue;
                try {
                    UUID seller = UUID.fromString(s.getString("seller", ""));
                    MarketOffer o = new MarketOffer(seller, s.getString("key"), template, s.getDouble("price"));
                    offers.computeIfAbsent(seller, x -> new LinkedHashMap<>()).put(o.itemKey(), o);
                } catch (IllegalArgumentException ignored) {
                    plugin.getLogger().warning("Skipping corrupt market offer " + k);
                }
            }
        }
        for (Map<?, ?> m : c.getMapList("history")) {
            Deque<Double> d = new ArrayDeque<>();
            if (m.get("prices") instanceof List<?> l) for (Object o : l) d.add(((Number) o).doubleValue());
            history.put(String.valueOf(m.get("key")), d);
        }
    }

    public void save(boolean async) {
        if (file == null) return;
        YamlConfiguration c = file.clear();
        int i = 0;
        for (MarketChest mc : chests.values()) {
            String p = "chests." + (i++) + ".";
            c.set(p + "owner", mc.owner().toString());
            c.set(p + "world", mc.world());
            c.set(p + "x", mc.x());
            c.set(p + "y", mc.y());
            c.set(p + "z", mc.z());
        }
        i = 0;
        for (Map<String, MarketOffer> map : offers.values()) {
            for (MarketOffer o : map.values()) {
                String p = "offers." + (i++) + ".";
                c.set(p + "seller", o.seller().toString());
                c.set(p + "key", o.itemKey());
                c.set(p + "price", o.price());
                c.set(p + "item", o.template());
            }
        }
        List<Map<String, Object>> hist = new ArrayList<>();
        for (Map.Entry<String, Deque<Double>> e : history.entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", e.getKey());
            m.put("prices", new ArrayList<>(e.getValue()));
            hist.add(m);
        }
        c.set("history", hist);
        file.save(async);
    }

    // ------------------------------------------------------------------ items

    /** Market key of an item, or null when it cannot be traded. */
    public String itemKey(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return null;
        String custom = plugin.items().idOf(item);
        if (custom != null) return "custom:" + custom;
        if (plugin.cash().isCash(item)) return null;
        String base = plugin.compat().key(item.getType());
        if (new ItemStack(item.getType()).isSimilar(item)) return base;
        if (!cfg().getBoolean("allow-items-with-meta", false)) return null;
        return base + "#" + Integer.toHexString(item.getItemMeta() == null ? 0 : item.getItemMeta().hashCode());
    }

    private boolean tradeable(ItemStack item) {
        for (String b : cfg().getStringList("blacklist")) if (plugin.compat().matches(b, item.getType())) return false;
        return !plugin.mods().isModded(item.getType())
                || (cfg().getBoolean("allow-modded-items", true) && plugin.mods().integration("market"));
    }

    // ------------------------------------------------------------------ chests

    public int chestLimit(UUID player) {
        Town town = plugin.towns().townOf(player);
        return cfg().getInt("base-chest-limit", 3) + (int) plugin.upgrades().effect(town, "market-chest-limit");
    }

    public List<MarketChest> chestsOf(UUID owner) {
        List<MarketChest> out = new ArrayList<>();
        for (MarketChest c : chests.values()) if (c.owner().equals(owner)) out.add(c);
        return out;
    }

    public MarketChest chestAt(Location loc) {
        return chests.get(MarketChest.key(loc));
    }

    public Result addChest(Player player, Block block) {
        if (!plugin.isEnabled(Feature.MARKET)) return Result.fail("module-disabled");
        if (block == null || !(block.getState() instanceof Container)) return Result.fail("market.not-container");
        boolean allowed = false;
        for (String t : cfg().getStringList("allowed-containers")) if (plugin.compat().matches(t, block.getType())) allowed = true;
        if (!allowed) return Result.fail("market.not-container");
        for (Location part : chestParts(block)) {
            if (chests.containsKey(MarketChest.key(part))) return Result.fail("market.chest-already-added");
        }
        if (cfg().getBoolean("require-own-claim", true) && plugin.isEnabled(Feature.CLAIMS)) {
            Claim claim = plugin.claims().at(block.getLocation());
            if (claim == null || !claim.owner().equals(player.getUniqueId())) return Result.fail("market.chest-not-in-claim");
        }
        int limit = chestLimit(player.getUniqueId());
        if (chestsOf(player.getUniqueId()).size() >= limit) return Result.fail("market.chest-limit", "limit", limit);
        MarketChest mc = new MarketChest(player.getUniqueId(), block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        chests.put(mc.key(), mc);
        refreshChest(mc);
        save(true);
        return Result.ok("market.chest-added", "used", chestsOf(player.getUniqueId()).size(), "limit", limit);
    }

    public Result removeChest(Player player, Block block) {
        MarketChest mc = block == null ? null : chests.get(MarketChest.key(block.getLocation()));
        if (mc == null) return Result.fail("market.chest-not-registered");
        if (!mc.owner().equals(player.getUniqueId()) && !player.hasPermission("definitivetowns.admin")) {
            return Result.fail("market.not-your-chest");
        }
        removeChest(mc);
        return Result.ok("market.chest-removed");
    }

    public void removeChest(MarketChest mc) {
        chests.remove(mc.key());
        stockCache.remove(mc.key());
        save(true);
    }

    /** Both halves of a double chest (or just the block). */
    private List<Location> chestParts(Block block) {
        List<Location> parts = new ArrayList<>();
        parts.add(block.getLocation());
        if (block.getState() instanceof Chest chest && chest.getInventory().getHolder() instanceof DoubleChest dc) {
            if (dc.getLeftSide() instanceof Chest l) parts.add(l.getLocation());
            if (dc.getRightSide() instanceof Chest r) parts.add(r.getLocation());
        }
        return parts;
    }

    /** The registered market chest behind an open inventory, if any. */
    public MarketChest chestOf(Inventory inventory) {
        InventoryHolder holder = inventory.getHolder();
        if (holder instanceof DoubleChest dc) {
            if (dc.getLeftSide() instanceof Chest l && chestAt(l.getLocation()) != null) return chestAt(l.getLocation());
            if (dc.getRightSide() instanceof Chest r) return chestAt(r.getLocation());
            return null;
        }
        if (holder instanceof Container c) return chestAt(c.getLocation());
        return null;
    }

    private Inventory inventory(MarketChest mc, boolean load) {
        if (!load && !mc.isLoaded()) return null;
        Block b = mc.block();
        if (b == null) return null;
        if (!(b.getState() instanceof Container c)) {
            removeChest(mc); // container was destroyed
            return null;
        }
        return c.getInventory();
    }

    /** Re-counts the seller's offered items inside one chest (only when its chunk is loaded). */
    public void refreshChest(MarketChest mc) {
        Inventory inv = inventory(mc, false);
        if (inv == null) return;
        Map<String, Integer> counts = new HashMap<>();
        Map<String, MarketOffer> own = offers.getOrDefault(mc.owner(), Map.of());
        for (ItemStack it : inv.getContents()) {
            if (it == null) continue;
            for (MarketOffer o : own.values()) {
                if (o.matches(it)) {
                    counts.merge(o.itemKey(), it.getAmount(), Integer::sum);
                    break;
                }
            }
        }
        stockCache.put(mc.key(), counts);
    }

    public void refreshSeller(UUID seller) {
        for (MarketChest mc : chestsOf(seller)) refreshChest(mc);
    }

    public int stock(UUID seller, String itemKey) {
        int total = 0;
        for (MarketChest mc : chestsOf(seller)) total += stockCache.getOrDefault(mc.key(), Map.of()).getOrDefault(itemKey, 0);
        return total;
    }

    // ------------------------------------------------------------------ offers

    public Result setPrice(Player player, ItemStack hand, double price) {
        if (!plugin.isEnabled(Feature.MARKET)) return Result.fail("module-disabled");
        String key = itemKey(hand);
        if (key == null || !tradeable(hand)) return Result.fail("market.item-not-tradeable");
        double min = cfg().getDouble("min-price", 0.01), max = cfg().getDouble("max-price", 1_000_000);
        if (price < min || price > max) {
            return Result.fail("market.invalid-price", "min", plugin.economy().format(min), "max", plugin.economy().format(max));
        }
        Map<String, MarketOffer> own = offers.computeIfAbsent(player.getUniqueId(), x -> new LinkedHashMap<>());
        MarketOffer existing = own.get(key);
        if (existing != null) existing.setPrice(price);
        else own.put(key, new MarketOffer(player.getUniqueId(), key, hand, price));
        refreshSeller(player.getUniqueId());
        save(true);
        return Result.ok("market.price-set", "item", key, "price", plugin.economy().format(price));
    }

    public Result removeOffer(Player player, String itemKey) {
        Map<String, MarketOffer> own = offers.get(player.getUniqueId());
        if (own == null || own.remove(itemKey) == null) return Result.fail("market.no-offer");
        save(true);
        return Result.ok("market.offer-removed", "item", itemKey);
    }

    public Collection<MarketOffer> offersOf(UUID seller) {
        return offers.getOrDefault(seller, Map.of()).values();
    }

    private List<MarketOffer> offersFor(String itemKey) {
        List<MarketOffer> list = new ArrayList<>();
        for (Map<String, MarketOffer> m : offers.values()) {
            MarketOffer o = m.get(itemKey);
            if (o != null) list.add(o);
        }
        list.sort(Comparator.comparingDouble(MarketOffer::price));
        return list;
    }

    /**
     * Can this viewer see / buy this seller's wares? A resident sees their own settlement's market, plus the
     * markets of settlements it has a direct truce or trade agreement with (both need the "Politics" upgrade;
     * a partner's partners are not included). Players without a settlement only see others without one.
     * market.yml cross-town-requires-politics: false turns this off (everyone sees everything).
     */
    public boolean visible(UUID viewer, UUID seller) {
        if (viewer == null || !plugin.isEnabled(Feature.TOWN_UPGRADES) || !cfg().getBoolean("cross-town-requires-politics", true)) return true;
        Town own = plugin.towns().townOf(viewer);
        Town other = plugin.towns().townOf(seller);
        if (own == null || other == null) return own == other;
        if (own.id().equals(other.id())) return true;
        return plugin.diplomacy().marketPartners(own, other);
    }

    /** Everything in stock (no visibility rules). */
    public List<MarketEntry> listings() {
        return listings(null);
    }

    /** Aggregated listing of everything in stock that the viewer may see, cheapest first per item. */
    public List<MarketEntry> listings(UUID viewer) {
        for (MarketChest mc : new ArrayList<>(chests.values())) refreshChest(mc);
        Map<String, List<MarketOffer>> byKey = new LinkedHashMap<>();
        for (Map<String, MarketOffer> m : offers.values()) {
            for (MarketOffer o : m.values()) {
                if (visible(viewer, o.seller())) byKey.computeIfAbsent(o.itemKey(), k -> new ArrayList<>()).add(o);
            }
        }
        boolean showEmpty = cfg().getBoolean("show-out-of-stock", false);
        List<MarketEntry> out = new ArrayList<>();
        for (Map.Entry<String, List<MarketOffer>> e : byKey.entrySet()) {
            int stock = 0, sellers = 0;
            double best = Double.MAX_VALUE;
            for (MarketOffer o : e.getValue()) {
                int s = stock(o.seller(), o.itemKey());
                if (s <= 0) continue;
                stock += s;
                sellers++;
                best = Math.min(best, o.price());
            }
            if (stock <= 0 && !showEmpty) continue;
            Deque<Double> h = history.getOrDefault(e.getKey(), new ArrayDeque<>());
            double avg = h.stream().mapToDouble(Double::doubleValue).average().orElse(best == Double.MAX_VALUE ? 0 : best);
            double last = h.isEmpty() ? avg : h.peekLast();
            double trend = avg <= 0 ? 0 : (last - avg) / avg * 100.0;
            out.add(new MarketEntry(e.getKey(), e.getValue().get(0).template(), best == Double.MAX_VALUE ? 0 : best,
                    stock, sellers, avg, last, trend));
        }
        out.sort(Comparator.comparing(MarketEntry::itemKey));
        return out;
    }

    public double taxPercent(UUID seller) {
        Town town = plugin.towns().townOf(seller);
        return Math.max(0, cfg().getDouble("tax-percent", 5) - plugin.upgrades().effect(town, "market-tax-reduction"));
    }

    // ------------------------------------------------------------------ buying

    public Result buy(Player buyer, String itemKey, int amount) {
        if (!plugin.isEnabled(Feature.MARKET)) return Result.fail("module-disabled");
        if (!plugin.economy().available()) return Result.fail("economy-unavailable");
        if (amount <= 0) return Result.fail("invalid-amount");

        record Part(MarketOffer offer, int qty) {
        }
        List<Part> plan = new ArrayList<>();
        int need = amount;
        double cost = 0;
        for (MarketOffer o : offersFor(itemKey)) {
            if (need <= 0) break;
            if (o.seller().equals(buyer.getUniqueId()) && !cfg().getBoolean("allow-self-buy", false)) continue;
            if (!visible(buyer.getUniqueId(), o.seller())) continue; // other settlements' wares need Politics
            refreshSeller(o.seller());
            int q = Math.min(need, stock(o.seller(), itemKey));
            if (q <= 0) continue;
            plan.add(new Part(o, q));
            cost += q * o.price();
            need -= q;
        }
        if (plan.isEmpty()) return Result.fail("market.out-of-stock");
        int planned = amount - need;
        if (!plugin.economy().has(buyer, cost)) return Result.fail("not-enough-money", "amount", plugin.economy().format(cost));
        MarketPurchaseEvent event = new MarketPurchaseEvent(buyer, itemKey, planned, cost);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return Result.fail("action-cancelled");
        if (!plugin.economy().withdraw(buyer, cost)) return Result.fail("economy-error");

        int bought = 0;
        double spent = 0;
        boolean load = cfg().getBoolean("load-chunks-on-purchase", true);
        for (Part part : plan) {
            MarketOffer o = part.offer();
            int removed = takeFromChests(o, part.qty(), load);
            double value = removed * o.price();
            double refund = (part.qty() - removed) * o.price();
            if (refund > 0) plugin.economy().deposit(buyer, refund);
            if (removed <= 0) continue;
            bought += removed;
            spent += value;
            double tax = value * taxPercent(o.seller()) / 100.0;
            plugin.economy().deposit(Bukkit.getOfflinePlayer(o.seller()), value - tax);
            if (tax > 0 && "SELLER_TOWN".equalsIgnoreCase(cfg().getString("tax-destination", "SELLER_TOWN"))) {
                Town town = plugin.towns().townOf(o.seller());
                if (town != null) plugin.treasury().addCapped(town, tax);
            }
            recordTrade(itemKey, o.price());
            give(buyer, o.template(), removed);
            Player seller = Bukkit.getPlayer(o.seller());
            if (seller != null) {
                plugin.messages().send(seller, "market.sold", "amount", removed, "item", itemKey,
                        "price", plugin.economy().format(value - tax), "buyer", buyer.getName());
            }
        }
        save(true);
        if (bought <= 0) return Result.fail("market.out-of-stock");
        return Result.ok("market.bought", "amount", bought, "item", itemKey, "price", plugin.economy().format(spent));
    }

    private int takeFromChests(MarketOffer offer, int qty, boolean load) {
        int left = qty;
        for (MarketChest mc : chestsOf(offer.seller())) {
            if (left <= 0) break;
            Inventory inv = inventory(mc, load);
            if (inv == null) continue;
            ItemStack[] contents = inv.getContents();
            for (int i = 0; i < contents.length && left > 0; i++) {
                ItemStack it = contents[i];
                if (!offer.matches(it)) continue;
                int take = Math.min(left, it.getAmount());
                it.setAmount(it.getAmount() - take);
                inv.setItem(i, it.getAmount() <= 0 ? null : it);
                left -= take;
            }
            refreshChest(mc);
        }
        return qty - left;
    }

    private void give(Player p, ItemStack template, int amount) {
        int max = Math.max(1, template.getMaxStackSize());
        while (amount > 0) {
            ItemStack stack = template.clone();
            int n = Math.min(max, amount);
            stack.setAmount(n);
            amount -= n;
            p.getInventory().addItem(stack).values().forEach(l -> p.getWorld().dropItemNaturally(p.getLocation(), l));
        }
    }

    private void recordTrade(String itemKey, double unitPrice) {
        Deque<Double> d = history.computeIfAbsent(itemKey, k -> new ArrayDeque<>());
        d.addLast(unitPrice);
        int size = Math.max(1, cfg().getInt("price-history-size", 50));
        while (d.size() > size) d.removeFirst();
    }

    public String displayName(String itemKey) {
        String k = itemKey.contains("#") ? itemKey.substring(0, itemKey.indexOf('#')) : itemKey;
        k = k.startsWith("minecraft:") ? k.substring(10) : k;
        return k.replace("custom:", "").replace('_', ' ').toLowerCase(Locale.ROOT);
    }
}
