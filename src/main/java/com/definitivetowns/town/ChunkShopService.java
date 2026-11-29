package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.claim.ChunkPos;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.util.ChatButtons;
import com.definitivetowns.util.ItemBuilder;
import com.definitivetowns.util.Result;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Buying single chunks around a town ("Unlimited Chunks" upgrade, effect {@code buy-chunks}).
 * {@code /dt chunkwand} gives the Surveyor's Rod: clicking the ground adds / removes that chunk from the
 * basket, right-clicking the air shows the total with [BUY] / [CLEAR]. While the rod is held, particle
 * borders show the chunks around the player: selected, available, your town's, other settlements'.
 * Prices (config.yml chunk-shop): base + per-distance * distance^exponent, distance in chunks from the
 * town centre. Bought chunks become town land; they must connect to the town's land.
 */
public final class ChunkShopService {
    /** What a chunk is for the viewer (border colour). */
    public enum Kind { SELECTED, AVAILABLE, OWN, OTHER, NONE }

    private final DefinitiveTowns plugin;
    private final Map<UUID, LinkedHashSet<ChunkPos>> baskets = new ConcurrentHashMap<>();

    public ChunkShopService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private ConfigurationSection cfg() {
        ConfigurationSection s = plugin.configs().main().getConfigurationSection("chunk-shop");
        return s != null ? s : new org.bukkit.configuration.file.YamlConfiguration();
    }

    // ------------------------------------------------------------------ access

    /** A manager of a town that owns the "Unlimited Chunks" upgrade, or a message why not. */
    public Result access(Player p) {
        if (!plugin.isEnabled(Feature.CHUNK_SHOP) || !plugin.isEnabled(Feature.CLAIMS)) return Result.fail("module-disabled");
        Town town = plugin.towns().townOf(p.getUniqueId());
        if (town == null) return Result.fail("town.not-in-town");
        if (plugin.townUpgrades().effect(town, "buy-chunks", 0) <= 0) return Result.fail("chunk-shop.locked");
        if (!town.role(p.getUniqueId()).canManage()) return Result.fail("chunk-shop.no-permission");
        if (town.centerWorld() == null) return Result.fail("chunk-shop.no-core");
        return null;
    }

    // ------------------------------------------------------------------ wand

    public ItemStack wand() {
        ItemStack item = new ItemBuilder(plugin.compat().material(cfg().getString("wand.material"), Material.BLAZE_ROD))
                .name(plugin.messages().get("chunk-shop.wand-name"))
                .lore(plugin.messages().list("chunk-shop.wand-lore"))
                .modelData(cfg().getInt("wand.custom-model-data", 0)).glow(true).build();
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(plugin.keys().chunkWand, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }

    public boolean isWand(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(plugin.keys().chunkWand, PersistentDataType.BYTE);
    }

    public Result giveWand(Player p) {
        Result no = access(p);
        if (no != null) return no;
        for (ItemStack left : p.getInventory().addItem(wand()).values()) p.getWorld().dropItemNaturally(p.getLocation(), left);
        return Result.ok("chunk-shop.wand-given");
    }

    // ------------------------------------------------------------------ prices / rules

    public double price(Town town, ChunkPos pos) {
        double dx = pos.x() - town.centerX(), dz = pos.z() - town.centerZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        double p = cfg().getDouble("base-price", 1000) + cfg().getDouble("price-per-distance", 250)
                * Math.pow(distance, cfg().getDouble("distance-exponent", 1.0));
        return Math.ceil(p);
    }

    public Kind kind(Player p, Town town, ChunkPos pos) {
        Claim c = plugin.claims().at(pos);
        if (c != null) return town != null && town.id().equals(c.townId()) ? Kind.OWN : Kind.OTHER;
        if (basket(p).contains(pos)) return Kind.SELECTED;
        return town != null && buyable(town, pos, basket(p)) == null ? Kind.AVAILABLE : Kind.NONE;
    }

    /** Null when the chunk could join the town (with the current basket), else the reason (message key). */
    public String buyable(Town town, ChunkPos pos, Set<ChunkPos> basket) {
        if (!pos.world().equals(town.centerWorld())) return "chunk-shop.wrong-world";
        if (plugin.claims().at(pos) != null) return "chunk-shop.claimed";
        if (plugin.configs().main().getStringList("claims.worlds-blacklist").contains(pos.world())) return "claim.world-disabled";
        int buffer = plugin.configs().main().getInt("claims.min-distance-from-other-towns-chunks", 2);
        for (int dx = -buffer; dx <= buffer; dx++) {
            for (int dz = -buffer; dz <= buffer; dz++) {
                Claim near = plugin.claims().at(pos.offset(dx, dz));
                if (near != null && !town.id().equals(near.townId())) return "chunk-shop.too-close";
            }
        }
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            ChunkPos n = pos.offset(d[0], d[1]);
            Claim c = plugin.claims().at(n);
            if ((c != null && town.id().equals(c.townId())) || basket.contains(n)) return null;
        }
        return "chunk-shop.not-adjacent";
    }

    public Set<ChunkPos> basket(Player p) {
        return baskets.computeIfAbsent(p.getUniqueId(), k -> new LinkedHashSet<>());
    }

    public void forget(UUID id) {
        baskets.remove(id);
    }

    // ------------------------------------------------------------------ actions

    /** Click on the ground: add the chunk to the basket, or take it out again. */
    public Result toggle(Player p, Location at) {
        Result no = access(p);
        if (no != null) return no;
        Town town = plugin.towns().townOf(p.getUniqueId());
        ChunkPos pos = ChunkPos.of(at);
        Set<ChunkPos> basket = basket(p);
        if (basket.remove(pos)) {
            return Result.ok("chunk-shop.removed", "x", pos.x(), "z", pos.z(), "count", basket.size(),
                    "total", plugin.economy().format(total(town, basket)));
        }
        int max = cfg().getInt("max-basket", 64);
        if (basket.size() >= max) return Result.fail("chunk-shop.basket-full", "max", max);
        String why = buyable(town, pos, basket);
        if (why != null) return Result.fail(why);
        basket.add(pos);
        return Result.ok("chunk-shop.added", "x", pos.x(), "z", pos.z(), "price", plugin.economy().format(price(town, pos)),
                "count", basket.size(), "total", plugin.economy().format(total(town, basket)));
    }

    public double total(Town town, Set<ChunkPos> basket) {
        double sum = 0;
        for (ChunkPos c : basket) sum += price(town, c);
        return sum;
    }

    /** Right click in the air: the bill, with [BUY] and [CLEAR]. */
    public void summary(Player p) {
        Result no = access(p);
        if (no != null) {
            no.send(p);
            return;
        }
        Town town = plugin.towns().townOf(p.getUniqueId());
        Set<ChunkPos> basket = basket(p);
        if (basket.isEmpty()) {
            plugin.messages().send(p, "chunk-shop.empty");
            return;
        }
        ChatButtons.send(p, plugin.messages().get("chunk-shop.summary", "count", basket.size(),
                        "total", plugin.economy().format(total(town, basket))),
                Map.of("buy", new ChatButtons.Button(plugin.messages().raw("chunk-shop.buy-button"), "/dt chunkwand buy",
                                plugin.messages().raw("chunk-shop.buy-hover")),
                        "clear", new ChatButtons.Button(plugin.messages().raw("chunk-shop.clear-button"), "/dt chunkwand clear",
                                plugin.messages().raw("chunk-shop.clear-hover"))));
    }

    public Result clear(Player p) {
        basket(p).clear();
        return Result.ok("chunk-shop.cleared");
    }

    /** Pays for the whole basket and turns it into town land. */
    public Result buy(Player p) {
        Result no = access(p);
        if (no != null) return no;
        Town town = plugin.towns().townOf(p.getUniqueId());
        Set<ChunkPos> basket = basket(p);
        if (basket.isEmpty()) return Result.fail("chunk-shop.empty");
        // everything still free and, together, connected to the town's land
        for (ChunkPos c : basket) {
            if (plugin.claims().at(c) != null) return Result.fail("chunk-shop.claimed-since", "x", c.x(), "z", c.z());
        }
        if (!connected(town, basket)) return Result.fail("chunk-shop.not-connected");
        double total = total(town, basket);
        Result paid = plugin.townUpgrades().charge(p, town, total);
        if (!paid.success()) return paid;
        for (ChunkPos c : basket) plugin.claims().addTownLand(town, c);
        int count = basket.size();
        basket.clear();
        plugin.towns().broadcast(town, "chunk-shop.bought-broadcast", "player", p.getName(), "count", count);
        return Result.ok("chunk-shop.bought", "count", count, "total", plugin.economy().format(total));
    }

    private boolean connected(Town town, Set<ChunkPos> basket) {
        Set<ChunkPos> reached = new HashSet<>();
        ArrayDeque<ChunkPos> queue = new ArrayDeque<>();
        for (ChunkPos c : basket) {
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Claim n = plugin.claims().at(c.offset(d[0], d[1]));
                if (n != null && town.id().equals(n.townId()) && reached.add(c)) queue.add(c);
            }
        }
        while (!queue.isEmpty()) {
            ChunkPos c = queue.poll();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                ChunkPos n = c.offset(d[0], d[1]);
                if (basket.contains(n) && reached.add(n)) queue.add(n);
            }
        }
        return reached.size() == basket.size();
    }

    // ------------------------------------------------------------------ borders

    /** Draws chunk borders around every player holding the rod. */
    public BukkitTask start() {
        long ticks = Math.max(2, cfg().getLong("particles.interval-ticks", 10));
        return Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (isWand(p.getInventory().getItemInMainHand())) draw(p);
            }
        }, ticks, ticks);
    }

    private void draw(Player p) {
        Town town = plugin.towns().townOf(p.getUniqueId());
        int radius = Math.max(1, cfg().getInt("particles.radius-chunks", 3));
        double spacing = Math.max(0.5, cfg().getDouble("particles.spacing", 2.0));
        float size = (float) cfg().getDouble("particles.size", 1.2);
        Particle dust = plugin.compat().dustParticle();
        if (dust == null) return;
        World w = p.getWorld();
        int pcx = p.getLocation().getBlockX() >> 4, pcz = p.getLocation().getBlockZ() >> 4;
        double y = p.getLocation().getY() + 0.15;
        for (int cx = pcx - radius; cx <= pcx + radius; cx++) {
            for (int cz = pcz - radius; cz <= pcz + radius; cz++) {
                Kind kind = kind(p, town, new ChunkPos(w.getName(), cx, cz));
                if (kind == Kind.NONE) continue;
                Particle.DustOptions opt = new Particle.DustOptions(color(kind), size);
                double x0 = cx * 16, z0 = cz * 16;
                for (double d = 0; d < 16; d += spacing) {
                    p.spawnParticle(dust, x0 + d, y, z0, 1, 0, 0, 0, 0, opt);
                    p.spawnParticle(dust, x0 + d, y, z0 + 16, 1, 0, 0, 0, 0, opt);
                    p.spawnParticle(dust, x0, y, z0 + d, 1, 0, 0, 0, 0, opt);
                    p.spawnParticle(dust, x0 + 16, y, z0 + d, 1, 0, 0, 0, 0, opt);
                }
            }
        }
    }

    private Color color(Kind kind) {
        String def = switch (kind) {
            case SELECTED -> "#00FF00";
            case AVAILABLE -> "#FFFF00";
            case OWN -> "#00AAFF";
            default -> "#FF0000";
        };
        String hex = cfg().getString("particles.colors." + kind.name().toLowerCase(java.util.Locale.ROOT), def);
        try {
            return Color.fromRGB(Integer.parseInt(hex.replace("#", ""), 16) & 0xFFFFFF);
        } catch (NumberFormatException e) {
            return Color.fromRGB(Integer.parseInt(def.substring(1), 16));
        }
    }
}
