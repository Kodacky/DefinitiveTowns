package com.definitivetowns.economy;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

/**
 * The only class that touches Vault classes directly. It is created only when the Vault
 * plugin is installed, so the plugin still loads (with economy disabled) without Vault.
 */
final class VaultEconomy {
    private final Economy economy;

    private VaultEconomy(Economy economy) {
        this.economy = economy;
    }

    static VaultEconomy tryCreate() {
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (rsp == null || rsp.getProvider() == null) return null;
        return new VaultEconomy(rsp.getProvider());
    }

    String providerName() {
        return economy.getName();
    }

    double balance(OfflinePlayer p) {
        return economy.getBalance(p);
    }

    boolean has(OfflinePlayer p, double amount) {
        return economy.has(p, amount);
    }

    boolean withdraw(OfflinePlayer p, double amount) {
        return economy.withdrawPlayer(p, amount).transactionSuccess();
    }

    boolean deposit(OfflinePlayer p, double amount) {
        return economy.depositPlayer(p, amount).transactionSuccess();
    }

    boolean hasBankSupport() {
        return economy.hasBankSupport();
    }

    boolean createBank(String name, OfflinePlayer owner) {
        if (economy.getBanks() != null && economy.getBanks().contains(name)) return true;
        return economy.createBank(name, owner).transactionSuccess();
    }

    double bankBalance(String name) {
        EconomyResponse r = economy.bankBalance(name);
        return r.transactionSuccess() ? r.balance : 0;
    }

    boolean bankDeposit(String name, double amount) {
        return economy.bankDeposit(name, amount).transactionSuccess();
    }

    boolean bankWithdraw(String name, double amount) {
        return economy.bankWithdraw(name, amount).transactionSuccess();
    }

    void deleteBank(String name) {
        economy.deleteBank(name);
    }
}
