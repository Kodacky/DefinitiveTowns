package com.definitivetowns.gui;

import com.definitivetowns.Feature;
import com.definitivetowns.town.LawService;
import com.definitivetowns.town.LawService.Kind;
import com.definitivetowns.town.LawService.Law;
import com.definitivetowns.town.LawService.State;
import com.definitivetowns.town.Town;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The Laws of a Town (design 2026-12-26; minecart in the Mayor's menu), layout in config.yml {@code laws-menu}, laws
 * and their slots in laws.yml. They are passed in a snake from the bottom left minecart: minecarts = major laws (chest
 * minecart once passed), red panes = minor laws (green once passed), lecterns = community projects. The residents
 * pay for a project with the book and quill in the Mayor's menu ({@link #voteBooks}).
 */
public final class LawMenus {
    private static final String BASE = "laws-menu.";
    private static final String MT = "gui.laws-menu.";

    private LawMenus() {
    }

    private static LawService laws() {
        return Menus.plugin().laws();
    }

    public static void open(Player p) {
        if (!Menus.guard(p, Feature.TOWN_UPGRADES)) return;
        Town town = Menus.requireTown(p);
        if (town == null) return;
        var msg = Menus.msg();
        if (town.tier() < 2) {
            msg.send(p, "laws.towns-only");
            return;
        }
        var cfg = Menus.plugin().configs().main();
        Gui gui = new Gui(msg.get(MT + "title", "town", town.name()));
        ItemStack corner = Menus.cfgIcon(BASE + "corner", Material.NETHER_STAR).name(" ").build();
        for (int s : cfg.getIntegerList(BASE + "corner.slots")) gui.set(s, corner);
        ItemStack accent = Menus.cfgIcon(BASE + "accent", Material.ORANGE_STAINED_GLASS_PANE).name(" ").build();
        for (int s : cfg.getIntegerList(BASE + "accent.slots")) gui.set(s, accent);
        gui.set(Menus.cfgSlot(BASE + "sign", 4), Menus.cfgIcon(BASE + "sign", Material.OAK_HANGING_SIGN)
                .name(msg.get(MT + "sign-name", "town", town.name())).lore(msg.list(MT + "sign-lore")).build());
        gui.set(Menus.cfgSlot(BASE + "back", 49), Menus.cfgIcon(BASE + "back", Material.ARROW).name(msg.get("gui.back")).build(),
                e -> Menus.town(p));
        for (Law law : laws().all()) law(gui, p, town, law);
        gui.fill(Menus.cfgIcon(BASE + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    private static void law(Gui gui, Player p, Town town, Law law) {
        var msg = Menus.msg();
        State state = laws().state(town, law);
        boolean passed = state == State.PASSED;
        boolean project = law.kind() == Kind.PROJECT;
        String icon = switch (law.kind()) {
            case MAJOR -> passed ? "major-passed" : "major";
            case MINOR -> passed ? "minor-passed" : "minor";
            case PROJECT -> "project";
        };
        Material fallback = switch (law.kind()) {
            case MAJOR -> passed ? Material.CHEST_MINECART : Material.MINECART;
            case MINOR -> passed ? Material.GREEN_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE;
            case PROJECT -> Material.LECTERN;
        };
        if (state == State.UNAVAILABLE) {
            gui.set(law.slot(), Menus.cfgIcon(BASE + icon, fallback).name(msg.get(MT + "unavailable-name")).lore(msg.list(MT + "unavailable-lore")).build(),
                    e -> msg.send(p, "laws.unavailable"));
            return;
        }
        List<String> lore = new ArrayList<>();
        lore.add(msg.get(MT + "kind-" + law.kind().name().toLowerCase(java.util.Locale.ROOT)));
        lore.addAll(laws().lore(law));
        lore.add("");
        if (project && !passed && state != State.LOST) lore.addAll(progress(town, law, p));
        if (!project && !passed) lore.add(msg.get(MT + "price", "price", Menus.money(law.price())));
        boolean manage = town.role(p.getUniqueId()).canManage() || Menus.plugin().cheat(p);
        lore.add(switch (state) {
            case PASSED -> msg.get(MT + "status-passed");
            case LOST -> msg.get(MT + "status-lost", "winner", laws().name(laws().winner(town, law)));
            case LOCKED -> msg.get(MT + "status-locked", "missing", laws().missingName(town, law));
            default -> msg.get(MT + (project ? "status-vote" : manage ? "status-open" : "status-no-permission"));
        });
        gui.set(law.slot(), Menus.cfgIcon(BASE + icon, fallback).name(laws().name(law)).lore(lore).glow(project && passed).build(),
                passed || state == State.LOST ? null
                        : project && state == State.OPEN ? e -> Menus.town(p)
                        : e -> Menus.after(p, laws().pass(p, town, law), () -> open(p)));
    }

    /** "Raised: $x / $y" and the viewer's own share. */
    private static List<String> progress(Town town, Law project, Player p) {
        double raised = laws().raised(town, project);
        return Menus.msg().list(MT + "vote-progress", "raised", Menus.money(raised), "goal", Menus.money(project.price()),
                "percent", project.price() <= 0 ? 100 : (int) Math.floor(raised * 100 / project.price()),
                "share", Menus.money(laws().share(town, project, p.getUniqueId())));
    }

    /**
     * The books and quills of the Mayor's menu (config.yml {@code town-main-menu.vote}): one per project of the
     * running community vote, blue panes while no vote is running. Left click pays from the wallet, right click from
     * the personal account; the amount is typed on a sign.
     */
    static void voteBooks(Gui gui, Player p, Town town, String base, ItemStack pane) {
        var msg = Menus.msg();
        List<Integer> slots = Menus.plugin().configs().main().getIntegerList(base + "vote.slots");
        List<Law> vote = laws().openVote(town);
        for (int i = 0; i < slots.size(); i++) {
            if (i >= vote.size()) {
                gui.set(slots.get(i), pane);
                continue;
            }
            Law law = vote.get(i);
            List<String> lore = new ArrayList<>(laws().lore(law));
            lore.add("");
            lore.addAll(progress(town, law, p));
            lore.addAll(msg.list(MT + "vote-hint"));
            gui.set(slots.get(i), Menus.cfgIcon(base + "vote", Material.WRITABLE_BOOK).name(laws().name(law)).lore(lore).build(), e -> {
                boolean account = e.isRightClick();
                if (Menus.plugin().cheat(p)) {
                    Menus.after(p, laws().fund(p, town, law, 0, account), () -> Menus.town(p));
                    return;
                }
                Menus.plugin().signInput().ask(p, "laws.sign-lines", "laws.ask-amount", text -> {
                    laws().fund(p, town, law, ChatPrompts.parseMoney(text), account).send(p);
                    Menus.town(p);
                }, "law", laws().name(law));
            });
        }
    }
}
