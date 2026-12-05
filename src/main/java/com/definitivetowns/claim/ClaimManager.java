package com.definitivetowns.claim;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.api.event.ClaimCreateEvent;
import com.definitivetowns.storage.YamlFile;
import com.definitivetowns.town.Town;
import com.definitivetowns.town.TownRole;
import com.definitivetowns.util.Result;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ClaimManager {
    private final DefinitiveTowns plugin;
    private final Map<ChunkPos, Claim> claims = new HashMap<>();
    private YamlFile file;

    public ClaimManager(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ persistence

    public void load() {
        file = plugin.storage().file("claims.yml");
        claims.clear();
        for (Map<?, ?> m : file.cfg().getMapList("claims")) {
            try {
                ChunkPos pos = new ChunkPos(String.valueOf(m.get("world")), ((Number) m.get("x")).intValue(), ((Number) m.get("z")).intValue());
                UUID owner = UUID.fromString(String.valueOf(m.get("owner")));
                Object town = m.get("town");
                UUID townId = town == null || String.valueOf(town).isEmpty() ? null : UUID.fromString(String.valueOf(town));
                long created = m.get("created") instanceof Number n ? n.longValue() : System.currentTimeMillis();
                Map<ClaimFlag, Boolean> flags = defaultFlags();
                if (m.get("flags") instanceof Map<?, ?> fm) {
                    for (Map.Entry<?, ?> e : fm.entrySet()) {
                        ClaimFlag f = ClaimFlag.parse(String.valueOf(e.getKey()));
                        if (f != null) flags.put(f, Boolean.parseBoolean(String.valueOf(e.getValue())));
                    }
                }
                boolean townLand = Boolean.parseBoolean(String.valueOf(m.get("town-land")));
                Claim c = new Claim(pos, owner, townId, created, flags, townLand);
                if (m.get("trusted") instanceof List<?> tl) for (Object o : tl) c.trusted().add(UUID.fromString(String.valueOf(o)));
                claims.put(pos, c);
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Skipping corrupt claim entry: " + e.getMessage());
            }
        }
        plugin.getLogger().info("Loaded " + claims.size() + " claims.");
    }

    public void save(boolean async) {
        if (file == null) return;
        YamlConfiguration cfg = file.clear();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Claim c : claims.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("world", c.pos().world());
            m.put("x", c.pos().x());
            m.put("z", c.pos().z());
            m.put("owner", c.owner().toString());
            m.put("town", c.townId() == null ? "" : c.townId().toString());
            m.put("created", c.createdAt());
            if (c.townLand()) m.put("town-land", true);
            Map<String, Object> flags = new LinkedHashMap<>();
            for (Map.Entry<ClaimFlag, Boolean> e : c.flags().entrySet()) flags.put(e.getKey().configKey(), e.getValue());
            m.put("flags", flags);
            m.put("trusted", c.trusted().stream().map(UUID::toString).toList());
            list.add(m);
        }
        cfg.set("claims", list);
        file.save(async);
    }

    public Map<ClaimFlag, Boolean> defaultFlags() {
        Map<ClaimFlag, Boolean> flags = new EnumMap<>(ClaimFlag.class);
        ConfigurationSection s = plugin.configs().main().getConfigurationSection("claims.default-flags");
        for (ClaimFlag f : ClaimFlag.values()) {
            flags.put(f, s != null && s.getBoolean(f.configKey(), f == ClaimFlag.MOB_SPAWNING));
        }
        return flags;
    }

    // ------------------------------------------------------------------ lookups

    public Claim at(Location loc) {
        return loc.getWorld() == null ? null : claims.get(ChunkPos.of(loc));
    }

    public Claim at(ChunkPos pos) {
        return claims.get(pos);
    }

    public Collection<Claim> all() {
        return Collections.unmodifiableCollection(claims.values());
    }

    public List<Claim> claimsOf(UUID owner) {
        List<Claim> out = new ArrayList<>();
        for (Claim c : claims.values()) if (c.owner().equals(owner)) out.add(c);
        return out;
    }

    /** Personal claims only (town land does not count towards the personal limit). */
    public List<Claim> personalClaimsOf(UUID owner) {
        List<Claim> out = new ArrayList<>();
        for (Claim c : claims.values()) if (!c.townLand() && c.owner().equals(owner)) out.add(c);
        return out;
    }

    public List<Claim> claimsOfTown(UUID townId) {
        List<Claim> out = new ArrayList<>();
        for (Claim c : claims.values()) if (townId.equals(c.townId())) out.add(c);
        return out;
    }

    /** Personal claim limit (config.yml claims.base-personal-claims). */
    public int limit(UUID player) {
        return plugin.configs().main().getInt("claims.base-personal-claims", 4);
    }

    // ------------------------------------------------------------------ actions

    public Result claim(Player player) {
        if (!plugin.isEnabled(Feature.CLAIMS)) return Result.fail("module-disabled");
        var cfg = plugin.configs().main();
        Location loc = player.getLocation();
        ChunkPos pos = ChunkPos.of(loc);
        if (cfg.getStringList("claims.worlds-blacklist").contains(pos.world())) return Result.fail("claim.world-disabled");
        if (claims.containsKey(pos)) return Result.fail("claim.already-claimed");
        Town town = plugin.towns().townOf(player.getUniqueId());
        if (town == null && cfg.getBoolean("claims.require-town", true)) return Result.fail("town.not-in-town");

        int used = personalClaimsOf(player.getUniqueId()).size();
        int limit = limit(player.getUniqueId());
        if (used >= limit) return Result.fail("claim.limit-reached", "limit", limit);

        int buffer = cfg.getInt("claims.min-distance-from-other-towns-chunks", 2);
        for (int dx = -buffer; dx <= buffer; dx++) {
            for (int dz = -buffer; dz <= buffer; dz++) {
                Claim near = claims.get(pos.offset(dx, dz));
                if (near == null) continue;
                boolean sameTown = town != null && town.id().equals(near.townId());
                boolean sameOwner = near.owner().equals(player.getUniqueId());
                if (!sameTown && !sameOwner) return Result.fail("claim.too-close");
            }
        }
        if (town != null && cfg.getBoolean("claims.require-adjacent-to-town", false) && !claimsOfTown(town.id()).isEmpty()) {
            boolean adjacent = false;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Claim n = claims.get(pos.offset(d[0], d[1]));
                if (n != null && town.id().equals(n.townId())) adjacent = true;
            }
            if (!adjacent) return Result.fail("claim.not-adjacent");
        }

        double cost = cfg.getDouble("claims.claim-cost", 0) * (1 + used * cfg.getDouble("claims.cost-increase-per-claim", 0));
        if (cost > 0) {
            if (!plugin.economy().available()) return Result.fail("economy-unavailable");
            if (!plugin.economy().has(player, cost)) return Result.fail("not-enough-money", "amount", plugin.economy().format(cost));
        }
        ClaimCreateEvent event = new ClaimCreateEvent(player, pos, town);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return Result.fail("action-cancelled");
        if (cost > 0 && !plugin.economy().withdraw(player, cost)) return Result.fail("economy-error");

        Claim claim = new Claim(pos, player.getUniqueId(), town == null ? null : town.id(), System.currentTimeMillis(), defaultFlags());
        claims.put(pos, claim);
        save(true);
        plugin.journeyMap().markDirty();
        return Result.ok("claim.success", "x", pos.x(), "z", pos.z(), "used", used + 1, "limit", limit,
                "cost", plugin.economy().format(cost));
    }

    public Result unclaim(Player player, Claim claim) {
        if (claim == null) return Result.fail("claim.not-claimed");
        if (!canManage(player, claim)) return Result.fail("claim.not-owner");
        if (claim.townLand()) return Result.fail("claim.town-land"); // town land goes only with the town
        remove(claim);
        double refund = plugin.configs().main().getDouble("claims.claim-cost", 0)
                * plugin.configs().main().getDouble("claims.unclaim-refund-percent", 50) / 100.0;
        if (refund > 0 && claim.owner().equals(player.getUniqueId())) plugin.economy().deposit(player, refund);
        return Result.ok("claim.removed", "refund", plugin.economy().format(Math.max(0, refund)));
    }

    // ------------------------------------------------------------------ town land

    /**
     * Can a town core of (2 * radius + 1)^2 chunks be placed around the given chunk? Chunks owned by
     * {@code owner} or {@code townId} are ignored when checking the distance to other land.
     */
    public Result checkTownArea(String world, int cx, int cz, int radius, UUID owner, UUID townId) {
        return checkTownSquare(world, cx, cz, -radius, radius, owner, townId);
    }

    /** Like {@link #checkTownArea} for the square from {@code lo} to {@code hi} chunks around the centre (10x10: -4..5). */
    public Result checkTownSquare(String world, int cx, int cz, int lo, int hi, UUID owner, UUID townId) {
        var cfg = plugin.configs().main();
        if (cfg.getStringList("claims.worlds-blacklist").contains(world)) return Result.fail("claim.world-disabled");
        int buffer = cfg.getInt("claims.min-distance-from-other-towns-chunks", 2);
        ChunkPos center = new ChunkPos(world, cx, cz);
        for (int dx = lo; dx <= hi; dx++) {
            for (int dz = lo; dz <= hi; dz++) {
                Claim c = claims.get(center.offset(dx, dz));
                if (c != null && (townId == null || !townId.equals(c.townId()))) return Result.fail("founding.area-claimed");
            }
        }
        for (int dx = lo - buffer; dx <= hi + buffer; dx++) {
            for (int dz = lo - buffer; dz <= hi + buffer; dz++) {
                Claim c = claims.get(center.offset(dx, dz));
                if (c == null) continue;
                boolean own = c.owner().equals(owner) || (townId != null && townId.equals(c.townId()));
                if (!own) return Result.fail("claim.too-close");
            }
        }
        return Result.ok("founding.area-free");
    }

    /** Claims the town core around a chunk. Returns how many chunks were claimed. */
    public int claimTownLand(Town town, String world, int cx, int cz, int radius) {
        return claimTownSquare(town, world, cx, cz, -radius, radius);
    }

    /** Claims the square from {@code lo} to {@code hi} chunks around the centre. Returns how many chunks were claimed. */
    public int claimTownSquare(Town town, String world, int cx, int cz, int lo, int hi) {
        ChunkPos center = new ChunkPos(world, cx, cz);
        int added = 0;
        long now = System.currentTimeMillis();
        // new town land copies the town's current settings (flags of existing town land)
        Map<ClaimFlag, Boolean> flags = defaultFlags();
        for (Claim c : claimsOfTown(town.id())) {
            if (c.townLand()) {
                flags = new EnumMap<>(c.flags());
                break;
            }
        }
        for (int dx = lo; dx <= hi; dx++) {
            for (int dz = lo; dz <= hi; dz++) {
                ChunkPos pos = center.offset(dx, dz);
                if (claims.containsKey(pos)) continue;
                claims.put(pos, new Claim(pos, town.mayor(), town.id(), now, flags, true));
                added++;
            }
        }
        save(true);
        plugin.journeyMap().markDirty();
        return added;
    }

    /** Town setting: a flag applied to every town-land chunk of the town. */
    public Result setTownFlag(Player player, Town town, ClaimFlag flag, boolean value) {
        TownRole role = town.role(player.getUniqueId());
        if (!bypass(player) && (role == null || !role.canManage())) return Result.fail("town.no-permission");
        if (plugin.configs().main().getStringList("claims.locked-flags").contains(flag.configKey())) {
            return Result.fail("claim.flag-locked", "flag", flag.configKey());
        }
        for (Claim c : claimsOfTown(town.id())) if (c.townLand()) c.setFlag(flag, value);
        save(true);
        return Result.ok("claim.flag-set", "flag", flag.configKey(), "value", value);
    }

    /** Current value of a town setting (from the first town-land chunk, else the default). */
    public boolean townFlag(Town town, ClaimFlag flag) {
        for (Claim c : claimsOfTown(town.id())) if (c.townLand()) return c.flag(flag);
        return defaultFlags().getOrDefault(flag, false);
    }

    /** One bought chunk becomes town land (copies the town's current settings). */
    public void addTownLand(Town town, ChunkPos pos) {
        if (claims.containsKey(pos)) return;
        Map<ClaimFlag, Boolean> flags = defaultFlags();
        for (Claim c : claimsOfTown(town.id())) {
            if (c.townLand()) {
                flags = new EnumMap<>(c.flags());
                break;
            }
        }
        claims.put(pos, new Claim(pos, town.mayor(), town.id(), System.currentTimeMillis(), flags, true));
        save(true);
        plugin.journeyMap().markDirty();
    }

    public void remove(Claim claim) {
        claims.remove(claim.pos());
        save(true);
        plugin.journeyMap().markDirty();
    }

    public void removeTownClaims(UUID townId) {
        claims.values().removeIf(c -> townId.equals(c.townId()));
        save(true);
    }

    /** A member left their town: claims are removed when towns are required, otherwise they become townless. */
    public void handleMemberLeft(UUID player, Town town) {
        boolean requireTown = plugin.configs().main().getBoolean("claims.require-town", true);
        for (Claim c : personalClaimsOf(player)) {
            if (!town.id().equals(c.townId())) continue;
            if (requireTown) claims.remove(c.pos());
            else c.setTownId(null);
        }
        save(true);
        plugin.journeyMap().markDirty();
    }

    public Result trust(Player player, Claim claim, OfflinePlayer target, boolean trust) {
        if (claim == null) return Result.fail("claim.not-claimed");
        if (!canManage(player, claim)) return Result.fail("claim.not-owner");
        if (trust) claim.trusted().add(target.getUniqueId());
        else claim.trusted().remove(target.getUniqueId());
        save(true);
        return Result.ok(trust ? "claim.trusted" : "claim.untrusted", "player", String.valueOf(target.getName()));
    }

    public Result setFlag(Player player, Claim claim, ClaimFlag flag, boolean value) {
        if (claim == null) return Result.fail("claim.not-claimed");
        if (!canManage(player, claim)) return Result.fail("claim.not-owner");
        if (plugin.configs().main().getStringList("claims.locked-flags").contains(flag.configKey())) {
            return Result.fail("claim.flag-locked", "flag", flag.configKey());
        }
        claim.setFlag(flag, value);
        save(true);
        return Result.ok("claim.flag-set", "flag", flag.configKey(), "value", value);
    }

    // ------------------------------------------------------------------ permission checks

    public boolean bypass(Player p) {
        return p.hasPermission(plugin.configs().main().getString("claims.admin-bypass-permission", "definitivetowns.admin.bypass"));
    }

    /** Owner, or the mayor/assistant of the claim's town. */
    public boolean canManage(Player p, Claim claim) {
        if (bypass(p)) return true;
        Town town = plugin.towns().byId(claim.townId());
        if (claim.townLand()) {
            TownRole role = town == null ? null : town.role(p.getUniqueId());
            return role != null && role.canManage();
        }
        if (claim.owner().equals(p.getUniqueId())) return true;
        if (town == null) return false;
        TownRole role = town.role(p.getUniqueId());
        return role != null && role.canManage() && plugin.configs().main().getBoolean("claims.town-staff-manage-member-claims", true);
    }

    private boolean memberAccess(Player p, Claim claim) {
        if (bypass(p)) return true;
        var cfg = plugin.configs().main();
        Town town = plugin.towns().byId(claim.townId());
        if (claim.townLand()) {
            // town land follows town roles, not the (mayor) owner stored on the claim
            if (claim.trusted().contains(p.getUniqueId())) return true;
            TownRole role = town == null ? null : town.role(p.getUniqueId());
            var plot = plugin.plots().at(claim.pos());
            if (plot != null && plot.owner() != null) {
                // a resident's plot: only the owner, and the leader / assistants
                return plot.owner().equals(p.getUniqueId()) || (role != null && role.canManage());
            }
            return role != null && cfg.getStringList("claims.town-land.build-roles").contains(role.name());
        }
        if (claim.isTrusted(p.getUniqueId())) return true;
        if (town == null || !town.isMember(p.getUniqueId())) return false;
        if (town.role(p.getUniqueId()) == TownRole.MAYOR && cfg.getBoolean("claims.mayor-can-build-in-member-claims", true)) return true;
        return cfg.getBoolean("claims.town-members-can-build", false);
    }

    public boolean canBuild(Player p, Location loc) {
        Claim c = at(loc);
        return c == null || memberAccess(p, c) || c.flag(ClaimFlag.PUBLIC_BUILD);
    }

    public boolean canOpenContainers(Player p, Location loc) {
        Claim c = at(loc);
        return c == null || memberAccess(p, c) || c.flag(ClaimFlag.PUBLIC_CONTAINERS);
    }

    public boolean canInteract(Player p, Location loc) {
        Claim c = at(loc);
        return c == null || memberAccess(p, c) || c.flag(ClaimFlag.PUBLIC_INTERACT);
    }
}
