package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.api.event.TownCreateEvent;
import com.definitivetowns.api.event.TownDisbandEvent;
import com.definitivetowns.storage.YamlFile;
import com.definitivetowns.util.Result;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class TownManager {
    private final DefinitiveTowns plugin;
    private final Map<UUID, Town> towns = new HashMap<>();
    private final Map<String, UUID> byName = new HashMap<>();
    private final Map<UUID, UUID> playerTown = new HashMap<>();
    private final Map<UUID, Invite> invites = new HashMap<>();
    private YamlFile file;

    private record Invite(UUID townId, long expiresAt) {
    }

    public TownManager(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ persistence

    public void load() {
        file = plugin.storage().file("towns.yml");
        towns.clear();
        byName.clear();
        playerTown.clear();
        ConfigurationSection root = file.cfg().getConfigurationSection("towns");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            try {
                UUID id = UUID.fromString(key);
                UUID mayor = UUID.fromString(s.getString("mayor", ""));
                Town t = new Town(id, s.getString("name", key), mayor, s.getLong("created"));
                t.setLedgerBalance(s.getDouble("balance"));
                ConfigurationSection members = s.getConfigurationSection("members");
                if (members != null) {
                    for (String m : members.getKeys(false)) {
                        TownRole role = TownRole.valueOf(members.getString(m, "RESIDENT"));
                        if (role != TownRole.MAYOR) t.putMember(UUID.fromString(m), role);
                    }
                }
                ConfigurationSection ups = s.getConfigurationSection("upgrades");
                if (ups != null) for (String u : ups.getKeys(false)) t.setUpgradeLevel(u, ups.getInt(u));
                t.setTier(s.getInt("tier", 1));
                ConfigurationSection td = s.getConfigurationSection("tier-delivered");
                if (td != null) for (String m : td.getKeys(false)) t.addTierDelivered(m, td.getInt(m));
                if (s.isConfigurationSection("core")) {
                    t.setCore(s.getString("core.npc"), s.getString("core.world"), s.getInt("core.x"), s.getInt("core.z"));
                }
                index(t);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Skipping corrupt town entry " + key + ": " + e.getMessage());
            }
        }
        plugin.getLogger().info("Loaded " + towns.size() + " towns.");
    }

    public void save(boolean async) {
        if (file == null) return;
        YamlConfiguration cfg = file.clear();
        for (Town t : towns.values()) {
            String p = "towns." + t.id() + ".";
            cfg.set(p + "name", t.name());
            cfg.set(p + "mayor", t.mayor().toString());
            cfg.set(p + "created", t.createdAt());
            cfg.set(p + "balance", t.ledgerBalance());
            for (Map.Entry<UUID, TownRole> e : t.roles().entrySet()) cfg.set(p + "members." + e.getKey(), e.getValue().name());
            for (Map.Entry<String, Integer> e : t.upgrades().entrySet()) cfg.set(p + "upgrades." + e.getKey(), e.getValue());
            cfg.set(p + "tier", t.tier());
            for (Map.Entry<String, Integer> e : t.tierDeliveredMap().entrySet()) cfg.set(p + "tier-delivered." + e.getKey(), e.getValue());
            if (t.centerWorld() != null) {
                cfg.set(p + "core.npc", t.managerNpc());
                cfg.set(p + "core.world", t.centerWorld());
                cfg.set(p + "core.x", t.centerX());
                cfg.set(p + "core.z", t.centerZ());
            }
        }
        file.save(async);
    }

    private void index(Town t) {
        towns.put(t.id(), t);
        byName.put(t.name().toLowerCase(Locale.ROOT), t.id());
        for (UUID m : t.members()) playerTown.put(m, t.id());
    }

    // ------------------------------------------------------------------ lookups

    public Town townOf(UUID player) {
        UUID id = playerTown.get(player);
        return id == null ? null : towns.get(id);
    }

    public Town byName(String name) {
        UUID id = byName.get(name.toLowerCase(Locale.ROOT));
        return id == null ? null : towns.get(id);
    }

    /** The town whose Town Manager NPC has this id, or null. */
    public Town byManagerNpc(String npcId) {
        if (npcId == null) return null;
        for (Town t : towns.values()) if (npcId.equals(t.managerNpc())) return t;
        return null;
    }

    public Town byId(UUID id) {
        return id == null ? null : towns.get(id);
    }

    public Collection<Town> all() {
        return Collections.unmodifiableCollection(towns.values());
    }

    /** The leader plus the tier's member slots plus the "member-limit" upgrade effect. */
    public int memberLimit(Town town) {
        return 1 + plugin.tiers().of(town).memberSlots() + (int) plugin.upgrades().effect(town, "member-limit");
    }

    // ------------------------------------------------------------------ actions

    /** Length / pattern / uniqueness check for a new town name. Returns null when the name is fine. */
    public Result checkName(String name) {
        var cfg = plugin.configs().main();
        int min = cfg.getInt("towns.name-min-length", 3);
        int max = cfg.getInt("towns.name-max-length", 16);
        if (name.length() < min || name.length() > max || !name.matches(cfg.getString("towns.name-pattern", "^[A-Za-z0-9_]+$"))) {
            return Result.fail("town.invalid-name", "min", min, "max", max);
        }
        if (byName(name) != null) return Result.fail("town.name-taken", "town", name);
        return null;
    }

    /** Instant creation (no building materials). Town founding calls this once its materials are delivered. */
    public Result create(Player player, String name) {
        if (!plugin.isEnabled(Feature.TOWNS)) return Result.fail("module-disabled");
        if (townOf(player.getUniqueId()) != null) return Result.fail("town.already-in-town");
        var cfg = plugin.configs().main();
        Result bad = checkName(name);
        if (bad != null) return bad;
        double cost = cfg.getDouble("towns.creation-cost", 0);
        if (cost > 0) {
            if (!plugin.economy().available()) return Result.fail("economy-unavailable");
            if (!plugin.economy().has(player, cost)) return Result.fail("not-enough-money", "amount", plugin.economy().format(cost));
        }
        TownCreateEvent event = new TownCreateEvent(player, name);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return Result.fail("action-cancelled");
        if (cost > 0 && !plugin.economy().withdraw(player, cost)) return Result.fail("economy-error");

        Town town = new Town(UUID.randomUUID(), name, player.getUniqueId(), System.currentTimeMillis());
        index(town);
        plugin.treasury().onTownCreated(town);
        save(true);
        return Result.ok("town.created", "town", name, "cost", plugin.economy().format(cost));
    }

    public Result disband(Player player) {
        Town town = townOf(player.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        if (town.role(player.getUniqueId()) != TownRole.MAYOR) return Result.fail("town.mayor-only");
        disbandTown(town);
        return Result.ok("town.disbanded", "town", town.name());
    }

    /** Removes a town with all its claims. Remaining treasury goes to the mayor if configured. */
    public void disbandTown(Town town) {
        plugin.claims().removeTownClaims(town.id());
        if (town.managerNpc() != null && plugin.configs().main().getBoolean("town-founding.remove-manager-on-disband", true)) {
            plugin.npcs().remove(town.managerNpc());
        }
        plugin.treasury().onTownDisbanded(town);
        towns.remove(town.id());
        byName.remove(town.name().toLowerCase(Locale.ROOT));
        for (UUID m : new ArrayList<>(town.members())) playerTown.remove(m);
        invites.values().removeIf(i -> i.townId().equals(town.id()));
        Bukkit.getPluginManager().callEvent(new TownDisbandEvent(town));
        save(true);
        plugin.journeyMap().markDirty();
    }

    public Result invite(Player inviter, Player target) {
        Town town = townOf(inviter.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        if (!town.role(inviter.getUniqueId()).canManage()) return Result.fail("town.no-permission");
        if (townOf(target.getUniqueId()) != null) return Result.fail("town.target-in-town", "player", target.getName());
        if (town.members().size() >= memberLimit(town)) return Result.fail("town.member-limit", "limit", memberLimit(town));
        long ttl = plugin.configs().main().getLong("towns.invite-expire-seconds", 120) * 1000L;
        invites.put(target.getUniqueId(), new Invite(town.id(), System.currentTimeMillis() + ttl));
        plugin.messages().send(target, "town.invite-received", "town", town.name(), "player", inviter.getName());
        return Result.ok("town.invite-sent", "player", target.getName());
    }

    public Result join(Player player, String townName) {
        if (townOf(player.getUniqueId()) != null) return Result.fail("town.already-in-town");
        Town town = byName(townName);
        if (town == null) return Result.fail("town.not-found", "town", townName);
        Invite inv = invites.get(player.getUniqueId());
        if (inv == null || !inv.townId().equals(town.id()) || inv.expiresAt() < System.currentTimeMillis()) {
            return Result.fail("town.no-invite", "town", town.name());
        }
        if (town.members().size() >= memberLimit(town)) return Result.fail("town.member-limit", "limit", memberLimit(town));
        invites.remove(player.getUniqueId());
        town.putMember(player.getUniqueId(), TownRole.RESIDENT);
        playerTown.put(player.getUniqueId(), town.id());
        save(true);
        plugin.journeyMap().markDirty();
        broadcast(town, "town.member-joined", "player", player.getName());
        return Result.ok("town.joined", "town", town.name());
    }

    public Result leave(Player player) {
        Town town = townOf(player.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        if (town.role(player.getUniqueId()) == TownRole.MAYOR) return Result.fail("town.mayor-cannot-leave");
        removeMember(town, player.getUniqueId());
        broadcast(town, "town.member-left", "player", player.getName());
        return Result.ok("town.left", "town", town.name());
    }

    public Result kick(Player player, OfflinePlayer target) {
        Town town = townOf(player.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        TownRole own = town.role(player.getUniqueId());
        TownRole other = town.role(target.getUniqueId());
        if (other == null) return Result.fail("town.target-not-member", "player", String.valueOf(target.getName()));
        if (!own.canManage() || other.atLeast(own)) return Result.fail("town.no-permission");
        removeMember(town, target.getUniqueId());
        broadcast(town, "town.member-kicked", "player", String.valueOf(target.getName()));
        return Result.ok("town.kicked", "player", String.valueOf(target.getName()));
    }

    public Result setRole(Player player, OfflinePlayer target, TownRole role) {
        Town town = townOf(player.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        if (town.role(player.getUniqueId()) != TownRole.MAYOR) return Result.fail("town.mayor-only");
        if (!town.isMember(target.getUniqueId()) || target.getUniqueId().equals(player.getUniqueId())) {
            return Result.fail("town.target-not-member", "player", String.valueOf(target.getName()));
        }
        town.putMember(target.getUniqueId(), role);
        save(true);
        return Result.ok("town.role-changed", "player", String.valueOf(target.getName()), "role", role.name());
    }

    private void removeMember(Town town, UUID player) {
        town.removeMember(player);
        playerTown.remove(player);
        plugin.claims().handleMemberLeft(player, town);
        save(true);
        plugin.journeyMap().markDirty();
    }

    public void broadcast(Town town, String key, Object... pairs) {
        for (UUID m : town.members()) {
            Player p = Bukkit.getPlayer(m);
            if (p != null) plugin.messages().send(p, key, pairs);
        }
    }
}
