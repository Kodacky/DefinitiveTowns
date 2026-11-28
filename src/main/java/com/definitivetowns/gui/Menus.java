package com.definitivetowns.gui;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.claim.ClaimFlag;
import com.definitivetowns.config.Messages;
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
import com.definitivetowns.upgrade.UpgradeNode;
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
     * The Town Manager menu (also {@code /dt menu}). Layout from config.yml {@code town-menu}: town
     * information sign, the viewer's head with level and stats, personal bank, town treasury,
     * tier upgrade, members and settings.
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
        String base = "town-menu.";
        var tiers = plugin().tiers();
        Tier tier = tiers.of(town);
        Tier next = tiers.next(town);
        double limit = plugin().treasury().limit(town);
        Gui gui = new Gui(msg().get("gui.town.title", "town", town.name()));

        ItemStack accent = cfgIcon(base + "accent", Material.ORANGE_STAINED_GLASS_PANE).name(" ").build();
        for (int slot : plugin().configs().main().getIntegerList(base + "accent.slots")) gui.set(slot, accent);

        // town information (not clickable)
        String progress = next == null ? msg().get("gui.town.progress-max")
                : msg().get("gui.town.progress", "percent", tiers.percent(town), "next", tiers.displayName(next));
        gui.set(cfgSlot(base + "info", 4), cfgIcon(base + "info", Material.OAK_HANGING_SIGN)
                .name(msg().get("gui.town.info-name", "town", town.name()))
                // own key (not the pre-0.2.0 "info-lore"): servers keep their old messages.yml, and the old text
                // used other placeholders; the old names are still filled in for customised copies
                .lore(msg().list("gui.town.sign-lore",
                        "town", town.name(),
                        "tier", tiers.displayName(tier),
                        "balance", money(plugin().treasury().balance(town)),
                        "treasury_limit", Tier.unlimited(limit) ? msg().get("gui.unlimited") : money(limit),
                        "progress", progress,
                        "leader", name(town.mayor()),
                        "mayor", name(town.mayor()),
                        "role", Text.pretty(town.role(p.getUniqueId()).name()),
                        "members", town.members().size(),
                        "member_limit", plugin().towns().memberLimit(town),
                        "limit", plugin().towns().memberLimit(town),
                        "claims", plugin().claims().claimsOfTown(town.id()).size()))
                .build());

        // the viewer: level and character stats (not clickable)
        PlayerProfile prof = plugin().profiles().get(p);
        var st = plugin().stats();
        gui.set(cfgSlot(base + "player", 13), head(p, msg().get("gui.town.player-name", "player", p.getName()),
                msg().list("gui.town.player-lore",
                        "level", prof.level(),
                        "xp", Text.num(Math.floor(prof.xp())),
                        "needed", Text.num(Math.ceil(plugin().levels().xpRequired(prof.level()))),
                        "points", prof.unspentPoints(),
                        "strength", st.effective(p, Stat.STRENGTH),
                        "intelligence", st.effective(p, Stat.INTELLIGENCE),
                        "agility", st.effective(p, Stat.AGILITY),
                        "health_regen", st.effective(p, Stat.HEALTH_REGEN),
                        "mana_regen", st.effective(p, Stat.MANA_REGEN))));

        if (plugin().isEnabled(Feature.PERSONAL_BANK)) {
            gui.set(cfgSlot(base + "bank", 20), cfgIcon(base + "bank", Material.CHEST).name(msg().get("gui.town.bank-name"))
                    .lore(msg().list("gui.town.bank-lore", "balance", money(plugin().bank().balance(p)),
                            "limit", money(Math.max(0, plugin().bank().limit(p))))).build(), e -> bank(p));
        }
        if (plugin().isEnabled(Feature.TREASURY)) {
            gui.set(cfgSlot(base + "treasury", 29), cfgIcon(base + "treasury", Material.ENDER_CHEST).name(msg().get("gui.town.treasury-name"))
                    .lore(msg().list("gui.town.treasury-lore", "balance", money(plugin().treasury().balance(town)),
                            "limit", Tier.unlimited(limit) ? msg().get("gui.unlimited") : money(limit))).build(), e -> treasury(p));
        }
        if (plugin().isEnabled(Feature.TOWN_TIERS)) {
            gui.set(cfgSlot(base + "upgrade", 40), cfgIcon(base + "upgrade", Material.EXPERIENCE_BOTTLE).name(msg().get("gui.town.upgrade-name"))
                    .lore(msg().list("gui.town.upgrade-lore", "tier", tiers.displayName(tier), "progress", progress)).build(),
                    e -> tierUpgrade(p));
        }
        gui.set(cfgSlot(base + "members", 24), cfgIcon(base + "members", Material.TOTEM_OF_UNDYING).name(msg().get("gui.town.members-name"))
                .lore(msg().list("gui.town.members-lore", "used", town.members().size() - 1,
                        "slots", plugin().towns().memberLimit(town) - 1, "tier", tiers.displayName(tier))).build(), e -> members(p));
        gui.set(cfgSlot(base + "settings", 33), cfgIcon(base + "settings", Material.JUNGLE_DOOR).name(msg().get("gui.town.settings-name"))
                .lore(msg().list("gui.town.settings-lore")).build(), e -> townSettings(p));
        // black outline along the edges (between the orange corners), grey inside
        ItemStack border = GuiItems.filler(base + "border", Material.BLACK_STAINED_GLASS_PANE);
        for (int slot = 0; slot < gui.size(); slot++) {
            int row = slot / 9, col = slot % 9;
            boolean edge = row == 0 || row == gui.size() / 9 - 1 || col == 0 || col == 8;
            if (edge && gui.getInventory().getItem(slot) == null) gui.set(slot, border);
        }
        gui.fill(GuiItems.filler(base + "filler", Material.GRAY_STAINED_GLASS_PANE)).open(p);
    }

    // ------------------------------------------------------------------ personal bank

    /** Personal bank: same layout as the treasury (balance, deposit row, withdraw row). */
    public static void bank(Player p) {
        if (!guard(p, Feature.PERSONAL_BANK)) return;
        var cfg = plugin().configs().main();
        var bank = plugin().bank();
        double limit = bank.limit(p);
        Gui gui = new Gui(msg().get("gui.bank.title"));
        gui.set(4, new ItemBuilder(Material.CHEST).name(msg().get("gui.bank.balance-name"))
                .lore(msg().list("gui.bank.balance-lore",
                        "bank", money(bank.balance(p)),
                        "limit", limit <= 0 ? msg().get(plugin().towns().townOf(p.getUniqueId()) == null ? "gui.bank.no-town" : "gui.unlimited") : money(limit),
                        "balance", money(plugin().economy().balance(p))))
                .build());
        int slot = 10;
        for (double amount : cfg.getDoubleList("bank.deposit-amounts")) {
            if (slot > 16) break;
            gui.set(slot++, new ItemBuilder(Material.LIME_DYE).name(msg().get("gui.bank.deposit", "amount", money(amount))).build(),
                    e -> after(p, bank.deposit(p, amount), () -> bank(p)));
        }
        slot = 19;
        for (double amount : cfg.getDoubleList("bank.withdraw-amounts")) {
            if (slot > 25) break;
            gui.set(slot++, new ItemBuilder(Material.RED_DYE).name(msg().get("gui.bank.withdraw", "amount", money(amount))).build(),
                    e -> after(p, bank.withdraw(p, amount), () -> bank(p)));
        }
        gui.set(45, GuiItems.back(), e -> town(p));
        gui.set(53, GuiItems.close(), e -> p.closeInventory());
        gui.fill(GuiItems.filler()).open(p);
    }

    // ------------------------------------------------------------------ members

    /** Members (shift-right-click to remove) and online townless players (click to invite). */
    public static void members(Player p) {
        if (!guard(p, Feature.TOWNS)) return;
        Town town = requireTown(p);
        if (town == null) return;
        int limit = plugin().towns().memberLimit(town);
        boolean manage = town.role(p.getUniqueId()).canManage();
        Gui gui = new Gui(msg().get("gui.members.title", "town", town.name(), "used", town.members().size() - 1, "slots", limit - 1));
        int slot = 0;
        for (Map.Entry<UUID, com.definitivetowns.town.TownRole> m : town.roles().entrySet()) {
            if (slot > 17) break;
            OfflinePlayer op = Bukkit.getOfflinePlayer(m.getKey());
            List<String> lore = new ArrayList<>(msg().list("gui.members.member-lore", "role", Text.pretty(m.getValue().name())));
            boolean removable = manage && !m.getKey().equals(p.getUniqueId()) && m.getValue() != com.definitivetowns.town.TownRole.MAYOR;
            if (removable) lore.addAll(msg().list("gui.members.remove-hint"));
            gui.set(slot++, head(op, msg().get("gui.members.member-name", "player", name(m.getKey())), lore), removable ? e -> {
                if (e.isShiftClick() && e.isRightClick()) after(p, plugin().towns().kick(p, op), () -> members(p));
            } : null);
        }
        ItemStack accent = cfgIcon("town-menu.accent", Material.ORANGE_STAINED_GLASS_PANE).name(" ").build();
        for (int i = 18; i < 27; i++) gui.set(i, accent);
        gui.set(22, new ItemBuilder(Material.TOTEM_OF_UNDYING).name(msg().get("gui.members.info-name"))
                .lore(msg().list(manage ? "gui.members.info-lore" : "gui.members.info-lore-member",
                        "used", town.members().size() - 1, "slots", limit - 1, "tier", plugin().tiers().displayName(plugin().tiers().of(town))))
                .build());
        if (manage) {
            slot = 27;
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (slot > 44) break;
                if (other.equals(p) || plugin().towns().townOf(other.getUniqueId()) != null) continue;
                gui.set(slot++, head(other, msg().get("gui.members.invite-name", "player", other.getName()), msg().list("gui.members.invite-lore")),
                        e -> after(p, plugin().towns().invite(p, other), () -> members(p)));
            }
            if (slot == 27) gui.set(31, new ItemBuilder(Material.BARRIER).name(msg().get("gui.members.nobody")).build());
        }
        gui.set(45, GuiItems.back(), e -> town(p));
        gui.set(53, GuiItems.close(), e -> p.closeInventory());
        gui.fill(GuiItems.filler()).open(p);
    }

    // ------------------------------------------------------------------ town settings

    /** Town settings: flags for all town land, and disband (mayor) / leave (others). */
    public static void townSettings(Player p) {
        if (!guard(p, Feature.TOWNS)) return;
        Town town = requireTown(p);
        if (town == null) return;
        boolean manage = town.role(p.getUniqueId()).canManage();
        Gui gui = new Gui(msg().get("gui.settings.title", "town", town.name()));
        gui.set(4, new ItemBuilder(Material.JUNGLE_DOOR).name(msg().get("gui.settings.info-name"))
                .lore(msg().list(manage ? "gui.settings.info-lore" : "gui.settings.info-lore-member")).build());
        if (plugin().isEnabled(Feature.CLAIMS)) {
            int slot = 19;
            for (ClaimFlag flag : ClaimFlag.values()) {
                if (slot > 25) break;
                boolean on = plugin().claims().townFlag(town, flag);
                gui.set(slot++, new ItemBuilder(flag.icon()).name(msg().get("gui.claim.flag-name", "flag", Text.pretty(flag.name())))
                                .lore(msg().list(on ? "gui.claim.flag-on" : "gui.claim.flag-off"))
                                .glow(on).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                        manage ? e -> after(p, plugin().claims().setTownFlag(p, town, flag, !on), () -> townSettings(p)) : null);
            }
        }
        boolean mayor = town.role(p.getUniqueId()) == com.definitivetowns.town.TownRole.MAYOR;
        gui.set(40, new ItemBuilder(Material.TNT).name(msg().get(mayor ? "gui.settings.disband-name" : "gui.settings.leave-name"))
                .lore(msg().list(mayor ? "gui.settings.disband-lore" : "gui.settings.leave-lore")).build(), e -> {
            if (!e.isShiftClick()) return;
            Result r = mayor ? plugin().towns().disband(p) : plugin().towns().leave(p);
            r.send(p);
            p.closeInventory();
        });
        gui.set(45, GuiItems.back(), e -> town(p));
        gui.set(53, GuiItems.close(), e -> p.closeInventory());
        gui.fill(GuiItems.filler()).open(p);
    }

    // ------------------------------------------------------------------ treasury / cash

    public static void treasury(Player p) {
        if (!guard(p, Feature.TREASURY)) return;
        Town town = plugin().towns().townOf(p.getUniqueId());
        if (town == null) {
            msg().send(p, "town.not-in-town");
            p.closeInventory();
            return;
        }
        var cfg = plugin().configs().main();
        Gui gui = new Gui(msg().get("gui.treasury.title", "town", town.name()));
        gui.set(4, new ItemBuilder(Material.GOLD_BLOCK).name(msg().get("gui.treasury.balance-name"))
                .lore(msg().list("gui.treasury.balance-lore",
                        "town_balance", money(plugin().treasury().balance(town)),
                        "town_limit", Tier.unlimited(plugin().treasury().limit(town)) ? msg().get("gui.unlimited") : money(plugin().treasury().limit(town)),
                        "balance", money(plugin().economy().balance(p))))
                .build());
        int slot = 10;
        for (double amount : cfg.getDoubleList("treasury.deposit-amounts")) {
            if (slot > 16) break;
            gui.set(slot++, new ItemBuilder(Material.LIME_DYE).name(msg().get("gui.treasury.deposit", "amount", money(amount))).build(),
                    e -> after(p, plugin().treasury().deposit(p, amount), () -> treasury(p)));
        }
        if (plugin().treasury().canWithdraw(p, town)) {
            slot = 19;
            for (double amount : cfg.getDoubleList("treasury.withdraw-amounts")) {
                if (slot > 25) break;
                gui.set(slot++, new ItemBuilder(Material.RED_DYE).name(msg().get("gui.treasury.withdraw", "amount", money(amount))).build(),
                        e -> after(p, plugin().treasury().withdraw(p, amount), () -> treasury(p)));
            }
        }
        if (plugin().isEnabled(Feature.CASH)) {
            slot = 28;
            boolean townCash = plugin().treasury().canWithdraw(p, town);
            for (double amount : cfg.getDoubleList("cash.denominations")) {
                if (slot > 34) break;
                gui.set(slot++, new ItemBuilder(Material.PAPER).name(msg().get("gui.cash.note", "amount", money(amount)))
                                .lore(msg().list(townCash ? "gui.cash.note-lore-town" : "gui.cash.note-lore")).build(),
                        e -> {
                            Result r = e.getClick() == ClickType.RIGHT && townCash
                                    ? plugin().cash().withdrawFromTown(p, amount)
                                    : plugin().cash().withdraw(p, amount);
                            after(p, r, () -> treasury(p));
                        });
            }
            gui.set(39, new ItemBuilder(Material.CHEST).name(msg().get("gui.cash.deposit-personal")).build(),
                    e -> after(p, plugin().cash().deposit(p), () -> treasury(p)));
            gui.set(41, new ItemBuilder(Material.ENDER_CHEST).name(msg().get("gui.cash.deposit-town")).build(),
                    e -> after(p, plugin().cash().depositToTown(p), () -> treasury(p)));
        }
        gui.set(45, GuiItems.back(), e -> town(p));
        gui.set(53, GuiItems.close(), e -> p.closeInventory());
        gui.fill(GuiItems.filler()).open(p);
    }

    // ------------------------------------------------------------------ upgrades

    public static void upgrades(Player p) {
        if (!guard(p, Feature.UPGRADES)) return;
        Town town = plugin().towns().townOf(p.getUniqueId());
        if (town == null) {
            msg().send(p, "town.not-in-town");
            p.closeInventory();
            return;
        }
        var ucfg = plugin().configs().upgrades();
        int rows = Gui.ROWS;
        Gui gui = new Gui(msg().get("gui.upgrades.title", "town", town.name()));

        // tree connectors (decorative panes that light up once their upgrade is owned)
        for (Map<?, ?> c : ucfg.getMapList("settings.connectors")) {
            int slot = c.get("slot") instanceof Number n ? n.intValue() : -1;
            String req = String.valueOf(c.get("requires"));
            boolean lit = town.upgradeLevel(req) > 0;
            gui.set(slot, new ItemBuilder(lit ? Material.LIME_STAINED_GLASS_PANE : Material.BLACK_STAINED_GLASS_PANE).name(" ").build());
        }

        int auto = 0;
        for (UpgradeNode node : plugin().upgrades().nodes()) {
            int slot = node.slot() >= 0 ? node.slot() : auto++;
            int level = town.upgradeLevel(node.id());
            boolean maxed = level >= node.maxLevel();
            boolean unlocked = plugin().upgrades().prerequisitesMet(town, node);
            List<String> lore = new ArrayList<>(Text.color(node.description()));
            lore.add("");
            lore.add(msg().get("gui.upgrades.level", "level", level, "max", node.maxLevel()));
            if (!maxed) lore.add(msg().get("gui.upgrades.cost", "cost", money(node.cost(level + 1))));
            for (Map.Entry<String, Double> eff : node.effectsPerLevel().entrySet()) {
                lore.add(msg().get("gui.upgrades.effect", "effect", eff.getKey(), "value", Text.num(eff.getValue())));
            }
            for (Map.Entry<String, Integer> r : node.requires().entrySet()) {
                UpgradeNode rn = plugin().upgrades().node(r.getKey());
                boolean ok = town.upgradeLevel(r.getKey()) >= r.getValue();
                lore.add(msg().get(ok ? "gui.upgrades.requires-met" : "gui.upgrades.requires-missing",
                        "upgrade", rn == null ? r.getKey() : Text.color(rn.name()), "level", r.getValue()));
            }
            lore.add("");
            lore.add(msg().get(maxed ? "gui.upgrades.status-max" : unlocked ? "gui.upgrades.status-buy" : "gui.upgrades.status-locked"));
            Material icon = unlocked || maxed ? node.icon() : Material.GRAY_DYE;
            gui.set(slot, new ItemBuilder(icon).name(node.name()).lore(lore).glow(maxed)
                            .flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                    e -> after(p, plugin().upgrades().purchase(p, town, node), () -> upgrades(p)));
        }
        gui.set(rows * 9 - 9, GuiItems.back(), e -> town(p));
        gui.set(rows * 9 - 1, GuiItems.close(), e -> p.closeInventory());
        gui.fill(GuiItems.filler()).open(p);
    }

    // ------------------------------------------------------------------ stats

    public static void stats(Player p) {
        if (!guard(p, Feature.LEVELS)) return;
        PlayerProfile prof = plugin().profiles().get(p);
        Gui gui = new Gui(msg().get("gui.stats.title"));
        gui.set(13, new ItemBuilder(Material.EXPERIENCE_BOTTLE).name(msg().get("gui.stats.info-name", "level", prof.level()))
                .lore(msg().list("gui.stats.info-lore",
                        "level", prof.level(),
                        "xp", Text.num(Math.floor(prof.xp())),
                        "needed", Text.num(Math.ceil(plugin().levels().xpRequired(prof.level()))),
                        "points", prof.unspentPoints()))
                .build());
        int slot = 29;
        for (Stat stat : Stat.values()) {
            String effect = switch (stat) {
                case STRENGTH -> msg().get("gui.stats.effect-strength", "health", Text.one(plugin().stats().bonusHealth(p)),
                        "damage", Text.one(plugin().stats().bonusDamage(p)));
                case INTELLIGENCE -> msg().get("gui.stats.effect-intelligence", "mana", Text.one(plugin().stats().maxMana(p)),
                        "magic", Text.num(Math.round((plugin().stats().magicDamageMultiplier(p) - 1) * 100)));
                case AGILITY -> msg().get("gui.stats.effect-agility", "speed", Text.num(Math.round(plugin().stats().speedBonus(p) * 100)),
                        "dodge", Text.one(plugin().stats().dodgeChance(p)));
                case HEALTH_REGEN -> msg().get("gui.stats.effect-health-regen", "regen", Text.num(plugin().stats().healthRegen(p)));
                case MANA_REGEN -> msg().get("gui.stats.effect-mana-regen", "regen", Text.num(plugin().stats().manaRegen(p)));
            };
            List<String> lore = new ArrayList<>(msg().list("gui.stats.stat-lore",
                    "points", prof.stat(stat), "max", plugin().stats().maxPoints(stat),
                    "bonus", plugin().stats().itemBonus(p, stat)));
            lore.add(effect);
            gui.set(slot++, new ItemBuilder(stat.icon()).name(msg().get("gui.stats.stat-name", "stat", Text.pretty(stat.name())))
                            .lore(lore).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                    e -> after(p, plugin().stats().allocate(p, stat, e.isShiftClick() ? 5 : 1), () -> stats(p)));
        }
        gui.set(45, GuiItems.back(), e -> town(p));
        gui.set(53, GuiItems.close(), e -> p.closeInventory());
        gui.fill(GuiItems.filler()).open(p);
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
        List<MarketEntry> entries = plugin().market().listings();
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

    // ------------------------------------------------------------------ material rows (founding, tier upgrade)

    /** Cells of a material progress bar (one row: material, 7 cells, deliver button). */
    public static final int BAR_LENGTH = 7;

    /** GUI icon whose material / custom model data come from config.yml {@code <path>}. */
    private static ItemStack icon(String path, Material fallback, String nameKey, List<String> lore, Object... pairs) {
        return cfgIcon(path, fallback).name(msg().get(nameKey, pairs)).lore(lore).build();
    }

    /**
     * Draws one row per material in rows 0-4: the material (left), a progress bar of {@link #BAR_LENGTH}
     * cells (filled / partial / empty) and a deliver button (right). Left-click delivers everything the
     * player carries, right-click one stack.
     */
    private static void materialRows(Gui gui, List<MaterialRequirement> reqs, java.util.function.ToIntFunction<MaterialRequirement> delivered,
                                     boolean canDeliver, java.util.function.BiConsumer<MaterialRequirement, Integer> deliver) {
        for (int row = 0; row < reqs.size() && row < 5; row++) {
            MaterialRequirement req = reqs.get(row);
            int need = req.amount();
            int have = Math.min(need, delivered.applyAsInt(req));
            double frac = need <= 0 ? 1 : (double) have / need;
            boolean done = have >= need;
            Object[] pairs = {"material", Text.pretty(req.material().name()), "delivered", have, "required", need,
                    "remaining", need - have, "percent", (int) Math.floor(frac * 100)};
            int base = row * 9;
            java.util.function.Consumer<org.bukkit.event.inventory.InventoryClickEvent> click =
                    e -> deliver.accept(req, e.isRightClick() ? req.material().getMaxStackSize() : Integer.MAX_VALUE);

            List<String> lore = new ArrayList<>(msg().list("gui.materials.material-lore", pairs));
            if (canDeliver && !done) lore.addAll(msg().list("gui.materials.material-hint", pairs));
            gui.set(base, new ItemBuilder(req.material()).amount(Math.max(1, Math.min(64, need - have)))
                    .name(msg().get(done ? "gui.materials.material-name-done" : "gui.materials.material-name", pairs))
                    .lore(lore).glow(done).flags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP).build(),
                    canDeliver && !done ? click : null);

            double cells = frac * BAR_LENGTH;
            int full = (int) Math.floor(cells);
            List<String> barLore = msg().list("gui.materials.bar-lore", pairs);
            for (int i = 0; i < BAR_LENGTH; i++) {
                String state = i < full ? "bar-filled" : (i == full && cells > full) ? "bar-partial" : "bar-empty";
                Material fallback = switch (state) {
                    case "bar-filled" -> Material.LIME_STAINED_GLASS_PANE;
                    case "bar-partial" -> Material.YELLOW_STAINED_GLASS_PANE;
                    default -> Material.RED_STAINED_GLASS_PANE;
                };
                gui.set(base + 1 + i, icon("gui.materials." + state, fallback, "gui.materials.bar-name", barLore, pairs));
            }
            if (canDeliver) {
                gui.set(base + 8, icon(done ? "gui.materials.deliver-done" : "gui.materials.deliver", done ? Material.LIME_DYE : Material.HOPPER,
                        done ? "gui.materials.deliver-done-name" : "gui.materials.deliver-name",
                        msg().list(done ? "gui.materials.deliver-done-lore" : "gui.materials.deliver-lore", pairs), pairs),
                        done ? null : click);
            }
        }
    }

    // ------------------------------------------------------------------ town founding (Town Manager before the town exists)

    /**
     * Building-material GUI of a town under construction. Bottom row: progress, cancel, "deliver
     * everything" (or "build" once complete) and close. Clicking own stacks delivers them.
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
        Gui gui = new Gui(msg().get("gui.founding.title", "town", proj.townName()));
        materialRows(gui, fs.requirements(), proj::delivered, owner, (req, max) -> {
            fs.deliver(p, proj, req, max, -1);
            Bukkit.getScheduler().runTask(plugin(), reopen);
        });

        String base = "town-founding.gui.";
        int size = fs.radius() * 2 + 1;
        gui.set(45, icon(base + "info", Material.BEACON, "gui.founding.info-name", msg().list("gui.founding.info-lore",
                "town", proj.townName(), "owner", name(proj.owner()), "percent", fs.percent(proj), "size", size),
                "town", proj.townName()));
        if (owner) {
            gui.set(47, icon(base + "cancel", Material.TNT, "gui.founding.cancel-name", msg().list("gui.founding.cancel-lore")), e -> {
                if (!e.isShiftClick()) return;
                fs.cancel(p).send(p);
                p.closeInventory();
            });
            if (fs.complete(proj)) {
                gui.set(49, icon(base + "build", Material.EMERALD_BLOCK, "gui.founding.build-name",
                        msg().list("gui.founding.build-lore", "town", proj.townName(), "size", size)), e -> {
                    fs.tryFound(p, proj);
                    Bukkit.getScheduler().runTask(plugin(), reopen);
                });
            } else {
                gui.set(49, icon(base + "deliver-all", Material.CHEST, "gui.founding.deliver-all-name",
                        msg().list("gui.founding.deliver-all-lore")), e -> {
                    fs.deliverAll(p, proj);
                    Bukkit.getScheduler().runTask(plugin(), reopen);
                });
            }
            gui.onPlayerInventoryClick(e -> {
                fs.deliverSlot(p, proj, e.getSlot(), e.getCurrentItem());
                Bukkit.getScheduler().runTask(plugin(), reopen);
            });
        }
        gui.set(53, GuiItems.close(), e -> p.closeInventory());
        gui.fill(GuiItems.filler()).open(p);
    }

    // ------------------------------------------------------------------ tier upgrade (experience bottle)

    /** Requirements for the next tier: materials (delivered in batches), treasury money and members. */
    public static void tierUpgrade(Player p) {
        if (!guard(p, Feature.TOWN_TIERS)) return;
        Town town = requireTown(p);
        if (town == null) return;
        var tiers = plugin().tiers();
        Tier current = tiers.of(town);
        Tier next = tiers.next(town);
        String base = "town-tiers-gui.";
        Gui gui;
        if (next == null) {
            gui = new Gui(msg().get("gui.tier.title-max", "town", town.name()));
            gui.set(22, new ItemBuilder(Material.NETHER_STAR).name(msg().get("gui.tier.max-name", "tier", tiers.displayName(current)))
                    .lore(msg().list("gui.tier.max-lore", "town", town.name())).build());
        } else {
            gui = new Gui(msg().get("gui.tier.title", "town", town.name(), "next", tiers.displayName(next)));
            boolean deliver = tiers.canDeliver(p, town);
            Runnable reopen = () -> tierUpgrade(p);
            materialRows(gui, next.upgradeMaterials(), town::tierDelivered, deliver, (req, max) -> {
                tiers.deliver(p, town, req, max, -1);
                Bukkit.getScheduler().runTask(plugin(), reopen);
            });
            double treasury = plugin().treasury().balance(town);
            boolean moneyOk = treasury >= next.upgradeMoney();
            boolean membersOk = town.members().size() >= next.upgradeMinMembers();
            gui.set(46, icon(base + "info", Material.EXPERIENCE_BOTTLE, "gui.tier.info-name", msg().list("gui.tier.info-lore",
                    "tier", tiers.displayName(current), "next", tiers.displayName(next), "percent", tiers.percent(town),
                    "size", next.claimRadius() * 2 + 1, "treasury_limit", money(next.treasuryLimit()),
                    "bank_limit", money(next.bankLimit()), "slots", next.memberSlots()), "next", tiers.displayName(next)));
            gui.set(47, icon(base + "money", Material.GOLD_INGOT, moneyOk ? "gui.tier.money-name-ok" : "gui.tier.money-name",
                    msg().list("gui.tier.money-lore", "treasury", money(treasury), "required", money(next.upgradeMoney()))));
            gui.set(48, icon(base + "members", Material.PLAYER_HEAD, membersOk ? "gui.tier.members-name-ok" : "gui.tier.members-name",
                    msg().list("gui.tier.members-lore", "members", town.members().size(), "required", next.upgradeMinMembers())));
            if (tiers.materialsComplete(town, next)) {
                gui.set(49, icon(base + "upgrade", Material.EMERALD_BLOCK, "gui.tier.upgrade-name",
                        msg().list(tiers.canUpgrade(p, town) ? "gui.tier.upgrade-lore" : "gui.tier.upgrade-lore-member",
                                "next", tiers.displayName(next)), "next", tiers.displayName(next)),
                        e -> after(p, tiers.upgrade(p, town), reopen));
            } else if (deliver) {
                gui.set(49, icon(base + "deliver-all", Material.CHEST, "gui.founding.deliver-all-name",
                        msg().list("gui.founding.deliver-all-lore")), e -> {
                    tiers.deliverAll(p, town);
                    Bukkit.getScheduler().runTask(plugin(), reopen);
                });
            }
            if (deliver) {
                gui.onPlayerInventoryClick(e -> {
                    tiers.deliverSlot(p, town, e.getSlot(), e.getCurrentItem());
                    Bukkit.getScheduler().runTask(plugin(), reopen);
                });
            }
        }
        gui.set(45, GuiItems.back(), e -> town(p));
        gui.set(53, GuiItems.close(), e -> p.closeInventory());
        gui.fill(GuiItems.filler()).open(p);
    }
}
