package com.definitivetowns.economy;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Player money through Vault. Resolved lazily, because economy providers (EssentialsX, CMI, ...)
 * may register after this plugin enables.
 */
public final class EconomyHook {
    private final DefinitiveTowns plugin;
    private VaultEconomy vault;

    public EconomyHook(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private VaultEconomy vault() {
        if (vault == null && Bukkit.getPluginManager().getPlugin("Vault") != null) {
            vault = VaultEconomy.tryCreate();
        }
        return vault;
    }

    public boolean available() {
        return vault() != null;
    }

    /** Called one tick after startup, when every plugin has enabled. */
    public void checkOnStartup() {
        if (available()) {
            plugin.getLogger().info("Hooked into Vault economy: " + vault.providerName());
            return;
        }
        if (plugin.configs().main().getBoolean("economy.require-vault", true)) {
            plugin.getLogger().severe("Vault or an economy provider (e.g. EssentialsX) is missing! "
                    + "Treasury, cash, market and paid actions will not work until one is installed.");
        } else {
            plugin.getLogger().warning("No Vault economy found; economy features are disabled.");
        }
    }

    public double balance(OfflinePlayer p) {
        return available() ? vault.balance(p) : 0;
    }

    public boolean has(OfflinePlayer p, double amount) {
        return amount <= 0 || (available() && vault.has(p, amount));
    }

    public boolean withdraw(OfflinePlayer p, double amount) {
        if (amount <= 0) return true;
        return available() && vault.withdraw(p, amount);
    }

    public boolean deposit(OfflinePlayer p, double amount) {
        if (amount <= 0) return true;
        return available() && vault.deposit(p, amount);
    }

    public boolean hasBankSupport() {
        return available() && vault.hasBankSupport();
    }

    public boolean createBank(String name, OfflinePlayer owner) {
        return hasBankSupport() && vault.createBank(name, owner);
    }

    public double bankBalance(String name) {
        return hasBankSupport() ? vault.bankBalance(name) : 0;
    }

    public boolean bankDeposit(String name, double amount) {
        return hasBankSupport() && vault.bankDeposit(name, amount);
    }

    public boolean bankWithdraw(String name, double amount) {
        return hasBankSupport() && vault.bankWithdraw(name, amount);
    }

    public void deleteBank(String name) {
        if (hasBankSupport()) vault.deleteBank(name);
    }

    public String format(double amount) {
        String pattern = plugin.configs().main().getString("economy.currency-format", "#,##0.00");
        String symbol = plugin.configs().main().getString("economy.currency-symbol", "$");
        DecimalFormat df = new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(Locale.ROOT));
        return symbol + df.format(amount);
    }
}
