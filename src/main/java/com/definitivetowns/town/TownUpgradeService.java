package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.util.Result;
import org.bukkit.entity.Player;

/**
 * Paying for settlement upgrades (village upgrades, town laws, townsfolk, bought chunks) and the size of the town core.
 * Money stacks: the town treasury first, then the buyer's personal account, then their wallet.
 */
public final class TownUpgradeService {
    private final DefinitiveTowns plugin;

    public TownUpgradeService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    /** Town core radius: the tier's, or bigger through Claim Size (1 = 3x3, 2 = 5x5, 4 = 9x9, 5 = 11x11). */
    public int claimRadius(Town town) {
        return (claimSide(town) - 1) / 2;
    }

    /** Side of the town core in chunks: the tier's radius, or the Village Claim Size / a town law if bigger. */
    public int claimSide(Town town) {
        int radius = plugin.tiers().of(town).claimRadius();
        return Math.max(Math.max(radius * 2 + 1, plugin.villageUpgrades().claimSide(town)), (int) plugin.laws().highest(town, "claim-size"));
    }

    private boolean grows(Town town, int side) {
        return side > claimSide(town) && plugin.isEnabled(Feature.CLAIMS) && town.centerWorld() != null;
    }

    /** Why the town's land can't grow to a square of this side, or null when it can (or is that big already). */
    public Result growthBlocked(Town town, int side) {
        if (!grows(town, side)) return null;
        Result area = plugin.claims().checkTownSquare(town.centerWorld(), town.centerX(), town.centerZ(), -(side - 1) / 2, side / 2,
                town.mayor(), town.id());
        return area.success() ? null : area;
    }

    /** Claims the bigger square; call it before the new size is stored. */
    public void grow(Town town, int side) {
        if (grows(town, side)) {
            plugin.claims().claimTownSquare(town, town.centerWorld(), town.centerX(), town.centerZ(), -(side - 1) / 2, side / 2);
        }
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
}
