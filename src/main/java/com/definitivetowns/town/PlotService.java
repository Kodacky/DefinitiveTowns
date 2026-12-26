package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.claim.ChunkPos;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.storage.YamlFile;
import com.definitivetowns.util.Result;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Plots: pieces of a settlement's town land that managers sell to residents ({@code /dt plot}).
 * A plot is 1 chunk, or a square of up to {@code max-plot-size} chunks once the "Real Estate" upgrade is
 * owned. Only its owner (and players they trust on the chunk) builds there; managers keep access.
 *
 * <p>Residents (everyone but the leader and assistants) must own a plot within {@code towns.land-deadline-days}
 * of joining, or they are removed from the settlement. Without a plot they can't use the settlement's NPCs.
 * When a resident leaves or is removed, their plots go back to the settlement (not for sale).</p>
 */
public final class PlotService {
    public static final class Plot {
        final String id;
        final UUID townId;
        final List<ChunkPos> chunks;
        double price;
        UUID owner;

        Plot(String id, UUID townId, List<ChunkPos> chunks, double price, UUID owner) {
            this.id = id;
            this.townId = townId;
            this.chunks = chunks;
            this.price = price;
            this.owner = owner;
        }

        public String id() { return id; }
        public UUID townId() { return townId; }
        public List<ChunkPos> chunks() { return chunks; }
        public double price() { return price; }
        public UUID owner() { return owner; }
        public boolean forSale() { return owner == null && price >= 0; }
    }

    private final DefinitiveTowns plugin;
    private final Map<String, Plot> plots = new LinkedHashMap<>();
    private final Map<ChunkPos, Plot> byChunk = new HashMap<>();
    private YamlFile file;

    public PlotService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private ConfigurationSection cfg() {
        return plugin.configs().main();
    }

    // ------------------------------------------------------------------ persistence

    public void load() {
        file = plugin.storage().file("plots.yml");
        plots.clear();
        byChunk.clear();
        ConfigurationSection root = file.cfg().getConfigurationSection("plots");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            try {
                List<ChunkPos> chunks = new ArrayList<>();
                for (String c : s.getStringList("chunks")) {
                    String[] parts = c.split(";");
                    chunks.add(new ChunkPos(parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2])));
                }
                String owner = s.getString("owner", "");
                Plot p = new Plot(id, UUID.fromString(s.getString("town", "")), chunks, s.getDouble("price", -1),
                        owner.isEmpty() ? null : UUID.fromString(owner));
                index(p);
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Skipping corrupt plot " + id + ": " + e.getMessage());
                file.entrySkipped();
            }
        }
    }

    public void save(boolean async) {
        if (file == null) return;
        YamlConfiguration c = file.clear();
        for (Plot p : plots.values()) {
            String k = "plots." + p.id + ".";
            c.set(k + "town", p.townId.toString());
            List<String> chunks = new ArrayList<>();
            for (ChunkPos pos : p.chunks) chunks.add(pos.world() + ";" + pos.x() + ";" + pos.z());
            c.set(k + "chunks", chunks);
            c.set(k + "price", p.price);
            c.set(k + "owner", p.owner == null ? "" : p.owner.toString());
        }
        file.save(async);
    }

    private void index(Plot p) {
        plots.put(p.id, p);
        for (ChunkPos c : p.chunks) byChunk.put(c, p);
    }

    private void unindex(Plot p) {
        plots.remove(p.id);
        for (ChunkPos c : p.chunks) byChunk.remove(c);
    }

    // ------------------------------------------------------------------ lookups

    public Plot at(ChunkPos pos) {
        return byChunk.get(pos);
    }

    /** Does this player own at least one plot in this settlement? */
    public boolean ownsLand(UUID player, Town town) {
        for (Plot p : plots.values()) if (player.equals(p.owner) && town.id().equals(p.townId)) return true;
        return false;
    }

    /** Must this member own land? (Residents yes; the leader and assistants no.) */
    public boolean needsLand(UUID player, Town town) {
        if (!plugin.isEnabled(Feature.PLOTS) || !cfg().getBoolean("towns.land-required", true)) return false;
        TownRole role = town.role(player);
        return role != null && !role.canManage();
    }

    public boolean landless(UUID player, Town town) {
        return needsLand(player, town) && !ownsLand(player, town);
    }

    /** Biggest plot side in chunks: 1, or the "Real Estate" upgrade's max-plot-size. */
    public int maxSize(Town town) {
        return Math.max(1, (int) plugin.tiers().perk(town, "max-plot-size", 1));
    }

    // ------------------------------------------------------------------ managers

    /** {@code /dt plot sell <price> [size]}: the chunk you stand in is the north-west corner of a size x size plot. */
    public Result sell(Player p, double price, int size) {
        if (!plugin.isEnabled(Feature.PLOTS)) return Result.fail("module-disabled");
        Town town = plugin.towns().townOf(p.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        if (!town.role(p.getUniqueId()).canManage()) return Result.fail("plot.no-permission");
        if (price < 0) return Result.fail("invalid-amount");
        int max = maxSize(town);
        if (size < 1 || size > max) return Result.fail(max > 1 ? "plot.size-too-big" : "plot.size-needs-real-estate", "max", max);
        ChunkPos corner = ChunkPos.of(p.getLocation());
        List<ChunkPos> chunks = new ArrayList<>();
        for (int dx = 0; dx < size; dx++) {
            for (int dz = 0; dz < size; dz++) {
                ChunkPos c = corner.offset(dx, dz);
                Claim claim = plugin.claims().at(c);
                if (claim == null || !claim.townLand() || !town.id().equals(claim.townId())) {
                    return Result.fail("plot.not-town-land", "x", c.x(), "z", c.z());
                }
                Plot existing = byChunk.get(c);
                if (existing != null && existing.owner != null) return Result.fail("plot.already-owned", "x", c.x(), "z", c.z());
                if (existing != null) unindex(existing); // re-listing an unsold plot
                chunks.add(c);
            }
        }
        Plot plot = new Plot(UUID.randomUUID().toString().substring(0, 8), town.id(), chunks, price, null);
        index(plot);
        save(true);
        return Result.ok("plot.listed", "size", size, "price", plugin.economy().format(price));
    }

    /** {@code /dt plot unsell}: takes the unsold plot you stand in off the market. */
    public Result unsell(Player p) {
        Town town = plugin.towns().townOf(p.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        if (!town.role(p.getUniqueId()).canManage()) return Result.fail("plot.no-permission");
        Plot plot = at(ChunkPos.of(p.getLocation()));
        if (plot == null || !town.id().equals(plot.townId) || plot.owner != null) return Result.fail("plot.none-for-sale");
        unindex(plot);
        save(true);
        return Result.ok("plot.unlisted");
    }

    // ------------------------------------------------------------------ residents

    /** {@code /dt plot buy}: buys the plot you stand in. The price goes to the settlement's treasury. */
    public Result buy(Player p) {
        if (!plugin.isEnabled(Feature.PLOTS)) return Result.fail("module-disabled");
        Town town = plugin.towns().townOf(p.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        Plot plot = at(ChunkPos.of(p.getLocation()));
        if (plot == null || !plot.forSale()) return Result.fail("plot.none-for-sale");
        if (!town.id().equals(plot.townId)) return Result.fail("plot.other-town");
        if (!plugin.economy().available()) return Result.fail("economy-unavailable");
        if (!plugin.economy().has(p, plot.price)) return Result.fail("not-enough-money", "amount", plugin.economy().format(plot.price));
        if (plot.price > 0 && !plugin.economy().withdraw(p, plot.price)) return Result.fail("economy-error");
        // into the treasury; whatever doesn't fit (treasury limit) goes to the leader
        double added = plugin.treasury().addCapped(town, plot.price);
        double rest = plot.price - added;
        if (rest > 0) plugin.economy().deposit(Bukkit.getOfflinePlayer(town.mayor()), rest);
        plot.owner = p.getUniqueId();
        save(true);
        plugin.towns().broadcast(town, "plot.bought-broadcast", "player", p.getName(), "size", (int) Math.sqrt(plot.chunks.size()));
        return Result.ok("plot.bought", "price", plugin.economy().format(plot.price), "town", town.name());
    }

    public Result info(Player p) {
        Plot plot = at(ChunkPos.of(p.getLocation()));
        if (plot == null) return Result.fail("plot.none-here");
        Town town = plugin.towns().byId(plot.townId);
        int side = (int) Math.sqrt(plot.chunks.size());
        if (plot.owner != null) {
            String n = Bukkit.getOfflinePlayer(plot.owner).getName();
            return Result.ok("plot.info-owned", "owner", n == null ? "?" : n, "size", side, "town", town == null ? "-" : town.name());
        }
        return Result.ok(plot.forSale() ? "plot.info-for-sale" : "plot.info-town", "price", plugin.economy().format(plot.price),
                "size", side, "town", town == null ? "-" : town.name());
    }

    /** Leaving / removed / disbanded: the member's plots go back to the settlement (not for sale). */
    public void release(UUID player, Town town) {
        boolean changed = false;
        for (Plot p : new ArrayList<>(plots.values())) {
            if (player.equals(p.owner) && town.id().equals(p.townId)) {
                unindex(p);
                changed = true;
            }
        }
        if (changed) save(true);
    }

    public void removeTown(UUID townId) {
        for (Plot p : new ArrayList<>(plots.values())) if (townId.equals(p.townId)) unindex(p);
        save(true);
    }

    // ------------------------------------------------------------------ deadline

    /** Removes residents who did not buy land within towns.land-deadline-days (checked every hour and on join). */
    public BukkitTask start() {
        return Bukkit.getScheduler().runTaskTimer(plugin, this::enforce, 20L * 60, 20L * 60 * 60);
    }

    public void enforce() {
        if (!plugin.isEnabled(Feature.PLOTS) || !cfg().getBoolean("towns.land-required", true)) return;
        long deadline = Math.max(1, cfg().getLong("towns.land-deadline-days", 7)) * 86_400_000L;
        long now = System.currentTimeMillis();
        for (Town town : new ArrayList<>(plugin.towns().all())) {
            for (UUID m : new ArrayList<>(town.members())) {
                if (!landless(m, town)) continue;
                long joined = town.joinedAt(m);
                if (joined > 0 && now - joined > deadline) plugin.towns().removeLandless(town, m);
            }
        }
    }

    /** Days (rounded up) a resident has left to buy land, or -1 when they need none. */
    public long daysLeft(UUID player, Town town) {
        if (!landless(player, town)) return -1;
        long deadline = Math.max(1, cfg().getLong("towns.land-deadline-days", 7)) * 86_400_000L;
        long left = town.joinedAt(player) + deadline - System.currentTimeMillis();
        return Math.max(0, (left + 86_399_999L) / 86_400_000L);
    }
}
