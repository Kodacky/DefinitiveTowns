package com.definitivetowns.gui;

import com.definitivetowns.market.FleaMarketService;
import com.definitivetowns.util.ItemBuilder;
import com.definitivetowns.util.Text;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Flea Market menus (design 2026-12-12; chest minecart in the Banker's menu, or /dt market):
 * <ul>
 *   <li>{@link #market} - every item on the market (sorted like NEI), cheapest price and stock. Arrow = previous
 *   page (a barrier on page one: back to the banker), spectral arrow = next page, sign = search (typed in chat),
 *   minecart = your sell orders / sell something.</li>
 *   <li>{@link #buy} - one item: its price levels, buy 1 / 16 / 64 or a typed amount.</li>
 *   <li>{@link #stock} - your offers, stats and money to claim; {@link #addStock} puts an item on the market.</li>
 * </ul>
 * Layouts: config.yml flea-market-gui, flea-market-purchase-gui, flea-market-stock-gui, flea-market-add-gui; texts: messages.yml gui.flea-market.
 */
public final class FleaMarketMenus {
    private static final String MT = "gui.flea-market.";
    /** player -> search text of the market list */
    private static final Map<UUID, String> SEARCH = new ConcurrentHashMap<>();

    private FleaMarketMenus() {
    }

    private static FleaMarketService ex() {
        return Menus.plugin().fleaMarket();
    }

    private static org.bukkit.configuration.file.YamlConfiguration cfg() {
        return Menus.plugin().configs().main();
    }

    /** Frame of a double chest menu: corners, accents and border panes from config.yml {@code base}. */
    private static Gui frame(String base, String title) {
        Gui gui = new Gui(title);
        ItemStack corner = Menus.cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int s : cfg().getIntegerList(base + "corner.slots")) gui.set(s, corner);
        ItemStack accent = Menus.cfgIcon(base + "accent", Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
        for (int s : cfg().getIntegerList(base + "accent.slots")) gui.set(s, accent);
        ItemStack border = Menus.cfgIcon(base + "border", Material.BLACK_STAINED_GLASS_PANE).name(" ").build();
        for (int s : cfg().getIntegerList(base + "border.slots")) gui.set(s, border);
        return gui;
    }

    /**
     * The hover lines of an item on the Flea Market: asking price (highest buy order), market price (lowest offer),
     * total stock and the price change over 1H / 1D / 1W / 1M (messages.yml gui.flea-market.market-lore).
     */
    private static List<String> marketLines(Player p, Material m) {
        var msg = Menus.msg();
        var ex = ex();
        double bid = ex.bestBid(p.getUniqueId(), m);
        double price = ex.marketPrice(p.getUniqueId(), m);
        return msg.list(MT + "market-lore", "asking", bid > 0 ? Menus.money(bid) : msg.get(MT + "no-price"),
                "price", price > 0 ? Menus.money(price) : msg.get(MT + "no-price"), "stock", ex.stock(p.getUniqueId(), m),
                "h", change(m, 3_600_000L), "d", change(m, 86_400_000L), "w", change(m, 7L * 86_400_000L), "m", change(m, 30L * 86_400_000L));
    }

    private static String change(Material m, long millis) {
        var msg = Menus.msg();
        Double c = ex().change(m, millis);
        if (c == null) return msg.get(MT + "change-none");
        String v = String.format(java.util.Locale.ROOT, "%.1f", Math.abs(c));
        if (Math.abs(c) < 0.05) return msg.get(MT + "change-flat");
        return msg.get(c > 0 ? MT + "change-up" : MT + "change-down", "percent", v);
    }

    private static String name(Material m) {
        return Text.pretty(m.name());
    }

    // ------------------------------------------------------------------ market

    /** @param back where the arrow on page one leads (null = close) */
    public static void market(Player p, int page, Runnable back) {
        if (!Menus.guard(p, com.definitivetowns.Feature.FLEA_MARKET)) return;
        String base = "flea-market-gui.";
        var msg = Menus.msg();
        String search = SEARCH.get(p.getUniqueId());
        List<Material> items = ex().listed(p.getUniqueId(), search);
        List<Integer> slots = cfg().getIntegerList(base + "item-slots");
        int per = Math.max(1, slots.size());
        int pages = Math.max(1, (items.size() + per - 1) / per);
        int current = Math.max(0, Math.min(page, pages - 1));
        Gui gui = frame(base, msg.get(MT + "title", "page", current + 1, "pages", pages));

        List<String> info = new ArrayList<>(msg.list(MT + "info-lore", "items", items.size()));
        // who this player trades with: their town and its direct partners (peace / trade treaty)
        var own = Menus.plugin().towns().townOf(p.getUniqueId());
        if (own == null) {
            info.add(msg.get(MT + "circle-alone"));
        } else {
            int partners = 0;
            for (var t : Menus.plugin().towns().all()) {
                if (t.id().equals(own.id())) continue;
                var r = Menus.plugin().diplomacy().relation(own, t);
                if (r == com.definitivetowns.town.DiplomacyService.Relation.PEACE || r == com.definitivetowns.town.DiplomacyService.Relation.TRADE) partners++;
            }
            info.add(msg.get(MT + "circle", "town", own.name(), "partners", partners));
        }
        if (ex().simulation()) info.add(msg.get(MT + "test-market"));
        gui.set(Menus.cfgSlot(base + "info", 4), Menus.cfgIcon(base + "info", Material.CHEST_MINECART)
                .name(msg.get(MT + "info-name")).lore(info).build());

        for (int i = 0; i < per; i++) {
            int index = current * per + i;
            if (index >= items.size()) break;
            Material m = items.get(index);
            List<String> lore = new ArrayList<>(marketLines(p, m));
            lore.addAll(msg.list(MT + "market-lore-click"));
            gui.set(slots.get(i), new ItemBuilder(m).lore(lore).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                    e -> buy(p, m, current, back));
        }

        // previous page / back to the banker on page one
        if (current > 0) {
            gui.set(Menus.cfgSlot(base + "previous", 37), Menus.cfgIcon(base + "previous", Material.ARROW)
                    .name(msg.get("gui.previous")).build(), e -> market(p, current - 1, back));
        } else {
            gui.set(Menus.cfgSlot(base + "previous", 37), Menus.cfgIcon(base + "previous-first", Material.BARRIER)
                    .name(msg.get(back == null ? MT + "close" : "gui.back")).build(), e -> {
                if (back != null) back.run();
                else p.closeInventory();
            });
        }
        gui.set(Menus.cfgSlot(base + "next", 43), Menus.cfgIcon(base + "next", Material.SPECTRAL_ARROW)
                        .name(msg.get(current < pages - 1 ? "gui.next" : "gui.members-menu.page", "page", current + 1, "pages", pages)).build(),
                current < pages - 1 ? e -> market(p, current + 1, back) : null);
        // search: typed in chat; right click clears it
        gui.set(Menus.cfgSlot(base + "search", 48), Menus.cfgIcon(base + "search", Material.OAK_SIGN)
                .name(msg.get(MT + "search-name"))
                .lore(msg.list(search == null ? MT + "search-lore" : MT + "search-lore-active", "search", search == null ? "" : search)).build(), e -> {
            if (e.isRightClick() && search != null) {
                SEARCH.remove(p.getUniqueId());
                market(p, 0, back);
                return;
            }
            Menus.plugin().signInput().ask(p, MT + "sign-search", "flea-market.search-prompt", text -> {
                SEARCH.put(p.getUniqueId(), text);
                market(p, 0, back);
            });
        });
        gui.set(Menus.cfgSlot(base + "sell", 50), Menus.cfgIcon(base + "sell", Material.MINECART)
                .name(msg.get(MT + "sell-name")).lore(msg.list(MT + "sell-lore", "orders", ex().ordersOf(p.getUniqueId()).size())).build(),
                e -> stock(p, 0, back));
        gui.open(p);
    }

    // ------------------------------------------------------------------ buying

    /** A buy order being set up in the purchase menu (bell on, price and amount typed) */
    private static final class Draft {
        boolean on;
        double price = -1;
        int amount = -1;
    }

    private static final Map<String, Draft> DRAFTS = new ConcurrentHashMap<>();

    private static Draft draft(Player p, Material m) {
        return DRAFTS.computeIfAbsent(p.getUniqueId() + ":" + m.name(), k -> new Draft());
    }

    /**
     * Purchase menu (design 2026-12-12), layout in config.yml {@code flea-market-purchase-gui}: the item on top; chest
     * = buy 1, chest x64 = buy 64, ender chest = as many as fit, sign = type an amount (more than fits gives what
     * fits) - all instantly, cheapest offers first. Bell = buy order on / off (enchanted when on or active); gold
     * nugget = price per item; hopper = amount; green concrete = place the order (the money goes into escrow), when
     * an order exists it is enchanted, shows how much is filled and gives the bought items. Barrier = back.
     */
    public static void buy(Player p, Material m, int marketPage, Runnable back) {
        String base = "flea-market-purchase-gui.";
        var msg = Menus.msg();
        var ex = ex();
        var eco = Menus.plugin().economy();
        Gui gui = new Gui(msg.get(MT + "buy-title", "item", name(m)));
        ItemStack corner = Menus.cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int s : cfg().getIntegerList(base + "corner.slots")) gui.set(s, corner);
        ItemStack accent = Menus.cfgIcon(base + "accent", Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
        for (int s : cfg().getIntegerList(base + "accent.slots")) gui.set(s, accent);
        Runnable reopen = () -> buy(p, m, marketPage, back);

        // the item: its order book
        List<String> lore = new ArrayList<>();
        if (ex.stock(p.getUniqueId(), m) > 0) {
            lore.addAll(msg.list(MT + "book-head"));
            for (var level : ex.levels(p.getUniqueId(), m, Math.max(1, cfg().getInt(base + "price-levels-shown", 5)))) {
                lore.add(msg.get(MT + "book-level", "price", Menus.money(level.price()), "amount", level.amount()));
            }
            lore.addAll(msg.list(MT + "book-foot", "stock", ex.stock(p.getUniqueId(), m), "sellers", ex.sellers(p.getUniqueId(), m)));
        } else {
            lore.add(msg.get(MT + "book-empty"));
        }
        lore.add("");
        lore.addAll(marketLines(p, m));
        gui.set(Menus.cfgSlot(base + "item", 4), new ItemBuilder(m).lore(lore).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build());

        // instant buying
        int fits = ex.space(p, m);
        var q1 = ex.quote(p, m, Math.min(1, fits));
        var q64 = ex.quote(p, m, Math.min(64, fits));
        var qMax = ex.quote(p, m, fits);
        gui.set(Menus.cfgSlot(base + "buy-one", 11), Menus.cfgIcon(base + "buy-one", Material.CHEST)
                .name(msg.get(MT + "buy-one-name")).lore(msg.list(MT + "buy-lore", "amount", q1.amount(), "cost", Menus.money(q1.cost()))).build(),
                e -> { ex().buy(p, m, 1).send(p); reopen.run(); });
        gui.set(Menus.cfgSlot(base + "buy-stack", 13), Menus.cfgIcon(base + "buy-stack", Material.CHEST).amount(64)
                .name(msg.get(MT + "buy-stack-name")).lore(msg.list(MT + "buy-lore", "amount", q64.amount(), "cost", Menus.money(q64.cost()))).build(),
                e -> { ex().buy(p, m, 64).send(p); reopen.run(); });
        gui.set(Menus.cfgSlot(base + "buy-max", 15), Menus.cfgIcon(base + "buy-max", Material.ENDER_CHEST)
                .name(msg.get(MT + "buy-max-name")).lore(msg.list(MT + "buy-max-lore", "amount", qMax.amount(), "cost", Menus.money(qMax.cost()),
                        "space", fits)).build(),
                e -> { ex().buy(p, m, ex().space(p, m)).send(p); reopen.run(); });
        gui.set(Menus.cfgSlot(base + "buy-custom", 22), Menus.cfgIcon(base + "buy-custom", Material.OAK_SIGN)
                .name(msg.get(MT + "custom-name")).lore(msg.list(MT + "custom-lore", "space", fits)).build(),
                e -> Menus.plugin().signInput().ask(p, MT + "sign-amount", "flea-market.amount-prompt", text -> {
                    int amount = parseAmount(text, Integer.MAX_VALUE);
                    if (amount <= 0) Menus.msg().send(p, "invalid-amount");
                    else ex().buy(p, m, amount).send(p); // more than fits gives what fits
                    reopen.run();
                }, "max", ex().stock(p.getUniqueId(), m)));

        // buy order
        var bid = ex.bid(p.getUniqueId(), m);
        boolean active = bid != null && bid.active;
        Draft d = draft(p, m);
        boolean on = active || d.on;
        gui.set(Menus.cfgSlot(base + "order-toggle", 29), Menus.cfgIcon(base + "order-toggle", Material.BELL).glow(on)
                .name(msg.get(active ? MT + "bell-active-name" : on ? MT + "bell-on-name" : MT + "bell-off-name"))
                .lore(msg.list(active ? MT + "bell-active-lore" : on ? MT + "bell-on-lore" : MT + "bell-off-lore")).build(), e -> {
            if (active) ex().cancelBid(p, m).send(p);
            else d.on = !d.on;
            reopen.run();
        });
        double shownPrice = active ? bid.price : d.price;
        int shownAmount = active ? bid.wanted : d.amount;
        gui.set(Menus.cfgSlot(base + "order-price", 33), Menus.cfgIcon(base + "order-price", Material.GOLD_NUGGET)
                .name(msg.get(MT + "order-price-name"))
                .lore(msg.list(MT + "order-price-lore", "price", shownPrice > 0 ? Menus.money(shownPrice) : msg.get(MT + "not-set"),
                        "best", ex.bestPrice(p.getUniqueId(), m) > 0 ? Menus.money(ex.bestPrice(p.getUniqueId(), m)) : msg.get(MT + "no-price"))).build(), e -> {
            if (active || !d.on) return;
            Menus.plugin().signInput().ask(p, MT + "sign-price", "flea-market.bid-price-prompt", text -> {
                double price = ChatPrompts.parseMoney(text);
                if (price <= 0) Menus.msg().send(p, "invalid-amount");
                else d.price = price;
                reopen.run();
            }, "item", name(m));
        });
        gui.set(Menus.cfgSlot(base + "order-amount", 40), Menus.cfgIcon(base + "order-amount", Material.HOPPER)
                .name(msg.get(MT + "order-amount-name"))
                .lore(msg.list(MT + "order-amount-lore", "amount", shownAmount > 0 ? String.valueOf(shownAmount) : msg.get(MT + "not-set"))).build(), e -> {
            if (active || !d.on) return;
            Menus.plugin().signInput().ask(p, MT + "sign-amount", "flea-market.bid-amount-prompt", text -> {
                int amount = parseAmount(text, -1);
                if (amount <= 0) Menus.msg().send(p, "invalid-amount");
                else d.amount = amount;
                reopen.run();
            }, "item", name(m), "max", "?");
        });

        // green concrete: place the order / the order's progress and the bought items
        int accept = Menus.cfgSlot(base + "order-accept", 51);
        if (bid != null) {
            gui.set(accept, Menus.cfgIcon(base + "order-accept", Material.GREEN_CONCRETE).glow(true)
                    .name(msg.get(active ? MT + "order-active-name" : MT + "order-done-name"))
                    .lore(msg.list(MT + "order-active-lore", "filled", bid.filled, "wanted", bid.wanted, "price", Menus.money(bid.price),
                            "waiting", bid.waiting, "escrow", Menus.money(bid.escrow))).build(), e -> {
                ex().collect(p, m).send(p);
                reopen.run();
            });
        } else if (d.on) {
            boolean ready = d.price > 0 && d.amount > 0;
            double total = ready ? Math.round(d.price * d.amount * 100) / 100.0 : 0;
            gui.set(accept, Menus.cfgIcon(base + "order-accept", Material.GREEN_CONCRETE)
                    .name(msg.get(MT + "order-place-name"))
                    .lore(msg.list(ready ? MT + "order-place-lore" : MT + "order-place-lore-missing", "price", Menus.money(d.price),
                            "amount", d.amount, "total", Menus.money(total), "wallet", Menus.money(eco.balance(p)))).build(), e -> {
                if (!ready) return;
                var r = ex().placeBid(p, m, d.price, d.amount);
                r.send(p);
                if (r.success()) DRAFTS.remove(p.getUniqueId() + ":" + m.name());
                reopen.run();
            });
        } else {
            gui.set(accept, Menus.cfgIcon(base + "order-accept", Material.GREEN_CONCRETE)
                    .name(msg.get(MT + "order-off-name")).lore(msg.list(MT + "order-off-lore")).build());
        }

        gui.set(Menus.cfgSlot(base + "back", 47), Menus.cfgIcon(base + "back", Material.BARRIER).name(msg.get("gui.back")).build(),
                e -> market(p, marketPage, back));
        gui.fill(Menus.cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    private static int parseAmount(String text, int all) {
        String t = text.trim().toLowerCase(java.util.Locale.ROOT).replace(",", "").replace(" ", "");
        if (t.equals("all") || t.equals("max")) return all;
        try {
            return Integer.parseInt(t);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------ selling

    /** The item chosen for the item frame in "Your Stock", and the add-stock draft. */
    private static final class Listing {
        Material item;
        /** false = sell offer (the default), true = buy order (right click in the add menu switches) */
        boolean buy;
        double price = -1;
        int amount = -1;
    }

    /** One line of "Your Stock": a sell offer or a buy order. */
    private record Entry(long created, FleaMarketService.Order order, FleaMarketService.Bid bid) {
    }

    private static final Map<UUID, Listing> LISTINGS = new ConcurrentHashMap<>();

    private static Listing listing(Player p) {
        return LISTINGS.computeIfAbsent(p.getUniqueId(), k -> new Listing());
    }

    /**
     * Your Stock (design 2026-12-12), layout in config.yml {@code flea-market-stock-gui}: your offers in the middle,
     * oldest first (sold-out ones enchanted until their money is claimed). Item frame: click an item in your
     * inventory and it shows here - click it to put it on the market ({@link #addStock}). Sign = your numbers,
     * hopper = claim the money from sold items. Arrow = previous page (page one: the market), spectral = next.
     */
    public static void stock(Player p, int page, Runnable back) {
        String base = "flea-market-stock-gui.";
        var msg = Menus.msg();
        var ex = ex();
        List<FleaMarketService.Order> orders = ex.ordersOf(p.getUniqueId());
        List<FleaMarketService.Bid> myBids = ex.bidsOf(p.getUniqueId());
        List<Entry> mine = new ArrayList<>();
        for (var o : orders) mine.add(new Entry(o.created, o, null));
        for (var b : myBids) mine.add(new Entry(b.created, null, b));
        mine.sort(java.util.Comparator.comparingLong(Entry::created));
        List<Integer> slots = cfg().getIntegerList(base + "item-slots");
        int per = Math.max(1, slots.size());
        int pages = Math.max(1, (mine.size() + per - 1) / per);
        int current = Math.max(0, Math.min(page, pages - 1));
        Gui gui = frame(base, msg.get(MT + "stock-title", "page", current + 1, "pages", pages));
        gui.set(Menus.cfgSlot(base + "info", 4), Menus.cfgIcon(base + "info", Material.MINECART)
                .name(msg.get(MT + "stock-info-name")).lore(msg.list(MT + "stock-info-lore",
                        "orders", orders.size(), "bids", myBids.size(), "limit", Menus.plugin().configs().get("flea-market.yml").getInt("max-orders-per-player", 50))).build());

        for (int i = 0; i < per; i++) {
            int index = current * per + i;
            if (index >= mine.size()) break;
            if (mine.get(index).bid() != null) {
                FleaMarketService.Bid b = mine.get(index).bid();
                gui.set(slots.get(i), new ItemBuilder(b.item).glow(!b.active)
                        .name(msg.get(b.active ? MT + "stock-bid-name" : MT + "stock-bid-done-name", "item", name(b.item)))
                        .lore(msg.list(b.active ? MT + "stock-bid-lore" : MT + "stock-bid-done-lore", "filled", b.filled, "wanted", b.wanted,
                                "price", Menus.money(b.price), "waiting", b.waiting, "escrow", Menus.money(b.escrow)))
                        .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(), e -> {
                    if (e.isShiftClick()) ex().cancelBid(p, b.item).send(p);
                    else ex().collect(p, b.item).send(p);
                    stock(p, current, back);
                });
                continue;
            }
            FleaMarketService.Order o = mine.get(index).order();
            double best = ex.bestPrice(p.getUniqueId(), o.item);
            if (o.soldOut()) {
                gui.set(slots.get(i), new ItemBuilder(o.item).glow(true)
                        .lore(msg.list(MT + "stock-sold-out-lore", "listed", o.listed, "sold", o.sold, "price", Menus.money(o.price),
                                "unclaimed", Menus.money(o.unclaimed)))
                        .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build());
            } else {
                gui.set(slots.get(i), new ItemBuilder(o.item).amount(Math.max(1, Math.min(64, o.amount)))
                        .lore(msg.list(MT + "stock-order-lore", "amount", o.amount, "listed", o.listed, "sold", o.sold,
                                "price", Menus.money(o.price), "unclaimed", Menus.money(o.unclaimed), "best", Menus.money(best),
                                "state", msg.get(o.price <= best ? MT + "order-cheapest" : MT + "order-waiting")))
                        .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(), e -> {
                    if (!e.isShiftClick()) return;
                    ex().cancel(p, o.id).send(p);
                    stock(p, current, back);
                });
            }
        }

        // item frame: the item chosen in the inventory, click it to put it on the market
        Listing l = listing(p);
        int frameSlot = Menus.cfgSlot(base + "frame", 40);
        if (l.item != null) {
            gui.set(frameSlot, new ItemBuilder(l.item).name(msg.get(MT + "frame-item-name", "item", name(l.item)))
                    .lore(msg.list(MT + "frame-item-lore", "have", ex.count(p, l.item))).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                    e -> {
                        if (e.isRightClick()) {
                            LISTINGS.remove(p.getUniqueId());
                            stock(p, current, back);
                        } else {
                            addStock(p, back);
                        }
                    });
        } else {
            // empty frame: click an item in the inventory, or type the name of one you don't have (for a buy order)
            gui.set(frameSlot, Menus.cfgIcon(base + "frame", Material.ITEM_FRAME)
                    .name(msg.get(MT + "frame-name")).lore(msg.list(MT + "frame-lore")).build(), e ->
                    Menus.plugin().signInput().ask(p, MT + "sign-item", "flea-market.item-prompt", text -> {
                        Material m = ex().find(text);
                        if (m == null) {
                            Menus.msg().send(p, "flea-market.unknown-item", "text", text);
                        } else {
                            Listing chosen = listing(p);
                            chosen.item = m;
                            chosen.price = -1;
                            chosen.buy = false;
                            chosen.amount = -1;
                        }
                        stock(p, current, back);
                    }));
        }

        var st = ex.stats(p.getUniqueId());
        gui.set(Menus.cfgSlot(base + "stats", 48), Menus.cfgIcon(base + "stats", Material.OAK_SIGN)
                .name(msg.get(MT + "stats-name")).lore(msg.list(MT + "stats-lore", "on_market", ex.onMarket(p.getUniqueId()),
                        "sold", st.sold, "earned", Menus.money(st.earned))).build());
        double unclaimed = ex.unclaimed(p.getUniqueId());
        gui.set(Menus.cfgSlot(base + "claim", 50), Menus.cfgIcon(base + "claim", Material.HOPPER).glow(unclaimed > 0)
                .name(msg.get(MT + "claim-name")).lore(msg.list(unclaimed > 0 ? MT + "claim-lore" : MT + "claim-lore-empty",
                        "money", Menus.money(unclaimed))).build(), e -> {
            ex().claim(p).send(p);
            stock(p, current, back);
        });

        gui.set(Menus.cfgSlot(base + "previous", 37), Menus.cfgIcon(base + "previous", Material.ARROW)
                        .name(msg.get(current > 0 ? "gui.previous" : MT + "to-market")).build(),
                e -> {
                    if (current > 0) stock(p, current - 1, back);
                    else market(p, 0, back);
                });
        gui.set(Menus.cfgSlot(base + "next", 43), Menus.cfgIcon(base + "next", Material.SPECTRAL_ARROW)
                        .name(msg.get(current < pages - 1 ? "gui.next" : "gui.members-menu.page", "page", current + 1, "pages", pages)).build(),
                current < pages - 1 ? e -> stock(p, current + 1, back) : null);
        gui.onPlayerInventoryClick(e -> {
            if (e.getClickedInventory() != p.getInventory()) return;
            ItemStack it = p.getInventory().getItem(e.getSlot());
            if (it == null || it.getType().isAir()) return;
            if (!ex().allowed(it)) {
                Menus.msg().send(p, "flea-market.not-allowed");
                return;
            }
            Listing chosen = listing(p);
            if (chosen.item != it.getType()) {
                chosen.item = it.getType();
                chosen.price = -1;
                chosen.buy = false;
                chosen.amount = -1;
            }
            stock(p, current, back);
        });
        gui.open(p);
    }

    /**
     * Add Stock (design 2026-12-12), layout in config.yml {@code flea-market-add-gui}: the item on top, gold nugget =
     * price per item, sign = how many, the item block = confirm, arrow = back to Your Stock. Right click anywhere
     * switches between a sell offer (the default: up to what you carry, the items go on the market) and a buy order
     * (any amount up to max-buy-order-amount, the money goes into escrow) - so you can ask for goods nobody sells yet.
     */
    public static void addStock(Player p, Runnable back) {
        String base = "flea-market-add-gui.";
        var msg = Menus.msg();
        var ex = ex();
        Listing l = listing(p);
        if (l.item == null) {
            stock(p, 0, back);
            return;
        }
        Material m = l.item;
        boolean buy = l.buy;
        String mode = buy ? "buy-" : "";
        int have = ex.count(p, m);
        int maxBid = Menus.plugin().configs().get("flea-market.yml").getInt("max-buy-order-amount", 100000);
        int max = buy ? maxBid : have;
        if (l.amount > max) l.amount = max;
        Gui gui = new Gui(Math.max(1, cfg().getInt(base + "rows", 3)), msg.get(MT + "add-" + mode + "title", "item", name(m)));
        ItemStack corner = Menus.cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int s : cfg().getIntegerList(base + "corner.slots")) gui.set(s, corner);
        ItemStack accent = Menus.cfgIcon(base + "accent", Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
        for (int s : cfg().getIntegerList(base + "accent.slots")) gui.set(s, accent);
        Runnable reopen = () -> addStock(p, back);
        double best = ex.bestPrice(p.getUniqueId(), m);
        double bid = ex.bestBid(p.getUniqueId(), m);
        String bestText = best > 0 ? Menus.money(best) : msg.get(MT + "no-price");
        String bidText = bid > 0 ? Menus.money(bid) : msg.get(MT + "no-price");
        String price = l.price > 0 ? Menus.money(l.price) : msg.get(MT + "not-set");
        String amount = l.amount > 0 ? String.valueOf(l.amount) : msg.get(MT + "not-set");

        gui.set(Menus.cfgSlot(base + "item", 4), new ItemBuilder(m).lore(msg.list(MT + "add-" + mode + "item-lore", "have", have,
                "best", bestText, "bid", bidText, "price", price, "amount", amount))
                .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build());
        Menus.backArrow(gui, base, Menus.cfgSlot(base + "back", 22), () -> stock(p, 0, back));
        gui.set(Menus.cfgSlot(base + "price", 11), Menus.cfgIcon(base + "price", Material.GOLD_NUGGET)
                .name(msg.get(MT + "add-" + mode + "price-name")).lore(msg.list(MT + "add-" + mode + "price-lore", "price", price,
                        "best", bestText, "bid", bidText)).build(), e ->
                Menus.plugin().signInput().ask(p, MT + "sign-" + (buy ? "price" : "sell-price"),
                        buy ? "flea-market.bid-price-prompt" : "flea-market.price-prompt", text -> {
                    double v = ChatPrompts.parseMoney(text);
                    if (v <= 0) Menus.msg().send(p, "invalid-amount");
                    else l.price = v;
                    reopen.run();
                }, "item", name(m), "best", bestText));
        gui.set(Menus.cfgSlot(base + "amount", 13), Menus.cfgIcon(base + "amount", Material.OAK_SIGN)
                .name(msg.get(MT + "add-amount-name")).lore(msg.list(MT + "add-" + mode + "amount-lore", "amount", amount, "have", have,
                        "max", maxBid)).build(), e ->
                Menus.plugin().signInput().ask(p, MT + (buy ? "sign-amount" : "sign-sell-amount"),
                        buy ? "flea-market.bid-amount-prompt" : "flea-market.sell-amount-prompt", text -> {
                    int cap = l.buy ? maxBid : ex().count(p, m);
                    int n = parseAmount(text, cap);
                    if (n <= 0) Menus.msg().send(p, "invalid-amount");
                    else l.amount = Math.min(n, cap); // never more than you carry / than a buy order may ask for
                    reopen.run();
                }, "item", name(m), "max", buy ? maxBid : have));
        boolean ready = l.price > 0 && l.amount > 0;
        gui.set(Menus.cfgSlot(base + "accept", 15), new ItemBuilder(m)
                .name(msg.get(MT + "add-" + mode + "accept-name" + (ready ? "" : "-missing")))
                .lore(msg.list(MT + "add-" + mode + "accept-lore" + (ready ? "" : "-missing"), "amount", amount, "item", name(m), "price", price,
                        "total", ready ? Menus.money(Math.round(l.price * l.amount * 100) / 100.0) : "-",
                        "wallet", Menus.money(Menus.plugin().economy().balance(p))))
                .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(), e -> {
            if (!ready) return;
            var r = buy ? ex().placeBid(p, m, l.price, l.amount) : ex().list(p, m, l.amount, l.price);
            r.send(p);
            if (r.success()) {
                LISTINGS.remove(p.getUniqueId());
                stock(p, 0, back);
            } else {
                reopen.run();
            }
        });
        gui.onRightClick(() -> {
            l.buy = !l.buy;
            l.amount = -1; // a sell amount is capped by what you carry, a buy amount isn't
            reopen.run();
        });
        gui.fill(Menus.cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }
}
