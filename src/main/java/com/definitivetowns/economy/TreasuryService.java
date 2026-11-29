package com.definitivetowns.economy;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.town.Town;
import com.definitivetowns.town.TownRole;
import com.definitivetowns.util.Result;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;

/**
 * Town treasury. Money always enters/leaves through Vault (player balances). The town's own balance is
 * stored either as a Vault bank account (treasury.use-vault-bank, if the economy plugin supports banks)
 * or in the plugin's own ledger.
 */
public final class TreasuryService {
    private final DefinitiveTowns plugin;

    public TreasuryService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private boolean useBank() {
        return plugin.configs().main().getBoolean("treasury.use-vault-bank", false) && plugin.economy().hasBankSupport();
    }

    public String bankName(Town town) {
        return plugin.configs().main().getString("treasury.bank-prefix", "dtowns_") + town.id();
    }

    public double balance(Town town) {
        return useBank() ? plugin.economy().bankBalance(bankName(town)) : town.ledgerBalance();
    }

    /** Most the treasury can hold at the town's tier (0 or less = unlimited). */
    public double limit(Town town) {
        double tier = plugin.tiers().of(town).treasuryLimit();
        return tier <= 0 ? tier : plugin.townUpgrades().effect(town, "treasury-limit", tier);
    }

    /** Money that still fits in the treasury. */
    public double space(Town town) {
        double limit = limit(town);
        return limit <= 0 ? Double.MAX_VALUE : Math.max(0, limit - balance(town));
    }

    /** Adds income (interest, market tax) up to the limit. Returns what was actually added. */
    public double addCapped(Town town, double amount) {
        double fit = Math.min(amount, space(town));
        if (fit > 0) add(town, fit);
        return Math.max(0, fit);
    }

    /** Raw add, no player involved and no limit (API). */
    public boolean add(Town town, double amount) {
        if (amount <= 0) return true;
        if (useBank()) return plugin.economy().bankDeposit(bankName(town), amount);
        town.setLedgerBalance(town.ledgerBalance() + amount);
        plugin.towns().save(true);
        return true;
    }

    /** Raw remove. Returns false when the treasury holds less than {@code amount}. */
    public boolean take(Town town, double amount) {
        if (amount <= 0) return true;
        if (balance(town) < amount) return false;
        if (useBank()) return plugin.economy().bankWithdraw(bankName(town), amount);
        town.setLedgerBalance(town.ledgerBalance() - amount);
        plugin.towns().save(true);
        return true;
    }

    public boolean canWithdraw(Player player, Town town) {
        TownRole role = town.role(player.getUniqueId());
        List<String> roles = plugin.configs().main().getStringList("treasury.withdraw-roles");
        return role != null && (roles.isEmpty() ? role == TownRole.MAYOR : roles.contains(role.name()));
    }

    public Result deposit(Player player, double amount) {
        if (!plugin.isEnabled(Feature.TREASURY)) return Result.fail("module-disabled");
        Town town = plugin.towns().townOf(player.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        if (amount <= 0) return Result.fail("invalid-amount");
        if (!plugin.economy().available()) return Result.fail("economy-unavailable");
        if (amount > space(town)) return Result.fail("treasury.limit", "limit", plugin.economy().format(limit(town)),
                "space", plugin.economy().format(space(town)));
        if (!plugin.economy().has(player, amount)) return Result.fail("not-enough-money", "amount", plugin.economy().format(amount));
        if (!plugin.economy().withdraw(player, amount)) return Result.fail("economy-error");
        if (!add(town, amount)) {
            plugin.economy().deposit(player, amount); // roll back
            return Result.fail("economy-error");
        }
        return Result.ok("treasury.deposited", "amount", plugin.economy().format(amount), "balance", plugin.economy().format(balance(town)));
    }

    public Result withdraw(Player player, double amount) {
        if (!plugin.isEnabled(Feature.TREASURY)) return Result.fail("module-disabled");
        Town town = plugin.towns().townOf(player.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        if (!canWithdraw(player, town)) return Result.fail("town.no-permission");
        if (amount <= 0) return Result.fail("invalid-amount");
        if (!plugin.economy().available()) return Result.fail("economy-unavailable");
        if (!take(town, amount)) return Result.fail("treasury.insufficient", "amount", plugin.economy().format(amount));
        if (!plugin.economy().deposit(player, amount)) {
            add(town, amount);
            return Result.fail("economy-error");
        }
        return Result.ok("treasury.withdrawn", "amount", plugin.economy().format(amount), "balance", plugin.economy().format(balance(town)));
    }

    public void onTownCreated(Town town) {
        if (useBank()) plugin.economy().createBank(bankName(town), Bukkit.getOfflinePlayer(town.mayor()));
    }

    public void onTownDisbanded(Town town) {
        double rest = balance(town);
        if (rest > 0 && plugin.configs().main().getBoolean("treasury.disband-refund-to-mayor", true)) {
            if (take(town, rest)) plugin.economy().deposit(Bukkit.getOfflinePlayer(town.mayor()), rest);
        }
        if (useBank()) plugin.economy().deleteBank(bankName(town));
    }

    /** Pays the "treasury-interest" upgrade effect (percent of balance) every interval. */
    public BukkitTask startInterestTask() {
        long minutes = plugin.configs().main().getLong("treasury.interest.interval-minutes", 60);
        if (minutes <= 0) return null;
        long ticks = minutes * 60L * 20L;
        return Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            double cap = plugin.configs().main().getDouble("treasury.interest.max-per-interval", 1000);
            for (Town town : plugin.towns().all()) {
                double rate = plugin.upgrades().effect(town, "treasury-interest");
                if (rate <= 0) continue;
                double gain = Math.min(cap, balance(town) * rate / 100.0);
                if (gain > 0) addCapped(town, gain);
            }
        }, ticks, ticks);
    }
}
