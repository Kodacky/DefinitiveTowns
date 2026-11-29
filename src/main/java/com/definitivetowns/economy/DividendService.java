package com.definitivetowns.economy;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.player.PlayerProfile;
import com.definitivetowns.town.Town;
import com.definitivetowns.util.Result;
import com.definitivetowns.util.Text;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;

/**
 * Daily dividend ("Printing money" upgrade, effect {@code dividend-percent}): every real-life day the town
 * leader earns that percent of the town treasury (newly minted; the treasury is not reduced). It waits until they click [COLLECT] in chat
 * ({@code /dt bank collect}), which moves it to the wallet once: the pending amount is cleared before
 * paying, so it can't be collected twice. Missed days don't stack beyond config.yml dividend.max-stacked-days.
 */
public final class DividendService {
    private final DefinitiveTowns plugin;

    public DividendService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private long periodMillis() {
        return Math.max(1, plugin.configs().main().getLong("dividend.period-hours", 24)) * 3_600_000L;
    }

    /** Checks online players every dividend.check-minutes. */
    public BukkitTask start() {
        long ticks = Math.max(1, plugin.configs().main().getLong("dividend.check-minutes", 10)) * 60L * 20L;
        return Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) accrue(p, false);
        }, ticks, ticks);
    }

    /** Join: accrue what is due and remind the player of anything waiting. */
    public void onJoin(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) accrue(p, true);
        }, 60L);
    }

    /** Adds the dividend for every full period since the last one (capped), then notifies. */
    public void accrue(Player p, boolean remind) {
        PlayerProfile prof = plugin.profiles().get(p);
        if (!plugin.isEnabled(Feature.TOWN_UPGRADES)) {
            if (remind && prof.refundPending() > 0) notifyRefund(p, prof);
            return;
        }
        Town town = plugin.towns().townOf(p.getUniqueId());
        // the leader earns a share of the treasury ("Printing Money"); with "Personal Investment" every
        // member also earns a share of their own savings
        boolean leader = town != null && town.mayor().equals(p.getUniqueId());
        double treasuryPercent = leader ? plugin.townUpgrades().dividendPercent(town) : 0;
        double savingsPercent = town == null ? 0 : plugin.townUpgrades().effect(town, "savings-dividend-percent", 0);
        double percent = treasuryPercent + savingsPercent;
        long now = System.currentTimeMillis();
        boolean added = false;
        if (percent > 0) {
            if (prof.dividendLast() <= 0) {
                prof.setDividendLast(now); // starts counting when the upgrade is first active for this player
                plugin.profiles().save(prof);
            } else {
                long periods = (now - prof.dividendLast()) / periodMillis();
                if (periods > 0) {
                    int maxDays = Math.max(1, plugin.configs().main().getInt("dividend.max-stacked-days", 1));
                    // percent of the town treasury, newly minted (the treasury itself is not reduced)
                    double perDay = Math.floor(plugin.treasury().balance(town) * treasuryPercent) / 100.0
                            + Math.floor(prof.bank() * savingsPercent) / 100.0;
                    double amount = perDay * Math.min(periods, maxDays);
                    prof.setDividendLast(prof.dividendLast() + periods * periodMillis());
                    if (amount > 0) {
                        prof.setDividendPending(prof.dividendPending() + amount);
                        added = true;
                    }
                    plugin.profiles().save(prof);
                }
            }
        }
        if (prof.dividendPending() > 0 && (added || remind)) notify(p, prof.dividendPending());
        if (remind && prof.refundPending() > 0) notifyRefund(p, prof);
    }

    /** "[Banking] There is $x available for you, click [COLLECT] to withdraw." with a clickable [COLLECT]. */
    public void notify(Player p, double amount) {
        sendWithButton(p, plugin.messages().get("dividend.available", "amount", plugin.economy().format(amount)));
    }

    /** Personal account money of a village that was disbanded while the player was away. */
    public void notifyRefund(Player p, PlayerProfile prof) {
        sendWithButton(p, plugin.messages().get("dividend.refund-available", "amount", plugin.economy().format(prof.refundPending()),
                "town", prof.refundTown()));
    }

    private void sendWithButton(Player p, String text) {
        com.definitivetowns.util.ChatButtons.send(p, text, java.util.Map.of("collect",
                new com.definitivetowns.util.ChatButtons.Button(plugin.messages().raw("dividend.collect-button"),
                        "/dt bank collect", plugin.messages().raw("dividend.collect-hover"))));
    }

    /** {@code /dt bank collect}: pays the waiting dividend and disband refund into the wallet exactly once. */
    public Result collect(Player p) {
        if (!plugin.economy().available()) return Result.fail("economy-unavailable");
        PlayerProfile prof = plugin.profiles().get(p);
        double dividend = prof.dividendPending();
        double refund = prof.refundPending();
        if (dividend <= 0 && refund <= 0) return Result.fail("dividend.nothing");
        prof.setDividendPending(0); // cleared first: a second click finds nothing
        prof.setRefundPending(0);
        plugin.profiles().save(prof);
        if (!plugin.economy().deposit(p, dividend + refund)) {
            prof.setDividendPending(dividend);
            prof.setRefundPending(refund);
            plugin.profiles().save(prof);
            return Result.fail("economy-error");
        }
        return Result.ok("dividend.collected", "amount", plugin.economy().format(dividend + refund));
    }
}
