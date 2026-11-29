package com.definitivetowns.economy;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Cash bills: right-clicking with one in the main hand puts its value into the wallet.
 * Death penalty: dying loses a share of the wallet (config.yml {@code death-penalty}); money in the
 * personal account or treasury is safe.
 */
public final class MoneyListener implements Listener {
    private final DefinitiveTowns plugin;

    public MoneyListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onUseCash(PlayerInteractEvent e) {
        if (!plugin.isEnabled(Feature.CASH) || e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!plugin.cash().isCash(e.getItem())) return;
        e.setCancelled(true);
        plugin.cash().deposit(e.getPlayer()).send(e.getPlayer());
    }

    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) {
        plugin.dividends().onJoin(e.getPlayer());
        com.definitivetowns.town.Town town = plugin.towns().townOf(e.getPlayer().getUniqueId());
        if (town != null) {
            long days = plugin.plots().daysLeft(e.getPlayer().getUniqueId(), town);
            if (days >= 0) {
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    if (e.getPlayer().isOnline()) plugin.messages().send(e.getPlayer(), "plot.deadline-reminder", "days", days, "town", town.name());
                }, 80L);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        if (!plugin.isEnabled(Feature.DEATH_PENALTY) || !plugin.economy().available()) return;
        Player p = e.getEntity();
        var cfg = plugin.configs().main();
        if (p.hasPermission(cfg.getString("death-penalty.bypass-permission", "definitivetowns.deathpenalty.bypass"))) return;
        double percent = Math.max(0, Math.min(100, cfg.getDouble("death-penalty.wallet-percent", 50)));
        double loss = Math.floor(plugin.economy().balance(p) * percent) / 100.0;
        if (loss <= 0 || !plugin.economy().withdraw(p, loss)) return;
        plugin.messages().send(p, "death-penalty.lost", "amount", plugin.economy().format(loss), "percent", Math.round(percent),
                "balance", plugin.economy().format(plugin.economy().balance(p)));
    }
}
