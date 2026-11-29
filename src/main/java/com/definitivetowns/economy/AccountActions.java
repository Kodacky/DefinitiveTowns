package com.definitivetowns.economy;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.town.Town;
import com.definitivetowns.util.Result;
import org.bukkit.entity.Player;

/**
 * The money moves behind the treasury GUI: deposit (wallet to account), withdraw (account to wallet)
 * and cash (account to a cash bill), for the personal account or the town treasury.
 */
public final class AccountActions {
    public enum Account { PERSONAL, TREASURY }

    public enum Action { DEPOSIT, WITHDRAW, CASH }

    /** Passed as amount: move as much as possible. */
    public static final double MAX = -1;

    private final DefinitiveTowns plugin;

    public AccountActions(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public double balance(Player p, Account a) {
        if (a == Account.PERSONAL) return plugin.bank().balance(p);
        Town t = plugin.towns().townOf(p.getUniqueId());
        return t == null ? 0 : plugin.treasury().balance(t);
    }

    /** 0 or less = unlimited. */
    public double limit(Player p, Account a) {
        if (a == Account.PERSONAL) return plugin.bank().limit(p);
        Town t = plugin.towns().townOf(p.getUniqueId());
        return t == null ? 0 : plugin.treasury().limit(t);
    }

    private double space(Player p, Account a) {
        if (a == Account.PERSONAL) return plugin.bank().space(p);
        Town t = plugin.towns().townOf(p.getUniqueId());
        return t == null ? 0 : plugin.treasury().space(t);
    }

    private static double cents(double v) {
        return Math.floor(v * 100) / 100;
    }

    public Result run(Player p, Account a, Action act, double amount) {
        if (amount == MAX) {
            amount = switch (act) {
                case DEPOSIT -> cents(Math.min(plugin.economy().balance(p), space(p, a)));
                case WITHDRAW -> cents(balance(p, a));
                case CASH -> cents(Math.min(balance(p, a), plugin.configs().main().getDouble("cash.max-amount", 100000)));
            };
            if (amount <= 0) {
                return Result.fail(act == Action.DEPOSIT ? "treasury-menu.nothing-to-deposit" : "treasury-menu.nothing-to-withdraw");
            }
        }
        if (a == Account.PERSONAL) {
            return switch (act) {
                case DEPOSIT -> plugin.bank().deposit(p, amount);
                case WITHDRAW -> plugin.bank().withdraw(p, amount);
                case CASH -> plugin.bank().withdrawCash(p, amount);
            };
        }
        if (!plugin.isEnabled(Feature.TREASURY)) return Result.fail("module-disabled");
        return switch (act) {
            case DEPOSIT -> plugin.treasury().deposit(p, amount);
            case WITHDRAW -> plugin.treasury().withdraw(p, amount);
            case CASH -> plugin.cash().withdrawFromTown(p, amount);
        };
    }
}
