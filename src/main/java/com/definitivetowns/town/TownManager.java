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
                    ConfigurationSection joined = s.getConfigurationSection("joined");
                    for (String m : members.getKeys(false)) {
                        // members from before the land rule get a fresh deadline from now
                        t.setJoinedAt(UUID.fromString(m), joined != null ? joined.getLong(m, System.currentTimeMillis()) : System.currentTimeMillis());
                        TownRole role = TownRole.valueOf(members.getString(m, "RESIDENT"));
                        if (role != TownRole.MAYOR) t.putMember(UUID.fromString(m), role);
                    }
                }
                ConfigurationSection ups = s.getConfigurationSection("upgrades");
                if (ups != null) for (String u : ups.getKeys(false)) t.setUpgradeLevel(u, ups.getInt(u));
                plugin.townNpcs().migrateTiers(t);
                t.setTier(s.getInt("tier", 1));
                ConfigurationSection td = s.getConfigurationSection("tier-delivered");
                if (td != null) for (String m : td.getKeys(false)) t.addTierDelivered(m, td.getInt(m));
                ConfigurationSection funds = s.getConfigurationSection("law-funds");
                if (funds != null) {
                    for (String law : funds.getKeys(false)) {
                        for (Map.Entry<String, Object> e : funds.getConfigurationSection(law).getValues(false).entrySet()) {
                            t.lawFunds().computeIfAbsent(law, k -> new HashMap<>()).put(UUID.fromString(e.getKey()), ((Number) e.getValue()).doubleValue());
                        }
                    }
                }
                if (s.isConfigurationSection("core")) {
                    t.setCore(s.getString("core.npc"), s.getString("core.world"), s.getInt("core.x"), s.getInt("core.z"));
                }
                index(t);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Skipping corrupt town entry " + key + ": " + e.getMessage());
                file.entrySkipped();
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
            for (Map.Entry<UUID, TownRole> e : t.roles().entrySet()) {
                cfg.set(p + "members." + e.getKey(), e.getValue().name());
                cfg.set(p + "joined." + e.getKey(), t.joinedAt(e.getKey()));
            }
            for (Map.Entry<String, Integer> e : t.upgrades().entrySet()) cfg.set(p + "upgrades." + e.getKey(), e.getValue());
            cfg.set(p + "tier", t.tier());
            for (Map.Entry<String, Integer> e : t.tierDeliveredMap().entrySet()) cfg.set(p + "tier-delivered." + e.getKey(), e.getValue());
            t.lawFunds().forEach((law, paid) -> paid.forEach((id, v) -> cfg.set(p + "law-funds." + law + "." + id, v)));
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

    /** The town whose Mayor NPC has this id, or null. */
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

    /** The leader plus the tier's member slots (a Village: the leader alone). */
    public int memberLimit(Town town) {
        return 1 + plugin.tiers().of(town).memberSlots();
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
        town.setJoinedAt(player.getUniqueId(), System.currentTimeMillis());
        index(town);
        plugin.treasury().onTownCreated(town);
        save(true);
        return Result.ok("town.created", "town", name, "cost", plugin.economy().format(cost));
    }

    /** The leader renames the village (same rules as a new name). */
    public Result rename(Player player, String newName) {
        Town town = townOf(player.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        if (town.role(player.getUniqueId()) != TownRole.MAYOR) return Result.fail("town.mayor-only");
        String name = newName.trim();
        if (name.equalsIgnoreCase(town.name()) && !name.equals(town.name())) {
            // only the letter case changes: allowed even though the name is "taken" by this town
            byName.remove(town.name().toLowerCase(Locale.ROOT));
        } else {
            Result bad = checkName(name);
            if (bad != null) return bad;
            for (FoundingProject fp : plugin.founding().all()) {
                if (fp.townName().equalsIgnoreCase(name)) return Result.fail("town.name-taken", "town", name);
            }
            byName.remove(town.name().toLowerCase(Locale.ROOT));
        }
        String old = town.name();
        town.setName(name);
        byName.put(name.toLowerCase(Locale.ROOT), town.id());
        save(true);
        plugin.journeyMap().markDirty();
        broadcast(town, "town.renamed-broadcast", "old", old, "town", name, "player", player.getName());
        return Result.ok("town.renamed", "old", old, "town", name);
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
        Map<UUID, Double> votes = plugin.laws().takeFunds(town);
        refundPersonalAccounts(town, votes);
        plugin.laws().refund(town, votes); // paid by players who have left since
        plugin.plots().removeTown(town.id());
        plugin.diplomacy().removeTown(town.id());
        plugin.townNpcs().removeTown(town);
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

    /**
     * The village's vaults close: every member's personal account is paid into their wallet. Online
     * members get it at once; offline members get a [COLLECT] message in chat when they next join.
     * Their share of {@code votes} (money given to an undecided community vote) is paid with it and taken out of the map.
     */
    private void refundPersonalAccounts(Town town, Map<UUID, Double> votes) {
        for (UUID m : town.members()) {
            com.definitivetowns.player.PlayerProfile prof;
            try {
                prof = plugin.profiles().get(m);
            } catch (com.definitivetowns.storage.UnreadableDataException e) {
                plugin.getLogger().severe("No refund for a member of " + town.name() + ", the savings stay in their file: " + e.getMessage());
                continue;
            }
            double amount = prof.bank() + votes.getOrDefault(m, 0.0);
            votes.remove(m);
            if (amount <= 0) continue;
            prof.setBank(0);
            Player online = Bukkit.getPlayer(m);
            if (online != null && plugin.economy().available() && plugin.economy().deposit(online, amount)) {
                plugin.messages().send(online, "bank.disband-refunded", "town", town.name(),
                        "amount", plugin.economy().format(amount));
            } else {
                prof.setRefundPending(prof.refundPending() + amount);
                prof.setRefundTown(town.name());
            }
            plugin.profiles().save(prof);
        }
    }

    public Result invite(Player inviter, Player target) {
        Town town = townOf(inviter.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        if (!town.role(inviter.getUniqueId()).canManage()) return Result.fail("town.no-permission");
        if (townOf(target.getUniqueId()) != null) return Result.fail("town.target-in-town", "player", target.getName());
        if (town.members().size() >= memberLimit(town)) return Result.fail("town.member-limit", "limit", memberLimit(town));
        long ttl = plugin.configs().main().getLong("towns.invite-expire-seconds", 120) * 1000L;
        invites.put(target.getUniqueId(), new Invite(town.id(), System.currentTimeMillis() + ttl));
        com.definitivetowns.util.ChatButtons.send(target,
                plugin.messages().get("town.invite-message", "town", town.name(), "player", inviter.getName()),
                java.util.Map.of(
                        "accept", new com.definitivetowns.util.ChatButtons.Button(plugin.messages().raw("town.invite-accept"),
                                "/dt town join " + town.name(), plugin.messages().raw("town.invite-accept-hover").replace("%town%", town.name())),
                        "decline", new com.definitivetowns.util.ChatButtons.Button(plugin.messages().raw("town.invite-decline"),
                                "/dt town decline " + town.name(), plugin.messages().raw("town.invite-decline-hover").replace("%town%", town.name()))));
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
        town.setJoinedAt(player.getUniqueId(), System.currentTimeMillis());
        playerTown.put(player.getUniqueId(), town.id());
        save(true);
        plugin.journeyMap().markDirty();
        broadcast(town, "town.member-joined", "player", player.getName());
        plugin.fleaMarket().matchWaiting(); // their market orders now meet the town's
        if (plugin.plots().needsLand(player.getUniqueId(), town)) {
            plugin.messages().send(player, "plot.deadline-joined", "town", town.name(),
                    "days", plugin.configs().main().getLong("towns.land-deadline-days", 7));
        }
        return Result.ok("town.joined", "town", town.name());
    }

    /** [Decline] on an invitation: forgets it and tells the inviting village. */
    public Result decline(Player player, String townName) {
        Town town = byName(townName);
        Invite inv = invites.get(player.getUniqueId());
        if (town == null || inv == null || !inv.townId().equals(town.id())) return Result.fail("town.no-invite", "town", townName);
        invites.remove(player.getUniqueId());
        for (UUID m : town.members()) {
            Player online = Bukkit.getPlayer(m);
            if (online != null && town.role(m).canManage()) {
                plugin.messages().send(online, "town.invite-declined-notice", "player", player.getName());
            }
        }
        return Result.ok("town.invite-declined", "town", town.name());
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
        // at most towns.max-managers people: the leader + managers (a new leader turns the old one into a manager)
        int max = plugin.configs().main().getInt("towns.max-managers", 3);
        boolean targetManages = town.role(target.getUniqueId()).canManage();
        if (role.canManage() && !targetManages && managers(town) + 1 > max) {
            return Result.fail("town.manager-limit", "max", max);
        }
        town.putMember(target.getUniqueId(), role);
        // managers need no land, residents do: whoever becomes one again gets the full time to buy a plot
        if (targetManages && !role.canManage()) town.setJoinedAt(target.getUniqueId(), System.currentTimeMillis());
        save(true);
        if (role == TownRole.MAYOR) plugin.npcs().refresh(town.managerNpc());
        if (target.getPlayer() != null) plugin.messages().send(target.getPlayer(), "town.role-changed-you", "town", town.name(), "role", roleName(role));
        return Result.ok("town.role-changed", "player", String.valueOf(target.getName()), "role", roleName(role));
    }

    /** What a role is called (messages.yml town.role-names). */
    public String roleName(TownRole role) {
        return plugin.messages().get("town.role-names." + role.name().toLowerCase(java.util.Locale.ROOT));
    }

    /** Leader + managers. */
    public int managers(Town town) {
        int n = 0;
        for (TownRole r : town.roles().values()) if (r.canManage()) n++;
        return n;
    }

    /** A resident who did not buy land in time is removed (towns.land-deadline-days). */
    public void removeLandless(Town town, UUID player) {
        String name = String.valueOf(Bukkit.getOfflinePlayer(player).getName());
        removeMember(town, player);
        broadcast(town, "plot.removed-landless-broadcast", "player", name);
        Player online = Bukkit.getPlayer(player);
        if (online != null) plugin.messages().send(online, "plot.removed-landless", "town", town.name());
    }

    private void removeMember(Town town, UUID player) {
        plugin.plots().release(player, town);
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
