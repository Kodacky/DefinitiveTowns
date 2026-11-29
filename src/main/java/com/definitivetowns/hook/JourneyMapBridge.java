package com.definitivetowns.hook;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.town.Town;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.scheduler.BukkitTask;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Sends claim borders to clients for the JourneyMap overlay (client addon in {@code journeymap-addon/},
 * protocol in docs/JOURNEYMAP.md).
 *
 * <p>Every claim is sent with its {@link Relation} to the receiving player and that relation's colour
 * (config.yml {@code journeymap.colors}): your town + your claims green, other members' claims inside
 * your town blue, other claims grey. KINGDOM (yellow) and ENEMY (red) are part of the protocol but no
 * server feature produces them yet ({@link #relationTo}).</p>
 */
public final class JourneyMapBridge implements Listener {
    private static final int PROTOCOL = 2;

    /** How a claim relates to the player who receives it. */
    public enum Relation {
        /** Your town's land and your own claims. */
        OWN,
        /** Other players' claims inside your town (and later: kingdom) borders. */
        MEMBER,
        /** Towns of your kingdom (reserved: no kingdom system yet). */
        KINGDOM,
        /** Enemy claims (reserved: no relation system yet). */
        ENEMY,
        /** Everything else. */
        OTHER
    }

    private final DefinitiveTowns plugin;
    private boolean dirty = true;
    private String channel;

    public JourneyMapBridge(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public BukkitTask start() {
        channel = plugin.configs().main().getString("journeymap.channel", "definitivetowns:claims");
        if (!Bukkit.getMessenger().isOutgoingChannelRegistered(plugin, channel)) {
            Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, channel);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        long interval = Math.max(1, plugin.configs().main().getLong("journeymap.update-interval-seconds", 30)) * 20L;
        // check for changes every second; send a full refresh every interval
        final long[] counter = {0};
        return Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            counter[0] += 20;
            if (dirty || counter[0] >= interval) {
                dirty = false;
                counter[0] = 0;
                for (Player p : Bukkit.getOnlinePlayers()) send(p);
            }
        }, 40L, 20L);
    }

    public void shutdown() {
        if (channel != null) Bukkit.getMessenger().unregisterOutgoingPluginChannel(plugin, channel);
    }

    /** Claims or towns changed: push an update within a second. */
    public void markDirty() {
        dirty = true;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        sendLater(e.getPlayer());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        sendLater(e.getPlayer());
    }

    /** The addon announces the channel: answer straight away instead of waiting for the next refresh. */
    @EventHandler
    public void onRegister(PlayerRegisterChannelEvent e) {
        if (e.getChannel().equals(channel)) sendLater(e.getPlayer());
    }

    private void sendLater(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) send(p);
        }, 20L);
    }

    public void send(Player player) {
        if (channel == null || !plugin.isEnabled(Feature.JOURNEYMAP)) return;
        boolean onlyListening = plugin.configs().main().getBoolean("journeymap.only-to-listening-clients", true);
        if (onlyListening && !player.getListeningPluginChannels().contains(channel)) return;
        for (byte[] packet : build(player)) player.sendPluginMessage(plugin, channel, packet);
    }

    /**
     * Relation between two towns. Hook for future diplomacy: return KINGDOM for towns of the same
     * kingdom and ENEMY for enemies once those systems exist.
     */
    Relation relationTo(Town own, Town other) {
        if (own != null && own.id().equals(other.id())) return Relation.OWN;
        if (plugin.diplomacy().relation(own, other) == com.definitivetowns.town.DiplomacyService.Relation.WAR) return Relation.ENEMY;
        return Relation.OTHER;
    }

    private Relation relation(Player viewer, Town own, Claim c, Town claimTown) {
        boolean mine = c.owner().equals(viewer.getUniqueId()) && !c.townLand();
        if (claimTown == null) return mine ? Relation.OWN : Relation.OTHER;
        Relation r = relationTo(own, claimTown);
        if (r != Relation.OWN) return r;
        // inside your own town: town land and your claims are yours, other members' claims are blue
        return c.townLand() || mine ? Relation.OWN : Relation.MEMBER;
    }

    private String color(Relation r) {
        String def = switch (r) {
            case OWN -> "#00FF00";
            case MEMBER -> "#0000FF";
            case KINGDOM -> "#FFFF00";
            case ENEMY -> "#FF0000";
            case OTHER -> "#808080";
        };
        return plugin.configs().main().getString("journeymap.colors." + r.name().toLowerCase(Locale.ROOT), def);
    }

    private static String playerName(UUID id) {
        String n = Bukkit.getOfflinePlayer(id).getName();
        return n == null ? id.toString().substring(0, 8) : n;
    }

    /** Builds one or more JSON packets (split so each stays under the plugin-message size limit). */
    List<byte[]> build(Player player) {
        var cfg = plugin.configs().main();
        int radius = cfg.getInt("journeymap.radius-chunks", 64);
        int maxChunksPerPacket = cfg.getInt("journeymap.chunks-per-packet", 1500);
        String world = player.getWorld().getName();
        int pcx = player.getLocation().getBlockX() >> 4;
        int pcz = player.getLocation().getBlockZ() >> 4;
        Town own = plugin.towns().townOf(player.getUniqueId());

        // one area per (owner group, relation): areas with the same id are outlined together
        record Area(String id, String name, Relation relation, List<int[]> chunks) {
        }
        Map<String, Area> areas = new LinkedHashMap<>();
        for (Claim c : plugin.claims().all()) {
            if (!c.pos().world().equals(world)) continue;
            if (Math.abs(c.pos().x() - pcx) > radius || Math.abs(c.pos().z() - pcz) > radius) continue;
            Town t = plugin.towns().byId(c.townId());
            Relation r = relation(player, own, c, t);
            String id;
            String name;
            if (t == null) {
                id = "player:" + c.owner();
                name = playerName(c.owner());
            } else if (r == Relation.MEMBER) {
                id = "town:" + t.id() + ":member:" + c.owner();
                name = t.name() + " - " + playerName(c.owner());
            } else {
                id = "town:" + t.id() + ":" + r.name();
                name = t.name();
            }
            String key = id;
            areas.computeIfAbsent(key, k -> new Area(k, name, r, new ArrayList<>())).chunks().add(new int[]{c.pos().x(), c.pos().z()});
        }

        List<byte[]> packets = new ArrayList<>();
        List<JsonObject> out = new ArrayList<>();
        int count = 0;
        for (Area a : areas.values()) {
            List<int[]> chunks = a.chunks();
            for (int start = 0; start < chunks.size(); start += maxChunksPerPacket) {
                JsonObject o = new JsonObject();
                o.addProperty("id", a.id());
                o.addProperty("name", a.name());
                o.addProperty("relation", a.relation().name());
                o.addProperty("color", color(a.relation()));
                JsonArray arr = new JsonArray();
                for (int[] xz : chunks.subList(start, Math.min(chunks.size(), start + maxChunksPerPacket))) {
                    JsonArray pair = new JsonArray();
                    pair.add(xz[0]);
                    pair.add(xz[1]);
                    arr.add(pair);
                    count++;
                }
                o.add("chunks", arr);
                out.add(o);
                if (count >= maxChunksPerPacket) {
                    packets.add(packet(world, out, packets.size()));
                    out = new ArrayList<>();
                    count = 0;
                }
            }
        }
        if (!out.isEmpty() || packets.isEmpty()) packets.add(packet(world, out, packets.size()));
        return finish(packets);
    }

    private byte[] packet(String world, List<JsonObject> areas, int part) {
        var cfg = plugin.configs().main();
        JsonObject root = new JsonObject();
        root.addProperty("v", PROTOCOL);
        root.addProperty("world", world);
        root.addProperty("part", part);
        root.addProperty("fillOpacity", cfg.getDouble("journeymap.fill-opacity", 0.25));
        root.addProperty("strokeOpacity", cfg.getDouble("journeymap.stroke-opacity", 0.9));
        root.addProperty("strokeWidth", cfg.getDouble("journeymap.stroke-width", 2.0));
        JsonArray arr = new JsonArray();
        areas.forEach(arr::add);
        root.add("areas", arr);
        return root.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Adds "total" to every part so the client knows when the snapshot is complete. */
    private List<byte[]> finish(List<byte[]> packets) {
        List<byte[]> out = new ArrayList<>(packets.size());
        for (byte[] p : packets) {
            String json = new String(p, StandardCharsets.UTF_8);
            json = json.substring(0, json.length() - 1) + ",\"total\":" + packets.size() + "}";
            out.add(json.getBytes(StandardCharsets.UTF_8));
        }
        return out;
    }
}
