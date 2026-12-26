package com.definitivetowns.market;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.storage.YamlFile;
import com.definitivetowns.util.Result;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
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
 * The Flea Market (flea-market.yml, modules.flea-market): a stock-market style order book for farmable goods. Sellers put
 * items on the market at a price per item (the items leave their inventory and wait in the market). Buyers always
 * get the cheapest items first: when every item at $0.25 is bought, the price moves up to the next lowest sell
 * order. Sellers are paid straight into their wallet, online or not. Only plain, stackable goods (wood, stone,
 * crops, mob drops...) - no tools, weapons, armour or other single items (flea-market.yml allowed-items).
 * Saved in flea-market-data.yml. /dt admin markettest adds simulated sell orders for testing (never saved).
 * <p>Who trades with whom ({@link #trades}): members of the same town, and towns with peace or a trade treaty
 * with each other (direct partners only - a partner's partners stay out). Everything a player sees, buys and
 * fills is limited to that circle; the price history and its 1H / 1D / 1W / 1M change are realm-wide.</p>
 */
public final class FleaMarketService {
    /** One sell order: {@code amount} items still for sale at {@code price} each. */
    public static final class Order {
        public final String id;
        public final UUID seller;
        public final Material item;
        public final double price;
        public int amount;
        /** items put on the market at first */
        public final int listed;
        /** items sold so far */
        public int sold;
        /** money earned and not claimed yet (the hopper in "Your Stock") */
        public double unclaimed;
        public final long created;
        public final boolean simulated;

        Order(String id, UUID seller, Material item, double price, int amount, int listed, int sold, double unclaimed, long created, boolean simulated) {
            this.id = id;
            this.seller = seller;
            this.item = item;
            this.price = price;
            this.amount = amount;
            this.listed = listed;
            this.sold = sold;
            this.unclaimed = unclaimed;
            this.created = created;
            this.simulated = simulated;
        }

        public boolean soldOut() {
            return amount <= 0;
        }
    }

    /** A seller's lifetime numbers (the sign in "Your Stock"). */
    public static final class Stats {
        public long sold;
        public double earned;
    }

    /**
     * A buy order: the buyer wants {@code wanted} items at up to {@code price} each. The money for all of it waits
     * in escrow; it is filled from sell orders at or below the price (cheapest first, paying the seller's price) and
     * by new sell orders at or below it (paying the buy order's price). Bought items wait in the order until the
     * buyer collects them.
     */
    public static final class Bid {
        public final String id;
        public final UUID buyer;
        public final Material item;
        public final double price;
        public final int wanted;
        public int filled;
        public int waiting;
        public double escrow;
        public boolean active;
        public final long created;

        Bid(String id, UUID buyer, Material item, double price, int wanted, int filled, int waiting, double escrow, boolean active, long created) {
            this.id = id;
            this.buyer = buyer;
            this.item = item;
            this.price = price;
            this.wanted = wanted;
            this.filled = filled;
            this.waiting = waiting;
            this.escrow = escrow;
            this.active = active;
            this.created = created;
        }

        public int remaining() {
            return Math.max(0, wanted - filled);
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
    /** buy orders per item, highest price first, older first at the same price */
    private final Map<Material, List<Bid>> bids = new LinkedHashMap<>();
    /** sold-out sell orders whose money isn't claimed yet, per seller */
    private final Map<UUID, List<Order>> soldOut = new HashMap<>();
    private final Map<UUID, Stats> stats = new HashMap<>();

    /** A market price at a moment (real time); sim = it came from the test market (never saved). */
    private record Point(long time, double price, boolean sim) {
    }

    /** item -> its lowest offer price every time it changed, oldest first (for the 1H / 1D / 1W / 1M change) */
    private final Map<Material, List<Point>> history = new HashMap<>();
    private YamlFile file;
    private boolean simulation;

    public FleaMarketService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private YamlConfiguration cfg() {
        return plugin.configs().get("flea-market.yml");
    }

    // ------------------------------------------------------------------ storage

    public void load() {
        book.clear();
        bids.clear();
        soldOut.clear();
        stats.clear();
        history.clear();
        // the market was called the Exchange before 0.28.9: keep its data
        java.io.File dir = new java.io.File(plugin.getDataFolder(), "data");
        java.io.File old = new java.io.File(dir, "exchange-data.yml");
        java.io.File now = new java.io.File(dir, "flea-market-data.yml");
        if (old.exists() && !now.exists() && !old.renameTo(now)) plugin.getLogger().warning("Could not rename " + old + " to " + now.getName());
        file = plugin.storage().file("flea-market-data.yml");
        ConfigurationSection bidSec = file.cfg().getConfigurationSection("bids");
        if (bidSec != null) {
            for (String id : bidSec.getKeys(false)) {
                ConfigurationSection b = bidSec.getConfigurationSection(id);
                if (b == null) continue;
                Material m = plugin.compat().material(b.getString("item"));
                if (m == null) { // e.g. its mod was removed
                    file.entrySkipped();
                    continue;
                }
                try {
                    addBid(new Bid(id, UUID.fromString(b.getString("buyer", "")), m, b.getDouble("price"), b.getInt("wanted"),
                            b.getInt("filled"), b.getInt("waiting"), b.getDouble("escrow"), b.getBoolean("active"), b.getLong("created")));
                } catch (IllegalArgumentException brokenBuyer) {
                    file.entrySkipped();
                }
            }
        }
        ConfigurationSection hist = file.cfg().getConfigurationSection("history");
        if (hist != null) {
            for (String key : hist.getKeys(false)) {
                Material m = plugin.compat().material(key.replace('|', ':'));
                if (m == null) continue;
                List<Point> points = new ArrayList<>();
                for (String raw : hist.getStringList(key)) {
                    String[] parts = raw.split("@");
                    try {
                        points.add(new Point(Long.parseLong(parts[0]), Double.parseDouble(parts[1]), false));
                    } catch (RuntimeException ignored) {
                        // broken entry
                    }
                }
                if (!points.isEmpty()) history.put(m, points);
            }
        }
        ConfigurationSection st = file.cfg().getConfigurationSection("stats");
        if (st != null) {
            for (String id : st.getKeys(false)) {
                try {
                    Stats s = new Stats();
                    s.sold = st.getLong(id + ".sold");
                    s.earned = st.getDouble(id + ".earned");
                    stats.put(UUID.fromString(id), s);
                } catch (IllegalArgumentException ignored) {
                    // broken id
                }
            }
        }
        ConfigurationSection orders = file.cfg().getConfigurationSection("orders");
        if (orders == null) return;
        for (String id : orders.getKeys(false)) {
            ConfigurationSection o = orders.getConfigurationSection(id);
            if (o == null) continue;
            Material m = plugin.compat().material(o.getString("item"));
            int amount = o.getInt("amount");
            double unclaimed = o.getDouble("unclaimed");
            if (amount <= 0 && unclaimed <= 0) continue;
            if (m == null) { // e.g. its mod was removed
                file.entrySkipped();
                continue;
            }
            try {
                Order order = new Order(id, UUID.fromString(o.getString("seller", "")), m, o.getDouble("price"), amount,
                        o.getInt("listed", amount), o.getInt("sold"), unclaimed, o.getLong("created"), false);
                if (amount > 0) add(order);
                else soldOut.computeIfAbsent(order.seller, k -> new ArrayList<>()).add(order);
            } catch (IllegalArgumentException brokenSeller) {
                file.entrySkipped();
            }
        }
    }

    public void save(boolean async) {
        if (file == null) return;
        recordPrices();
        YamlConfiguration out = file.clear();
        for (var e : history.entrySet()) {
            List<String> raw = new ArrayList<>();
            for (Point pt : e.getValue()) if (!pt.sim()) raw.add(pt.time() + "@" + pt.price());
            if (!raw.isEmpty()) out.set("history." + plugin.compat().key(e.getKey()).replace(':', '|'), raw);
        }
        List<Order> all = new ArrayList<>();
        for (List<Order> list : book.values()) all.addAll(list);
        for (List<Order> list : soldOut.values()) all.addAll(list);
        for (Order o : all) {
            if (o.simulated) continue;
            String p = "orders." + o.id + ".";
            out.set(p + "seller", o.seller.toString());
            out.set(p + "item", plugin.compat().key(o.item));
            out.set(p + "price", o.price);
            out.set(p + "amount", o.amount);
            out.set(p + "listed", o.listed);
            out.set(p + "sold", o.sold);
            out.set(p + "unclaimed", o.unclaimed);
            out.set(p + "created", o.created);
        }
        for (var e : stats.entrySet()) {
            out.set("stats." + e.getKey() + ".sold", e.getValue().sold);
            out.set("stats." + e.getKey() + ".earned", e.getValue().earned);
        }
        for (List<Bid> list : bids.values()) {
            for (Bid b : list) {
                String p = "bids." + b.id + ".";
                out.set(p + "buyer", b.buyer.toString());
                out.set(p + "item", plugin.compat().key(b.item));
                out.set(p + "price", b.price);
                out.set(p + "wanted", b.wanted);
                out.set(p + "filled", b.filled);
                out.set(p + "waiting", b.waiting);
                out.set(p + "escrow", b.escrow);
                out.set(p + "active", b.active);
                out.set(p + "created", b.created);
            }
        }
        file.save(async);
    }

    /** Items moved between a player and the market: both are saved now, so a crash can't copy or lose them. */
    private void saveTrade(Player p) {
        save(true);
        p.saveData();
    }

    /** Notes every item whose lowest offer price changed (called on every save, i.e. after every trade). */
    private void recordPrices() {
        long now = System.currentTimeMillis();
        long keep = now - cfg().getLong("price-history-days", 35) * 86_400_000L;
        for (var e : book.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            Order best = e.getValue().get(0);
            List<Point> points = history.computeIfAbsent(e.getKey(), k -> new ArrayList<>());
            if (points.isEmpty() || points.get(points.size() - 1).price() != best.price) points.add(new Point(now, best.price, best.simulated));
        }
        for (List<Point> points : history.values()) {
            // older than needed: keep only the last one before the cut (the price back then)
            while (points.size() > 1 && points.get(1).time() < keep) points.remove(0);
        }
    }

    /**
     * Market price for a player: the lowest offer they can buy, else the realm's last known price. -1 = never traded.
     */
    public double marketPrice(UUID viewer, Material m) {
        double best = bestPrice(viewer, m);
        return best > 0 ? best : lastPrice(m);
    }

    /** The realm's last recorded price (lowest offer anywhere), -1 = never traded. */
    private double lastPrice(Material m) {
        List<Order> all = book.getOrDefault(m, List.of());
        if (!all.isEmpty()) return all.get(0).price;
        List<Point> points = history.get(m);
        return points == null || points.isEmpty() ? -1 : points.get(points.size() - 1).price();
    }

    /**
     * Whether two players trade on the market: the same player or town, or towns with peace or a trade treaty
     * (diplomacy). Simulated test orders trade with everyone; players without a town only with themselves.
     */
    public boolean trades(UUID a, UUID b) {
        if (a.equals(b) || a.equals(MARKET_TEST) || b.equals(MARKET_TEST)) return true;
        var ta = plugin.towns().townOf(a);
        var tb = plugin.towns().townOf(b);
        if (ta == null || tb == null) return false;
        if (ta.id().equals(tb.id())) return true;
        var r = plugin.diplomacy().relation(ta, tb);
        return r == com.definitivetowns.town.DiplomacyService.Relation.PEACE || r == com.definitivetowns.town.DiplomacyService.Relation.TRADE;
    }

    /** Price change in percent against {@code millis} ago, or null when the item has no price that old. */
    public Double change(Material m, long millis) {
        List<Point> points = history.get(m);
        double now = lastPrice(m);
        if (points == null || points.isEmpty() || now <= 0) return null;
        long at = System.currentTimeMillis() - millis;
        Double then = null;
        for (Point pt : points) {
            if (pt.time() > at) break;
            then = pt.price();
        }
        if (then == null || then <= 0) return null;
        return (now - then) / then * 100.0;
    }

    private void addBid(Bid b) {
        List<Bid> list = bids.computeIfAbsent(b.item, k -> new ArrayList<>());
        list.add(b);
        list.sort(Comparator.comparingDouble((Bid x) -> -x.price).thenComparingLong(x -> x.created));
    }

    private void add(Order o) {
        List<Order> list = book.computeIfAbsent(o.item, k -> new ArrayList<>());
        list.add(o);
        // cheapest first, older first at the same price
        list.sort(Comparator.comparingDouble((Order x) -> x.price).thenComparingLong(x -> x.created));
    }

    // ------------------------------------------------------------------ what may be sold

    /** Plain, stackable goods only (flea-market.yml allowed-items). */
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
    public List<Material> listed(UUID viewer, String filter) {
        // items with sell offers, and items with buy orders (so buyers can always reach theirs) - in the viewer's circle
        java.util.Set<Material> all = new java.util.LinkedHashSet<>();
        for (var e : book.entrySet()) if (!orders(viewer, e.getKey()).isEmpty()) all.add(e.getKey());
        for (var e : bids.entrySet()) for (Bid b : e.getValue()) if (trades(viewer, b.buyer)) all.add(e.getKey());
        List<Material> out = new ArrayList<>();
        for (Material m : all) {
            if (filter != null && !filter.isBlank()) {
                String f = filter.toLowerCase(Locale.ROOT).replace(' ', '_');
                String name = Text.pretty(m.name()).toLowerCase(Locale.ROOT).replace(' ', '_');
                if (!name.contains(f) && !plugin.compat().key(m).contains(f)) continue;
            }
            out.add(m);
        }
        out.sort(Comparator.comparing((Material m) -> !plugin.compat().key(m).startsWith("minecraft:"))
                .thenComparing(m -> plugin.compat().key(m).split(":")[0])
                .thenComparingInt(Enum::ordinal));
        return out;
    }

    /** The sell orders of an item the viewer can buy, cheapest first. */
    private List<Order> orders(UUID viewer, Material m) {
        List<Order> out = new ArrayList<>();
        for (Order o : book.getOrDefault(m, List.of())) if (trades(viewer, o.seller)) out.add(o);
        return out;
    }

    /** Price levels, cheapest first (up to {@code max}). */
    public List<Level> levels(UUID viewer, Material m, int max) {
        Map<Double, Integer> levels = new LinkedHashMap<>();
        for (Order o : orders(viewer, m)) levels.merge(o.price, o.amount, Integer::sum);
        List<Level> out = new ArrayList<>();
        for (var e : levels.entrySet()) {
            if (out.size() >= max) break;
            out.add(new Level(e.getKey(), e.getValue()));
        }
        return out;
    }

    public double bestPrice(UUID viewer, Material m) {
        List<Order> l = orders(viewer, m);
        return l.isEmpty() ? -1 : l.get(0).price;
    }

    public int stock(UUID viewer, Material m) {
        int n = 0;
        for (Order o : orders(viewer, m)) n += o.amount;
        return n;
    }

    public int sellers(UUID viewer, Material m) {
        return (int) orders(viewer, m).stream().map(o -> o.seller).distinct().count();
    }

    private boolean selfBuy() {
        return cfg().getBoolean("allow-self-buy", false);
    }

    /** What buying up to {@code amount} would cost the player (own orders skipped unless allow-self-buy). */
    public Quote quote(Player p, Material m, int amount) {
        int left = amount;
        double cost = 0;
        for (Order o : orders(p.getUniqueId(), m)) {
            if (left <= 0) break;
            if (!selfBuy() && o.seller.equals(p.getUniqueId())) continue;
            int take = Math.min(left, o.amount);
            cost += take * o.price;
            left -= take;
        }
        return new Quote(amount - left, round(cost));
    }

    /** A seller's offers, oldest first: the ones on the market and the sold-out ones with money to claim. */
    public List<Order> ordersOf(UUID seller) {
        List<Order> out = new ArrayList<>();
        for (List<Order> l : book.values()) for (Order o : l) if (o.seller.equals(seller)) out.add(o);
        out.addAll(soldOut.getOrDefault(seller, List.of()));
        out.sort(Comparator.comparingLong(o -> o.created));
        return out;
    }

    /** Offers still on the market (they count against max-orders-per-player). */
    private int activeOrders(UUID seller) {
        int n = 0;
        for (List<Order> l : book.values()) for (Order o : l) if (o.seller.equals(seller)) n++;
        return n;
    }

    public Stats stats(UUID seller) {
        return stats.computeIfAbsent(seller, k -> new Stats());
    }

    /** Items a seller has on the market right now. */
    public int onMarket(UUID seller) {
        int n = 0;
        for (List<Order> l : book.values()) for (Order o : l) if (o.seller.equals(seller)) n += o.amount;
        return n;
    }

    /** Money waiting for the seller to claim. */
    public double unclaimed(UUID seller) {
        double sum = 0;
        for (Order o : ordersOf(seller)) sum += o.unclaimed;
        return round(sum);
    }

    /** The hopper: every unclaimed sale goes into the wallet; sold-out offers disappear. */
    public Result claim(Player p) {
        double sum = unclaimed(p.getUniqueId());
        if (sum <= 0) return Result.fail("flea-market.nothing-to-claim");
        if (!plugin.economy().deposit(p, sum)) return Result.fail("economy-error");
        for (Order o : ordersOf(p.getUniqueId())) o.unclaimed = 0;
        soldOut.remove(p.getUniqueId());
        save(true);
        return Result.ok("flea-market.claimed", "money", plugin.economy().format(sum));
    }

    /**
     * {@code take} items of a sell offer are sold at {@code unit} each: the money (minus tax) waits in the offer
     * until the seller claims it. Returns true when the offer is sold out (the caller removes it from the book).
     */
    private boolean sell(Order o, int take, double unit, String buyerName) {
        o.amount -= take;
        o.sold += take;
        if (!o.simulated) {
            double money = round(take * unit * (1 - cfg().getDouble("tax-percent", 0) / 100.0));
            o.unclaimed = round(o.unclaimed + money);
            Stats s = stats(o.seller);
            s.sold += take;
            s.earned = round(s.earned + money);
            Player online = Bukkit.getPlayer(o.seller);
            if (online != null) plugin.messages().send(online, "flea-market.sold", "amount", take, "item", Text.pretty(o.item.name()),
                    "money", plugin.economy().format(money), "buyer", buyerName);
        }
        if (o.amount > 0) return false;
        if (!o.simulated) soldOut.computeIfAbsent(o.seller, k -> new ArrayList<>()).add(o);
        return true;
    }

    // ------------------------------------------------------------------ trading

    /** Buys up to {@code amount}, cheapest first. Paid from the wallet; sellers are paid into theirs. */
    public Result buy(Player p, Material m, int amount) {
        if (amount <= 0) return Result.fail("invalid-amount");
        var eco = plugin.economy();
        if (!eco.available()) return Result.fail("economy-unavailable");
        amount = Math.min(amount, space(p, m)); // never more than fits in the inventory
        if (amount <= 0) return Result.fail("flea-market.inventory-full");
        Quote q = quote(p, m, amount);
        if (q.amount() <= 0) return Result.fail("flea-market.sold-out", "item", Text.pretty(m.name()));
        if (!eco.has(p, q.cost())) return Result.fail("flea-market.not-enough-money", "money", eco.format(q.cost()), "amount", q.amount(),
                "item", Text.pretty(m.name()));
        if (!eco.withdraw(p, q.cost())) return Result.fail("economy-error");
        int left = q.amount();
        var it = book.get(m).iterator();
        while (it.hasNext() && left > 0) {
            Order o = it.next();
            if (!selfBuy() && o.seller.equals(p.getUniqueId())) continue;
            if (!trades(p.getUniqueId(), o.seller)) continue;
            int take = Math.min(left, o.amount);
            left -= take;
            if (sell(o, take, o.price, p.getName())) it.remove();
        }
        give(p, m, q.amount());
        saveTrade(p);
        return Result.ok("flea-market.bought", "amount", q.amount(), "item", Text.pretty(m.name()), "money", eco.format(q.cost()));
    }

    /** Puts {@code amount} plain items from the player's inventory on the market at {@code price} each. */
    public Result list(Player p, Material m, int amount, double price) {
        var c = cfg();
        if (!allowed(new ItemStack(m))) return Result.fail("flea-market.not-allowed");
        double min = c.getDouble("min-price", 0.01), max = c.getDouble("max-price", 1_000_000);
        if (price < min || price > max) return Result.fail("flea-market.bad-price", "min", plugin.economy().format(min), "max", plugin.economy().format(max));
        int limit = c.getInt("max-orders-per-player", 50);
        if (activeOrders(p.getUniqueId()) >= limit) return Result.fail("flea-market.too-many-orders", "limit", limit);
        int have = count(p, m);
        if (amount <= 0 || amount > have) return Result.fail("flea-market.bad-amount", "max", have);
        take(p, m, amount);
        Order order = new Order(newId(), p.getUniqueId(), m, round(price), amount, amount, 0, 0, System.currentTimeMillis(), false);
        // buy orders at or above the price are filled first, at their price
        int sold = matchAsk(order, p.getName()); // a sold-out offer already waits in soldOut for its money
        if (order.amount > 0) add(order);
        saveTrade(p);
        if (sold > 0 && order.amount <= 0) return Result.ok("flea-market.listed-sold", "amount", sold, "item", Text.pretty(m.name()));
        return Result.ok("flea-market.listed", "amount", amount, "item", Text.pretty(m.name()), "price", plugin.economy().format(round(price)));
    }

    /** Takes a sell order off the market; the items that are left go back to the seller. */
    public Result cancel(Player p, String orderId) {
        for (List<Order> l : book.values()) {
            for (var it = l.iterator(); it.hasNext(); ) {
                Order o = it.next();
                if (!o.id.equals(orderId) || !o.seller.equals(p.getUniqueId())) continue;
                it.remove();
                int back = o.amount;
                give(p, o.item, back);
                o.amount = 0;
                // money already earned stays to be claimed
                if (o.unclaimed > 0) soldOut.computeIfAbsent(o.seller, k -> new ArrayList<>()).add(o);
                saveTrade(p);
                return Result.ok("flea-market.cancelled", "amount", back, "item", Text.pretty(o.item.name()));
            }
        }
        return Result.fail("flea-market.no-order");
    }

    private static String newId() {
        return Long.toString(System.currentTimeMillis(), 36) + Integer.toString(ThreadLocalRandom.current().nextInt(1296), 36);
    }

    // ------------------------------------------------------------------ buy orders

    /** The player's buy order for an item (active, or filled with items still to collect), or null. */
    public Bid bid(UUID buyer, Material m) {
        for (Bid b : bids.getOrDefault(m, List.of())) if (b.buyer.equals(buyer)) return b;
        return null;
    }

    /** A player's buy orders (active, or filled with items still to collect), oldest first. */
    public List<Bid> bidsOf(UUID buyer) {
        List<Bid> out = new ArrayList<>();
        for (List<Bid> l : bids.values()) for (Bid b : l) if (b.buyer.equals(buyer)) out.add(b);
        out.sort(Comparator.comparingLong(b -> b.created));
        return out;
    }

    /**
     * An item typed on a sign (for a buy order of something nobody sells): its id or name, or else the shortest
     * allowed item whose name contains the text ("coal ore" -> Coal Ore). Null when nothing allowed matches.
     */
    public Material find(String text) {
        if (text == null || text.isBlank()) return null;
        Material exact = plugin.compat().material(text);
        if (exact != null) return allowed(new ItemStack(exact)) ? exact : null;
        String t = text.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        Material best = null;
        for (Material m : Material.values()) {
            if (m.isLegacy() || !m.isItem() || m.isAir()) continue;
            if (!m.name().toLowerCase(Locale.ROOT).contains(t) && !plugin.compat().key(m).contains(t)) continue;
            if (!allowed(new ItemStack(m))) continue;
            if (best == null || m.name().length() < best.name().length()) best = m;
        }
        return best;
    }

    /** Highest active buy order price for an item in the viewer's circle, -1 when none. */
    public double bestBid(UUID viewer, Material m) {
        for (Bid b : bids.getOrDefault(m, List.of())) if (b.active && b.remaining() > 0 && trades(viewer, b.buyer)) return b.price;
        return -1;
    }

    /** Opens a buy order: price x amount goes into escrow from the wallet, then it fills from cheaper sell orders. */
    public Result placeBid(Player p, Material m, double price, int amount) {
        var c = cfg();
        var eco = plugin.economy();
        if (!eco.available()) return Result.fail("economy-unavailable");
        if (bid(p.getUniqueId(), m) != null) return Result.fail("flea-market.bid-exists");
        double min = c.getDouble("min-price", 0.01), max = c.getDouble("max-price", 1_000_000);
        if (price < min || price > max) return Result.fail("flea-market.bad-price", "min", eco.format(min), "max", eco.format(max));
        int maxAmount = c.getInt("max-buy-order-amount", 100000);
        if (amount <= 0 || amount > maxAmount) return Result.fail("flea-market.bad-bid-amount", "max", maxAmount);
        double escrow = round(price * amount);
        if (!eco.has(p, escrow)) return Result.fail("flea-market.not-enough-escrow", "money", eco.format(escrow));
        if (!eco.withdraw(p, escrow)) return Result.fail("economy-error");
        Bid b = new Bid(newId(), p.getUniqueId(), m, round(price), amount, 0, 0, escrow, true, System.currentTimeMillis());
        addBid(b);
        matchBid(b, p);
        save(true);
        return Result.ok("flea-market.bid-placed", "amount", amount, "item", Text.pretty(m.name()), "price", eco.format(b.price),
                "escrow", eco.format(escrow), "filled", b.filled);
    }

    /** A new buy order takes cheaper sell orders right away, paying the sellers' prices. */
    private void matchBid(Bid b, Player buyer) {
        List<Order> asks = book.get(b.item);
        if (asks == null) return;
        String buyerName = buyer == null ? "?" : buyer.getName();
        for (var it = asks.iterator(); it.hasNext() && b.remaining() > 0; ) {
            Order o = it.next();
            if (o.price > b.price) break;
            if (!selfBuy() && o.seller.equals(b.buyer)) continue;
            if (!trades(b.buyer, o.seller)) continue;
            if (fill(b, o, Math.min(b.remaining(), o.amount), o.price, buyerName)) it.remove();
        }
        if (b.remaining() <= 0) finish(b);
    }

    /** A new sell order first fills buy orders at or above its price (highest first), at their prices. */
    private int matchAsk(Order o, String sellerName) {
        List<Bid> list = bids.get(o.item);
        if (list == null) return 0;
        int sold = 0;
        for (Bid b : list) {
            if (o.amount <= 0) break;
            if (!b.active || b.remaining() <= 0) continue;
            if (b.price < o.price) break;
            if (!selfBuy() && b.buyer.equals(o.seller)) continue;
            if (!trades(o.seller, b.buyer)) continue;
            int take = Math.min(o.amount, b.remaining());
            sold += take;
            fill(b, o, take, b.price, playerName(b.buyer));
            tellBuyer(b, take, sellerName);
            if (b.remaining() <= 0) finish(b);
        }
        return sold;
    }

    /**
     * Fills waiting buy orders from waiting sell orders. New orders are matched when they are placed; this is for
     * orders that only now can meet, because two towns linked their markets (peace, trade treaty) or a player joined
     * a town. The older of the two orders sets the price.
     */
    public void matchWaiting() {
        if (!plugin.isEnabled(com.definitivetowns.Feature.FLEA_MARKET) || !plugin.economy().available()) return;
        boolean traded = false;
        for (var e : bids.entrySet()) {
            List<Order> asks = book.get(e.getKey());
            if (asks == null) continue;
            for (Bid b : e.getValue()) {
                if (!b.active) continue;
                for (var it = asks.iterator(); it.hasNext() && b.remaining() > 0; ) {
                    Order o = it.next();
                    if (o.price > b.price) break;
                    if (!selfBuy() && o.seller.equals(b.buyer)) continue;
                    if (!trades(b.buyer, o.seller)) continue;
                    int take = Math.min(b.remaining(), o.amount);
                    if (fill(b, o, take, o.created <= b.created ? o.price : b.price, playerName(b.buyer))) it.remove();
                    tellBuyer(b, take, o.simulated ? "?" : playerName(o.seller));
                    traded = true;
                }
                if (b.remaining() <= 0) finish(b);
            }
        }
        if (traded) save(true);
    }

    /** {@code take} items of a sell order go to a buy order at {@code unit} each. True when the sell order is sold out. */
    private boolean fill(Bid b, Order o, int take, double unit, String buyerName) {
        b.filled += take;
        b.waiting += take;
        b.escrow = Math.max(0, round(b.escrow - take * unit));
        return sell(o, take, unit, buyerName);
    }

    private void tellBuyer(Bid b, int take, String sellerName) {
        Player buyer = Bukkit.getPlayer(b.buyer);
        if (buyer != null) plugin.messages().send(buyer, "flea-market.bid-filled", "amount", take, "item", Text.pretty(b.item.name()),
                "seller", sellerName, "filled", b.filled, "wanted", b.wanted);
    }

    private static String playerName(UUID id) {
        String name = Bukkit.getOfflinePlayer(id).getName();
        return name == null ? "?" : name;
    }

    /** Completely filled: what is left in escrow (bought cheaper than the limit) goes back to the buyer. */
    private void finish(Bid b) {
        b.active = false;
        if (b.escrow > 0) plugin.economy().deposit(Bukkit.getOfflinePlayer(b.buyer), round(b.escrow));
        b.escrow = 0;
        Player buyer = Bukkit.getPlayer(b.buyer);
        if (buyer != null) plugin.messages().send(buyer, "flea-market.bid-complete", "amount", b.wanted, "item", Text.pretty(b.item.name()));
    }

    /** Stops a buy order: the money still in escrow goes back; bought items stay to be collected. */
    public Result cancelBid(Player p, Material m) {
        Bid b = bid(p.getUniqueId(), m);
        if (b == null || !b.active) return Result.fail("flea-market.no-bid");
        b.active = false;
        double refund = round(b.escrow);
        if (refund > 0) plugin.economy().deposit(p, refund);
        b.escrow = 0;
        if (b.waiting <= 0) bids.get(m).remove(b);
        save(true);
        return Result.ok("flea-market.bid-cancelled", "money", plugin.economy().format(refund), "filled", b.filled, "wanted", b.wanted);
    }

    /** Gives the bought items of a buy order (as many as fit in the inventory). */
    public Result collect(Player p, Material m) {
        Bid b = bid(p.getUniqueId(), m);
        if (b == null || b.waiting <= 0) return Result.fail("flea-market.nothing-to-collect");
        int give = Math.min(b.waiting, space(p, m));
        if (give <= 0) return Result.fail("flea-market.inventory-full");
        give(p, m, give);
        b.waiting -= give;
        if (!b.active && b.waiting <= 0) bids.get(m).remove(b);
        saveTrade(p);
        return Result.ok("flea-market.collected", "amount", give, "item", Text.pretty(m.name()), "left", b.waiting);
    }

    /** How many of an item still fit into the player's inventory. */
    public int space(Player p, Material m) {
        int free = 0;
        ItemStack plain = new ItemStack(m);
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it == null || it.getType().isAir()) free += m.getMaxStackSize();
            else if (it.isSimilar(plain)) free += Math.max(0, m.getMaxStackSize() - it.getAmount());
        }
        return free;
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
     * /dt admin markettest: turns simulated sell orders on or off (flea-market.yml test-market). Each test item gets a
     * few price levels around its base price, so buying shows the price climbing. Never saved; buying from them
     * gives real items and the money goes nowhere.
     */
    public boolean toggleSimulation() {
        simulation = !simulation;
        for (List<Order> l : book.values()) l.removeIf(o -> o.simulated);
        book.values().removeIf(List::isEmpty);
        for (List<Point> l : history.values()) l.removeIf(Point::sim);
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
                        int n = r.nextInt(16, 257);
                        add(new Order("test" + key + i, MARKET_TEST, m, Math.max(0.01, price), n, n, 0, 0, now + i, true));
                    }
                }
            }
        }
        if (simulation) {
            // a made-up past for the test items, so the 1H / 1D / 1W / 1M change shows something
            ThreadLocalRandom r = ThreadLocalRandom.current();
            long now = System.currentTimeMillis();
            long[] ago = {30L * 86_400_000L, 7L * 86_400_000L, 86_400_000L, 3_600_000L};
            for (var e : book.entrySet()) {
                if (e.getValue().isEmpty() || !e.getValue().get(0).simulated) continue;
                double base = e.getValue().get(0).price;
                List<Point> points = history.computeIfAbsent(e.getKey(), k -> new ArrayList<>());
                for (long a : ago) points.add(new Point(now - a - 1000, Math.max(0.01, round(base * r.nextDouble(0.7, 1.3))), true));
                points.sort(Comparator.comparingLong(Point::time));
            }
        }
        recordPrices();
        return simulation;
    }
}
