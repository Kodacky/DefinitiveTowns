package com.definitivetowns.gui;

import com.definitivetowns.town.DiplomacyService;
import com.definitivetowns.town.DiplomacyService.Relation;
import com.definitivetowns.town.Town;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Diplomacy (design 2026-12-12; banner in the Town Management Menu).
 * <ul>
 *   <li>{@link #list} - laid out like the residents menu (config.yml {@code diplomacy-menu}): a banner for every
 *   other Town, coloured by your relation (grey neutral, green peace, blue trade treaty, red war). Click = its
 *   menu; right-click a red one = offer a ceasefire.</li>
 *   <li>{@link #town} - one Town (config.yml {@code diplomacy-town-menu}): ask for peace, ask for a trade treaty,
 *   declare war.</li>
 * </ul>
 * Texts: messages.yml gui.diplomacy.
 */
public final class DiplomacyMenus {
    private static final String MT = "gui.diplomacy.";

    private DiplomacyMenus() {
    }

    private static DiplomacyService dip() {
        return Menus.plugin().diplomacy();
    }

    private static org.bukkit.configuration.file.YamlConfiguration cfg() {
        return Menus.plugin().configs().main();
    }

    private static String key(Relation r) {
        return r.name().toLowerCase(Locale.ROOT);
    }

    /** The banner of a relation (config.yml diplomacy-menu.banners.&lt;relation&gt;). */
    private static com.definitivetowns.util.ItemBuilder banner(Relation r) {
        Material fallback = switch (r) {
            case PEACE -> Material.GREEN_BANNER;
            case TRADE -> Material.BLUE_BANNER;
            case WAR -> Material.RED_BANNER;
            case NEUTRAL -> Material.GRAY_BANNER;
        };
        return Menus.cfgIcon("diplomacy-menu.banners." + key(r), fallback).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
    }

    /** Relation, time left and pending offers of one town, as seen by {@code own}. */
    private static List<String> status(Town own, Town other) {
        var msg = Menus.msg();
        var dip = dip();
        List<String> lore = new ArrayList<>(msg.list(MT + "town-lore", "leader", Menus.name(other.mayor()),
                "members", other.members().size(), "tier", Menus.plugin().tiers().displayName(Menus.plugin().tiers().of(other))));
        DiplomacyService.Pact pact = dip.pact(own, other);
        if (pact == null) lore.add(msg.get(MT + "relation-neutral"));
        else lore.add(msg.get(MT + "relation", "relation", dip.name(pact.relation()),
                "left", dip.timeLeft(pact.until() - System.currentTimeMillis())));
        Relation theirs = dip.offer(other, own);
        if (theirs != null) lore.add(msg.get(theirs == Relation.NEUTRAL ? MT + "offer-ceasefire-in" : MT + "offer-in", "relation", dip.name(theirs)));
        Relation ours = dip.offer(own, other);
        if (ours != null) lore.add(msg.get(ours == Relation.NEUTRAL ? MT + "offer-ceasefire-out" : MT + "offer-out", "relation", dip.name(ours)));
        return lore;
    }

    // ------------------------------------------------------------------ the list

    public static void list(Player p, int page) {
        if (!Menus.guard(p, com.definitivetowns.Feature.TOWNS)) return;
        Town own = Menus.requireTown(p);
        if (own == null) return;
        if (!dip().hasPolitics(own)) {
            Menus.msg().send(p, "diplomacy.no-politics");
            return;
        }
        String base = "diplomacy-menu.";
        var msg = Menus.msg();
        List<Town> towns = dip().partners(own);
        List<Integer> slots = cfg().getIntegerList(base + "banner-slots");
        int per = Math.max(1, slots.size());
        int pages = Math.max(1, (towns.size() + per - 1) / per);
        int current = Math.max(0, Math.min(page, pages - 1));
        Gui gui = new Gui(msg.get(MT + "title", "town", own.name(), "page", current + 1, "pages", pages));
        ItemStack corner = Menus.cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int s : cfg().getIntegerList(base + "corner.slots")) gui.set(s, corner);
        ItemStack accent = Menus.cfgIcon(base + "accent", Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
        for (int s : cfg().getIntegerList(base + "accent.slots")) gui.set(s, accent);
        gui.set(Menus.cfgSlot(base + "sign", 4), Menus.cfgIcon(base + "sign", Material.OAK_HANGING_SIGN)
                .name(msg.get(MT + "sign-name", "town", own.name())).lore(msg.list(MT + "sign-lore")).build());
        gui.set(Menus.cfgSlot(base + "back", 49), Menus.cfgIcon(base + "back", Material.ARROW).name(msg.get("gui.back")).build(),
                e -> Menus.town(p));
        // lectern: what the colours mean and how long agreements last
        var dcfg = cfg().getConfigurationSection("diplomacy");
        gui.set(Menus.cfgSlot(base + "legend", 31), Menus.cfgIcon(base + "legend", Material.LECTERN)
                .name(msg.get(MT + "legend-name")).lore(msg.list(MT + "legend-lore",
                        "peace_days", dcfg == null ? 30 : dcfg.getDouble("peace-days", 30),
                        "trade_days", dcfg == null ? 30 : dcfg.getDouble("trade-days", 30),
                        "war_days", dcfg == null ? 7 : dcfg.getDouble("war.days", 7))).build());

        for (int i = 0; i < per && current * per + i < towns.size(); i++) {
            Town other = towns.get(current * per + i);
            Relation r = dip().relation(own, other);
            List<String> lore = status(own, other);
            lore.add("");
            lore.addAll(msg.list(r == Relation.WAR ? MT + "hint-war" : MT + "hint"));
            gui.set(slots.get(i), banner(r).name(msg.get(MT + "town-name", "town", other.name())).lore(lore).build(), e -> {
                if (e.isRightClick() && r == Relation.WAR) {
                    Menus.after(p, dip().propose(p, other, Relation.NEUTRAL), () -> list(p, current));
                    return;
                }
                town(p, other, current);
            });
        }
        if (towns.isEmpty()) {
            gui.set(slots.isEmpty() ? 13 : slots.get(Math.min(3, slots.size() - 1)), new com.definitivetowns.util.ItemBuilder(Material.BARRIER)
                    .name(msg.get(MT + "nobody")).build());
        }
        String pageName = msg.get("gui.members-menu.page", "page", current + 1, "pages", pages);
        gui.set(Menus.cfgSlot(base + "previous", 27), Menus.cfgIcon(base + "previous", Material.SPECTRAL_ARROW)
                .name(current > 0 ? msg.get("gui.previous") : pageName).build(), current > 0 ? e -> list(p, current - 1) : null);
        gui.set(Menus.cfgSlot(base + "next", 35), Menus.cfgIcon(base + "next", Material.SPECTRAL_ARROW)
                .name(current < pages - 1 ? msg.get("gui.next") : pageName).build(), current < pages - 1 ? e -> list(p, current + 1) : null);
        ItemStack filler = Menus.cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build();
        gui.fill(filler);
        // banner slots nobody fills stay empty (no panes), as in the residents menu
        for (int slot : slots) {
            if (slot >= 0 && slot < gui.size() && filler.isSimilar(gui.getInventory().getItem(slot))) gui.getInventory().setItem(slot, null);
        }
        gui.open(p);
    }

    // ------------------------------------------------------------------ one town

    public static void town(Player p, Town other, int listPage) {
        Town own = Menus.requireTown(p);
        if (own == null) return;
        String base = "diplomacy-town-menu.";
        var msg = Menus.msg();
        var dip = dip();
        Relation now = dip.relation(own, other);
        Gui gui = new Gui(Math.max(1, cfg().getInt(base + "rows", 3)), msg.get(MT + "town-title", "town", other.name()));
        ItemStack corner = Menus.cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int s : cfg().getIntegerList(base + "corner.slots")) gui.set(s, corner);
        ItemStack accent = Menus.cfgIcon(base + "accent", Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
        for (int s : cfg().getIntegerList(base + "accent.slots")) gui.set(s, accent);
        Runnable reopen = () -> town(p, other, listPage);

        gui.set(Menus.cfgSlot(base + "town", 4), banner(now).name(msg.get(MT + "town-name", "town", other.name()))
                .lore(status(own, other)).build());

        // peace and trade: ask, or accept what they offer
        for (Relation r : new Relation[]{Relation.PEACE, Relation.TRADE}) {
            String k = key(r);
            boolean theyOffer = dip.offer(other, own) == r;
            String lore = now == r ? MT + "ask-active-lore" : now == Relation.WAR ? MT + "ask-at-war-lore"
                    : theyOffer ? MT + "ask-accept-lore" : MT + "ask-" + k + "-lore";
            gui.set(Menus.cfgSlot(base + k, r == Relation.PEACE ? 11 : 13), banner(r).glow(theyOffer)
                    .name(msg.get(MT + "ask-" + k + "-name")).lore(msg.list(lore, "town", other.name(),
                            "days", cfg().getDouble("diplomacy." + k + "-days", 30))).build(),
                    e -> Menus.after(p, dip().propose(p, other, r), reopen));
        }
        // war: declared at once (when war.enabled)
        long cooldown = dip.warCooldown(own, other);
        String warLore = !dip.warEnabled() ? MT + "war-disabled-lore" : now == Relation.WAR ? MT + "war-active-lore"
                : cooldown > 0 ? MT + "war-cooldown-lore" : MT + "war-lore";
        gui.set(Menus.cfgSlot(base + "war", 15), banner(Relation.WAR).name(msg.get(MT + "war-name"))
                .lore(msg.list(warLore, "town", other.name(), "days", cfg().getDouble("diplomacy.war.days", 7),
                        "cooldown", cfg().getDouble("diplomacy.war.cooldown-days", 3), "left", dip.timeLeft(cooldown))).build(), e -> {
            if (now == Relation.WAR && e.isRightClick()) Menus.after(p, dip().propose(p, other, Relation.NEUTRAL), reopen);
            else Menus.after(p, dip().propose(p, other, Relation.WAR), reopen);
        });
        gui.set(Menus.cfgSlot(base + "back", 22), Menus.cfgIcon(base + "back", Material.ARROW).name(msg.get("gui.back")).build(),
                e -> list(p, listPage));
        gui.fill(Menus.cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }
}
