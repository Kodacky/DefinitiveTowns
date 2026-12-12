package com.definitivetowns.exchange;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.storage.YamlFile;
import com.definitivetowns.util.Result;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The Exchange (exchange.yml, modules.exchange): a stock-market style order book for farmable goods. Sellers put
 * items on the market at a price per item (the items leave their inventory and wait in the market). Buyers always
 * get the cheapest items first: when every item at $0.25 is bought, the price moves up to the next lowest sell
 * order. Sellers are paid straight into their wallet, online or not. Only plain, stackable goods (wood, stone,
 * crops, mob drops...) - no tools, weapons, armour or other single items (exchange.yml allowed-items).
 * Saved in exchange-data.yml. /dt admin markettest adds simulated sell orders for testing (never saved).
 */
public final class ExchangeService {
    /** One sell order: {@code amount} items still for sale at {@code price} each. */
    public static final class Order {
        public final String id;
        public final UUID seller;
        public final Material item;
        public final double price;
        public int amount;
        public final long created;
        public final boolean simulated;

        Order(String id, UUID seller, Material item, double price, int amount, long created, boolean simulated) {
            this.id = id;
            this.seller = seller;
            this.item = item;
            this.price = price;
            this.amount = amount;
            this.created = created;
            this.simulated = simulated;
        }
    }

    /** Cost of buying up to {@code amount}: how many can be bought and what it costs. */
    public record Quote(int amount, double cost) {
    }

    /** A price level of an item's order book: price and how many items wait at it. */
    public record Level(double price, int amount) {
    }

    public static final UUID MARKET_TEST = new UUID(0, 0);

    private final DefinitiveTowns plugin;
    private final Map<Material, List<Order>> book = new LinkedHashMap<>();
    private YamlFile file;
    private boolean simulation;

    public ExchangeService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private YamlConfiguration cfg() {
        return plugin.configs().get("exchange.yml");
    }

    // ------------------------------------------------------------------ storage

    public void load() {
        book.clear();
        file = plugin.storage().file("exchange-data.yml");
        ConfigurationSection orders = file.cfg().getConfigurationSection("orders");
        if (orders == null) return;
        for (String id : orders.getKeys(false)) {
            ConfigurationSection o = orders.getConfigurationSection(id);
            if (o == null) continue;
            Material m = plugin.compat().material(o.getString("item"));
            int amount = o.getInt("amount");
            if (m == null || amount <= 0) continue;
            try {
                add(new Order(id, UUID.fromString(o.getString("seller", "")), m, o.getDouble("price"), amount, o.getLong("created"), false));
            } catch (IllegalArgumentException ignored) {
                // broken seller id
            }
        }
    }

    public void save(boolean async) {
        if (file == null) return;
        YamlConfiguration out = file.clear();
        for (List<Order> list : book.values()) {
            for (Order o : list) {
                if (o.simulated) continue;
                String p = "orders." + o.id + ".";
                out.set(p + "seller", o.seller.toString());
                out.set(p + "item", plugin.compat().key(o.item));
                out.set(p + "price", o.price);
                out.set(p + "amount", o.amount);
                out.set(p + "created", o.created);
            }
        }
        file.save(async);
    }

    private void add(Order o) {
        List<Order> list = book.computeIfAbsent(o.item, k -> new ArrayList<>());
        list.add(o);
        // cheapest first, older first at the same price
        list.sort(Comparator.comparingDouble((Order x) -> x.price).thenComparingLong(x -> x.created));
    }

    // ------------------------------------------------------------------ what may be sold

    /** Plain, stackable goods only (exchange.yml allowed-items). */
    public boolean allowed(ItemStack it) {
        if (it == null || it.getType().isAir() || !it.getType().isItem()) return false;
        if (!it.isSimilar(new ItemStack(it.getType()))) return false; // renamed, enchanted, custom...
        Material m = it.getType();
        var c = cfg();
        for (String a : c.getStringList("allowed-items.always")) if (plugin.compat().materials(a).contains(m)) return true;
        for (String d : c.getStringList("allowed-items.never")) {
            if (d.contains("*")) {
                String regex = d.toUpperCase(Locale.ROOT).replace("*", ".*");
                if (m.name().matches(regex)) return false;
            } else if (plugin.compat().materials(d).contains(m)) return false;
        }
        if (!c.getBoolean("allowed-items.modded", true) && !plugin.compat().key(m).startsWith("minecraft:")) return false;
        return m.getMaxStackSize() >= c.getInt("allowed-items.min-stack-size", 16);
    }

    // ------------------------------------------------------------------ reading the book

    /**
     * Items on the market, sorted like NEI's item list: vanilla first, then by mod, each in registry order.
     * {@code filter} (may be null) keeps items whose name or id contains it.
     */
    public List<Material> listed(String filter) {
        List<Material> out = new ArrayList<>();
        for (var e : book.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            if (filter != null && !filter.isBlank()) {
                String f = filter.toLowerCase(Locale.ROOT).replace(' ', '_');
                String name = Text.pretty(e.getKey().name()).toLowerCase(Locale.ROOT).replace(' ', '_');
                if (!name.contains(f) && !plugin.compat().key(e.getKey()).contains(f)) continue;
            }
            out.add(e.getKey());
        }
        out.sort(Comparator.comparing((Material m) -> !plugin.compat().key(m).startsWith("minecraft:"))
                .thenComparing(m -> plugin.compat().key(m).split(":")[0])
                .thenComparingInt(Enum::ordinal));
        return out;
    }

    private List<Order> orders(Material m) {
        return book.getOrDefault(m, List.of());
    }

    /** Price levels, cheapest first (up to {@code max}). */
    public List<Level> levels(Material m, int max) {
        Map<Double, Integer> levels = new LinkedHashMap<>();
        for (Order o : orders(m)) levels.merge(o.price, o.amount, Integer::sum);
        List<Level> out = new ArrayList<>();
        for (var e : levels.entrySet()) {
            if (out.size() >= max) break;
            out.add(new Level(e.getKey(), e.getValue()));
        }
        return out;
    }

    public double bestPrice(Material m) {
        List<Order> l = orders(m);
        return l.isEmpty() ? -1 : l.get(0).price;
    }

    public int stock(Material m) {
        int n = 0;
        for (Order o : orders(m)) n += o.amount;
        return n;
    }

    public int sellers(Material m) {
        return (int) orders(m).stream().map(o -> o.seller).distinct().count();
    }

    private boolean selfBuy() {
        return cfg().getBoolean("allow-self-buy", false);
    }

    /** What buying up to {@code amount} would cost the player (own orders skipped unless allow-self-buy). */
    public Quote quote(Player p, Material m, int amount) {
        int left = amount;
        double cost = 0;
        for (Order o : orders(m)) {
            if (left <= 0) break;
            if (!selfBuy() && o.seller.equals(p.getUniqueId())) continue;
            int take = Math.min(left, o.amount);
            cost += take * o.price;
            left -= take;
        }
        return new Quote(amount - left, round(cost));
    }

    public List<Order> ordersOf(UUID seller) {
        List<Order> out = new ArrayList<>();
        for (List<Order> l : book.values()) for (Order o : l) if (o.seller.equals(seller)) out.add(o);
        out.sort(Comparator.comparingLong(o -> o.created));
        return out;
    }

    // ------------------------------------------------------------------ trading

    /** Buys up to {@code amount}, cheapest first. Paid from the wallet; sellers are paid into theirs. */
    public Result buy(Player p, Material m, int amount) {
        if (amount <= 0) return Result.fail("invalid-amount");
        var eco = plugin.economy();
        if (!eco.available()) return Result.fail("economy-unavailable");
        Quote q = quote(p, m, amount);
        if (q.amount() <= 0) return Result.fail("exchange.sold-out", "item", Text.pretty(m.name()));
        if (!eco.has(p, q.cost())) return Result.fail("exchange.not-enough-money", "money", eco.format(q.cost()), "amount", q.amount(),
                "item", Text.pretty(m.name()));
        if (!eco.withdraw(p, q.cost())) return Result.fail("economy-error");
        double tax = cfg().getDouble("tax-percent", 0) / 100.0;
        int left = q.amount();
        Map<UUID, double[]> paid = new HashMap<>(); // seller -> {items, money}
        var it = book.get(m).iterator();
        while (it.hasNext() && left > 0) {
            Order o = it.next();
            if (!selfBuy() && o.seller.equals(p.getUniqueId())) continue;
            int take = Math.min(left, o.amount);
            o.amount -= take;
            left -= take;
            if (!o.simulated) {
                double money = round(take * o.price * (1 - tax));
                double[] sum = paid.computeIfAbsent(o.seller, k -> new double[2]);
                sum[0] += take;
                sum[1] += money;
            }
            if (o.amount <= 0) it.remove();
        }
        for (var e : paid.entrySet()) {
            OfflinePlayer seller = Bukkit.getOfflinePlayer(e.getKey());
            eco.deposit(seller, e.getValue()[1]);
            Player online = seller.getPlayer();
            if (online != null) plugin.messages().send(online, "exchange.sold", "amount", (int) e.getValue()[0],
                    "item", Text.pretty(m.name()), "money", eco.format(e.getValue()[1]), "buyer", p.getName());
        }
        give(p, m, q.amount());
        save(true);
        return Result.ok("exchange.bought", "amount", q.amount(), "item", Text.pretty(m.name()), "money", eco.format(q.cost()));
    }

    /** Puts {@code amount} plain items from the player's inventory on the market at {@code price} each. */
    public Result list(Player p, Material m, int amount, double price) {
        var c = cfg();
        if (!allowed(new ItemStack(m))) return Result.fail("exchange.not-allowed");
        double min = c.getDouble("min-price", 0.01), max = c.getDouble("max-price", 1_000_000);
        if (price < min || price > max) return Result.fail("exchange.bad-price", "min", plugin.economy().format(min), "max", plugin.economy().format(max));
        int limit = c.getInt("max-orders-per-player", 50);
        if (ordersOf(p.getUniqueId()).size() >= limit) return Result.fail("exchange.too-many-orders", "limit", limit);
        int have = count(p, m);
        if (amount <= 0 || amount > have) return Result.fail("exchange.bad-amount", "max", have);
        take(p, m, amount);
        String id = Long.toString(System.currentTimeMillis(), 36) + Integer.toString(ThreadLocalRandom.current().nextInt(1296), 36);
        add(new Order(id, p.getUniqueId(), m, round(price), amount, System.currentTimeMillis(), false));
        save(true);
        return Result.ok("exchange.listed", "amount", amount, "item", Text.pretty(m.name()), "price", plugin.economy().format(round(price)));
    }

    /** Takes a sell order off the market; the items that are left go back to the seller. */
    public Result cancel(Player p, String orderId) {
        for (List<Order> l : book.values()) {
            for (var it = l.iterator(); it.hasNext(); ) {
                Order o = it.next();
                if (!o.id.equals(orderId) || !o.seller.equals(p.getUniqueId())) continue;
                it.remove();
                give(p, o.item, o.amount);
                save(true);
                return Result.ok("exchange.cancelled", "amount", o.amount, "item", Text.pretty(o.item.name()));
            }
        }
        return Result.fail("exchange.no-order");
    }

    public int count(Player p, Material m) {
        int n = 0;
        ItemStack plain = new ItemStack(m);
        for (ItemStack it : p.getInventory().getStorageContents()) if (it != null && it.isSimilar(plain)) n += it.getAmount();
        return n;
    }

    private void take(Player p, Material m, int amount) {
        ItemStack plain = new ItemStack(m);
        ItemStack[] contents = p.getInventory().getStorageContents();
        int left = amount;
        for (int i = 0; i < contents.length && left > 0; i++) {
            if (contents[i] == null || !contents[i].isSimilar(plain)) continue;
            int t = Math.min(left, contents[i].getAmount());
            left -= t;
            if (t >= contents[i].getAmount()) contents[i] = null;
            else contents[i].setAmount(contents[i].getAmount() - t);
        }
        p.getInventory().setStorageContents(contents);
    }

    private void give(Player p, Material m, int amount) {
        int left = amount;
        while (left > 0) {
            int n = Math.min(left, m.getMaxStackSize());
            left -= n;
            p.getInventory().addItem(new ItemStack(m, n)).values().forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
        }
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    // ------------------------------------------------------------------ test market

    public boolean simulation() {
        return simulation;
    }

    /**
     * /dt admin markettest: turns simulated sell orders on or off (exchange.yml test-market). Each test item gets a
     * few price levels around its base price, so buying shows the price climbing. Never saved; buying from them
     * gives real items and the money goes nowhere.
     */
    public boolean toggleSimulation() {
        simulation = !simulation;
        for (List<Order> l : book.values()) l.removeIf(o -> o.simulated);
        book.values().removeIf(List::isEmpty);
        if (simulation) {
            ConfigurationSection items = cfg().getConfigurationSection("test-market.items");
            int levels = Math.max(1, cfg().getInt("test-market.price-levels", 4));
            ThreadLocalRandom r = ThreadLocalRandom.current();
            long now = System.currentTimeMillis();
            if (items != null) {
                for (String key : items.getKeys(false)) {
                    Material m = plugin.compat().material(key);
                    if (m == null) continue;
                    double base = items.getDouble(key);
                    for (int i = 0; i < levels; i++) {
                        double price = round(base * (1 + i * r.nextDouble(0.05, 0.25)));
                        add(new Order("test" + key + i, MARKET_TEST, m, Math.max(0.01, price), r.nextInt(16, 257), now + i, true));
                    }
                }
            }
        }
        return simulation;
    }
}
