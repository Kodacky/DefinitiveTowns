package com.definitivetowns.gui;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.claim.ClaimFlag;
import com.definitivetowns.config.Messages;
import com.definitivetowns.economy.AccountActions;
import com.definitivetowns.market.MarketEntry;
import com.definitivetowns.market.MarketOffer;
import com.definitivetowns.player.PlayerProfile;
import com.definitivetowns.player.Stat;
import com.definitivetowns.quest.Quest;
import com.definitivetowns.quest.QuestManager;
import com.definitivetowns.town.FoundingProject;
import com.definitivetowns.town.MaterialRequirement;
import com.definitivetowns.town.Tier;
import com.definitivetowns.town.Town;
import com.definitivetowns.util.ItemBuilder;
import com.definitivetowns.util.Result;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Every chest menu of the plugin. All texts come from messages.yml (gui.*). */
public final class Menus {
    private Menus() {
    }

    private static DefinitiveTowns plugin() {
        return DefinitiveTowns.get();
    }

    private static Messages msg() {
        return plugin().messages();
    }

    private static String money(double v) {
        return plugin().economy().format(v);
    }

    private static boolean guard(Player p, Feature feature) {
        if (plugin().isEnabled(feature)) return true;
        msg().send(p, "module-disabled");
        p.closeInventory();
        return false;
    }

    private static void after(Player p, Result r, Runnable reopen) {
        r.send(p);
        Bukkit.getScheduler().runTask(plugin(), reopen);
    }

    private static String name(UUID uuid) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
        return op.getName() == null ? uuid.toString().substring(0, 8) : op.getName();
    }

    // ------------------------------------------------------------------ town (Town Manager menu)

    /**
     * Accent pane of a menu for the viewer's settlement tier: {@code <base>accent-tier-<n>} when config.yml has
     * it (e.g. orange for Towns), else {@code <base>accent}. The slots always come from {@code <base>accent.slots}.
     */
    private static ItemStack accentPane(String base, Town town) {
        String tiered = base + "accent-tier-" + (town == null ? 1 : town.tier());
        String path = plugin().configs().main().isConfigurationSection(tiered) ? tiered : base + "accent";
        return cfgIcon(path, Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
    }

    /** Icon whose slot / material / custom model data come from config.yml {@code <path>}. */
    private static ItemBuilder cfgIcon(String path, Material fallback) {
        var cfg = plugin().configs().main();
        Material m = plugin().compat().material(cfg.getString(path + ".material"), fallback);
        return new ItemBuilder(m).modelData(cfg.getInt(path + ".custom-model-data", 0))
                .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
    }

    private static int cfgSlot(String path, int fallback) {
        return plugin().configs().main().getInt(path + ".slot", fallback);
    }

    private static ItemStack head(OfflinePlayer owner, String name, List<String> lore) {
        ItemStack item = new ItemBuilder(Material.PLAYER_HEAD).name(name).lore(lore).build();
        if (item.getItemMeta() instanceof SkullMeta meta) {
            meta.setOwningPlayer(owner);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static Town requireTown(Player p) {
        Town town = plugin().towns().townOf(p.getUniqueId());
        if (town == null) {
            msg().send(p, "town.not-in-town");
            p.closeInventory();
        }
        return town;
    }

    /**
     * Village Management Menu (design 2026-12-05; Town Manager after founding, also {@code /dt menu}).
     * Layout in config.yml {@code village-main-menu}: nether-star corners, blue accent panes, black panes on
     * every other empty slot, the welcome sign (4), the lectern = information + settings (22), player head =
     * members (29), smithing template = tier up (33), hopper minecart = village upgrades (40).
     * Towns use {@code town-main-menu} (adds treasury, anvil and NPC's).
     */
    public static void town(Player p) {
        if (!guard(p, Feature.TOWNS)) return;
        Town town = plugin().towns().townOf(p.getUniqueId());
        if (town == null) {
            Gui gui = new Gui(msg().get("gui.town.title-none"));
            gui.set(22, new ItemBuilder(Material.OAK_SIGN).name(msg().get("gui.town.none-name")).lore(msg().list("gui.town.none-lore")).build());
            gui.set(49, GuiItems.close(), e -> p.closeInventory());
            gui.fill(GuiItems.filler()).open(p);
            return;
        }
        // tier 1 = Village layout and texts, tier 2+ = Town (orange) when config.yml has town-main-menu
        boolean townTier = town.tier() >= 2 && plugin().configs().main().isConfigurationSection("town-main-menu");
        String base = townTier ? "town-main-menu." : "village-main-menu.";
        String mt = townTier ? "gui.town-main-menu." : "gui.village-menu.";
        var cfg = plugin().configs().main();
        var tiers = plugin().tiers();
        Tier tier = tiers.of(town);
        double limit = plugin().treasury().limit(town);
        Gui gui = new Gui(msg().get(mt + "title", "town", town.name()));

        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = cfgIcon(base + "accent", Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);

        // welcome sign (not clickable)
        gui.set(cfgSlot(base + "sign", 4), cfgIcon(base + "sign", Material.OAK_HANGING_SIGN)
                .name(msg().get(mt + "sign-name", "town", town.name()))
                .lore(msg().list(mt + "sign-lore", "town", town.name())).build());

        // lectern: village information
        int townLand = 0;
        for (Claim c : plugin().claims().claimsOfTown(town.id())) if (c.townLand()) townLand++;
        int side = plugin().townUpgrades().claimSide(town);
        gui.set(cfgSlot(base + "info", 22), cfgIcon(base + "info", Material.LECTERN)
                .name(msg().get(mt + "info-name", "town", town.name()))
                .lore(msg().list(mt + "info-lore",
                        "town", town.name(),
                        "tier", tiers.displayName(tier),
                        "leader", name(town.mayor()),
                        "members", town.members().size(),
                        "member_limit", plugin().towns().memberLimit(town),
                        "balance", money(plugin().treasury().balance(town)),
                        "treasury_limit", Tier.unlimited(limit) ? msg().get("gui.unlimited") : money(limit),
                        "claims", townLand,
                        "claim_limit", side * side))
                .build(), e -> townSettings(p));

        // player head: invitations
        gui.set(cfgSlot(base + "invite", 28), head(p, msg().get(mt + "invite-name"),
                msg().list(mt + "invite-lore", "members", town.members().size(),
                        "member_limit", plugin().towns().memberLimit(town))), e -> members(p));
        // hopper minecart: village upgrades
        if (plugin().isEnabled(Feature.TOWN_TIERS)) {
            Tier next = tiers.next(town);
            String progress = next == null ? msg().get("gui.town.progress-max")
                    : msg().get("gui.town.progress", "percent", tiers.percent(town), "next", tiers.displayName(next));
            var ups = plugin().townUpgrades();
            long owned = ups.ofTier(town.tier()).stream().filter(u -> ups.owned(town, u)).count();
            gui.set(cfgSlot(base + "upgrades", 30), cfgIcon(base + "upgrades", Material.HOPPER_MINECART)
                    .name(msg().get(mt + "upgrades-name"))
                    .lore(msg().list(townTier ? mt + "upgrades-lore" : mt + "upgrades-hint", "tier", tiers.displayName(tier),
                            "progress", progress, "owned", owned, "total", ups.ofTier(town.tier()).size())).build(),
                    e -> villageUpgrades(p));
        }
        // gold ingot: treasury (only where the layout has a treasury button)
        if (plugin().isEnabled(Feature.TREASURY) && cfg.isConfigurationSection(base + "treasury")) {
            gui.set(cfgSlot(base + "treasury", 32), cfgIcon(base + "treasury", Material.GOLD_INGOT)
                    .name(msg().get(mt + "treasury-name"))
                    .lore(msg().list(mt + "treasury-lore", "balance", money(plugin().treasury().balance(town)),
                            "treasury_limit", Tier.unlimited(limit) ? msg().get("gui.unlimited") : money(limit))).build(),
                    e -> treasury(p));
        }
        // tier up (smithing template in the Village menu, anvil in the Town menu): Town Founding
        String tierUp = cfg.isConfigurationSection(base + "tier-up") ? base + "tier-up" : base + "anvil";
        gui.set(cfgSlot(tierUp, 34), cfgIcon(tierUp, Material.ANVIL)
                .name(msg().get(mt + "anvil-name")).lore(msg().list(mt + "anvil-lore"))
                .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                e -> townFounding(p));

        // piglin head: NPC's (Town only; locked until an upgrade with the unlock-npcs effect is owned)
        if (cfg.isConfigurationSection(base + "npcs")) {
            boolean unlocked = plugin().townUpgrades().effect(town, "unlock-npcs", 0) > 0;
            gui.set(cfgSlot(base + "npcs", 40), cfgIcon(base + "npcs", Material.PIGLIN_HEAD)
                    .name(msg().get(mt + "npcs-name"))
                    .lore(msg().list(unlocked ? mt + "npcs-lore" : mt + "npcs-lore-locked")).build(), e -> {
                if (plugin().townUpgrades().effect(town, "unlock-npcs", 0) > 0) npcMenu(p);
                else msg().send(p, "town-upgrades.npcs-locked");
            });
        }

        // every other empty slot: black panes
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    // ------------------------------------------------------------------ NPC's (piglin head, Town)

    /**
     * NPC's menu (design 2026-11-29; piglin head in the Town Management Menu), layout in config.yml
     * {@code npc-menu}, NPCs in town-npcs.yml. Click an NPC: hire it where you stand (paid from the treasury);
     * once hired, click to move it to where you stand. The pane under each NPC is red until it is hired, then
     * green. Arrow = back.
     */
    public static void npcMenu(Player p) {
        if (!guard(p, Feature.NPCS)) return;
        Town town = requireTown(p);
        if (town == null) return;
        var tn = plugin().townNpcs();
        if (!tn.unlocked(town) && !plugin().cheat(p)) {
            msg().send(p, "town-upgrades.npcs-locked");
            return;
        }
        String base = "npc-menu.";
        var cfg = plugin().configs().main();
        boolean manage = town.role(p.getUniqueId()).canManage();
        Gui gui = new Gui(msg().get("gui.npc-menu.title", "town", town.name()));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = cfgIcon(base + "accent", Material.ORANGE_STAINED_GLASS_PANE).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);
        gui.set(cfgSlot(base + "sign", 4), cfgIcon(base + "sign", Material.OAK_HANGING_SIGN)
                .name(msg().get("gui.npc-menu.sign-name", "town", town.name())).lore(msg().list("gui.npc-menu.sign-lore")).build());
        gui.set(cfgSlot(base + "back", 49), cfgIcon(base + "back", Material.ARROW).name(msg().get("gui.back")).build(), e -> town(p));

        for (var d : tn.all()) {
            if (d.slot() < 0) continue;
            boolean hired = tn.hired(town, d) != null;
            List<String> lore = new ArrayList<>(msg().list("town-npcs." + d.id() + ".lore"));
            lore.add("");
            lore.add(msg().get(hired ? "gui.npc-menu.status-hired" : "gui.npc-menu.price", "price", money(d.price())));
            lore.add(msg().get(!manage ? "gui.npc-menu.hint-no-permission" : hired ? "gui.npc-menu.hint-move" : "gui.npc-menu.hint-hire"));
            gui.set(d.slot(), new ItemBuilder(d.icon()).name(tn.name(d)).lore(lore).glow(hired)
                            .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                    e -> after(p, hired ? tn.move(p, town, d) : tn.hire(p, town, d), () -> npcMenu(p)));
            if (d.statusSlot() >= 0) {
                gui.set(d.statusSlot(), cfgIcon(base + (hired ? "status-hired" : "status-free"),
                        hired ? Material.GREEN_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE)
                        .name(msg().get(hired ? "gui.npc-menu.status-hired" : "gui.npc-menu.status-free", "npc", tn.name(d),
                                "price", money(d.price()))).build());
            }
        }
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    // ------------------------------------------------------------------ village upgrades (hopper minecart)

    /**
     * Village Upgrades (design 2026-12-05; hopper minecart in the Village Management Menu). A single chest,
     * layout in config.yml {@code village-upgrades-menu}: nether-star corners, blue accents, black panes, the
     * sign (4) and three upgrade paths whose own menus come later: piglin head = NPC upgrades (11), grass
     * block = claim size (13), wheat = crop growth speed (15). Towns open {@link #townUpgrades}.
     */
    public static void villageUpgrades(Player p) {
        if (!guard(p, Feature.TOWN_UPGRADES)) return;
        Town town = requireTown(p);
        if (town == null) return;
        if (town.tier() >= 2) {
            townUpgrades(p, town);
            return;
        }
        String base = "village-upgrades-menu.";
        String mt = "gui.village-upgrades-menu.";
        var cfg = plugin().configs().main();
        Gui gui = new Gui(Math.max(1, cfg.getInt(base + "rows", 3)), msg().get(mt + "title", "town", town.name()));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = cfgIcon(base + "accent", Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);
        gui.set(cfgSlot(base + "sign", 4), cfgIcon(base + "sign", Material.OAK_HANGING_SIGN)
                .name(msg().get(mt + "sign-name", "town", town.name())).lore(msg().list(mt + "sign-lore")).build());
        // the three upgrade paths: townsfolk (Village NPC menu); land and harvest menus come later
        String[][] paths = {{"npcs", "PIGLIN_HEAD", "11"}, {"claim-size", "GRASS_BLOCK", "13"}, {"crop-growth", "WHEAT", "15"}};
        for (String[] path : paths) {
            String key = path[0];
            gui.set(cfgSlot(base + key, Integer.parseInt(path[2])), cfgIcon(base + key, Material.valueOf(path[1]))
                            .name(msg().get(mt + key + "-name")).lore(msg().list(mt + key + "-lore"))
                            .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                    e -> {
                        if (key.equals("npcs")) villageNpcMenu(p);
                        else villagePath(p, com.definitivetowns.town.VillageUpgradeService.Path.parse(key));
                    });
        }
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    /**
     * Crop Growth / Claim Size (wheat / grass block in Village Upgrades). The NPC upgrade menu's frame
     * (config.yml {@code npc-upgrade-menu}): the path's icon on top with step x/y and the current bonus (enchanted
     * at the last step) and five panes in the middle ({@code path-bar}), one per step of village-upgrades.yml,
     * red until bought, then green; clicking the next red pane buys it.
     */
    public static void villagePath(Player p, com.definitivetowns.town.VillageUpgradeService.Path path) {
        if (!guard(p, Feature.TOWN_UPGRADES) || path == null) return;
        Town town = requireTown(p);
        if (town == null) return;
        var vu = plugin().villageUpgrades();
        String base = "npc-upgrade-menu.";
        String mt = "gui.npc-upgrade-menu.";
        String pt = "gui.village-path-menu.";
        var cfg = plugin().configs().main();
        var steps = vu.steps(path);
        int level = vu.level(town, path);
        int max = steps.size();
        boolean manage = town.role(p.getUniqueId()).canManage() || plugin().cheat(p);
        Gui gui = new Gui(Math.max(1, cfg.getInt(base + "rows", 3)), msg().get(pt + "title", "upgrade", vu.pathName(path)));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = accentPane(base, town);
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);

        String current = level <= 0 ? msg().get(pt + "none") : vu.stepName(path, steps.get(level - 1));
        // top: the path's icon with its progress (enchanted at the last step)
        String iconPath = base + path.key();
        Material iconFallback = path == com.definitivetowns.town.VillageUpgradeService.Path.CLAIM_SIZE ? Material.GRASS_BLOCK : Material.WHEAT;
        List<String> iconLore = new ArrayList<>(msg().list("village-upgrades." + path.key() + ".lore"));
        iconLore.add("");
        iconLore.addAll(msg().list(pt + "icon-lore", "current", current, "level", level, "max", max));
        iconLore.add(level >= max ? msg().get(pt + "mastered")
                : msg().get(pt + "next", "upgrade", vu.stepName(path, steps.get(level)), "price", money(steps.get(level).price())));
        gui.set(cfgSlot(base + "tool", 4), cfgIcon(iconPath, iconFallback).name(vu.pathName(path)).lore(iconLore)
                .glow(max > 0 && level >= max).build());

        // middle: one pane per step (1 to 5), red until bought, then green
        List<Integer> bar = cfg.getIntegerList(base + "path-bar");
        for (int i = 0; i < bar.size() && i < steps.size(); i++) {
            int stepNo = i + 1;
            var step = steps.get(i);
            boolean owned = level >= stepNo;
            boolean next = level == stepNo - 1;
            List<String> lore = new ArrayList<>();
            lore.add(msg().get(pt + "step-lore", "upgrade", vu.stepName(path, step)));
            lore.add("");
            if (owned) lore.add(msg().get(mt + "status-owned"));
            else {
                lore.add(msg().get(mt + "price", "price", money(step.price())));
                lore.add(msg().get(!next ? mt + "status-locked" : manage ? pt + "status-buy" : mt + "status-no-permission"));
            }
            gui.set(bar.get(i), cfgIcon(base + (owned ? "bar-owned" : "bar-open"),
                            owned ? Material.GREEN_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE)
                            .name(msg().get(pt + "step-name", "step", stepNo)).lore(lore).build(),
                    owned ? null : next ? e -> after(p, vu.buy(p, town, path), () -> villagePath(p, path))
                            : e -> msg().send(p, pt + "locked-click", "upgrade", vu.stepName(path, steps.get(level))));
        }
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    /**
     * Village NPC menu (design 2026-12-05; piglin head in Village Upgrades). A single chest, layout in config.yml
     * {@code village-npc-menu}: the townsfolk a village can buy (wooden pickaxe = Miner, wooden axe = Lumberjack,
     * gold block = Banker). Clicking one buys it (managers only; treasury, then personal account, then wallet)
     * and hands the buyer its egg; a bought but unplaced NPC gives a replacement egg.
     */
    public static void villageNpcMenu(Player p) {
        if (!guard(p, Feature.NPCS)) return;
        Town town = requireTown(p);
        if (town == null) return;
        String base = "village-npc-menu.";
        String mt = "gui.village-npc-menu.";
        var cfg = plugin().configs().main();
        var tn = plugin().townNpcs();
        boolean manage = town.role(p.getUniqueId()).canManage() || plugin().cheat(p);
        Gui gui = new Gui(Math.max(1, cfg.getInt(base + "rows", 3)), msg().get(mt + "title", "town", town.name()));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = cfgIcon(base + "accent", Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);

        // townsfolk replaced npcs (0.23.3), so new prices reach servers with an older config.yml
        for (Map<?, ?> entry : cfg.getMapList(base + (cfg.isList(base + "townsfolk") ? "townsfolk" : "npcs"))) {
            var d = tn.get(String.valueOf(entry.get("npc")));
            if (d == null || !(entry.get("slot") instanceof Number slotNum)) continue;
            double price = entry.get("price") instanceof Number n ? n.doubleValue() : d.price();
            Material icon = plugin().compat().material(String.valueOf(entry.get("material")), d.icon());
            boolean bought = tn.bought(town, d);
            boolean placed = tn.hired(town, d) != null;
            List<String> lore = new ArrayList<>(msg().list("town-npcs." + d.id() + ".lore"));
            lore.add("");
            if (bought) {
                lore.add(msg().get(mt + "tier", "tier", tn.tier(town, d), "max", tn.maxTier(town, d)));
                lore.add(msg().get(placed ? mt + "status-placed" : mt + "status-egg"));
            } else {
                lore.add(msg().get(mt + "price", "price", money(price)));
                lore.add(msg().get(manage ? mt + "hint-buy" : mt + "hint-no-permission"));
            }
            // a bought NPC shows its tier's tool (wood ... netherite), enchanted at its last tier
            if (bought) icon = tn.tierIcon(d, tn.tier(town, d));
            boolean mastered = bought && tn.tierCount(d) > 1 && tn.tier(town, d) >= tn.tierCount(d);
            gui.set(slotNum.intValue(), new ItemBuilder(icon).name(tn.name(d)).lore(lore).glow(mastered)
                            .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                    placed ? e -> npcUpgrades(p, town, d) : e -> after(p, tn.buy(p, town, d, price), () -> villageNpcMenu(p)));
        }
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    /**
     * NPC upgrade menu (design 2026-12-05; smithing template in an NPC's menu, or a placed NPC in the Village NPC
     * menu). A single chest, layout in config.yml {@code npc-upgrade-menu}: the NPC's tool on top, its material
     * following the NPC's tier (town-npcs.yml upgrade-icons: wood, stone, iron, diamond, netherite), the smithing
     * template with tier x/y and HP, and one pane per upgrade (tier 2, 3...): red until bought, then green.
     * Clicking the next red pane buys that tier.
     */
    public static void npcUpgrades(Player p, Town town, com.definitivetowns.town.TownNpcService.Def d) {
        if (!guard(p, Feature.NPCS)) return;
        var tn = plugin().townNpcs();
        String base = "npc-upgrade-menu.";
        String mt = "gui.npc-upgrade-menu.";
        var cfg = plugin().configs().main();
        int tier = tn.tier(town, d);
        int max = tn.maxTier(town, d);
        boolean manage = town.role(p.getUniqueId()).canManage() || plugin().cheat(p);
        Gui gui = new Gui(Math.max(1, cfg.getInt(base + "rows", 3)), msg().get(mt + "title", "npc", tn.name(d)));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = accentPane(base, town);
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);

        String health = tn.health(town, d) > 0 ? Text.num(tn.health(town, d)) : msg().get(mt + "health-unknown");
        List<String> toolLore = new ArrayList<>(msg().list("town-npcs." + d.id() + ".upgrade-lore"));
        if (!toolLore.isEmpty()) toolLore.add("");
        toolLore.addAll(msg().list(mt + "tool-lore", "tier", tier, "max", max, "health", health, "max_health", health));
        if (tier >= tn.tierCount(d)) toolLore.add(msg().get(mt + "mastered"));
        else {
            toolLore.add(msg().get(mt + "next", "tier", tier + 1, "price", money(Math.max(0, tn.upgradePrice(d, tier + 1)))));
            for (String line : msg().list("town-npcs." + d.id() + ".tier-" + (tier + 1))) toolLore.add("  " + line);
        }
        gui.set(cfgSlot(base + "tool", 4), new ItemBuilder(tn.tierIcon(d, tier)).name(tn.name(d))
                .lore(toolLore).glow(tn.tierCount(d) > 1 && tier >= tn.tierCount(d))
                .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build());
        gui.set(cfgSlot(base + "info", 11), cfgIcon(base + "info", Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE)
                .name(msg().get(mt + "info-name", "npc", tn.name(d)))
                .lore(msg().list(mt + "info-lore", "tier", tier, "max", max, "health", health, "max_health", health)).build());

        List<Integer> bar = cfg.getIntegerList(base + "bar");
        for (int i = 0; i < bar.size(); i++) {
            int toTier = i + 2;
            if (toTier > tn.tierCount(d)) break;
            boolean owned = tier >= toTier;
            double price = Math.max(0, tn.upgradePrice(d, toTier));
            List<String> lore = new ArrayList<>(msg().list("town-npcs." + d.id() + ".tier-" + toTier));
            if (lore.isEmpty()) lore = new ArrayList<>(msg().list(mt + "tier-lore", "tier", toTier));
            lore.add("");
            if (owned) lore.add(msg().get(mt + "status-owned"));
            else {
                int needed = tn.questsNeeded(d, toTier);
                if (needed > 0) {
                    int done = tn.questsDone(town, d);
                    lore.add(msg().get(done >= needed ? mt + "quests-met" : mt + "quests-missing", "done", Math.min(done, needed), "needed", needed));
                }
                lore.add(msg().get(mt + "price", "price", money(price)));
                lore.add(msg().get(toTier > max ? mt + "status-capped"
                        : toTier != tier + 1 ? mt + "status-locked"
                        : manage ? mt + "status-buy" : mt + "status-no-permission"));
            }
            gui.set(bar.get(i), cfgIcon(base + (owned ? "bar-owned" : "bar-open"),
                            owned ? Material.GREEN_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE)
                            .name(msg().get(mt + "tier-name", "tier", toTier)).lore(lore).build(),
                    owned ? null : toTier == tier + 1 ? e -> after(p, tn.upgradeTier(p, town, d), () -> npcUpgrades(p, town, d))
                            : toTier > max ? e -> msg().send(p, "town-npcs.tier-capped", "npc", tn.name(d), "tier", max)
                            : e -> msg().send(p, mt + "locked-click", "npc", tn.name(d), "tier", tier + 1));
        }
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    /**
     * Classes menu (design 2026-12-05; right-click a Miner, Lumberjack or another class NPC), layout in config.yml
     * {@code class-menu}: the NPC's tool on top (material follows its tier, enchanted at the last one) with its
     * tier and HP, anvil = tool upgrades of the class (later), smithing template = the NPC upgrade menu, book =
     * quests (later), ender pearl = managers take the NPC back as its egg.
     */
    public static void classNpc(Player p, com.definitivetowns.npc.NpcData npc) {
        var tn = plugin().townNpcs();
        Town town = tn.townOfNpc(npc);
        var d = tn.defOfNpc(npc);
        if (town == null || d == null) return;
        String base = "class-menu.";
        String mt = "gui.class-menu.";
        var cfg = plugin().configs().main();
        int tier = tn.tier(town, d);
        int max = tn.maxTier(town, d);
        String health = tn.health(town, d) > 0 ? Text.num(tn.health(town, d)) : msg().get("gui.npc-upgrade-menu.health-unknown");
        Gui gui = new Gui(msg().get(mt + "title", "npc", tn.name(d), "town", town.name()));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = accentPane(base, town);
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);

        gui.set(cfgSlot(base + "tool", 4), new ItemBuilder(tn.tierIcon(d, tier)).name(tn.name(d))
                .lore(msg().list(mt + "tool-lore", "npc", tn.name(d), "tier", tier, "max", max, "health", health, "max_health", health))
                .glow(tier >= tn.tierCount(d)).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build());
        gui.set(cfgSlot(base + "tools", 20), cfgIcon(base + "tools", Material.ANVIL)
                        .name(msg().get(mt + "tools-name")).lore(msg().list(mt + "tools-lore", "npc", tn.name(d))).build(),
                e -> {
                    if (plugin().isEnabled(Feature.FORGE)) forge(p, npc, -1);
                    else msg().send(p, "gui.village-upgrades-menu.coming-soon", "upgrade", msg().get(mt + "tools-name"));
                });
        gui.set(cfgSlot(base + "upgrades", 24), cfgIcon(base + "upgrades", Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE)
                        .name(msg().get(mt + "upgrades-name")).lore(msg().list(mt + "upgrades-lore", "tier", tier, "max", max)).build(),
                e -> npcUpgrades(p, town, d));
        gui.set(cfgSlot(base + "quests", 31), cfgIcon(base + "quests", Material.BOOK)
                        .name(msg().get(mt + "quests-name")).lore(msg().list(mt + "quests-lore", "npc", tn.name(d))).build(),
                e -> npcQuests(p, npc, 0));
        sellButton(gui, p, npc, d, base);
        gui.set(cfgSlot(base + "move", 49), cfgIcon(base + "move", Material.ENDER_PEARL)
                        .name(msg().get(mt + "move-name", "npc", tn.name(d))).lore(msg().list(mt + "move-lore")).build(),
                e -> {
                    p.closeInventory();
                    tn.pickUp(p, town, d).send(p);
                });
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    /**
     * Quests menu (design 2026-12-05; book in a townsfolk's menu), layout in config.yml {@code quest-menu}: the
     * NPC's quests (npc-quests.yml, group = NPC id) ten per page, done in order from top left to bottom right.
     * Book and quill = not taken yet (click to accept), enchanted book = active (click to turn in once done,
     * shift + right click to abandon), book = completed. One active quest at a time. Arrows: pages (the left
     * one on the first page goes back to the NPC's menu).
     */
    public static void npcQuests(Player p, com.definitivetowns.npc.NpcData npc, int page) {
        if (!guard(p, Feature.QUESTS)) return;
        var tn = plugin().townNpcs();
        Town town = tn.townOfNpc(npc);
        var d = tn.defOfNpc(npc);
        if (town == null || d == null) return;
        QuestManager qm = plugin().quests();
        String base = "quest-menu.";
        String mt = "gui.quest-menu.";
        var cfg = plugin().configs().main();
        List<Quest> list = qm.inGroup(d.id());
        List<Integer> slots = cfg.getIntegerList(base + "quest-slots");
        int per = Math.max(1, slots.size());
        int pages = Math.max(1, (list.size() + per - 1) / per);
        int current = Math.max(0, Math.min(page, pages - 1));
        Gui gui = new Gui(msg().get(mt + "title", "npc", tn.name(d), "page", current + 1, "pages", pages));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = accentPane(base, town);
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);
        int done = 0;
        for (Quest q : list) if (qm.state(p, q) == QuestManager.State.DONE) done++;
        gui.set(cfgSlot(base + "sign", 4), cfgIcon(base + "sign", Material.OAK_HANGING_SIGN)
                .name(msg().get(mt + "sign-name", "npc", tn.name(d)))
                .lore(msg().list(mt + "sign-lore", "npc", tn.name(d), "done", done, "total", list.size(),
                        "town_done", tn.questsDone(town, d))).build());

        for (int i = 0; i < per; i++) {
            int index = current * per + i;
            if (index >= list.size()) break;
            Quest q = list.get(index);
            QuestManager.State st = qm.state(p, q);
            boolean active = st == QuestManager.State.ACTIVE || st == QuestManager.State.READY;
            List<String> lore = new ArrayList<>(Text.color(q.description()));
            lore.add("");
            for (int o = 0; o < q.objectives().size(); o++) {
                Quest.Objective obj = q.objectives().get(o);
                int prog = active ? qm.progress(p, q, o) : st == QuestManager.State.DONE ? obj.amount() : 0;
                lore.add(msg().get("gui.quests.objective", "description", Text.color(obj.description()), "progress",
                        Math.min(prog, obj.amount()), "amount", obj.amount()));
            }
            Quest.Reward r = q.reward();
            if (r.money() > 0) lore.add(msg().get("gui.quests.reward-money", "amount", money(r.money())));
            if (r.xp() > 0) lore.add(msg().get("gui.quests.reward-xp", "amount", Text.num(r.xp())));
            for (String it : r.items()) lore.add(msg().get("gui.quests.reward-item", "item", it));
            lore.add("");
            lore.add(msg().get(mt + "state-" + st.name().toLowerCase(java.util.Locale.ROOT)));
            String icon = st == QuestManager.State.DONE ? "done" : active ? "active" : "open";
            Material fallback = st == QuestManager.State.DONE ? Material.BOOK : active ? Material.ENCHANTED_BOOK : Material.WRITABLE_BOOK;
            gui.set(slots.get(i), cfgIcon(base + icon, fallback)
                            .name(msg().get(mt + "quest-name", "number", index + 1, "quest", Text.color(q.name()))).lore(lore).build(),
                    st == QuestManager.State.DONE ? null : e -> {
                        Result res;
                        if (active && e.isShiftClick() && e.isRightClick()) res = qm.abandon(p, q);
                        else if (st == QuestManager.State.READY) res = qm.turnIn(p, q);
                        else if (active) res = Result.fail("gui.quest-menu.not-finished", "quest", q.name(),
                                "progress", qm.totalProgress(p, q), "target", qm.totalTarget(q));
                        else res = qm.accept(p, q);
                        after(p, res, () -> npcQuests(p, npc, current));
                    });
        }
        // arrows: pages; the left one on the first page goes back to the NPC's menu
        gui.set(cfgSlot(base + "previous", 38), cfgIcon(base + "previous", Material.ARROW)
                .name(msg().get(current > 0 ? "gui.previous" : "gui.back")).build(), e -> {
            if (current > 0) npcQuests(p, npc, current - 1);
            else plugin().townNpcs().open(p, npc);
        });
        gui.set(cfgSlot(base + "next", 42), cfgIcon(base + "next", Material.SPECTRAL_ARROW)
                        .name(msg().get(current < pages - 1 ? "gui.next" : "gui.members-menu.page", "page", current + 1, "pages", pages)).build(),
                current < pages - 1 ? e -> npcQuests(p, npc, current + 1) : null);
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    /**
     * Banker menu (design 2026-12-05; right-click the Banker NPC), layout in config.yml {@code banker-menu}:
     * sign = the banker's tier and HP, gold block = the treasury, smithing template = banker upgrades,
     * book = quests (later), ender pearl = take the banker back as its egg (managers; others can't move it).
     */
    public static void banker(Player p, com.definitivetowns.npc.NpcData npc) {
        var tn = plugin().townNpcs();
        Town town = tn.townOfNpc(npc);
        var d = tn.defOfNpc(npc);
        if (town == null || d == null) return;
        String base = "banker-menu.";
        String mt = "gui.banker-menu.";
        var cfg = plugin().configs().main();
        Gui gui = new Gui(msg().get(mt + "title", "npc", tn.name(d), "town", town.name()));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = accentPane(base, town);
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);
        gui.set(cfgSlot(base + "sign", 4), cfgIcon(base + "sign", Material.OAK_HANGING_SIGN)
                .name(msg().get(mt + "sign-name", "npc", tn.name(d)))
                .lore(msg().list(mt + "sign-lore", "npc", tn.name(d), "town", town.name(), "tier", tn.tier(town, d),
                        "max", tn.maxTier(town, d), "health", Text.num(tn.health(town, d)))).build());
        gui.set(cfgSlot(base + "bank", 20), cfgIcon(base + "bank", Material.GOLD_BLOCK)
                .name(msg().get(mt + "bank-name")).lore(msg().list(mt + "bank-lore")).build(), e -> treasury(p));
        gui.set(cfgSlot(base + "upgrades", 24), cfgIcon(base + "upgrades", Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE)
                        .name(msg().get(mt + "upgrades-name")).lore(msg().list(mt + "upgrades-lore", "tier", tn.tier(town, d),
                                "max", tn.maxTier(town, d))).build(),
                e -> npcUpgrades(p, town, d));
        gui.set(cfgSlot(base + "quests", 31), cfgIcon(base + "quests", Material.BOOK)
                        .name(msg().get(mt + "quests-name")).lore(msg().list(mt + "quests-lore")).build(),
                e -> npcQuests(p, npc, 0));
        sellButton(gui, p, npc, d, base);
        gui.set(cfgSlot(base + "move", 49), cfgIcon(base + "move", Material.ENDER_PEARL)
                        .name(msg().get(mt + "move-name")).lore(msg().list(mt + "move-lore")).build(),
                e -> {
                    p.closeInventory();
                    tn.pickUp(p, town, d).send(p);
                });
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    /**
     * Forge (anvil in a class NPC's menu), layout in config.yml {@code forge-menu}: the chosen weapon (the one in
     * hand, or click one in your inventory), the cost (Ascension Stars + money) and a preview one rarity higher;
     * the anvil button forges it. Rarity steps and costs: forge.yml.
     *
     * @param slot player inventory slot of the chosen item, -1 = the held item
     */
    public static void forge(Player p, com.definitivetowns.npc.NpcData npc, int slot) {
        if (!guard(p, Feature.FORGE)) return;
        var tn = plugin().townNpcs();
        var forge = plugin().forge();
        Town town = tn.townOfNpc(npc);
        var d = tn.defOfNpc(npc);
        if (town == null || d == null) return;
        String base = "forge-menu.";
        String mt = "gui.forge-menu.";
        var cfg = plugin().configs().main();
        int chosen = slot >= 0 ? slot : p.getInventory().getHeldItemSlot();
        ItemStack item = p.getInventory().getItem(chosen);
        boolean ok = forge.upgradeable(item);

        Gui gui = new Gui(Math.max(1, cfg.getInt(base + "rows", 3)), msg().get(mt + "title", "npc", tn.name(d)));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int s : cfg.getIntegerList(base + "corner.slots")) gui.set(s, corner);
        ItemStack accent = accentPane(base, town);
        for (int s : cfg.getIntegerList(base + "accent.slots")) gui.set(s, accent);
        gui.set(cfgSlot(base + "sign", 4), cfgIcon(base + "sign", Material.OAK_HANGING_SIGN)
                .name(msg().get(mt + "sign-name", "npc", tn.name(d))).lore(msg().list(mt + "sign-lore", "npc", tn.name(d))).build());

        if (!ok) {
            gui.set(cfgSlot(base + "item", 11), cfgIcon(base + "empty", Material.ITEM_FRAME)
                    .name(msg().get(mt + "empty-name")).lore(msg().list(mt + "empty-lore")).build());
        } else {
            gui.set(cfgSlot(base + "item", 11), item.clone());
            int rarity = forge.rarity(item);
            boolean top = rarity >= com.definitivetowns.forge.ForgeService.RARITIES.size() - 1;
            if (top) {
                gui.set(cfgSlot(base + "result", 15), cfgIcon(base + "maxed", Material.NETHER_STAR)
                        .name(msg().get(mt + "maxed-name")).lore(msg().list(mt + "maxed-lore")).glow(true).build());
            } else {
                int to = rarity + 1;
                int need = forge.stepStars(to);
                int have = forge.stars(p);
                double price = forge.stepMoney(to);
                boolean rich = price <= 0 || plugin().economy().has(p, price);
                String next = msg().get("forge.rarity-names." + com.definitivetowns.forge.ForgeService.RARITIES.get(to));
                gui.set(cfgSlot(base + "cost", 13), new ItemBuilder(forge.star(Math.max(1, Math.min(64, need))))
                        .name(msg().get(mt + "cost-name"))
                        .lore(msg().list(mt + "cost-lore", "stars", need, "have", have, "money", money(price),
                                "stars_mark", msg().get(have >= need ? mt + "met" : mt + "missing"),
                                "money_mark", msg().get(rich ? mt + "met" : mt + "missing"))).build());
                ItemStack preview = forge.preview(item);
                if (preview != null) {
                    var meta = preview.getItemMeta();
                    List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
                    lore.add("");
                    lore.addAll(msg().list(mt + "result-lore", "rarity", next, "percent", Text.num(forge.stepPercent(to))));
                    meta.setLore(lore);
                    preview.setItemMeta(meta);
                    gui.set(cfgSlot(base + "result", 15), preview);
                }
                gui.set(cfgSlot(base + "forge", 22), cfgIcon(base + "forge", Material.ANVIL)
                                .name(msg().get(mt + "forge-name", "rarity", next))
                                .lore(msg().list(have >= need && rich ? mt + "forge-lore" : mt + "forge-lore-missing", "rarity", next)).build(),
                        e -> after(p, forge.upgrade(p, chosen), () -> forge(p, npc, chosen)));
            }
        }
        // choose another weapon by clicking it in the inventory
        gui.onPlayerInventoryClick(e -> {
            if (e.getClickedInventory() == null || e.getClickedInventory() != p.getInventory()) return;
            int clicked = e.getSlot();
            if (forge.upgradeable(p.getInventory().getItem(clicked))) forge(p, npc, clicked);
            else msg().send(p, "forge.not-upgradeable");
        });
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    /** Hopper under the quest book: the NPC's sell menu (only NPCs that buy something, npc-shop.yml). */
    private static void sellButton(Gui gui, Player p, com.definitivetowns.npc.NpcData npc, com.definitivetowns.town.TownNpcService.Def d, String base) {
        if (!plugin().npcShop().hasShop(d)) return;
        String name = plugin().townNpcs().name(d);
        gui.set(cfgSlot(base + "sell", 40), cfgIcon(base + "sell", Material.HOPPER)
                        .name(msg().get("gui.npc-sell-menu.button-name"))
                        .lore(msg().list("gui.npc-sell-menu.button-lore-" + d.id(), "npc", name).isEmpty()
                                ? msg().list("gui.npc-sell-menu.button-lore", "npc", name)
                                : msg().list("gui.npc-sell-menu.button-lore-" + d.id(), "npc", name)).build(),
                e -> npcSell(p, npc));
    }

    /**
     * Sell menu (design 2026-12-06; hopper in an NPC's menu), layout in config.yml {@code npc-sell-menu}: every
     * item in the player's bags the NPC buys (npc-shop.yml) in the empty middle, with amount and price. Clicking one
     * opens {@link #npcSellConfirm}. Barrier = back to the NPC's menu.
     */
    public static void npcSell(Player p, com.definitivetowns.npc.NpcData npc) {
        var tn = plugin().townNpcs();
        var shop = plugin().npcShop();
        Town town = tn.townOfNpc(npc);
        var d = tn.defOfNpc(npc);
        if (town == null || d == null) return;
        String base = "npc-sell-menu.";
        String mt = "gui.npc-sell-menu.";
        var cfg = plugin().configs().main();
        Gui gui = new Gui(msg().get(mt + "title", "npc", tn.name(d)));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = accentPane(base, town);
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);
        ItemStack border = cfgIcon(base + "border", Material.BLACK_STAINED_GLASS_PANE).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "border.slots")) gui.set(slot, border);

        var goods = shop.sellable(p, d);
        double bonus = shop.bonusPercent(town, d);
        List<String> sign = new ArrayList<>(msg().list(mt + "sign-lore-" + d.id(), "npc", tn.name(d)));
        if (sign.isEmpty()) sign.addAll(msg().list(mt + "sign-lore", "npc", tn.name(d)));
        if (bonus > 0) sign.add(msg().get(mt + "sign-bonus", "bonus", Text.num(bonus)));
        if (goods.isEmpty()) {
            sign.add("");
            sign.add(msg().get(mt + "nothing"));
        }
        gui.set(cfgSlot(base + "sign", 4), cfgIcon(base + "sign", Material.OAK_HANGING_SIGN)
                .name(msg().get(mt + "sign-name", "npc", tn.name(d))).lore(sign).build());
        gui.set(cfgSlot(base + "back", 49), cfgIcon(base + "back", Material.BARRIER).name(msg().get("gui.back")).build(),
                e -> tn.open(p, npc));

        List<Integer> slots = cfg.getIntegerList(base + "item-slots");
        int i = 0;
        for (var entry : goods.entrySet()) {
            if (i >= slots.size()) break;
            Material m = entry.getKey();
            int have = entry.getValue();
            var offer = shop.offer(d, m);
            double unit = shop.unitPrice(town, d, offer);
            ItemStack icon = new ItemBuilder(m).amount(Math.max(1, Math.min(64, have)))
                    .lore(msg().list(mt + "item-lore", "amount", have, "price", money(unit),
                            "total", money(com.definitivetowns.town.NpcShopService.round(unit * have))))
                    .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build();
            gui.set(slots.get(i++), icon, e -> npcSellConfirm(p, npc, m));
        }
        gui.open(p);
    }

    /**
     * Sell confirmation (design 2026-12-06), layout in config.yml {@code npc-sell-confirm-menu}: the item in the
     * middle, red concrete = back, green concrete = sell one stack (or what is left), hopper below the item = sell
     * every one in the bags (common goods only, npc-shop.yml sell-all).
     */
    public static void npcSellConfirm(Player p, com.definitivetowns.npc.NpcData npc, Material m) {
        var tn = plugin().townNpcs();
        var shop = plugin().npcShop();
        Town town = tn.townOfNpc(npc);
        var d = tn.defOfNpc(npc);
        if (town == null || d == null) return;
        var offer = shop.offer(d, m);
        int have = shop.count(p, m);
        if (offer == null || have <= 0) {
            npcSell(p, npc);
            return;
        }
        String base = "npc-sell-confirm-menu.";
        String mt = "gui.npc-sell-confirm-menu.";
        var cfg = plugin().configs().main();
        double unit = shop.unitPrice(town, d, offer);
        int stack = Math.min(have, m.getMaxStackSize());
        String item = Text.pretty(m.name());
        Gui gui = new Gui(Math.max(1, cfg.getInt(base + "rows", 3)), msg().get(mt + "title", "item", item));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = accentPane(base, town);
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);

        gui.set(cfgSlot(base + "item", 13), new ItemBuilder(m).amount(stack)
                .lore(msg().list(mt + "item-lore", "amount", have, "price", money(unit)))
                .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build());
        gui.set(cfgSlot(base + "cancel", 11), cfgIcon(base + "cancel", Material.RED_CONCRETE)
                .name(msg().get(mt + "cancel-name")).lore(msg().list(mt + "cancel-lore")).build(), e -> npcSell(p, npc));
        gui.set(cfgSlot(base + "confirm", 15), cfgIcon(base + "confirm", Material.GREEN_CONCRETE)
                        .name(msg().get(mt + "confirm-name"))
                        .lore(msg().list(mt + "confirm-lore", "amount", stack, "item", item,
                                "money", money(com.definitivetowns.town.NpcShopService.round(unit * stack)))).build(),
                e -> after(p, shop.sell(p, town, d, m, stack), () -> reopenSell(p, npc, m)));
        if (offer.sellAll()) {
            gui.set(cfgSlot(base + "sell-all", 22), cfgIcon(base + "sell-all", Material.HOPPER)
                            .name(msg().get(mt + "sell-all-name"))
                            .lore(msg().list(mt + "sell-all-lore", "amount", have, "item", item,
                                    "money", money(com.definitivetowns.town.NpcShopService.round(unit * have)))).build(),
                    e -> after(p, shop.sell(p, town, d, m, Integer.MAX_VALUE), () -> reopenSell(p, npc, m)));
        }
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    /** After a sale: the same item again while some is left, else the sell list. */
    private static void reopenSell(Player p, com.definitivetowns.npc.NpcData npc, Material m) {
        if (plugin().npcShop().count(p, m) > 0) npcSellConfirm(p, npc, m);
        else npcSell(p, npc);
    }

    /**
     * Town Upgrades (design 2026-11-29), layout in config.yml {@code town-upgrades-menu}: the current tier's
     * upgrades (tier-upgrades.yml) in the slots listed under {@code town-upgrades-menu.slots} (top left to
     * bottom right). Hopper minecart = not bought yet (click to buy), chest minecart = bought.
     */
    private static void townUpgrades(Player p, Town town) {
        String base = "town-upgrades-menu.";
        String mt = "gui.town-upgrades-menu.";
        var cfg = plugin().configs().main();
        var ups = plugin().townUpgrades();
        Gui gui = new Gui(msg().get(mt + "title", "town", town.name()));

        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = cfgIcon(base + "accent", Material.ORANGE_STAINED_GLASS_PANE).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);
        gui.set(cfgSlot(base + "sign", 4), cfgIcon(base + "sign", Material.OAK_HANGING_SIGN)
                .name(msg().get(mt + "sign-name")).lore(msg().list(mt + "sign-lore")).build());
        gui.set(cfgSlot(base + "back", 49), cfgIcon(base + "back", Material.ARROW).name(msg().get("gui.back")).build(), e -> town(p));

        List<Integer> slots = cfg.getIntegerList(base + "slots");
        List<com.definitivetowns.town.TownUpgradeService.Upgrade> list = ups.ofTier(town.tier());
        boolean canBuy = ups.canBuy(p, town);
        for (int i = 0; i < list.size() && i < slots.size(); i++) {
            var u = list.get(i);
            boolean owned = ups.owned(town, u);
            String missing = ups.missingRequirement(town, u);
            List<String> lore = new ArrayList<>(msg().list("town-upgrades." + u.id() + ".lore"));
            lore.add("");
            lore.add(msg().get("gui.upgrades-menu.price", "price", money(u.price())));
            String status = owned ? "gui.upgrades-menu.status-owned"
                    : missing != null ? "gui.upgrades-menu.status-requires"
                    : canBuy ? "gui.upgrades-menu.status-buy" : "gui.upgrades-menu.status-no-permission";
            lore.add(msg().get(status, "upgrade", missing == null ? "" : ups.name(ups.get(missing))));
            String icon = owned ? "owned" : "available";
            gui.set(slots.get(i), cfgIcon(base + icon, owned ? Material.CHEST_MINECART : Material.HOPPER_MINECART)
                            .name(ups.name(u)).lore(lore).glow(owned).build(),
                    owned ? null : e -> after(p, ups.buy(p, town, u), () -> townUpgrades(p, town)));
        }
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    // ------------------------------------------------------------------ town founding (Village -> Town)

    /**
     * Town Founding (design 2026-11-29; anvil in the Village Management Menu, /dt town upgrade): raising the
     * village to the next tier. Opens only once every upgrade of the current tier is owned. Layout in
     * config.yml {@code town-founding-menu}: like the village founding GUI with orange accents; one row per
     * requirement of tiers.yml (materials, then the money that must be in the town treasury): item, 5 panes
     * (20% each, red -> green), hopper (left: everything still needed, right: one batch). The money hopper
     * pays from your wallet into the town treasury. Red dye turns green dye when everything is met; clicking
     * it founds the Town. Arrow = back.
     */
    public static void townFounding(Player p) {
        if (!guard(p, Feature.TOWN_TIERS)) return;
        Town town = requireTown(p);
        if (town == null) return;
        var tiers = plugin().tiers();
        Tier next = tiers.next(town);
        if (next == null) {
            msg().send(p, "tier.max", "tier", tiers.displayName(tiers.of(town)));
            return;
        }
        if (!next.available()) {
            msg().send(p, "tier.not-available", "tier", tiers.displayName(next));
            return;
        }
        if (!plugin().townUpgrades().tierComplete(town) && !plugin().cheat(p)) {
            msg().send(p, "town-upgrades.founding-locked");
            return;
        }
        String base = "town-founding-menu.";
        var cfg = plugin().configs().main();
        boolean deliver = tiers.canDeliver(p, town);
        Runnable reopen = () -> townFounding(p);
        Gui gui = new Gui(msg().get("gui.town-founding.title", "town", town.name(), "next", tiers.displayName(next)));

        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = cfgIcon(base + "border-accent", Material.ORANGE_STAINED_GLASS_PANE).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "border-accent.slots")) gui.set(slot, accent);
        gui.set(cfgSlot(base + "info", 4), cfgIcon(base + "info", Material.OAK_HANGING_SIGN)
                .name(msg().get("gui.town-founding.info-name", "town", town.name(), "next", tiers.displayName(next)))
                .lore(msg().list("gui.town-founding.info-lore", "town", town.name(), "next", tiers.displayName(next),
                        "percent", tiers.percent(town))).build());
        gui.set(cfgSlot(base + "back", 47), cfgIcon(base + "back", Material.ARROW).name(msg().get("gui.back")).build(), e -> town(p));

        // rows: every material, then the treasury money
        List<Integer> rows = cfg.getIntegerList(base + "rows");
        if (rows.isEmpty()) rows = List.of(1, 2, 3, 4);
        int row = 0;
        for (MaterialRequirement req : next.upgradeMaterials()) {
            if (row >= rows.size()) break;
            int need = req.amount();
            int have = Math.min(need, town.tierDelivered(req));
            String batch = String.valueOf(plugin().founding().batch(req));
            townFoundingRow(gui, rows.get(row++) * 9, req.icon(), req.displayName(plugin()), have, need,
                    String.valueOf(have), String.valueOf(need), String.valueOf(need - have), batch, false, deliver,
                    e -> {
                        int max = e.isRightClick() ? plugin().founding().batch(req) : Integer.MAX_VALUE;
                        tiers.deliver(p, town, req, max, -1);
                        Bukkit.getScheduler().runTask(plugin(), reopen);
                    });
        }
        if (next.upgradeMoney() > 0 && row < rows.size()) {
            double need = next.upgradeMoney();
            double have = Math.min(need, plugin().treasury().balance(town));
            double batch = cfg.getDouble("town-founding.right-click.money", 1000);
            townFoundingRow(gui, rows.get(row) * 9, plugin().compat().material(cfg.getString(base + "money-icon"), Material.PAPER),
                    msg().get("gui.town-founding.money-name"), have, need, money(have), money(need), money(need - have), money(batch), true,
                    plugin().isEnabled(Feature.TREASURY), e -> {
                        double still = need - plugin().treasury().balance(town);
                        if (still <= 0) {
                            msg().send(p, "gui.town-founding.money-done");
                            return;
                        }
                        double amount = Math.min(still, e.isRightClick() ? batch : still);
                        amount = Math.min(amount, Math.floor(plugin().economy().balance(p) * 100) / 100);
                        if (amount <= 0) {
                            msg().send(p, "treasury-menu.nothing-to-deposit");
                            return;
                        }
                        after(p, plugin().accounts().run(p, AccountActions.Account.TREASURY, AccountActions.Action.DEPOSIT, amount), reopen);
                    });
        }
        if (deliver) {
            gui.onPlayerInventoryClick(e -> {
                tiers.deliverSlot(p, town, e.getSlot(), e.getCurrentItem());
                Bukkit.getScheduler().runTask(plugin(), reopen);
            });
        }

        // finish: red dye until everything is met, then green dye
        boolean ready = tiers.readyToRise(town, next) || plugin().cheat(p);
        String finish = ready ? "finish" : "finish-locked";
        gui.set(cfgSlot(base + finish, 49), cfgIcon(base + finish, ready ? Material.GREEN_DYE : Material.RED_DYE)
                .name(msg().get("gui.town-founding." + finish + "-name", "town", town.name(), "next", tiers.displayName(next)))
                .lore(msg().list("gui.town-founding." + finish + "-lore", "town", town.name(), "next", tiers.displayName(next),
                        "percent", tiers.percent(town), "money", money(next.upgradeMoney())))
                .build(), e -> {
            if (!tiers.readyToRise(town, next) && !plugin().cheat(p)) {
                msg().send(p, "gui.town-founding.not-ready", "percent", tiers.percent(town));
                return;
            }
            after(p, tiers.upgrade(p, town), () -> {
                if (tiers.next(town) == next) townFounding(p); // still not risen (error): stay here
                else town(p);
            });
        });

        // black outline on the remaining edge slots, grey for anything left inside
        ItemStack border = cfgIcon(base + "border", Material.BLACK_STAINED_GLASS_PANE).name(" ").build();
        for (int slot = 0; slot < gui.size(); slot++) {
            int r = slot / 9, c = slot % 9;
            boolean edge = r == 0 || r == gui.size() / 9 - 1 || c == 0 || c == 8;
            if (edge && gui.getInventory().getItem(slot) == null) gui.set(slot, border);
        }
        gui.fill(cfgIcon(base + "filler", Material.GRAY_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    /** One requirement row: icon (column 2), 5 panes of 20% (columns 3-7), hopper (column 8). */
    private static void townFoundingRow(Gui gui, int row, Material icon, String name, double have, double need,
                                        String shown, String required, String remaining, String batch, boolean isMoney,
                                        boolean canDeliver, java.util.function.Consumer<org.bukkit.event.inventory.InventoryClickEvent> click) {
        String base = "town-founding-menu.";
        boolean done = have >= need;
        int percent = need <= 0 ? 100 : (int) Math.floor(have * 100 / need);
        Object[] pairs = {"material", name, "delivered", shown, "required", required, "remaining", remaining,
                "percent", percent, "batch", batch};
        gui.set(row + 1, new ItemBuilder(icon)
                .name(msg().get(done ? "gui.founding-menu.requirement-name-done" : "gui.founding-menu.requirement-name", pairs))
                .lore(msg().list(isMoney ? "gui.town-founding.money-lore" : "gui.founding-menu.requirement-lore", pairs))
                .glow(done).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build());
        int green = need <= 0 ? FOUNDING_BAR : (int) Math.floor(have * FOUNDING_BAR / need);
        for (int c = 0; c < FOUNDING_BAR; c++) {
            boolean filled = c < green;
            gui.set(row + 2 + c, cfgIcon(base + (filled ? "bar-filled" : "bar-empty"),
                    filled ? Material.GREEN_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE)
                    .name(msg().get("gui.founding-menu.bar-name", pairs)).build());
        }
        List<String> lore = msg().list(done ? "gui.founding-menu.deliver-lore-done"
                : isMoney ? "gui.town-founding.deliver-lore-money" : "gui.founding-menu.deliver-lore", pairs);
        gui.set(row + 7, cfgIcon(base + "deliver", Material.HOPPER)
                        .name(msg().get(isMoney ? "gui.town-founding.deliver-money-name" : "gui.founding-menu.deliver-name", pairs))
                        .lore(canDeliver ? lore : msg().list("gui.town-founding.deliver-no-permission")).build(),
                canDeliver ? click : null);
    }

    // ------------------------------------------------------------------ members (player head in the Village Management Menu)

    /** Opens the members view (default). */
    public static void members(Player p) {
        members(p, false, 0);
    }

    /**
     * Members GUI (design 2026-11-29), layout in config.yml {@code members-menu}. The lectern switches the
     * heads between the village's members and online players without a village (invite mode).
     * Members mode: right-click a head to kick that player (yourself: leave the village) after typing the
     * confirm word in chat. Invite mode: right-click a head to send an invitation. Golden arrows page through
     * the heads; the arrow returns to the Village Management Menu.
     */
    public static void members(Player p, boolean invite, int page) {
        if (!guard(p, Feature.TOWNS)) return;
        Town town = requireTown(p);
        if (town == null) return;
        String base = "members-menu.";
        var cfg = plugin().configs().main();
        int limit = plugin().towns().memberLimit(town);
        Gui gui = new Gui(msg().get(invite ? "gui.members-menu.title-invite" : "gui.members-menu.title",
                "town", town.name(), "members", town.members().size(), "limit", limit));

        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = cfgIcon(base + "accent", Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);
        gui.set(cfgSlot(base + "sign", 4), cfgIcon(base + "sign", Material.OAK_HANGING_SIGN)
                .name(msg().get("gui.members-menu.sign-name", "town", town.name()))
                .lore(msg().list("gui.members-menu.sign-lore")).build());
        gui.set(cfgSlot(base + "back", 49), cfgIcon(base + "back", Material.ARROW).name(msg().get("gui.back")).build(), e -> town(p));

        // lectern: switch members / invite
        gui.set(cfgSlot(base + "mode", 31), cfgIcon(base + "mode", Material.LECTERN)
                .name(msg().get(invite ? "gui.members-menu.mode-invite-name" : "gui.members-menu.mode-members-name"))
                .lore(msg().list(invite ? "gui.members-menu.mode-invite-lore" : "gui.members-menu.mode-members-lore",
                        "members", town.members().size(), "limit", limit)).build(),
                e -> members(p, !invite, 0));

        // who is shown
        List<OfflinePlayer> people = new ArrayList<>();
        if (invite) {
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.equals(p) && plugin().towns().townOf(other.getUniqueId()) == null) people.add(other);
            }
        } else {
            for (UUID m : town.members()) people.add(Bukkit.getOfflinePlayer(m));
        }
        List<Integer> slots = cfg.getIntegerList(base + "head-slots");
        int per = Math.max(1, slots.size());
        int pages = Math.max(1, (people.size() + per - 1) / per);
        int current = Math.max(0, Math.min(page, pages - 1));
        boolean manage = town.role(p.getUniqueId()).canManage();
        for (int i = 0; i < per && current * per + i < people.size(); i++) {
            OfflinePlayer who = people.get(current * per + i);
            boolean self = who.getUniqueId().equals(p.getUniqueId());
            List<String> lore = new ArrayList<>(headLore(who));
            lore.add("");
            if (invite) {
                lore.add(msg().get(manage ? "gui.members-menu.hint-invite" : "gui.members-menu.hint-no-permission"));
            } else {
                com.definitivetowns.town.TownRole role = town.role(who.getUniqueId());
                lore.add(1, msg().get("gui.members-menu.rank", "role", Text.pretty(role == null ? "RESIDENT" : role.name())));
                lore.add(msg().get(self ? "gui.members-menu.hint-leave"
                        : manage ? "gui.members-menu.hint-kick" : "gui.members-menu.hint-no-permission"));
            }
            String whoName = who.getName() == null ? who.getUniqueId().toString().substring(0, 8) : who.getName();
            gui.set(slots.get(i), head(who, msg().get("gui.members-menu.head-name", "player", whoName), lore), e -> {
                if (!e.isRightClick()) return;
                if (invite) {
                    if (who instanceof Player target && target.isOnline()) after(p, plugin().towns().invite(p, target), () -> members(p, true, current));
                    return;
                }
                if (self) {
                    plugin().prompts().ask(p, "town.leave-prompt", text -> {
                        if (text.equalsIgnoreCase(confirmWord())) plugin().towns().leave(p).send(p);
                        else msg().send(p, "town.confirm-aborted");
                    }, "town", town.name(), "word", confirmWord());
                } else {
                    plugin().prompts().ask(p, "town.kick-prompt", text -> {
                        if (text.equalsIgnoreCase(confirmWord())) plugin().towns().kick(p, who).send(p);
                        else msg().send(p, "town.confirm-aborted");
                    }, "player", whoName, "word", confirmWord());
                }
            });
        }
        if (people.isEmpty()) {
            gui.set(slots.isEmpty() ? 13 : slots.get(Math.min(3, slots.size() - 1)), new ItemBuilder(Material.BARRIER)
                    .name(msg().get(invite ? "gui.members-menu.nobody-invite" : "gui.members-menu.nobody")).build());
        }
        if (current > 0) {
            gui.set(cfgSlot(base + "previous", 27), cfgIcon(base + "previous", Material.SPECTRAL_ARROW)
                    .name(msg().get("gui.previous")).build(), e -> members(p, invite, current - 1));
        }
        if (current < pages - 1) {
            gui.set(cfgSlot(base + "next", 35), cfgIcon(base + "next", Material.SPECTRAL_ARROW)
                    .name(msg().get("gui.next")).build(), e -> members(p, invite, current + 1));
        }
        // the golden arrows stay visible (inactive) on the first / last page, as in the design
        if (gui.getInventory().getItem(cfgSlot(base + "previous", 27)) == null) {
            gui.set(cfgSlot(base + "previous", 27), cfgIcon(base + "previous", Material.SPECTRAL_ARROW).name(msg().get("gui.members-menu.page", "page", current + 1, "pages", pages)).build());
        }
        if (gui.getInventory().getItem(cfgSlot(base + "next", 35)) == null) {
            gui.set(cfgSlot(base + "next", 35), cfgIcon(base + "next", Material.SPECTRAL_ARROW).name(msg().get("gui.members-menu.page", "page", current + 1, "pages", pages)).build());
        }
        ItemStack filler = cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build();
        gui.fill(filler);
        // head slots nobody fills stay empty (no panes)
        for (int slot : slots) {
            if (slot >= 0 && slot < gui.size() && filler.isSimilar(gui.getInventory().getItem(slot))) gui.getInventory().setItem(slot, null);
        }
        gui.open(p);
    }

    /** Level, powers, purse and village of any player (online or offline). */
    private static List<String> headLore(OfflinePlayer who) {
        PlayerProfile prof = plugin().profiles().get(who.getUniqueId());
        Player online = who.getPlayer();
        var st = plugin().stats();
        Town t = plugin().towns().townOf(who.getUniqueId());
        java.util.function.Function<Stat, Integer> stat = s -> online != null ? st.effective(online, s) : prof.stat(s);
        return msg().list("gui.members-menu.head-lore",
                "level", prof.level(),
                "strength", stat.apply(Stat.STRENGTH),
                "intelligence", stat.apply(Stat.INTELLIGENCE),
                "agility", stat.apply(Stat.AGILITY),
                "health_regen", stat.apply(Stat.HEALTH_REGEN),
                "mana_regen", stat.apply(Stat.MANA_REGEN),
                "wallet", money(plugin().economy().balance(who)),
                "town", t == null ? msg().get("gui.members-menu.no-town") : t.name(),
                "status", msg().get(online != null ? "gui.members-menu.online" : "gui.members-menu.offline"));
    }

    // ------------------------------------------------------------------ town settings

    /**
     * Village Settings (design 2026-11-29; lectern in the Village Management Menu), layout in config.yml
     * {@code settings-menu}: the seven protection laws (sword = PvP, zombie head = mob spawning, flint and
     * steel = fire spread, TNT = explosions, bricks = public building, door = public interaction, chest =
     * public containers; always unlocked), name tag = rename the village (typed in
     * chat), barrier = disband (type "confirm" in chat), arrow = back.
     */
    public static void townSettings(Player p) {
        if (!guard(p, Feature.TOWNS)) return;
        Town town = requireTown(p);
        if (town == null) return;
        String base = "settings-menu.";
        var cfg = plugin().configs().main();
        com.definitivetowns.town.TownRole role = town.role(p.getUniqueId());
        boolean manage = role.canManage();
        boolean leader = role == com.definitivetowns.town.TownRole.MAYOR;
        Gui gui = new Gui(msg().get("gui.settings-menu.title", "town", town.name()));

        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = accentPane(base, town);
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);
        gui.set(cfgSlot(base + "sign", 4), cfgIcon(base + "sign", Material.OAK_HANGING_SIGN)
                .name(msg().get("gui.settings-menu.sign-name", "town", town.name()))
                .lore(msg().list("gui.settings-menu.sign-lore")).build());
        gui.set(cfgSlot(base + "back", 49), cfgIcon(base + "back", Material.ARROW).name(msg().get("gui.back")).build(), e -> town(p));

        // protection laws
        if (plugin().isEnabled(Feature.CLAIMS)) {
            for (ClaimFlag flag : ClaimFlag.values()) {
                String key = flag.configKey();
                int slot = cfg.getInt(base + "flags." + key + ".slot", -1);
                if (slot < 0) continue;
                boolean on = plugin().claims().townFlag(town, flag);
                List<String> lore = new ArrayList<>(msg().list("gui.settings-menu.flags." + key + ".lore"));
                lore.add("");
                lore.add(msg().get(on ? "gui.settings-menu.state-on" : "gui.settings-menu.state-off"));
                lore.add(msg().get(manage ? "gui.settings-menu.hint-toggle" : "gui.settings-menu.hint-no-permission"));
                Material icon = plugin().compat().material(cfg.getString(base + "flags." + key + ".material"), flag.icon());
                gui.set(slot, new ItemBuilder(icon).name(msg().get("gui.settings-menu.flags." + key + ".name"))
                                .lore(lore).glow(on).modelData(cfg.getInt(base + "flags." + key + ".custom-model-data", 0))
                                .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                        e -> after(p, plugin().claims().setTownFlag(p, town, flag, !on), () -> townSettings(p)));
            }
        }

        // name tag: rename (typed in chat)
        gui.set(cfgSlot(base + "rename", 39), cfgIcon(base + "rename", Material.NAME_TAG)
                .name(msg().get("gui.settings-menu.rename-name"))
                .lore(msg().list(leader ? "gui.settings-menu.rename-lore" : "gui.settings-menu.rename-lore-member", "town", town.name())).build(), e -> {
            if (!leader) {
                msg().send(p, "town.mayor-only");
                return;
            }
            plugin().prompts().ask(p, "town.rename-prompt", text -> {
                plugin().towns().rename(p, text).send(p);
                townSettings(p);
            }, "town", town.name());
        });

        // barrier: disband after typing the confirm word
        gui.set(cfgSlot(base + "disband", 41), cfgIcon(base + "disband", Material.BARRIER)
                .name(msg().get("gui.settings-menu.disband-name"))
                .lore(msg().list(leader ? "gui.settings-menu.disband-lore" : "gui.settings-menu.disband-lore-member",
                        "town", town.name(), "word", confirmWord())).build(), e -> {
            if (!leader) {
                msg().send(p, "town.mayor-only");
                return;
            }
            plugin().prompts().ask(p, "town.disband-prompt", text -> {
                if (text.equalsIgnoreCase(confirmWord())) plugin().towns().disband(p).send(p);
                else msg().send(p, "town.disband-aborted", "town", town.name());
            }, "town", town.name(), "word", confirmWord());
        });

        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    private static String confirmWord() {
        return plugin().configs().main().getString("towns.confirm-word", "confirm");
    }

    // ------------------------------------------------------------------ treasury (personal account + town treasury)

    /**
     * Treasury GUI (design 2026-11-29), layout in config.yml {@code treasury-menu}. Left: the player's
     * personal account (ender chest, iron), right: the town treasury (chest, gold). Each side: nugget $100,
     * ingot $1000, block $10000, sign = amount typed in chat, hopper = as much as possible, and a 4-pane bar
     * in the outer column (bottom to top, red -> green per 25% of the limit used).
     * Left click deposits, right click withdraws, shift + right click withdraws as a cash bill.
     */
    public static void treasury(Player p) {
        if (!guard(p, Feature.TREASURY) && !plugin().isEnabled(Feature.PERSONAL_BANK)) return;
        String base = "treasury-menu.";
        var cfg = plugin().configs().main();
        Town town = plugin().towns().townOf(p.getUniqueId());
        Gui gui = new Gui(msg().get("gui.treasury-menu.title", "town", town == null ? "" : town.name()));

        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = accentPane(base, town);
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);
        gui.set(cfgSlot(base + "sign", 4), cfgIcon(base + "sign", Material.OAK_HANGING_SIGN)
                .name(msg().get("gui.treasury-menu.sign-name")).lore(msg().list("gui.treasury-menu.sign-lore")).build());
        gui.set(cfgSlot(base + "back", 49), cfgIcon(base + "back", Material.ARROW).name(msg().get("gui.back")).build(), e -> town(p));

        if (plugin().isEnabled(Feature.PERSONAL_BANK)) {
            accountSide(gui, p, AccountActions.Account.PERSONAL, base + "personal.", "personal",
                    new Material[]{Material.ENDER_CHEST, Material.IRON_NUGGET, Material.IRON_INGOT, Material.IRON_BLOCK},
                    new int[]{11, 19, 20, 21, 29, 38}, new int[]{36, 27, 18, 9});
        }
        if (plugin().isEnabled(Feature.TREASURY) && town != null) {
            accountSide(gui, p, AccountActions.Account.TREASURY, base + "treasury.", "treasury",
                    new Material[]{Material.CHEST, Material.GOLD_NUGGET, Material.GOLD_INGOT, Material.GOLD_BLOCK},
                    new int[]{15, 23, 24, 25, 33, 42}, new int[]{44, 35, 26, 17});
        }
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    /** Personal bank: the left side of the treasury GUI. */
    public static void bank(Player p) {
        treasury(p);
    }

    /**
     * One side of the treasury GUI. {@code mats}: header, small, medium, large; {@code slots}: header, small,
     * medium, large, custom, max (defaults when config.yml has none); {@code bar}: bottom to top.
     */
    private static void accountSide(Gui gui, Player p, AccountActions.Account account, String path, String msgKey,
                                    Material[] mats, int[] slots, int[] barDefault) {
        var cfg = plugin().configs().main();
        var actions = plugin().accounts();
        double balance = actions.balance(p, account);
        double limit = actions.limit(p, account);
        String limitText = limit <= 0 ? msg().get(account == AccountActions.Account.PERSONAL
                && plugin().towns().townOf(p.getUniqueId()) == null ? "gui.bank.no-town" : "gui.unlimited") : money(limit);
        int percent = limit <= 0 ? 0 : (int) Math.min(100, Math.floor(balance * 100 / limit));
        Object[] info = {"balance", money(balance), "limit", limitText, "percent", percent,
                "wallet", money(plugin().economy().balance(p))};

        gui.set(cfgSlot(path + "header", slots[0]), cfgIcon(path + "header", mats[0])
                .name(msg().get("gui.treasury-menu." + msgKey + "-name"))
                .lore(msg().list("gui.treasury-menu." + msgKey + "-lore", info)).build());

        // fixed amounts: nugget, ingot, block
        String[] sizes = {"small", "medium", "large"};
        double[] defaults = {100, 1000, 10000};
        for (int i = 0; i < 3; i++) {
            String key = path + sizes[i];
            double amount = cfg.getDouble(key + ".amount", defaults[i]);
            gui.set(cfgSlot(key, slots[i + 1]), cfgIcon(key, mats[i + 1])
                            .name(msg().get("gui.treasury-menu.amount-name", "amount", money(amount)))
                            .lore(msg().list("gui.treasury-menu.button-lore", "amount", money(amount))).build(),
                    e -> after(p, actions.run(p, account, clickAction(e), amount), () -> treasury(p)));
        }
        // sign: amount typed in chat
        gui.set(cfgSlot(path + "custom", slots[4]), cfgIcon(path + "custom", Material.OAK_SIGN)
                        .name(msg().get("gui.treasury-menu.custom-name"))
                        .lore(msg().list("gui.treasury-menu.button-lore", "amount", msg().get("gui.treasury-menu.custom-amount"))).build(),
                e -> {
                    AccountActions.Action act = clickAction(e);
                    plugin().prompts().ask(p, "treasury-menu.ask-amount", text -> {
                        double amount = ChatPrompts.parseMoney(text);
                        if (amount <= 0) msg().send(p, "invalid-amount");
                        else actions.run(p, account, act, amount).send(p);
                        treasury(p);
                    }, "action", msg().get("gui.treasury-menu.action-" + act.name().toLowerCase(java.util.Locale.ROOT)));
                });
        // hopper: as much as possible
        gui.set(cfgSlot(path + "max", slots[5]), cfgIcon(path + "max", Material.HOPPER)
                        .name(msg().get("gui.treasury-menu.max-name"))
                        .lore(msg().list("gui.treasury-menu.button-lore", "amount", msg().get("gui.treasury-menu.max-amount"))).build(),
                e -> after(p, actions.run(p, account, clickAction(e), AccountActions.MAX), () -> treasury(p)));

        // bar: each pane is 25% of the limit, filled bottom to top
        List<Integer> bar = cfg.getIntegerList(path + "bar");
        if (bar.isEmpty()) for (int s : barDefault) bar.add(s);
        int green = limit <= 0 ? 0 : (int) Math.min(bar.size(), Math.floor(balance * bar.size() / limit));
        for (int i = 0; i < bar.size(); i++) {
            boolean filled = i < green;
            gui.set(bar.get(i), cfgIcon("treasury-menu." + (filled ? "bar-filled" : "bar-empty"),
                    filled ? Material.GREEN_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE)
                    .name(msg().get("gui.treasury-menu." + msgKey + "-bar", info)).build());
        }
    }

    /** Left click deposits, right click withdraws, shift + right click withdraws as cash. */
    private static AccountActions.Action clickAction(org.bukkit.event.inventory.InventoryClickEvent e) {
        if (!e.isRightClick()) return AccountActions.Action.DEPOSIT;
        return e.isShiftClick() ? AccountActions.Action.CASH : AccountActions.Action.WITHDRAW;
    }

    // ------------------------------------------------------------------ stats

    /**
     * Stats menu (design 2026-12-06), layout in config.yml {@code stats-menu}: player head = every current stat
     * (gear and class included), sword = Strength, feather = Agility, book = Intelligence, red splash potion =
     * Health Regen, water splash bottle = Mana Regen (click +1, shift-click +5), armor stand = choose a class
     * (from level 10), or the class icon once chosen.
     */
    public static void stats(Player p) {
        if (!guard(p, Feature.LEVELS)) return;
        PlayerProfile prof = plugin().profiles().get(p);
        var st = plugin().stats();
        var cs = plugin().classes();
        String base = "stats-menu.";
        String mt = "gui.stats-menu.";
        var cfg = plugin().configs().main();
        Gui gui = new Gui(msg().get(mt + "title"));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = cfgIcon(base + "accent", Material.RED_STAINED_GLASS_PANE).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);

        // player head: everything at a glance
        var hs = plugin().health();
        double hp = hs.tracks(p) ? hs.hp(p) : p.getHealth();
        List<String> info = new ArrayList<>(msg().list(mt + "head-lore",
                "level", prof.level(), "max_level", plugin().levels().maxLevel(),
                "xp", Text.num(Math.floor(prof.xp())), "needed", Text.num(Math.ceil(plugin().levels().xpRequired(prof.level()))),
                "class", cs.displayName(p), "points", prof.unspentPoints(), "class_points", cs.classPoints(prof),
                "health", Text.num(Math.ceil(hp)), "max_health", Text.num(Math.ceil(st.maxHealth(p))),
                "attack", Text.one(st.attackBonus(p) * 100), "armor", Text.one(st.armor(p)),
                "mana", Text.num(Math.floor(prof.mana())), "max_mana", Text.num(Math.ceil(st.maxMana(p))),
                "spell", Text.one((st.magicDamageMultiplier(p) - 1) * 100),
                "speed", Text.one(st.speedBonus(p) * 100), "dodge", Text.one(st.dodgeChance(p)),
                "health_regen", Text.one(st.healthRegen(p)), "mana_regen", Text.one(st.manaRegen(p))));
        String[][] extras = {{"mining", String.valueOf(st.miningSpeedBonus(p))}, {"bow-damage", String.valueOf(st.bowDamageBonus(p))},
                {"bow-draw", String.valueOf(st.bowDrawBonus(p))}, {"luck", String.valueOf(st.luckBonus(p))},
                {"summon", String.valueOf(st.summonPowerBonus(p))}};
        for (String[] x : extras) {
            double v = Double.parseDouble(x[1]);
            if (v != 0) info.add(msg().get(mt + "extra-" + x[0], "value", Text.one(v * 100)));
        }
        gui.set(cfgSlot(base + "head", 4), head(p, msg().get(mt + "head-name", "player", p.getName(), "level", prof.level()), info));

        // the five stats
        for (Stat stat : Stat.values()) {
            String path = base + "stats." + stat.key();
            int slot = cfg.getInt(path + ".slot", -1);
            if (slot < 0) continue;
            String effect = switch (stat) {
                case STRENGTH -> msg().get("gui.stats.strength-effect", "health", Text.one(st.bonusHealth(p)),
                        "damage", Text.one(st.attackBonus(p) * 100));
                case INTELLIGENCE -> msg().get("gui.stats.effect-intelligence", "mana", Text.one(st.maxMana(p)),
                        "magic", Text.one((st.magicDamageMultiplier(p) - 1) * 100));
                case AGILITY -> msg().get("gui.stats.effect-agility", "speed", Text.one(st.speedBonus(p) * 100),
                        "dodge", Text.one(st.dodgeChance(p)));
                case HEALTH_REGEN -> msg().get("gui.stats.effect-health-regen", "regen", Text.one(st.healthRegen(p)));
                case MANA_REGEN -> msg().get("gui.stats.effect-mana-regen", "regen", Text.one(st.manaRegen(p)));
            };
            // per-point numbers come from levels.yml, so the text follows the settings
            Object[] per = switch (stat) {
                case STRENGTH -> new Object[]{"hp", Text.num(st.setting(stat, "hp-per-point", 10)), "damage", Text.num(st.attackPercentPerPoint())};
                case INTELLIGENCE -> new Object[]{"mana", Text.num(st.setting(stat, "mana-pool-per-point", 10)), "magic", Text.num(st.spellPercentPerPoint())};
                case AGILITY -> new Object[]{"speed", Text.num(st.setting(stat, "speed-percent-per-point", 1)), "dodge", Text.num(st.setting(stat, "dodge-per-point", 0.25))};
                case HEALTH_REGEN -> new Object[]{"regen", Text.num(st.setting(stat, "hp-per-second-per-point", 0.25))};
                case MANA_REGEN -> new Object[]{"regen", Text.num(st.setting(stat, "mana-per-second-per-point", 0.5))};
            };
            List<String> lore = new ArrayList<>(msg().list(mt + "about-" + stat.key(), per));
            lore.add("");
            lore.addAll(msg().list("gui.stats.stat-lore", "points", prof.stat(stat), "max", st.maxPoints(stat),
                    "bonus", st.itemBonus(p, stat)));
            lore.add(effect);
            lore.add(msg().get(mt + "unspent", "points", prof.unspentPoints()));
            ItemStack icon = cfgIcon(path, stat.icon()).name(msg().get("gui.stats.stat-name", "stat", msg().get(mt + "name-" + stat.key())))
                    .lore(lore).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build();
            String color = cfg.getString(path + ".potion-color", "");
            if (!color.isEmpty() && icon.getItemMeta() instanceof org.bukkit.inventory.meta.PotionMeta pm) {
                try {
                    pm.setColor(org.bukkit.Color.fromRGB(Integer.parseInt(color.replace("#", ""), 16)));
                    pm.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
                    icon.setItemMeta(pm);
                } catch (NumberFormatException ignored) {
                    // not a hex colour
                }
            }
            gui.set(slot, icon, e -> after(p, st.allocate(p, stat, e.isShiftClick() ? 5 : 1), () -> stats(p)));
        }

        // armor stand: choose a class (from level 10) - or the chosen class
        var chosen = cs.of(p);
        if (chosen == null) {
            boolean ready = prof.level() >= cs.levelRequired();
            gui.set(cfgSlot(base + "class", 49), cfgIcon(base + "class", Material.ARMOR_STAND).name(msg().get(mt + "class-name"))
                            .lore(msg().list(ready ? mt + "class-lore-ready" : mt + "class-lore-locked", "level", cs.levelRequired())).build(),
                    e -> {
                        if (prof.level() >= cs.levelRequired()) classSelect(p);
                        else msg().send(p, "classes.level-too-low", "level", cs.levelRequired());
                    });
        } else {
            List<String> lore = new ArrayList<>(msg().list("classes." + chosen.id() + ".lore"));
            lore.add("");
            lore.add(msg().get(mt + "class-points", "points", cs.classPoints(prof)));
            lore.add(msg().get(mt + "class-upgrades-soon"));
            gui.set(cfgSlot(base + "class", 49), new ItemBuilder(chosen.icon()).name(cs.name(chosen)).lore(lore)
                    .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build());
        }
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    /**
     * Class choice (design 2026-12-06; armor stand in the Stats menu), layout in config.yml {@code class-select-menu},
     * classes from classes.yml. Click a class to become it (once): the menu closes and a title says "You are now X".
     * Armor stand = back to the Stats menu.
     */
    public static void classSelect(Player p) {
        if (!guard(p, Feature.LEVELS)) return;
        var cs = plugin().classes();
        PlayerProfile prof = plugin().profiles().get(p);
        String base = "class-select-menu.";
        String mt = "gui.class-select-menu.";
        var cfg = plugin().configs().main();
        Gui gui = new Gui(msg().get(mt + "title"));
        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = cfgIcon(base + "accent", Material.RED_STAINED_GLASS_PANE).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "accent.slots")) gui.set(slot, accent);
        gui.set(cfgSlot(base + "head", 4), head(p, msg().get(mt + "head-name", "player", p.getName()),
                msg().list(mt + "head-lore", "level", prof.level(), "class", cs.displayName(p))));
        for (var c : cs.all()) {
            if (c.slot() < 0) continue;
            List<String> lore = new ArrayList<>(msg().list("classes." + c.id() + ".lore"));
            lore.add("");
            lore.add(msg().get(mt + "hint"));
            gui.set(c.slot(), new ItemBuilder(c.icon()).name(cs.name(c)).lore(lore)
                            .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                    e -> {
                        Result r = cs.choose(p, c);
                        if (r.success()) p.closeInventory();
                        r.send(p);
                    });
        }
        gui.set(cfgSlot(base + "back", 49), cfgIcon(base + "back", Material.ARMOR_STAND).name(msg().get("gui.back")).build(), e -> stats(p));
        gui.fill(cfgIcon(base + "filler", Material.BLACK_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

    // ------------------------------------------------------------------ claim

    public static void claim(Player p) {
        if (!guard(p, Feature.CLAIMS)) return;
        Claim claim = plugin().claims().at(p.getLocation());
        if (claim == null) {
            Gui gui = new Gui(msg().get("gui.claim.title-wild"));
            gui.set(22, new ItemBuilder(Material.GRASS_BLOCK).name(msg().get("gui.claim.claim-name"))
                    .lore(msg().list("gui.claim.claim-lore",
                            "used", plugin().claims().personalClaimsOf(p.getUniqueId()).size(),
                            "limit", plugin().claims().limit(p.getUniqueId()),
                            "cost", money(plugin().configs().main().getDouble("claims.claim-cost", 0))))
                    .build(), e -> after(p, plugin().claims().claim(p), () -> claim(p)));
            gui.set(49, GuiItems.close(), e -> p.closeInventory());
            gui.fill(GuiItems.filler()).open(p);
            return;
        }
        boolean manage = plugin().claims().canManage(p, claim);
        Town town = plugin().towns().byId(claim.townId());
        Gui gui = new Gui(msg().get("gui.claim.title", "x", claim.pos().x(), "z", claim.pos().z()));
        gui.set(4, new ItemBuilder(Material.FILLED_MAP).name(msg().get("gui.claim.info-name"))
                .lore(msg().list("gui.claim.info-lore", "owner", name(claim.owner()), "town", town == null ? "-" : town.name(),
                        "x", claim.pos().x(), "z", claim.pos().z(), "world", claim.pos().world()))
                .flags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build());
        int slot = 19;
        for (ClaimFlag flag : ClaimFlag.values()) {
            boolean on = claim.flag(flag);
            gui.set(slot++, new ItemBuilder(flag.icon()).name(msg().get("gui.claim.flag-name", "flag", Text.pretty(flag.name())))
                            .lore(msg().list(on ? "gui.claim.flag-on" : "gui.claim.flag-off"))
                            .glow(on).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                    manage ? e -> after(p, plugin().claims().setFlag(p, claim, flag, !on), () -> claim(p)) : null);
        }
        List<String> trusted = new ArrayList<>();
        for (UUID t : claim.trusted()) trusted.add(Text.color("&7- &f" + name(t)));
        if (trusted.isEmpty()) trusted.add(msg().get("gui.claim.trusted-none"));
        trusted.addAll(msg().list("gui.claim.trusted-hint"));
        gui.set(39, new ItemBuilder(Material.PLAYER_HEAD).name(msg().get("gui.claim.trusted-name")).lore(trusted).build());
        if (manage) {
            gui.set(41, new ItemBuilder(Material.TNT).name(msg().get("gui.claim.unclaim-name")).lore(msg().list("gui.claim.unclaim-lore")).build(),
                    e -> {
                        if (!e.isShiftClick()) return;
                        after(p, plugin().claims().unclaim(p, claim), () -> claim(p));
                    });
        }
        gui.set(45, GuiItems.back(), e -> town(p));
        gui.set(53, GuiItems.close(), e -> p.closeInventory());
        gui.fill(GuiItems.filler()).open(p);
    }

    // ------------------------------------------------------------------ market

    public static void market(Player p, int page) {
        if (!guard(p, Feature.MARKET)) return;
        var mcfg = plugin().configs().market();
        List<MarketEntry> entries = plugin().market().listings(p.getUniqueId());
        int perPage = 45;
        int pages = Math.max(1, (entries.size() + perPage - 1) / perPage);
        int current = Math.max(0, Math.min(page, pages - 1));
        Gui gui = new Gui(msg().get("gui.market.title", "page", current + 1, "pages", pages));
        int left = mcfg.getInt("gui.buy-amounts.left", 1);
        int shift = mcfg.getInt("gui.buy-amounts.shift-left", 16);
        int right = mcfg.getInt("gui.buy-amounts.right", 64);
        for (int i = 0; i < perPage && current * perPage + i < entries.size(); i++) {
            MarketEntry en = entries.get(current * perPage + i);
            String arrow = en.trendPercent() > 0.5 ? "&a▲" : en.trendPercent() < -0.5 ? "&c▼" : "&7■";
            ItemStack icon = new ItemBuilder(en.icon()).addLore(msg().list("gui.market.entry-lore",
                    "price", money(en.bestPrice()), "stock", en.stock(), "sellers", en.sellers(),
                    "avg", money(en.averagePrice()), "last", money(en.lastPrice()),
                    "trend", Text.color(arrow + " " + Text.one(en.trendPercent()) + "%"),
                    "left", left, "shift", shift, "right", right)).build();
            gui.set(i, icon, e -> {
                int amount = e.isShiftClick() ? shift : e.isRightClick() ? right : left;
                after(p, plugin().market().buy(p, en.itemKey(), amount), () -> market(p, current));
            });
        }
        if (current > 0) gui.set(45, new ItemBuilder(Material.ARROW).name(msg().get("gui.previous")).build(), e -> market(p, current - 1));
        gui.set(47, new ItemBuilder(Material.OAK_SIGN).name(msg().get("gui.market.help-name")).lore(msg().list("gui.market.help-lore")).build());
        gui.set(49, new ItemBuilder(Material.CHEST).name(msg().get("gui.market.my-offers")).build(), e -> myOffers(p));
        gui.set(51, GuiItems.close(), e -> p.closeInventory());
        if (current < pages - 1) gui.set(53, new ItemBuilder(Material.ARROW).name(msg().get("gui.next")).build(), e -> market(p, current + 1));
        gui.fill(GuiItems.filler()).open(p);
    }

    public static void myOffers(Player p) {
        Gui gui = new Gui(msg().get("gui.market.my-offers-title"));
        plugin().market().refreshSeller(p.getUniqueId());
        int slot = 0;
        for (MarketOffer o : plugin().market().offersOf(p.getUniqueId())) {
            if (slot >= 45) break;
            gui.set(slot++, new ItemBuilder(o.template()).addLore(msg().list("gui.market.offer-lore",
                            "price", money(o.price()), "stock", plugin().market().stock(p.getUniqueId(), o.itemKey()))).build(),
                    e -> {
                        if (e.isShiftClick()) after(p, plugin().market().removeOffer(p, o.itemKey()), () -> myOffers(p));
                    });
        }
        gui.set(45, GuiItems.back(), e -> market(p, 0));
        gui.set(49, new ItemBuilder(Material.HOPPER).name(msg().get("gui.market.chests-name",
                "used", plugin().market().chestsOf(p.getUniqueId()).size(),
                "limit", plugin().market().chestLimit(p.getUniqueId()))).build());
        gui.set(53, GuiItems.close(), e -> p.closeInventory());
        gui.fill(GuiItems.filler()).open(p);
    }

    // ------------------------------------------------------------------ quests

    public static void quests(Player p, String group) {
        if (!guard(p, Feature.QUESTS)) return;
        QuestManager qm = plugin().quests();
        List<Quest> list = qm.inGroup(group == null ? "default" : group);
        Gui gui = new Gui(msg().get("gui.quests.title", "group", Text.pretty(group == null ? "default" : group)));
        int slot = 0;
        for (Quest q : list) {
            if (slot >= gui.size() - 9) break;
            QuestManager.State st = qm.state(p, q);
            List<String> lore = new ArrayList<>(Text.color(q.description()));
            lore.add("");
            for (int i = 0; i < q.objectives().size(); i++) {
                Quest.Objective o = q.objectives().get(i);
                int prog = st == QuestManager.State.ACTIVE || st == QuestManager.State.READY ? qm.progress(p, q, i) : 0;
                lore.add(msg().get("gui.quests.objective", "description", Text.color(o.description()), "progress", prog, "amount", o.amount()));
            }
            Quest.Reward r = q.reward();
            if (r.money() > 0) lore.add(msg().get("gui.quests.reward-money", "amount", money(r.money())));
            if (r.xp() > 0) lore.add(msg().get("gui.quests.reward-xp", "amount", Text.num(r.xp())));
            for (String it : r.items()) lore.add(msg().get("gui.quests.reward-item", "item", it));
            lore.add("");
            lore.add(msg().get("gui.quests.state-" + st.name().toLowerCase(java.util.Locale.ROOT),
                    "level", q.requiredLevel(), "time", qm.cooldownLeftSeconds(p, q)));
            gui.set(slot++, new ItemBuilder(q.icon()).name(q.name()).lore(lore).glow(st == QuestManager.State.READY)
                            .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                    e -> {
                        Result res;
                        if (st == QuestManager.State.READY) res = qm.turnIn(p, q);
                        else if (st == QuestManager.State.ACTIVE && e.isRightClick() && e.isShiftClick()) res = qm.abandon(p, q);
                        else if (st == QuestManager.State.ACTIVE) res = qm.turnIn(p, q);
                        else res = qm.accept(p, q);
                        after(p, res, () -> quests(p, group));
                    });
        }
        gui.set(gui.size() - 5, GuiItems.close(), e -> p.closeInventory());
        gui.fill(GuiItems.filler()).open(p);
    }

    // ------------------------------------------------------------------ town founding (Town Manager before the town exists)

    /** Founding GUI: bar cells per requirement row (columns 3-7), each one is 20%. */
    public static final int FOUNDING_BAR = 5;

    /**
     * Founding GUI (design 2026-11-29), layout in config.yml {@code town-founding.menu}:
     * nether stars in the corners, blue panes next to them, black panes on the rest of the edge, the
     * hanging sign (slot 4) with the welcome text, and the finish button (slot 49: red dye until every
     * requirement is met, then green dye; clicking it founds the village). Each requirement row:
     * item (column 2), 5 panes that turn from red to green per 20% deposited (columns 3-7) and a hopper
     * (column 8): left click deposits everything, right click one batch (64 items / $1000).
     */
    public static void founding(Player p, FoundingProject proj) {
        if (!guard(p, Feature.TOWN_FOUNDING)) return;
        var fs = plugin().founding();
        if (fs.projectOf(proj.owner()) != proj) {
            p.closeInventory();
            return;
        }
        boolean owner = proj.owner().equals(p.getUniqueId());
        Runnable reopen = () -> {
            if (fs.projectOf(proj.owner()) == proj) founding(p, proj);
            else p.closeInventory();
        };
        String base = "town-founding.menu.";
        var cfg = plugin().configs().main();
        int size = fs.radius() * 2 + 1;
        Gui gui = new Gui(msg().get("gui.founding-menu.title", "town", proj.townName()));

        ItemStack corner = cfgIcon(base + "corner", Material.NETHER_STAR).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "corner.slots")) gui.set(slot, corner);
        ItemStack accent = cfgIcon(base + "border-accent", Material.BLUE_STAINED_GLASS_PANE).name(" ").build();
        for (int slot : cfg.getIntegerList(base + "border-accent.slots")) gui.set(slot, accent);

        gui.set(cfgSlot(base + "info", 4), cfgIcon(base + "info", Material.OAK_HANGING_SIGN)
                .name(msg().get("gui.founding-menu.info-name", "town", proj.townName()))
                .lore(msg().list("gui.founding-menu.info-lore", "town", proj.townName(), "size", size,
                        "percent", fs.percent(proj)))
                .build());
        // finish button: red while something is missing, green once everything is in; the green one founds the village
        boolean complete = fs.complete(proj) || plugin().cheat(p); // cheat mode: green at once
        String finish = complete ? "finish" : "finish-locked";
        gui.set(cfgSlot(base + finish, 49), cfgIcon(base + finish, complete ? Material.GREEN_DYE : Material.RED_DYE)
                .name(msg().get("gui.founding-menu." + finish + "-name", "town", proj.townName(), "size", size))
                .lore(msg().list("gui.founding-menu." + finish + "-lore", "town", proj.townName(), "size", size,
                        "percent", fs.percent(proj)))
                .build(), owner ? e -> {
            if (fs.complete(proj) || plugin().cheat(p)) {
                fs.tryFound(p, proj);
                Bukkit.getScheduler().runTask(plugin(), reopen);
            } else {
                msg().send(p, "founding.not-ready", "percent", fs.percent(proj));
            }
        } : null);

        List<MaterialRequirement> reqs = fs.requirements();
        List<Integer> rows = fs.rows();
        for (int i = 0; i < reqs.size() && i < rows.size(); i++) {
            MaterialRequirement req = reqs.get(i);
            int row = rows.get(i) * 9;
            int need = req.amount();
            int have = Math.min(need, proj.delivered(req));
            boolean done = have >= need;
            int percent = need <= 0 ? 100 : (int) Math.floor(have * 100.0 / need);
            String shown = req.money() ? money(have) : String.valueOf(have);
            String required = req.money() ? money(need) : String.valueOf(need);
            String batch = req.money() ? money(fs.batch(req)) : String.valueOf(fs.batch(req));
            Object[] pairs = {"material", req.displayName(plugin()), "delivered", shown, "required", required,
                    "remaining", req.money() ? money(need - have) : String.valueOf(need - have), "percent", percent, "batch", batch};

            // the requirement (column 2)
            gui.set(row + 1, new ItemBuilder(req.icon())
                    .name(msg().get(done ? "gui.founding-menu.requirement-name-done" : "gui.founding-menu.requirement-name", pairs))
                    .lore(msg().list(req.money() ? "gui.founding-menu.requirement-lore-money" : "gui.founding-menu.requirement-lore", pairs))
                    .glow(done).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build());

            // progress: each pane is 20% (red -> green)
            int green = need <= 0 ? FOUNDING_BAR : (int) Math.floor((double) have * FOUNDING_BAR / need);
            for (int c = 0; c < FOUNDING_BAR; c++) {
                boolean filled = c < green;
                gui.set(row + 2 + c, cfgIcon(base + (filled ? "bar-filled" : "bar-empty"),
                        filled ? Material.GREEN_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE)
                        .name(msg().get("gui.founding-menu.bar-name", pairs)).build());
            }

            // hopper (column 8)
            List<String> hopperLore = msg().list(done ? "gui.founding-menu.deliver-lore-done"
                    : req.money() ? "gui.founding-menu.deliver-lore-money" : "gui.founding-menu.deliver-lore", pairs);
            gui.set(row + 7, cfgIcon(base + "deliver", Material.HOPPER)
                            .name(msg().get("gui.founding-menu.deliver-name", pairs)).lore(owner ? hopperLore : List.of()).build(),
                    owner ? e -> {
                        int max = e.isRightClick() ? fs.batch(req) : Integer.MAX_VALUE;
                        fs.deliver(p, proj, req, max, -1);
                        Bukkit.getScheduler().runTask(plugin(), reopen);
                    } : null);
        }
        if (owner) {
            gui.onPlayerInventoryClick(e -> {
                fs.deliverSlot(p, proj, e.getSlot(), e.getCurrentItem());
                Bukkit.getScheduler().runTask(plugin(), reopen);
            });
        }
        // black outline on the remaining edge slots, grey for anything left inside
        ItemStack border = cfgIcon(base + "border", Material.BLACK_STAINED_GLASS_PANE).name(" ").build();
        for (int slot = 0; slot < gui.size(); slot++) {
            int r = slot / 9, c = slot % 9;
            boolean edge = r == 0 || r == gui.size() / 9 - 1 || c == 0 || c == 8;
            if (edge && gui.getInventory().getItem(slot) == null) gui.set(slot, border);
        }
        gui.fill(cfgIcon(base + "filler", Material.GRAY_STAINED_GLASS_PANE).name(" ").build()).open(p);
    }

}
