package com.definitivetowns.combat;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.persistence.PersistentDataType;

/** Keeps track of what {@link DamageService} needs: attack charge restarts and which weapon fired an arrow. */
public final class DamageListener implements Listener {
    private final DefinitiveTowns plugin;

    public DamageListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent e) {
        plugin.damage().resetCharge(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        plugin.damage().resetCharge(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.damage().forget(e.getPlayer().getUniqueId());
    }

    /** Remembers the weapon and the power of a player's shot (full draw = 1). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player) || e.getBow() == null) return;
        String weapon = e.getBow().getType().name();
        double power = weapon.equals("CROSSBOW") ? 1 : Math.min(1, e.getProjectile().getVelocity().length() / 3.0);
        var pdc = e.getProjectile().getPersistentDataContainer();
        pdc.set(plugin.damage().shotWeapon, PersistentDataType.STRING, weapon);
        pdc.set(plugin.damage().shotPower, PersistentDataType.DOUBLE, power);
        pdc.set(plugin.damage().shotRarity, PersistentDataType.DOUBLE, plugin.forge().damageMultiplier(e.getBow()));
    }
}
