package com.definitivetowns.jmaddon;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.display.PolygonOverlay;
import journeymap.api.v2.client.model.MapPolygon;
import journeymap.api.v2.client.model.ShapeProperties;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Holds the latest claim snapshot from the server and draws it as JourneyMap polygon overlays.
 * Colours come from the server (config.yml journeymap.colors); the defaults below are only used when
 * a packet has no colour: own green, member blue, kingdom yellow, enemy red, other grey.
 */
public final class ClaimOverlays {
    private static final String GROUP = "Definitive Towns claims";
    /** Block height of the polygon points (JourneyMap draws them flat). */
    private static final int Y = 64;

    private record Area(String id, String name, String relation, int color, Set<Long> chunks) {
    }

    private record Style(float fillOpacity, float strokeOpacity, float strokeWidth) {
    }

    private static IClientAPI api;
    /** Snapshot being received (it can arrive in several parts). */
    private static Map<String, Area> pending = new LinkedHashMap<>();
    private static int pendingParts;
    /** Last complete snapshot. */
    private static Map<String, Area> current = new LinkedHashMap<>();
    private static Style style = new Style(0.25f, 0.9f, 2f);
    private static ResourceKey<Level> dimension;

    private ClaimOverlays() {
    }

    static void setApi(IClientAPI clientApi) {
        api = clientApi;
        redraw();
    }

    /** One plugin message from the server. */
    static void accept(byte[] data) {
        JsonObject root;
        try {
            root = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            DtJourneyMapAddon.LOG.warn("Bad claims packet: {}", e.toString());
            return;
        }
        int part = root.has("part") ? root.get("part").getAsInt() : 0;
        int total = root.has("total") ? root.get("total").getAsInt() : 1;
        if (part == 0) {
            pending = new LinkedHashMap<>();
            pendingParts = 0;
        }
        style = new Style(num(root, "fillOpacity", 0.25f), num(root, "strokeOpacity", 0.9f), num(root, "strokeWidth", 2f));
        // protocol v2 uses "areas"; v1 servers sent "towns"
        JsonArray list = root.has("areas") ? root.getAsJsonArray("areas") : root.has("towns") ? root.getAsJsonArray("towns") : new JsonArray();
        for (JsonElement el : list) {
            JsonObject o = el.getAsJsonObject();
            String id = o.get("id").getAsString();
            String relation = o.has("relation") ? o.get("relation").getAsString() : "OTHER";
            int color = o.has("color") ? parseColor(o.get("color").getAsString(), defaultColor(relation)) : defaultColor(relation);
            String name = o.has("name") ? o.get("name").getAsString() : id;
            Area a = pending.computeIfAbsent(id, k -> new Area(k, name, relation, color, new HashSet<>()));
            for (JsonElement c : o.getAsJsonArray("chunks")) {
                JsonArray xz = c.getAsJsonArray();
                a.chunks().add(ChunkOutliner.key(xz.get(0).getAsInt(), xz.get(1).getAsInt()));
            }
        }
        pendingParts++;
        if (pendingParts >= total) {
            current = pending;
            pending = new LinkedHashMap<>();
            pendingParts = 0;
            redraw();
        }
    }

    /** Removes everything (logout). */
    static void clear() {
        current = new LinkedHashMap<>();
        pending = new LinkedHashMap<>();
        pendingParts = 0;
        dimension = null;
        if (api != null) api.removeAll(DtJourneyMapAddon.MOD_ID);
    }

    /** Called every client tick: a dimension change makes the old claims invalid until the server resends. */
    static void checkDimension(ResourceKey<Level> now) {
        if (now == null || now.equals(dimension)) return;
        boolean hadOne = dimension != null;
        dimension = now;
        if (hadOne) {
            current = new LinkedHashMap<>();
            if (api != null) api.removeAll(DtJourneyMapAddon.MOD_ID);
        }
    }

    /** Replaces all drawn polygons with the current snapshot. */
    static void redraw() {
        if (api == null) return;
        api.removeAll(DtJourneyMapAddon.MOD_ID);
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        ResourceKey<Level> dim = level.dimension();
        for (Area a : current.values()) {
            ShapeProperties shape = new ShapeProperties()
                    .setFillColor(a.color()).setFillOpacity(style.fillOpacity())
                    .setStrokeColor(a.color()).setStrokeOpacity(style.strokeOpacity())
                    .setStrokeWidth(style.strokeWidth());
            for (ChunkOutliner.Shape s : ChunkOutliner.outline(a.chunks())) {
                List<MapPolygon> holes = new ArrayList<>();
                for (List<ChunkOutliner.Pt> h : s.holes()) holes.add(polygon(h));
                PolygonOverlay overlay = new PolygonOverlay(DtJourneyMapAddon.MOD_ID, dim, shape, polygon(s.outer()), holes);
                overlay.setOverlayGroupName(GROUP)
                        .setTitle(a.name())
                        .setDisplayOrder(order(a.relation()));
                try {
                    api.show(overlay);
                } catch (Exception e) {
                    DtJourneyMapAddon.LOG.warn("JourneyMap refused overlay {}: {}", a.id(), e.toString());
                }
            }
        }
    }

    private static MapPolygon polygon(List<ChunkOutliner.Pt> ring) {
        List<BlockPos> pts = new ArrayList<>(ring.size());
        for (ChunkOutliner.Pt p : ring) pts.add(new BlockPos(p.x() * 16, Y, p.z() * 16));
        return new MapPolygon(pts);
    }

    /** Own claims on top, then members, kingdom, enemies, others. */
    private static int order(String relation) {
        return switch (relation) {
            case "OWN" -> 50;
            case "MEMBER" -> 40;
            case "KINGDOM" -> 30;
            case "ENEMY" -> 20;
            default -> 10;
        };
    }

    static int defaultColor(String relation) {
        return switch (relation) {
            case "OWN" -> 0x00FF00;
            case "MEMBER" -> 0x0000FF;
            case "KINGDOM" -> 0xFFFF00;
            case "ENEMY" -> 0xFF0000;
            default -> 0x808080;
        };
    }

    static int parseColor(String hex, int fallback) {
        try {
            String h = hex.startsWith("#") ? hex.substring(1) : hex;
            return Integer.parseInt(h, 16) & 0xFFFFFF;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static float num(JsonObject o, String key, float def) {
        return o.has(key) ? o.get(key).getAsFloat() : def;
    }
}
