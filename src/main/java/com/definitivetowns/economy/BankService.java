package com.definitivetowns.economy;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.player.PlayerProfile;
import com.definitivetowns.town.Town;
import com.definitivetowns.util.Result;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/**
 * Personal bank: money a player keeps with their town, outside their Vault wallet. Deposits come from
 * and withdrawals go to the wallet. The limit comes from the tier of the player's town
 * (tiers.yml bank-limit), or config.yml bank.limit-without-town for townless players.
 */
public final class BankService {
    private final DefinitiveTowns plugin;

    public BankService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public double balance(OfflinePlayer player) {
        return plugin.profiles().get(player.getUniqueId()).bank();
    }

    /** The town tier's bank-limit, or bank.limit-without-town for townless players. */
    public double limit(OfflinePlayer player) {
        Town town = plugin.towns().townOf(player.getUniqueId());
        return town == null ? plugin.configs().main().getDouble("bank.limit-without-town", 0)
                : bankLimit(town);
    }

    private double bankLimit(Town town) {
        double tier = plugin.tiers().of(town).bankLimit();
        return tier <= 0 ? tier : plugin.townUpgrades().effect(town, "bank-limit", tier);
    }

    /** Money that still fits. In a town, a limit of 0 or less means unlimited; without a town it means no deposits. */
    public double space(OfflinePlayer player) {
        double limit = limit(player);
        if (limit <= 0) return plugin.towns().townOf(player.getUniqueId()) != null ? Double.MAX_VALUE : 0;
        return Math.max(0, limit - balance(player));
    }

    public Result deposit(Player player, double amount) {
        if (!plugin.isEnabled(Feature.PERSONAL_BANK)) return Result.fail("module-disabled");
        if (amount <= 0) return Result.fail("invalid-amount");
        if (!plugin.economy().available()) return Result.fail("economy-unavailable");
        if (amount > space(player)) {
            return Result.fail("bank.limit", "limit", plugin.economy().format(Math.max(0, limit(player))),
                    "space", plugin.economy().format(space(player)));
        }
        if (!plugin.economy().has(player, amount)) return Result.fail("not-enough-money", "amount", plugin.economy().format(amount));
        if (!plugin.economy().withdraw(player, amount)) return Result.fail("economy-error");
        PlayerProfile prof = plugin.profiles().get(player);
        prof.setBank(prof.bank() + amount);
        plugin.profiles().save(prof);
        return Result.ok("bank.deposited", "amount", plugin.economy().format(amount), "balance", plugin.economy().format(prof.bank()));
    }

    public Result withdraw(Player player, double amount) {
        if (!plugin.isEnabled(Feature.PERSONAL_BANK)) return Result.fail("module-disabled");
        if (amount <= 0) return Result.fail("invalid-amount");
        if (!plugin.economy().available()) return Result.fail("economy-unavailable");
        PlayerProfile prof = plugin.profiles().get(player);
        if (prof.bank() < amount) return Result.fail("bank.insufficient", "amount", plugin.economy().format(amount));
        prof.setBank(prof.bank() - amount);
        if (!plugin.economy().deposit(player, amount)) {
            prof.setBank(prof.bank() + amount);
            return Result.fail("economy-error");
        }
        plugin.profiles().save(prof);
        return Result.ok("bank.withdrawn", "amount", plugin.economy().format(amount), "balance", plugin.economy().format(prof.bank()));
    }

    /** Personal account to a cash bill. */
    public Result withdrawCash(Player player, double amount) {
        if (!plugin.isEnabled(Feature.PERSONAL_BANK) || !plugin.isEnabled(Feature.CASH)) return Result.fail("module-disabled");
        Result bad = plugin.cash().checkAmount(amount);
        if (bad != null) return bad;
        PlayerProfile prof = plugin.profiles().get(player);
        if (prof.bank() < amount) return Result.fail("bank.insufficient", "amount", plugin.economy().format(amount));
        prof.setBank(prof.bank() - amount);
        plugin.profiles().save(prof);
        plugin.cash().give(player, plugin.cash().createNote(amount, player.getName()));
        return Result.ok("bank.withdrawn-cash", "amount", plugin.cash().billAmount(amount), "balance", plugin.economy().format(prof.bank()));
    }
}
