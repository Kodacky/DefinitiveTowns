package com.definitivetowns.claim;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.town.Town;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.InventoryHolder;

import java.util.Objects;
import java.util.UUID;

/** Enforces claim protection. Each check can be disabled under config.yml {@code claims.protect}. */
public final class ClaimProtectionListener implements Listener {
    private final DefinitiveTowns plugin;

    public ClaimProtectionListener(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private ClaimManager claims() {
        return plugin.claims();
    }

    private boolean protects(String what) {
        return plugin.configs().main().getBoolean("claims.protect." + what, true);
    }

    private void deny(Player p) {
        plugin.messages().send(p, "claim.protected");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (protects("break") && !claims().canBuild(e.getPlayer(), e.getBlock().getLocation())) {
            e.setCancelled(true);
            deny(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (protects("place") && !claims().canBuild(e.getPlayer(), e.getBlock().getLocation())) {
            e.setCancelled(true);
            deny(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        if (protects("place") && !claims().canBuild(e.getPlayer(), e.getBlockClicked().getRelative(e.getBlockFace()).getLocation())) {
            e.setCancelled(true);
            deny(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (protects("break") && !claims().canBuild(e.getPlayer(), e.getBlockClicked().getLocation())) {
            e.setCancelled(true);
            deny(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null) return;
        Player p = e.getPlayer();
        if (e.getAction() == Action.PHYSICAL) {
            if (protects("interact") && !claims().canInteract(p, b.getLocation())) e.setCancelled(true);
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (b.getState() instanceof InventoryHolder) {
            if (protects("containers") && !claims().canOpenContainers(p, b.getLocation())) {
                e.setCancelled(true);
                deny(p);
            }
        } else if (b.getType().isInteractable() && !p.isSneaking()) {
            if (protects("interact") && !claims().canInteract(p, b.getLocation())) {
                e.setCancelled(true);
                deny(p);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent e) {
        if (plugin.npcs().isNpc(e.getRightClicked())) return;
        if (protects("entities") && !claims().canInteract(e.getPlayer(), e.getRightClicked().getLocation())) {
            e.setCancelled(true);
            deny(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        Player attacker = attacker(e.getDamager());
        if (attacker == null) return;
        Entity victim = e.getEntity();
        if (victim instanceof Player hurt && !hurt.equals(attacker)) {
            // towns at peace can't hurt each other's people (diplomacy)
            var a = plugin.towns().townOf(attacker.getUniqueId());
            var b = plugin.towns().townOf(hurt.getUniqueId());
            if (a != null && b != null && plugin.diplomacy().relation(a, b) == com.definitivetowns.town.DiplomacyService.Relation.PEACE) {
                e.setCancelled(true);
                plugin.messages().send(attacker, "diplomacy.peace-no-pvp", "town", b.name());
                return;
            }
        }
        Claim claim = claims().at(victim.getLocation());
        if (claim == null) return;
        if (victim instanceof Player) {
            if (!claim.flag(ClaimFlag.PVP) && protects("pvp")) {
                e.setCancelled(true);
                plugin.messages().send(attacker, "claim.pvp-disabled");
            }
            return;
        }
        if (victim instanceof Enemy) return; // hostile mobs can always be fought
        if (protects("entities") && !claims().canBuild(attacker, victim.getLocation())) {
            e.setCancelled(true);
            deny(attacker);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent e) {
        Player p = attacker(e.getRemover());
        if (p != null && protects("entities") && !claims().canBuild(p, e.getEntity().getLocation())) {
            e.setCancelled(true);
            deny(p);
        }
    }

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) return p;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::explosionProtected);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(this::explosionProtected);
    }

    private boolean explosionProtected(Block b) {
        Claim c = claims().at(b.getLocation());
        return c != null && !c.flag(ClaimFlag.EXPLOSIONS);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) {
        if (e.getSource().getType().name().contains("FIRE") && fireProtected(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (fireProtected(e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        if (e.getCause() == BlockIgniteEvent.IgniteCause.FLINT_AND_STEEL && e.getPlayer() != null) {
            if (!claims().canBuild(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
            return;
        }
        if (fireProtected(e.getBlock().getLocation())) e.setCancelled(true);
    }

    private boolean fireProtected(Location loc) {
        Claim c = claims().at(loc);
        return c != null && !c.flag(ClaimFlag.FIRE_SPREAD);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!(e.getEntity() instanceof Enemy)) return;
        CreatureSpawnEvent.SpawnReason r = e.getSpawnReason();
        if (r != CreatureSpawnEvent.SpawnReason.NATURAL && r != CreatureSpawnEvent.SpawnReason.REINFORCEMENTS
                && r != CreatureSpawnEvent.SpawnReason.PATROL && r != CreatureSpawnEvent.SpawnReason.VILLAGE_INVASION) return;
        Claim c = claims().at(e.getLocation());
        if (c != null && !c.flag(ClaimFlag.MOB_SPAWNING)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location to = e.getTo();
        if (to == null) return;
        Location from = e.getFrom();
        if ((from.getBlockX() >> 4) == (to.getBlockX() >> 4) && (from.getBlockZ() >> 4) == (to.getBlockZ() >> 4)
                && Objects.equals(from.getWorld(), to.getWorld())) return;
        YamlConfiguration cfg = plugin.configs().main();
        if (!cfg.getBoolean("claims.notify-on-enter", true)) return;
        Claim a = claims().at(from);
        Claim b = claims().at(to);
        UUID ownerA = a == null ? null : a.owner();
        UUID ownerB = b == null ? null : b.owner();
        if (Objects.equals(ownerA, ownerB)) return;
        if (b == null) {
            plugin.messages().send(e.getPlayer(), "claim.enter-wilderness");
        } else {
            Town town = plugin.towns().byId(b.townId());
            plugin.messages().send(e.getPlayer(), "claim.enter-claim",
                    "owner", String.valueOf(Bukkit.getOfflinePlayer(b.owner()).getName()),
                    "town", town == null ? "-" : town.name());
        }
    }
}
