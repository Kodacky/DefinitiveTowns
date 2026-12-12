package com.definitivetowns.gui;

import com.definitivetowns.exchange.ExchangeService;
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
 * The Exchange menus (design 2026-12-12; chest minecart in the Banker's menu, or /dt market):
 * <ul>
 *   <li>{@link #market} - every item on the market (sorted like NEI), cheapest price and stock. Arrow = previous
 *   page (a barrier on page one: back to the banker), spectral arrow = next page, sign = search (typed in chat),
 *   minecart = your sell orders / sell something.</li>
 *   <li>{@link #buy} - one item: its price levels, buy 1 / 16 / 64 or a typed amount.</li>
 *   <li>{@link #orders} - your sell orders (click to take one off the market); click an item in your inventory to
 *   sell it: price and amount are typed in chat, then {@link #confirm}.</li>
 * </ul>
 * Layouts: config.yml exchange-gui, exchange-buy-gui, exchange-confirm-gui; texts: messages.yml gui.exchange.
 */
public final class ExchangeMenus {
    private static final String MT = "gui.exchange.";
    /** player -> search text of the market list */
    private static final Map<UUID, String> SEARCH = new ConcurrentHashMap<>();

    private ExchangeMenus() {
    }

    private static ExchangeService ex() {
        return Menus.plugin().exchange();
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

    private static String name(Material m) {
        return Text.pretty(m.name());
    }

    // ------------------------------------------------------------------ market

    /** @param back where the arrow on page one leads (null = close) */
    public static void market(Player p, int page, Runnable back) {
        if (!Menus.guard(p, com.definitivetowns.Feature.EXCHANGE)) return;
        String base = "exchange-gui.";
        var msg = Menus.msg();
        String search = SEARCH.get(p.getUniqueId());
        List<Material> items = ex().listed(search);
        List<Integer> slots = cfg().getIntegerList(base + "item-slots");
        int per = Math.max(1, slots.size());
        int pages = Math.max(1, (items.size() + per - 1) / per);
        int current = Math.max(0, Math.min(page, pages - 1));
        Gui gui = frame(base, msg.get(MT + "title", "page", current + 1, "pages", pages));

        List<String> info = new ArrayList<>(msg.list(MT + "info-lore", "items", items.size()));
        if (ex().simulation()) info.add(msg.get(MT + "test-market"));
        gui.set(Menus.cfgSlot(base + "info", 4), Menus.cfgIcon(base + "info", Material.CHEST_MINECART)
                .name(msg.get(MT + "info-name")).lore(info).build());

        for (int i = 0; i < per; i++) {
            int index = current * per + i;
            if (index >= items.size()) break;
            Material m = items.get(index);
            List<String> lore = new ArrayList<>(msg.list(MT + "item-lore", "price", Menus.money(ex().bestPrice(m)),
                    "at_price", ex().levels(m, 1).isEmpty() ? 0 : ex().levels(m, 1).get(0).amount(),
                    "stock", ex().stock(m), "sellers", ex().sellers(m)));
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
            Menus.plugin().prompts().ask(p, "exchange.search-prompt", text -> {
                SEARCH.put(p.getUniqueId(), text);
                market(p, 0, back);
            });
        });
        gui.set(Menus.cfgSlot(base + "sell", 50), Menus.cfgIcon(base + "sell", Material.MINECART)
                .name(msg.get(MT + "sell-name")).lore(msg.list(MT + "sell-lore", "orders", ex().ordersOf(p.getUniqueId()).size())).build(),
                e -> orders(p, 0, back));
        gui.open(p);
    }

    // ------------------------------------------------------------------ buying

    public static void buy(Player p, Material m, int marketPage, Runnable back) {
        String base = "exchange-buy-gui.";
        var msg = Menus.msg();
        if (ex().stock(m) <= 0) {
            market(p, marketPage, back);
            return;
        }
        Gui gui = new Gui(Math.max(1, cfg().getInt(base + "rows", 3)), msg.get(MT + "buy-title", "item", name(m)));
        ItemStack corner = Menus.cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int s : cfg().getIntegerList(base + "corner.slots")) gui.set(s, corner);
        ItemStack accent = Menus.cfgIcon(base + "accent", Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
        for (int s : cfg().getIntegerList(base + "accent.slots")) gui.set(s, accent);

        List<String> lore = new ArrayList<>(msg.list(MT + "book-head"));
        for (var level : ex().levels(m, Math.max(1, cfg().getInt(base + "price-levels-shown", 5)))) {
            lore.add(msg.get(MT + "book-level", "price", Menus.money(level.price()), "amount", level.amount()));
        }
        lore.addAll(msg.list(MT + "book-foot", "stock", ex().stock(m), "sellers", ex().sellers(m)));
        gui.set(Menus.cfgSlot(base + "item", 13), new ItemBuilder(m).lore(lore).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build());

        gui.set(Menus.cfgSlot(base + "back", 11), Menus.cfgIcon(base + "back", Material.RED_CONCRETE)
                .name(msg.get(MT + "buy-back-name")).build(), e -> market(p, marketPage, back));
        var q1 = ex().quote(p, m, 1);
        var q16 = ex().quote(p, m, 16);
        var q64 = ex().quote(p, m, 64);
        gui.set(Menus.cfgSlot(base + "buy", 15), Menus.cfgIcon(base + "buy", Material.GREEN_CONCRETE)
                .name(msg.get(MT + "buy-name", "item", name(m)))
                .lore(msg.list(MT + "buy-lore", "cost1", Menus.money(q1.cost()), "n16", q16.amount(), "cost16", Menus.money(q16.cost()),
                        "n64", q64.amount(), "cost64", Menus.money(q64.cost()), "wallet", Menus.money(Menus.plugin().economy().balance(p)))).build(), e -> {
            int amount = e.isShiftClick() ? 64 : e.isRightClick() ? 16 : 1;
            Menus.plugin().exchange().buy(p, m, amount).send(p);
            buy(p, m, marketPage, back);
        });
        gui.set(Menus.cfgSlot(base + "custom", 22), Menus.cfgIcon(base + "custom", Material.OAK_SIGN)
                .name(msg.get(MT + "custom-name")).lore(msg.list(MT + "custom-lore")).build(), e ->
                Menus.plugin().prompts().ask(p, "exchange.amount-prompt", text -> {
                    int amount = parseAmount(text, Integer.MAX_VALUE);
                    if (amount <= 0) Menus.msg().send(p, "invalid-amount");
                    else Menus.plugin().exchange().buy(p, m, amount).send(p);
                    buy(p, m, marketPage, back);
                }, "max", ex().stock(m)));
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

    /** Your sell orders; click an item in your inventory to sell it. */
    public static void orders(Player p, int page, Runnable back) {
        String base = "exchange-gui.";
        var msg = Menus.msg();
        List<ExchangeService.Order> mine = ex().ordersOf(p.getUniqueId());
        List<Integer> slots = cfg().getIntegerList(base + "item-slots");
        int per = Math.max(1, slots.size());
        int pages = Math.max(1, (mine.size() + per - 1) / per);
        int current = Math.max(0, Math.min(page, pages - 1));
        Gui gui = frame(base, msg.get(MT + "orders-title", "page", current + 1, "pages", pages));
        gui.set(Menus.cfgSlot(base + "info", 4), Menus.cfgIcon(base + "sell", Material.MINECART)
                .name(msg.get(MT + "orders-info-name")).lore(msg.list(MT + "orders-info-lore", "orders", mine.size(),
                        "limit", Menus.plugin().configs().get("exchange.yml").getInt("max-orders-per-player", 50))).build());
        for (int i = 0; i < per; i++) {
            int index = current * per + i;
            if (index >= mine.size()) break;
            ExchangeService.Order o = mine.get(index);
            double best = ex().bestPrice(o.item);
            gui.set(slots.get(i), new ItemBuilder(o.item).amount(Math.max(1, Math.min(64, o.amount)))
                    .lore(msg.list(MT + "order-lore", "amount", o.amount, "price", Menus.money(o.price),
                            "total", Menus.money(Math.round(o.price * o.amount * 100) / 100.0), "best", Menus.money(best),
                            "state", msg.get(o.price <= best ? MT + "order-cheapest" : MT + "order-waiting")))
                    .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(), e -> {
                if (!e.isShiftClick()) return;
                ex().cancel(p, o.id).send(p);
                orders(p, current, back);
            });
        }
        gui.set(Menus.cfgSlot(base + "previous", 37), current > 0
                        ? Menus.cfgIcon(base + "previous", Material.ARROW).name(msg.get("gui.previous")).build()
                        : Menus.cfgIcon(base + "previous", Material.ARROW).name(msg.get(MT + "to-market")).build(),
                e -> {
                    if (current > 0) orders(p, current - 1, back);
                    else market(p, 0, back);
                });
        gui.set(Menus.cfgSlot(base + "next", 43), Menus.cfgIcon(base + "next", Material.SPECTRAL_ARROW)
                        .name(msg.get(current < pages - 1 ? "gui.next" : "gui.members-menu.page", "page", current + 1, "pages", pages)).build(),
                current < pages - 1 ? e -> orders(p, current + 1, back) : null);
        gui.onPlayerInventoryClick(e -> {
            if (e.getClickedInventory() != p.getInventory()) return;
            ItemStack it = p.getInventory().getItem(e.getSlot());
            if (it == null || it.getType().isAir()) return;
            if (!ex().allowed(it)) {
                Menus.msg().send(p, "exchange.not-allowed");
                return;
            }
            startListing(p, it.getType(), back);
        });
        gui.open(p);
    }

    /** Price, then amount, both typed in chat, then the confirmation. */
    private static void startListing(Player p, Material m, Runnable back) {
        double best = ex().bestPrice(m);
        Menus.plugin().prompts().ask(p, "exchange.price-prompt", priceText -> {
            double price = ChatPrompts.parseMoney(priceText);
            if (price <= 0) {
                Menus.msg().send(p, "invalid-amount");
                orders(p, 0, back);
                return;
            }
            int have = ex().count(p, m);
            Menus.plugin().prompts().ask(p, "exchange.sell-amount-prompt", amountText -> {
                int amount = parseAmount(amountText, ex().count(p, m));
                if (amount <= 0 || amount > ex().count(p, m)) {
                    Menus.msg().send(p, "exchange.bad-amount", "max", ex().count(p, m));
                    orders(p, 0, back);
                    return;
                }
                confirm(p, m, amount, price, back);
            }, "item", name(m), "max", have);
        }, "item", name(m), "best", best > 0 ? Menus.money(best) : Menus.msg().get(MT + "no-price"));
    }

    /** "Put 64 Oak Log on the market at $0.25 each?" */
    private static void confirm(Player p, Material m, int amount, double price, Runnable back) {
        String base = "exchange-confirm-gui.";
        var msg = Menus.msg();
        Gui gui = new Gui(Math.max(1, cfg().getInt(base + "rows", 3)), msg.get(MT + "confirm-title", "item", name(m)));
        ItemStack corner = Menus.cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int s : cfg().getIntegerList(base + "corner.slots")) gui.set(s, corner);
        ItemStack accent = Menus.cfgIcon(base + "accent", Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
        for (int s : cfg().getIntegerList(base + "accent.slots")) gui.set(s, accent);
        double best = ex().bestPrice(m);
        gui.set(Menus.cfgSlot(base + "item", 13), new ItemBuilder(m).amount(Math.max(1, Math.min(64, amount)))
                .lore(msg.list(MT + "confirm-lore", "amount", amount, "price", Menus.money(price),
                        "total", Menus.money(Math.round(price * amount * 100) / 100.0),
                        "best", best > 0 ? Menus.money(best) : msg.get(MT + "no-price")))
                .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build());
        gui.set(Menus.cfgSlot(base + "cancel", 11), Menus.cfgIcon(base + "cancel", Material.RED_CONCRETE)
                .name(msg.get(MT + "confirm-cancel")).build(), e -> orders(p, 0, back));
        gui.set(Menus.cfgSlot(base + "confirm", 15), Menus.cfgIcon(base + "confirm", Material.GREEN_CONCRETE)
                .name(msg.get(MT + "confirm-name")).lore(msg.list(MT + "confirm-button-lore", "amount", amount, "item", name(m),
                        "price", Menus.money(price))).build(), e -> {
            ex().list(p, m, amount, price).send(p);
            orders(p, 0, back);
        });
        gui.fill(Menus.cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }
}
