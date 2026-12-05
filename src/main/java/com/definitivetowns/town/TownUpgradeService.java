package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.api.event.UpgradePurchaseEvent;
import com.definitivetowns.util.Result;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-tier settlement upgrades (tier-upgrades.yml), currently the Town's (tier 2). Bought once each; every
 * upgrade of the current tier must be owned before the town can found the next tier. Texts: messages.yml
 * {@code town-upgrades.<id>}. Village upgrades have their own menu (Menus.villageUpgrades), still to come.
 *
 * <p>Effects (the highest value of all owned upgrades counts, never lower than the tier's own value):
 * see the tier-upgrades.yml header.</p>
 */
public final class TownUpgradeService {
    /** One upgrade of a tier. */
    public record Upgrade(String id, int tier, double price, List<String> requires, Map<String, Double> effects) {
    }

    private final DefinitiveTowns plugin;
    private final Map<String, Upgrade> upgrades = new LinkedHashMap<>();

    public TownUpgradeService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private YamlConfiguration cfg() {
        return plugin.configs().get("tier-upgrades.yml");
    }

    public void load() {
        upgrades.clear();
        ConfigurationSection tiers = cfg().getConfigurationSection("tiers");
        if (tiers == null) return;
        for (String tierKey : tiers.getKeys(false)) {
            int tier;
            try {
                tier = Integer.parseInt(tierKey);
            } catch (NumberFormatException e) {
                plugin.getLogger().warning("tier-upgrades.yml: tier keys must be numbers, got " + tierKey);
                continue;
            }
            for (Map<?, ?> m : tiers.getMapList(tierKey)) {
                Object id = m.get("id");
                if (id == null) continue;
                double price = m.get("price") instanceof Number n ? n.doubleValue() : 0;
                List<String> requires = new ArrayList<>();
                if (m.get("requires") instanceof List<?> l) for (Object o : l) requires.add(String.valueOf(o));
                Map<String, Double> effects = new LinkedHashMap<>();
                if (m.get("effects") instanceof Map<?, ?> em) {
                    for (Map.Entry<?, ?> e : em.entrySet()) {
                        if (e.getValue() instanceof Number n) effects.put(String.valueOf(e.getKey()), n.doubleValue());
                    }
                }
                upgrades.put(String.valueOf(id), new Upgrade(String.valueOf(id), tier, price, requires, effects));
            }
        }
        plugin.getLogger().info("Loaded " + upgrades.size() + " settlement upgrades.");
    }

    public List<Upgrade> ofTier(int tier) {
        List<Upgrade> out = new ArrayList<>();
        for (Upgrade u : upgrades.values()) if (u.tier() == tier) out.add(u);
        return Collections.unmodifiableList(out);
    }

    public Upgrade get(String id) {
        return upgrades.get(id);
    }

    public boolean owned(Town town, Upgrade u) {
        return town.upgradeLevel(u.id()) > 0;
    }

    /** Every upgrade of the town's current tier is owned (needed before founding the next tier). */
    public boolean tierComplete(Town town) {
        for (Upgrade u : ofTier(town.tier())) if (!owned(town, u)) return false;
        return true;
    }

    /** Highest value of an effect over all owned upgrades, or {@code def}. */
    public double effect(Town town, String key, double def) {
        if (!plugin.isEnabled(Feature.TOWN_UPGRADES)) return def;
        double best = def;
        for (Upgrade u : upgrades.values()) {
            Double v = u.effects().get(key);
            if (v != null && owned(town, u) && v > best) best = v;
        }
        return best;
    }

    /** Town core radius: the tier's, or bigger through upgrades (1 = 3x3, 2 = 5x5, 4 = 9x9, 5 = 11x11). */
    public int claimRadius(Town town) {
        return (claimSide(town) - 1) / 2;
    }

    /** Side of the town core in chunks: the tier's / Town upgrades' radius, or the Village Claim Size if bigger. */
    public int claimSide(Town town) {
        int radius = (int) effect(town, "claim-radius", plugin.tiers().of(town).claimRadius());
        return Math.max(radius * 2 + 1, plugin.villageUpgrades().claimSide(town));
    }

    public boolean canBuy(Player p, Town town) {
        TownRole role = town.role(p.getUniqueId());
        return role != null && cfg().getStringList("purchase-roles").contains(role.name());
    }

    public String missingRequirement(Town town, Upgrade u) {
        for (String r : u.requires()) {
            Upgrade req = upgrades.get(r);
            if (req != null && !owned(town, req)) return r;
        }
        return null;
    }

    /** Buys an upgrade, paid from the town treasury only. */
    public Result buy(Player p, Town town, Upgrade u) {
        if (!plugin.isEnabled(Feature.TOWN_UPGRADES)) return Result.fail("module-disabled");
        if (u.tier() != town.tier()) return Result.fail("town-upgrades.wrong-tier");
        if (owned(town, u)) return Result.fail("town-upgrades.already-owned", "upgrade", name(u));
        boolean cheat = plugin.cheat(p); // cheat mode: no role, order or price
        if (!cheat && !canBuy(p, town)) return Result.fail("town-upgrades.no-permission");
        String missing = missingRequirement(town, u);
        if (!cheat && missing != null) return Result.fail("town-upgrades.requires", "upgrade", name(upgrades.get(missing)));
        if (!cheat && !plugin.economy().available()) return Result.fail("economy-unavailable");

        Result affordable = cheat ? null : canPay(p, town, u.price());
        if (affordable != null) return affordable;
        // claims first: a blocked area must not cost anything
        int radius = (int) Math.round(u.effects().getOrDefault("claim-radius", 0.0));
        boolean grows = radius > claimRadius(town) && plugin.isEnabled(Feature.CLAIMS) && town.centerWorld() != null;
        if (grows) {
            Result area = plugin.claims().checkTownArea(town.centerWorld(), town.centerX(), town.centerZ(), radius, town.mayor(), town.id());
            if (!area.success()) return area;
        }
        UpgradePurchaseEvent event = new UpgradePurchaseEvent(p, town, u.id(), 1, u.price());
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return Result.fail("action-cancelled");
        if (!cheat) {
            Result paid = charge(p, town, u.price());
            if (!paid.success()) return paid;
        }
        town.setUpgradeLevel(u.id(), 1);
        if (grows) plugin.claims().claimTownLand(town, town.centerWorld(), town.centerX(), town.centerZ(), radius);
        plugin.towns().save(true);
        plugin.towns().broadcast(town, "town-upgrades.bought-broadcast", "player", p.getName(), "upgrade", name(u));
        return Result.ok("town-upgrades.bought", "upgrade", name(u), "price", plugin.economy().format(u.price()));
    }

    /**
     * Null when the buyer can pay this, else why not. Upgrade money stacks: the town treasury, then the buyer's
     * personal account, then their wallet - together they must cover the price.
     */
    public Result canPay(Player p, Town town, double price) {
        if (price <= 0) return null;
        if (!plugin.economy().available()) return Result.fail("economy-unavailable");
        double treasury = plugin.treasury().balance(town);
        double account = plugin.bank().balance(p);
        double wallet = plugin.economy().balance(p);
        double total = treasury + account + wallet;
        if (total + 1e-9 < price) {
            var eco = plugin.economy();
            return Result.fail("town-upgrades.no-money-stacked", "price", eco.format(price), "missing", eco.format(price - total),
                    "treasury", eco.format(treasury), "account", eco.format(account), "wallet", eco.format(wallet));
        }
        return null;
    }

    /**
     * Pays a price (upgrades, townsfolk, bought chunks): first the town treasury, then the buyer's personal
     * account, then their wallet. Nothing is taken unless the three together cover it.
     */
    public Result charge(Player p, Town town, double price) {
        Result bad = canPay(p, town, price);
        if (bad != null) return bad;
        if (price <= 0) return Result.ok("economy-error");
        double left = price;
        double fromTreasury = Math.min(left, plugin.treasury().balance(town));
        if (fromTreasury > 0 && !plugin.treasury().take(town, fromTreasury)) return Result.fail("economy-error");
        left -= fromTreasury;
        var prof = plugin.profiles().get(p);
        double fromAccount = Math.min(left, prof.bank());
        if (fromAccount > 0) {
            prof.setBank(prof.bank() - fromAccount);
            plugin.profiles().save(prof);
        }
        left -= fromAccount;
        if (left > 1e-9 && !plugin.economy().withdraw(p, left)) {
            // wallet failed: give the rest back
            if (fromTreasury > 0) plugin.treasury().add(town, fromTreasury);
            if (fromAccount > 0) {
                prof.setBank(prof.bank() + fromAccount);
                plugin.profiles().save(prof);
            }
            return Result.fail("economy-error");
        }
        return Result.ok("economy-error");
    }

    public String name(Upgrade u) {
        return plugin.messages().get("town-upgrades." + u.id() + ".name");
    }
}
