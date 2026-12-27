package com.definitivetowns.command;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.claim.ClaimFlag;
import com.definitivetowns.gui.Menus;
import com.definitivetowns.item.CustomItem;
import com.definitivetowns.mods.ModInfo;
import com.definitivetowns.npc.NpcData;
import com.definitivetowns.npc.NpcType;
import com.definitivetowns.player.PlayerProfile;
import com.definitivetowns.player.Stat;
import com.definitivetowns.town.Town;
import com.definitivetowns.town.TownRole;
import com.definitivetowns.util.Result;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** {@code /dt} — every player and admin command. */
public final class DtCommand implements TabExecutor {
    private static final java.util.Set<String> PLAYER_COMMANDS = java.util.Set.of(
            "create", "bank", "chunkwand", "plot", "town", "t", "claim", "c", "unclaim", "stats", "cash", "market", "m", "quests", "q", "menu");
    private final DefinitiveTowns plugin;

    public DtCommand(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("definitivetowns.use")) {
            plugin.messages().send(sender, "no-permission");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            plugin.messages().list("help", "label", label).forEach(sender::sendMessage);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        switch (sub) {
            case "version" -> plugin.messages().send(sender, "version", "version", plugin.getDescription().getVersion(),
                    "platform", plugin.platform().name());
            case "reload" -> {
                if (!perm(sender, "definitivetowns.admin.reload")) return true;
                plugin.reload();
                plugin.messages().send(sender, "reloaded");
            }
            case "mods" -> mods(sender);
            case "item" -> item(sender, rest);
            case "admin" -> admin(sender, rest);
            case "npc" -> npc(sender, rest);
            default -> {
                if (!PLAYER_COMMANDS.contains(sub)) {
                    plugin.messages().send(sender, "unknown-command", "label", label);
                    return true;
                }
                if (!(sender instanceof Player p)) {
                    plugin.messages().send(sender, "players-only");
                    return true;
                }
                switch (sub) {
                    case "create" -> create(p, rest);
                    case "bank" -> bank(p, rest);
                    case "plot" -> {
                        String act = rest.length > 0 ? rest[0].toLowerCase(Locale.ROOT) : "info";
                        switch (act) {
                            case "sell" -> {
                                if (rest.length < 2) { usage(p, "plot sell <price> [size]"); return true; }
                                int size = 1;
                                if (rest.length > 2) {
                                    try { size = Integer.parseInt(rest[2]); } catch (NumberFormatException ex) { size = -1; }
                                }
                                plugin.plots().sell(p, parseAmount(rest[1]), size).send(p);
                            }
                            case "unsell" -> plugin.plots().unsell(p).send(p);
                            case "buy" -> plugin.plots().buy(p).send(p);
                            case "info" -> plugin.plots().info(p).send(p);
                            default -> usage(p, "plot <info|buy|sell <price> [size]|unsell>");
                        }
                    }
                    case "chunkwand" -> {
                        String act = rest.length > 0 ? rest[0].toLowerCase(Locale.ROOT) : "";
                        switch (act) {
                            case "buy" -> plugin.chunkShop().buy(p).send(p);
                            case "clear" -> plugin.chunkShop().clear(p).send(p);
                            default -> plugin.chunkShop().giveWand(p).send(p);
                        }
                    }
                    case "town", "t" -> town(p, rest);
                    case "claim", "c" -> claim(p, rest);
                    case "unclaim" -> plugin.claims().unclaim(p, plugin.claims().at(p.getLocation())).send(p);
                    case "stats" -> stats(p, rest);
                    case "cash" -> cash(p, rest);
                    case "market", "m" -> market(p, rest);
                    case "quests", "q" -> Menus.quests(p, rest.length > 0 ? rest[0] : "default");
                    case "menu" -> Menus.town(p);
                    default -> plugin.messages().send(sender, "unknown-command", "label", label);
                }
            }
        }
        return true;
    }

    private boolean perm(CommandSender s, String perm) {
        if (s.hasPermission(perm)) return true;
        plugin.messages().send(s, "no-permission");
        return false;
    }

    private static double parseAmount(String s) {
        try {
            return Double.parseDouble(s.replace(",", "."));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    @SuppressWarnings("deprecation")
    private static OfflinePlayer offline(String name) {
        Player online = Bukkit.getPlayerExact(name);
        return online != null ? online : Bukkit.getOfflinePlayer(name);
    }

    // ------------------------------------------------------------------ town

    /** {@code /dt bank [deposit|withdraw <amount>]} - personal bank. */
    private void bank(Player p, String[] a) {
        if (!perm(p, "definitivetowns.bank")) return;
        if (a.length == 0) { Menus.treasury(p); return; }
        if (a[0].equalsIgnoreCase("collect")) { plugin.dividends().collect(p).send(p); return; }
        if (a.length < 2) { usage(p, "bank [deposit|withdraw <amount>|collect]"); return; }
        double amount = parseAmount(a[1]);
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "deposit" -> plugin.bank().deposit(p, amount).send(p);
            case "withdraw" -> plugin.bank().withdraw(p, amount).send(p);
            default -> usage(p, "bank [deposit|withdraw <amount>]");
        }
    }

    /** {@code /dt create [name|cancel]} - founding with a Mayor, or instant creation when founding is off. */
    private void create(Player p, String[] a) {
        if (!perm(p, "definitivetowns.town.create")) return;
        if (!plugin.isEnabled(com.definitivetowns.Feature.TOWN_FOUNDING)) {
            if (a.length < 1) { usage(p, "create <name>"); return; }
            plugin.towns().create(p, a[0]).send(p);
            return;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("cancel")) {
            plugin.founding().cancel(p).send(p);
            return;
        }
        plugin.founding().start(p, a.length > 0 ? a[0] : null).send(p);
    }

    private void town(Player p, String[] a) {
        if (a.length == 0) {
            Menus.town(p);
            return;
        }
        Result r;
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "create" -> {
                create(p, Arrays.copyOfRange(a, 1, a.length));
                return;
            }
            case "disband" -> r = plugin.towns().disband(p);
            case "invite" -> {
                if (a.length < 2) { usage(p, "town invite <player>"); return; }
                Player target = Bukkit.getPlayerExact(a[1]);
                if (target == null) { plugin.messages().send(p, "player-not-found", "player", a[1]); return; }
                r = plugin.towns().invite(p, target);
            }
            case "join" -> {
                if (a.length < 2) { usage(p, "town join <town>"); return; }
                r = plugin.towns().join(p, a[1]);
            }
            case "relation", "relations" -> {
                String use = "town relation <town> <peace|trade|war|ceasefire> | accept <town> | decline <town> | list";
                if (a.length < 2 || a[1].equalsIgnoreCase("list")) {
                    Town own = plugin.towns().townOf(p.getUniqueId());
                    if (own == null) { plugin.messages().send(p, "town.not-in-town"); return; }
                    List<String> lines = plugin.diplomacy().describe(own);
                    plugin.messages().send(p, lines.isEmpty() ? "diplomacy.list-empty" : "diplomacy.list-header", "town", own.name());
                    lines.forEach(p::sendMessage);
                    return;
                }
                if (a[1].equalsIgnoreCase("accept") || a[1].equalsIgnoreCase("decline")) {
                    if (a.length < 3) { usage(p, use); return; }
                    r = plugin.diplomacy().answer(p, a[2], a[1].equalsIgnoreCase("accept"));
                } else {
                    if (a.length < 3) { usage(p, use); return; }
                    com.definitivetowns.town.DiplomacyService.Relation rel;
                    if (a[2].equalsIgnoreCase("ceasefire")) rel = com.definitivetowns.town.DiplomacyService.Relation.NEUTRAL;
                    else try {
                        rel = com.definitivetowns.town.DiplomacyService.Relation.valueOf(a[2].toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException ex) { usage(p, use); return; }
                    if (rel == com.definitivetowns.town.DiplomacyService.Relation.NEUTRAL && !a[2].equalsIgnoreCase("ceasefire")) { usage(p, use); return; }
                    r = plugin.diplomacy().propose(p, a[1], rel);
                }
            }
            case "decline" -> {
                if (a.length < 2) { usage(p, "town decline <town>"); return; }
                r = plugin.towns().decline(p, a[1]);
            }
            case "leave" -> r = plugin.towns().leave(p);
            case "kick" -> {
                if (a.length < 2) { usage(p, "town kick <player>"); return; }
                r = plugin.towns().kick(p, offline(a[1]));
            }
            case "promote", "demote" -> {
                if (a.length < 2) { usage(p, "town " + a[0] + " <player>"); return; }
                r = plugin.towns().setRole(p, offline(a[1]), a[0].equalsIgnoreCase("promote") ? TownRole.ASSISTANT : TownRole.RESIDENT);
            }
            case "transfer" -> {
                if (a.length < 2) { usage(p, "town transfer <player>"); return; }
                r = plugin.towns().setRole(p, offline(a[1]), TownRole.MAYOR);
            }
            case "deposit", "withdraw" -> {
                if (a.length < 2) { usage(p, "town " + a[0] + " <amount>"); return; }
                double amt = parseAmount(a[1]);
                r = a[0].equalsIgnoreCase("deposit") ? plugin.treasury().deposit(p, amt) : plugin.treasury().withdraw(p, amt);
            }
            case "info" -> {
                Town t = a.length > 1 ? plugin.towns().byName(a[1]) : plugin.towns().townOf(p.getUniqueId());
                if (t == null) { plugin.messages().send(p, "town.not-found", "town", a.length > 1 ? a[1] : "-"); return; }
                plugin.messages().list("town.info", "town", t.name(),
                        "mayor", String.valueOf(Bukkit.getOfflinePlayer(t.mayor()).getName()),
                        "members", t.members().size(), "limit", plugin.towns().memberLimit(t),
                        "claims", plugin.claims().claimsOfTown(t.id()).size(),
                        "balance", plugin.economy().format(plugin.treasury().balance(t))).forEach(p::sendMessage);
                return;
            }
            case "list" -> {
                List<String> names = new ArrayList<>();
                plugin.towns().all().forEach(t -> names.add(t.name()));
                plugin.messages().send(p, "town.list", "count", names.size(), "towns", String.join(", ", names));
                return;
            }
            case "bank", "treasury" -> { Menus.treasury(p); return; }
            case "upgrade", "tier" -> { Menus.townFounding(p); return; }
            case "members" -> { Menus.members(p); return; }
            case "settings" -> { Menus.townSettings(p); return; }
            default -> { usage(p, "town <create|disband|invite|join|leave|kick|promote|demote|transfer|deposit|withdraw|info|list|bank|upgrade|members|settings>"); return; }
        }
        r.send(p);
    }

    // ------------------------------------------------------------------ claims

    private void claim(Player p, String[] a) {
        if (!perm(p, "definitivetowns.claim")) return;
        if (a.length == 0) {
            plugin.claims().claim(p).send(p);
            return;
        }
        Claim here = plugin.claims().at(p.getLocation());
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "menu", "gui" -> Menus.claim(p);
            case "remove" -> plugin.claims().unclaim(p, here).send(p);
            case "trust", "untrust" -> {
                if (a.length < 2) { usage(p, "claim " + a[0] + " <player>"); return; }
                plugin.claims().trust(p, here, offline(a[1]), a[0].equalsIgnoreCase("trust")).send(p);
            }
            case "flag" -> {
                if (a.length < 3) { usage(p, "claim flag <flag> <true|false>"); return; }
                ClaimFlag flag = ClaimFlag.parse(a[1]);
                if (flag == null) { plugin.messages().send(p, "claim.unknown-flag", "flag", a[1]); return; }
                plugin.claims().setFlag(p, here, flag, Boolean.parseBoolean(a[2])).send(p);
            }
            case "list" -> {
                List<Claim> own = plugin.claims().personalClaimsOf(p.getUniqueId());
                plugin.messages().send(p, "claim.list-header", "used", own.size(), "limit", plugin.claims().limit(p.getUniqueId()));
                for (Claim c : own) plugin.messages().send(p, "claim.list-entry", "world", c.pos().world(), "x", c.pos().x(), "z", c.pos().z());
            }
            default -> usage(p, "claim [menu|remove|trust|untrust|flag|list]");
        }
    }

    // ------------------------------------------------------------------ stats

    private void stats(Player p, String[] a) {
        if (!perm(p, "definitivetowns.stats")) return;
        if (a.length >= 2 && a[0].equalsIgnoreCase("add")) {
            Stat stat = Stat.parse(a[1]);
            if (stat == null) { plugin.messages().send(p, "stats.unknown", "stat", a[1]); return; }
            int pts = a.length > 2 ? (int) parseAmount(a[2]) : 1;
            plugin.stats().allocate(p, stat, pts).send(p);
            return;
        }
        Menus.stats(p);
    }

    // ------------------------------------------------------------------ cash

    private void cash(Player p, String[] a) {
        if (!perm(p, "definitivetowns.cash")) return;
        if (a.length == 0) { usage(p, "cash <withdraw|deposit|townwithdraw|towndeposit> [amount]"); return; }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "withdraw" -> {
                if (a.length < 2) { usage(p, "cash withdraw <amount>"); return; }
                plugin.cash().withdraw(p, parseAmount(a[1])).send(p);
            }
            case "deposit" -> plugin.cash().deposit(p).send(p);
            case "townwithdraw" -> {
                if (a.length < 2) { usage(p, "cash townwithdraw <amount>"); return; }
                plugin.cash().withdrawFromTown(p, parseAmount(a[1])).send(p);
            }
            case "towndeposit" -> plugin.cash().depositToTown(p).send(p);
            default -> usage(p, "cash <withdraw|deposit|townwithdraw|towndeposit> [amount]");
        }
    }

    // ------------------------------------------------------------------ market

    private void market(Player p, String[] a) {
        if (!perm(p, "definitivetowns.market")) return;
        com.definitivetowns.gui.FleaMarketMenus.market(p, 0, null);
    }

    // ------------------------------------------------------------------ admin

    private void mods(CommandSender s) {
        plugin.messages().send(s, "mods.header", "count", plugin.mods().mods().size(), "platform", plugin.platform().name(),
                "items", plugin.mods().moddedMaterials().size(), "entities", plugin.mods().moddedEntities().size());
        for (ModInfo m : plugin.mods().mods()) {
            plugin.messages().send(s, "mods.entry", "id", m.id(), "name", m.name(), "version", m.version(), "loader", m.loader());
        }
    }

    private void item(CommandSender s, String[] a) {
        if (!perm(s, "definitivetowns.admin.item")) return;
        if (a.length == 0 || a[0].equalsIgnoreCase("list")) {
            List<String> ids = new ArrayList<>();
            for (CustomItem ci : plugin.items().all()) ids.add(ci.id());
            plugin.messages().send(s, "items.list", "count", ids.size(), "items", String.join(", ", ids));
            return;
        }
        if (a[0].equalsIgnoreCase("give") && a.length >= 3) {
            Player target = Bukkit.getPlayerExact(a[1]);
            if (target == null) { plugin.messages().send(s, "player-not-found", "player", a[1]); return; }
            int amount = a.length > 3 ? Math.max(1, (int) parseAmount(a[3])) : 1;
            ItemStack item = plugin.items().create(a[2], amount);
            if (item == null) { plugin.messages().send(s, "items.unknown", "item", a[2]); return; }
            target.getInventory().addItem(item).values().forEach(l -> target.getWorld().dropItemNaturally(target.getLocation(), l));
            plugin.messages().send(s, "items.given", "item", a[2], "amount", amount, "player", target.getName());
            return;
        }
        usage(s, "item <list|give <player> <id> [amount]>");
    }

    /**
     * /dt admin balance &lt;player&gt; [add|remove|set &lt;amount&gt; [wallet|account]] - shows or changes a player's money:
     * the wallet (economy balance) or the personal account (bank). Remove never goes below 0.
     */
    private void adminBalance(CommandSender s, String[] a) {
        var msg = plugin.messages();
        var eco = plugin.economy();
        if (a.length < 2) { msg.send(s, "admin.balance.usage"); return; }
        OfflinePlayer target = offline(a[1]);
        if (target.getName() == null && !target.hasPlayedBefore() && !target.isOnline()) {
            msg.send(s, "player-not-found", "player", a[1]);
            return;
        }
        String name = target.getName() == null ? a[1] : target.getName();
        if (a.length < 4) {
            msg.send(s, "admin.balance.show", "player", name, "wallet", eco.format(eco.balance(target)),
                    "account", eco.format(plugin.bank().balance(target)));
            return;
        }
        String action = a[2].toLowerCase(Locale.ROOT);
        double amount;
        try {
            amount = Double.parseDouble(a[3].replace(",", "."));
        } catch (NumberFormatException e) {
            msg.send(s, "invalid-amount");
            return;
        }
        if (amount < 0 || Double.isNaN(amount) || Double.isInfinite(amount) || !java.util.Set.of("add", "remove", "set").contains(action)) {
            msg.send(s, "admin.balance.usage");
            return;
        }
        boolean account = a.length > 4 && (a[4].equalsIgnoreCase("account") || a[4].equalsIgnoreCase("bank"));
        double before, after;
        if (account) {
            var prof = plugin.profiles().get(target.getUniqueId());
            before = prof.bank();
            after = switch (action) {
                case "add" -> before + amount;
                case "remove" -> Math.max(0, before - amount);
                default -> amount;
            };
            prof.setBank(after);
            plugin.profiles().save(prof);
        } else {
            if (!eco.available()) { msg.send(s, "economy-unavailable"); return; }
            before = eco.balance(target);
            after = switch (action) {
                case "add" -> before + amount;
                case "remove" -> Math.max(0, before - amount);
                default -> amount;
            };
            boolean ok = after >= before ? eco.deposit(target, after - before) : eco.withdraw(target, before - after);
            if (!ok) { msg.send(s, "economy-error"); return; }
            after = eco.balance(target);
        }
        String where = msg.get(account ? "admin.balance.account" : "admin.balance.wallet");
        msg.send(s, "admin.balance.changed", "player", name, "where", where, "before", eco.format(before), "after", eco.format(after));
        plugin.getLogger().info(s.getName() + " " + action + " " + amount + " -> " + name + " " + (account ? "account" : "wallet")
                + ": " + before + " -> " + after);
    }

    private void admin(CommandSender s, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("cheat")) {
            if (!perm(s, "definitivetowns.admin.cheat")) return;
            if (!(s instanceof Player p)) { plugin.messages().send(s, "players-only"); return; }
            boolean on = plugin.toggleCheat(p);
            plugin.getLogger().info(p.getName() + " turned cheat mode " + (on ? "ON" : "OFF"));
            plugin.messages().send(p, on ? "admin.cheat-on" : "admin.cheat-off");
            return;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("resetclass")) {
            if (!perm(s, "definitivetowns.admin.level")) return;
            Player target = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : (s instanceof Player self ? self : null);
            if (target == null) { plugin.messages().send(s, "player-not-found", "player", a.length > 1 ? a[1] : "?"); return; }
            var prof = plugin.profiles().get(target);
            String old = plugin.classes().displayName(target);
            prof.setPlayerClass(null);
            prof.setClassPointsSpent(0);
            plugin.profiles().save(prof);
            plugin.stats().apply(target, true);
            plugin.messages().send(s, "admin.class-reset", "player", target.getName(), "class", old);
            if (target != s) plugin.messages().send(target, "classes.reset");
            return;
        }
        if (a.length > 0 && (a[0].equalsIgnoreCase("balance") || a[0].equalsIgnoreCase("bal"))) {
            if (!perm(s, "definitivetowns.admin.economy")) return;
            adminBalance(s, a);
            return;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("markettest")) {
            if (!perm(s, "definitivetowns.admin.economy")) return;
            boolean on = plugin.fleaMarket().toggleSimulation();
            plugin.messages().send(s, on ? "admin.market-test-on" : "admin.market-test-off");
            return;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("gem")) {
            // /dt admin gem <id> [amount] [player]
            if (!perm(s, "definitivetowns.admin.level")) return;
            var gem = a.length > 1 ? plugin.forge().gem(a[1]) : null;
            if (gem == null) {
                plugin.messages().send(s, "admin.gem-list", "gems", String.join(", ",
                        plugin.forge().gems().stream().map(g -> g.id()).toList()));
                return;
            }
            int amount = 1;
            try {
                if (a.length > 2) amount = Math.max(1, Math.min(64, Integer.parseInt(a[2])));
            } catch (NumberFormatException ignored) {
                // keep 1
            }
            Player target = a.length > 3 ? Bukkit.getPlayerExact(a[3]) : (s instanceof Player self ? self : null);
            if (target == null) { plugin.messages().send(s, "player-not-found", "player", a.length > 3 ? a[3] : "?"); return; }
            target.getInventory().addItem(plugin.forge().gemItem(gem, amount)).values()
                    .forEach(rest -> target.getWorld().dropItemNaturally(target.getLocation(), rest));
            plugin.messages().send(s, "admin.gem-given", "amount", amount, "gem", plugin.messages().get("gems." + gem.id() + ".name"),
                    "player", target.getName());
            return;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("gear")) {
            // /dt admin gear <id> [base] [rarity] [player] - elemental gear for testing
            if (!perm(s, "definitivetowns.admin.level")) return;
            var gear = plugin.gear();
            var bases = gear.bases();
            var def = a.length > 1 ? gear.get(a[1].toLowerCase(Locale.ROOT)) : null;
            String base = a.length > 2 ? a[2].toLowerCase(Locale.ROOT) : bases.isEmpty() ? "" : bases.get(0);
            int rarity = com.definitivetowns.forge.ForgeService.RARITIES.indexOf(a.length > 3 ? a[3].toLowerCase(Locale.ROOT) : "legendary");
            var item = def == null || rarity < 0 || !bases.contains(base) ? null : gear.create(def, base, rarity);
            if (item == null) {
                plugin.messages().send(s, "admin.gear-list", "bases", String.join("|", bases), "gear",
                        String.join(", ", gear.all().stream().map(g -> g.id()).toList()));
                return;
            }
            Player target = a.length > 4 ? Bukkit.getPlayerExact(a[4]) : (s instanceof Player self ? self : null);
            if (target == null) { plugin.messages().send(s, "player-not-found", "player", a.length > 4 ? a[4] : "?"); return; }
            target.getInventory().addItem(item).values()
                    .forEach(rest -> target.getWorld().dropItemNaturally(target.getLocation(), rest));
            plugin.messages().send(s, "admin.gear-given", "gear", gear.name(def), "player", target.getName());
            return;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("stars")) {
            // /dt admin stars [amount] [player] - Ascension Stars for testing the forge
            if (!perm(s, "definitivetowns.admin.level")) return;
            int amount = 1;
            try {
                if (a.length > 1) amount = Math.max(1, Math.min(640, Integer.parseInt(a[1])));
            } catch (NumberFormatException ignored) {
                // keep 1
            }
            Player target = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : (s instanceof Player self ? self : null);
            if (target == null) { plugin.messages().send(s, "player-not-found", "player", a.length > 2 ? a[2] : "?"); return; }
            int left = amount;
            while (left > 0) {
                int n = Math.min(64, left);
                left -= n;
                target.getInventory().addItem(plugin.forge().star(n)).values()
                        .forEach(rest -> target.getWorld().dropItemNaturally(target.getLocation(), rest));
            }
            plugin.messages().send(s, "admin.stars-given", "amount", amount, "player", target.getName());
            return;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("mob")) {
            if (!perm(s, "definitivetowns.admin.mob")) return;
            if (!(s instanceof Player p)) { plugin.messages().send(s, "players-only"); return; }
            adminMob(p, a);
            return;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("crops")) {
            if (!perm(s, "definitivetowns.admin.crops")) return;
            String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "";
            if (sub.equals("stats")) {
                List<String> lines = plugin.cropWatch().report();
                plugin.messages().send(s, lines.isEmpty() ? "admin.crops-stats-empty" : "admin.crops-stats-header");
                for (String line : lines) s.sendMessage(line);
                return;
            }
            if (sub.equals("scan")) {
                List<org.bukkit.Material> added = plugin.cropTimer().scanModded();
                plugin.messages().send(s, added.isEmpty() ? "admin.crops-scan-none" : "admin.crops-scan-done", "count", added.size(),
                        "minutes", com.definitivetowns.util.Text.num(plugin.configs().get("crops.yml").getDouble("modded.default-minutes", 25)));
                for (org.bukkit.Material m : added) s.sendMessage(plugin.messages().get("admin.crops-scan-entry", "crop", plugin.compat().key(m)));
                return;
            }
            if (sub.equals("reset")) {
                plugin.cropWatch().reset();
                plugin.messages().send(s, "admin.crops-reset");
                return;
            }
            if (!(s instanceof Player p)) { plugin.messages().send(s, "players-only"); return; }
            plugin.messages().send(p, plugin.cropWatch().toggle(p) ? "admin.crops-on" : "admin.crops-off");
            return;
        }
        if (!perm(s, "definitivetowns.admin.level")) return;
        if (a.length < 3) { usage(s, "admin <setlevel|givexp|addpoints> <player> <value> | cheat | crops [stats|reset|scan]"); return; }
        Player target = Bukkit.getPlayerExact(a[1]);
        if (target == null) { plugin.messages().send(s, "player-not-found", "player", a[1]); return; }
        double v = parseAmount(a[2]);
        PlayerProfile prof = plugin.profiles().get(target);
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "setlevel" -> plugin.levels().setLevel(target, (int) v);
            case "givexp" -> plugin.levels().addXp(target, v);
            case "addpoints" -> prof.setUnspentPoints(prof.unspentPoints() + (int) v);
            default -> { usage(s, "admin <setlevel|givexp|addpoints> <player> <value>"); return; }
        }
        plugin.messages().send(s, "admin.done", "player", target.getName(), "level", prof.level(), "points", prof.unspentPoints());
    }

    /**
     * /dt admin mob spawn <type> <level> [normal|elite|boss] - a mob with that level and rank where you look;
     * /dt admin mob info - level, rank, HP and damage of the mob you look at.
     */
    private void adminMob(Player p, String[] a) {
        String sub = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "";
        if (sub.equals("info")) {
            var hit = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getEyeLocation().getDirection(), 32,
                    en -> en != p && en instanceof org.bukkit.entity.LivingEntity);
            if (hit == null || !(hit.getHitEntity() instanceof org.bukkit.entity.LivingEntity le)) {
                plugin.messages().send(p, "admin.mob-none");
                return;
            }
            var hs = plugin.health();
            plugin.messages().send(p, "admin.mob-info", "mob", com.definitivetowns.util.Text.pretty(le.getType().name()),
                    "level", plugin.mobs().level(le), "rank", plugin.mobs().rank(le).name(),
                    "health", com.definitivetowns.util.Text.num(Math.ceil(hs.tracks(le) ? hs.hp(le) : le.getHealth())),
                    "max_health", com.definitivetowns.util.Text.num(Math.ceil(hs.tracks(le) ? hs.max(le) : le.getMaxHealth())),
                    "damage", com.definitivetowns.util.Text.one(plugin.mobs().meleeDamage(le)),
                    "stopped", com.definitivetowns.util.Text.one(plugin.damage().reduction(le, plugin.profiles().get(p).level()) * 100),
                    "taken", com.definitivetowns.util.Text.one(plugin.damage().reduction(p, Math.max(1, plugin.mobs().level(le))) * 100),
                    "gap_dealt", com.definitivetowns.util.Text.one(plugin.damage().gapDealt(plugin.profiles().get(p).level(), le) * 100),
                    "gap_taken", com.definitivetowns.util.Text.one(plugin.damage().gapTaken(p, plugin.mobs().level(le)) * 100));
            return;
        }
        if (!sub.equals("spawn") || a.length < 4) {
            usage(p, "admin mob spawn <type> <level> [normal|elite|boss] | admin mob info");
            return;
        }
        org.bukkit.entity.EntityType type = plugin.compat().entityType(a[2]);
        if (type == null || type.getEntityClass() == null || !org.bukkit.entity.LivingEntity.class.isAssignableFrom(type.getEntityClass())) {
            plugin.messages().send(p, "admin.mob-unknown", "type", a[2]);
            return;
        }
        int level = (int) parseAmount(a[3]);
        com.definitivetowns.mob.MobScalingService.Rank rank = com.definitivetowns.mob.MobScalingService.Rank.NORMAL;
        if (a.length > 4) {
            try {
                rank = com.definitivetowns.mob.MobScalingService.Rank.valueOf(a[4].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                usage(p, "admin mob spawn <type> <level> [normal|elite|boss]");
                return;
            }
        }
        var target = p.getTargetBlockExact(16);
        org.bukkit.Location at = target != null ? target.getRelative(org.bukkit.block.BlockFace.UP).getLocation().add(0.5, 0, 0.5)
                : p.getLocation().add(p.getLocation().getDirection().multiply(3));
        final com.definitivetowns.mob.MobScalingService.Rank r = rank;
        final int lvl = level;
        org.bukkit.entity.Entity spawned = p.getWorld().spawn(at, type.getEntityClass(), en -> {
            if (en instanceof org.bukkit.entity.LivingEntity le) plugin.mobs().apply(le, lvl, r);
        });
        plugin.messages().send(p, "admin.mob-spawned", "mob", com.definitivetowns.util.Text.pretty(type.name()),
                "level", plugin.mobs().level(spawned), "rank", r.name());
    }

    private void npc(CommandSender s, String[] a) {
        if (!perm(s, "definitivetowns.admin.npc")) return;
        if (a.length == 0) { usage(s, "npc <create|remove|list|clearforeign>"); return; }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "create" -> {
                if (!(s instanceof Player p)) { plugin.messages().send(s, "players-only"); return; }
                if (a.length < 2) { usage(s, "npc create <" + String.join("|", typeNames()) + "> [quest-group] [name...]"); return; }
                NpcType type;
                try {
                    type = NpcType.valueOf(a[1].toUpperCase(Locale.ROOT));
                    if (!type.adminCreatable()) throw new IllegalArgumentException(type.name());
                } catch (IllegalArgumentException e) {
                    plugin.messages().send(s, "npc.unknown-type", "types", String.join(", ", typeNames()));
                    return;
                }
                String group = a.length > 2 ? a[2] : "default";
                String name = a.length > 3 ? String.join(" ", Arrays.copyOfRange(a, 3, a.length)) : null;
                NpcData data = plugin.npcs().create(type, p.getLocation(), name, group);
                plugin.messages().send(s, "npc.created", "id", data.id(), "type", type.name());
            }
            case "remove" -> {
                String id = a.length > 1 ? a[1] : null;
                if (id == null && s instanceof Player p) {
                    NpcData near = plugin.npcs().nearest(p.getLocation(), 4);
                    id = near == null ? null : near.id();
                }
                if (id == null || !plugin.npcs().remove(id)) { plugin.messages().send(s, "npc.not-found"); return; }
                plugin.messages().send(s, "npc.removed", "id", id);
            }
            case "clearforeign" -> clearForeign(s, Arrays.copyOfRange(a, 1, a.length));
            case "list" -> {
                if (plugin.npcs().all().isEmpty()) plugin.messages().send(s, "npc.list-empty");
                for (NpcData n : plugin.npcs().all()) {
                    plugin.messages().send(s, "npc.list-entry", "id", n.id(), "type", n.type().name(), "world", n.world(),
                            "x", (int) n.x(), "y", (int) n.y(), "z", (int) n.z());
                }
            }
            default -> usage(s, "npc <create|remove|list|clearforeign>");
        }
    }

    /**
     * {@code /dt npc clearforeign [radius] [confirm]}: removes villager NPCs made by other plugins.
     * Without "confirm" it only reports what would be removed. Players without a radius and the console
     * scan every loaded chunk of every world.
     */
    private void clearForeign(CommandSender s, String[] a) {
        boolean confirm = false;
        double radius = -1;
        for (String arg : a) {
            if (arg.equalsIgnoreCase("confirm")) confirm = true;
            else {
                radius = parseAmount(arg);
                if (radius <= 0) { usage(s, "npc clearforeign [radius] [confirm]"); return; }
            }
        }
        org.bukkit.Location center = radius > 0 && s instanceof Player p ? p.getLocation() : null;
        if (radius > 0 && center == null) { plugin.messages().send(s, "players-only"); return; }
        List<org.bukkit.entity.Entity> found = plugin.npcs().findForeignNpcs(center, radius);
        String scope = center == null ? plugin.messages().raw("npc.foreign-scope-all")
                : plugin.messages().raw("npc.foreign-scope-radius").replace("%radius%", String.valueOf((int) radius));
        if (found.isEmpty()) {
            plugin.messages().send(s, "npc.foreign-none", "scope", scope);
            return;
        }
        if (!confirm) {
            plugin.messages().send(s, "npc.foreign-preview", "count", found.size(), "scope", scope);
            int shown = 0;
            for (org.bukkit.entity.Entity e : found) {
                if (shown++ >= 10) break;
                org.bukkit.Location l = e.getLocation();
                plugin.messages().send(s, "npc.foreign-entry", "type", e.getType().name(),
                        "name", e.getCustomName() == null ? "-" : e.getCustomName(),
                        "world", l.getWorld().getName(), "x", l.getBlockX(), "y", l.getBlockY(), "z", l.getBlockZ());
            }
            plugin.messages().send(s, "npc.foreign-confirm-hint",
                    "command", "/dt npc clearforeign" + (radius > 0 ? " " + (int) radius : "") + " confirm");
            return;
        }
        for (org.bukkit.entity.Entity e : found) e.remove();
        plugin.getLogger().info(s.getName() + " removed " + found.size() + " foreign NPC(s) (" + scope + ").");
        plugin.messages().send(s, "npc.foreign-removed", "count", found.size(), "scope", scope);
    }

    private static List<String> typeNames() {
        List<String> out = new ArrayList<>();
        for (NpcType t : NpcType.values()) if (t.adminCreatable()) out.add(t.name().toLowerCase(Locale.ROOT));
        return out;
    }

    private void usage(CommandSender s, String usage) {
        plugin.messages().send(s, "usage", "usage", "/dt " + usage);
    }

    // ------------------------------------------------------------------ tab completion

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(List.of("help", "create", "bank", "chunkwand", "plot", "menu", "town", "claim", "unclaim", "stats", "cash", "market", "quests", "version", "mods"));
            if (sender.hasPermission("definitivetowns.admin")) options.addAll(List.of("reload", "item", "admin", "npc"));
        } else if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "town", "t" -> options.addAll(List.of("create", "disband", "invite", "join", "decline", "relation", "leave", "kick", "promote", "demote",
                        "transfer", "deposit", "withdraw", "info", "list", "bank", "upgrade", "members", "settings"));
                case "claim", "c" -> options.addAll(List.of("menu", "remove", "trust", "untrust", "flag", "list"));
                case "stats" -> options.add("add");
                case "create" -> options.add("cancel");
                case "bank" -> options.addAll(List.of("deposit", "withdraw", "collect"));
                case "chunkwand" -> options.addAll(List.of("buy", "clear"));
                case "plot" -> options.addAll(List.of("info", "buy", "sell", "unsell"));
                case "cash" -> options.addAll(List.of("withdraw", "deposit", "townwithdraw", "towndeposit"));
                case "item" -> options.addAll(List.of("list", "give"));
                case "admin" -> options.addAll(List.of("setlevel", "givexp", "addpoints", "cheat", "crops", "mob", "resetclass", "stars", "gem", "gear", "balance", "markettest"));
                case "npc" -> options.addAll(List.of("create", "remove", "list", "clearforeign"));
                default -> { }
            }
        } else if (args.length == 3) {
            String a0 = args[0].toLowerCase(Locale.ROOT), a1 = args[1].toLowerCase(Locale.ROOT);
            if ((a0.equals("claim") || a0.equals("c")) && a1.equals("flag")) {
                for (ClaimFlag f : ClaimFlag.values()) options.add(f.configKey());
            } else if (a0.equals("stats") && a1.equals("add")) {
                for (Stat st : Stat.values()) options.add(st.key());
            } else if (a0.equals("npc") && a1.equals("create")) {
                options.addAll(typeNames());
            } else if ((a0.equals("town") || a0.equals("t")) && a1.equals("join")) {
                plugin.towns().all().forEach(t -> options.add(t.name()));
            } else if (a0.equals("admin") && a1.equals("gear")) {
                plugin.gear().all().forEach(g -> options.add(g.id()));
            } else if (a0.equals("item") && a1.equals("give") || a0.equals("admin")
                    || a1.equals("invite") || a1.equals("kick") || a1.equals("trust") || a1.equals("untrust")
                    || a1.equals("promote") || a1.equals("demote") || a1.equals("transfer")) {
                Bukkit.getOnlinePlayers().forEach(pl -> options.add(pl.getName()));
            }
        } else if (args.length > 3 && args.length < 7 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("gear")) {
            if (args.length == 4) options.addAll(plugin.gear().bases());
            else if (args.length == 5) options.addAll(List.of("legendary", "mythical"));
            else Bukkit.getOnlinePlayers().forEach(pl -> options.add(pl.getName()));
        } else if (args.length == 4 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("balance")) {
            options.addAll(List.of("add", "remove", "set"));
        } else if (args.length == 6 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("balance")) {
            options.addAll(List.of("wallet", "account"));
        } else if (args.length == 4) {
            if (args[0].equalsIgnoreCase("item") && args[1].equalsIgnoreCase("give")) {
                plugin.items().all().forEach(i -> options.add(i.id()));
            } else if (args[0].equalsIgnoreCase("claim") && args[1].equalsIgnoreCase("flag")) {
                options.addAll(List.of("true", "false"));
            }
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(last));
        return options;
    }
}
