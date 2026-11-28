package com.definitivetowns.npc;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.gui.Menus;
import com.definitivetowns.storage.YamlFile;
import com.definitivetowns.util.Text;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Built-in NPCs: stationary, invulnerable, AI-less entities tagged with an NPC id. They are re-spawned
 * automatically whenever their chunk loads and the entity is missing, and orphans are removed.
 */
public final class NpcManager {
    private final DefinitiveTowns plugin;
    private final Map<String, NpcData> npcs = new LinkedHashMap<>();
    private YamlFile file;

    public NpcManager(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public void load() {
        file = plugin.storage().file("npcs.yml");
        npcs.clear();
        ConfigurationSection root = file.cfg().getConfigurationSection("npcs");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            try {
                npcs.put(id, new NpcData(id, NpcType.valueOf(s.getString("type", "TOWN")), s.getString("name", id),
                        s.getString("world"), s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                        (float) s.getDouble("yaw"), (float) s.getDouble("pitch"),
                        EntityType.valueOf(s.getString("entity", "VILLAGER")), s.getString("quest-group", "default")));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Skipping invalid NPC " + id + ": " + e.getMessage());
            }
        }
    }

    public void save(boolean async) {
        if (file == null) return;
        YamlConfiguration c = file.clear();
        for (NpcData n : npcs.values()) {
            String p = "npcs." + n.id() + ".";
            c.set(p + "type", n.type().name());
            c.set(p + "name", n.name());
            c.set(p + "world", n.world());
            c.set(p + "x", n.x());
            c.set(p + "y", n.y());
            c.set(p + "z", n.z());
            c.set(p + "yaw", n.yaw());
            c.set(p + "pitch", n.pitch());
            c.set(p + "entity", n.entityType().name());
            c.set(p + "quest-group", n.questGroup());
        }
        file.save(async);
    }

    public Collection<NpcData> all() {
        return Collections.unmodifiableCollection(npcs.values());
    }

    public NpcData get(String id) {
        return npcs.get(id);
    }

    public String idOf(Entity e) {
        return e.getPersistentDataContainer().get(plugin.keys().npcId, PersistentDataType.STRING);
    }

    public boolean isNpc(Entity e) {
        return e != null && e.getPersistentDataContainer().has(plugin.keys().npcId, PersistentDataType.STRING);
    }

    public NpcData create(NpcType type, Location loc, String name, String questGroup) {
        String id = type.name().toLowerCase(Locale.ROOT) + "_" + UUID.randomUUID().toString().substring(0, 8);
        var cfg = plugin.configs().main();
        EntityType et = plugin.compat().entityType(cfg.getString("npcs.entity-types." + type.name(), cfg.getString("npcs.entity-type", "VILLAGER")));
        if (et == null || !et.isAlive() || !et.isSpawnable()) et = EntityType.VILLAGER;
        String display = name != null ? name : cfg.getString("npcs.default-names." + type.name(), Text.pretty(type.name()));
        NpcData data = new NpcData(id, type, display, loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(),
                loc.getYaw(), loc.getPitch(), et, questGroup == null ? "default" : questGroup);
        npcs.put(id, data);
        spawn(data);
        save(true);
        return data;
    }

    public boolean remove(String id) {
        NpcData data = npcs.remove(id);
        if (data == null) return false;
        Location loc = data.location();
        if (loc != null && loc.getWorld().isChunkLoaded(data.chunkX(), data.chunkZ())) {
            for (Entity e : loc.getChunk().getEntities()) if (id.equals(idOf(e))) e.remove();
        }
        save(true);
        return true;
    }

    public NpcData nearest(Location loc, double radius) {
        NpcData best = null;
        double bestDist = radius * radius;
        for (NpcData n : npcs.values()) {
            Location l = n.location();
            if (l == null || !l.getWorld().equals(loc.getWorld())) continue;
            double d = l.distanceSquared(loc);
            if (d <= bestDist) {
                bestDist = d;
                best = n;
            }
        }
        return best;
    }

    private void spawn(NpcData data) {
        Location loc = data.location();
        if (loc == null) return;
        var cfg = plugin.configs().main();
        Class<? extends Entity> type = data.entityType().getEntityClass();
        if (type == null) return;
        // The consumer runs before the entity joins the world, so spawn listeners already see the NPC tag.
        loc.getWorld().spawn(loc, type, e -> {
            e.getPersistentDataContainer().set(plugin.keys().npcId, PersistentDataType.STRING, data.id());
            e.setCustomName(Text.color(data.name()));
            e.setCustomNameVisible(cfg.getBoolean("npcs.name-visible", true));
            e.setInvulnerable(true);
            e.setSilent(true);
            e.setPersistent(true);
            e.setGravity(false);
            if (e instanceof LivingEntity le) {
                le.setAI(false);
                le.setRemoveWhenFarAway(false);
                le.setCollidable(false);
            }
        });
    }

    /** Called for every loaded chunk on startup. */
    public void spawnAllLoaded() {
        for (World w : plugin.getServer().getWorlds()) {
            for (Chunk c : w.getLoadedChunks()) {
                if (c.isEntitiesLoaded()) handleChunk(c, java.util.Arrays.asList(c.getEntities()));
            }
        }
    }

    /** Removes orphan NPC entities and spawns missing ones in a freshly loaded chunk. */
    public void handleChunk(Chunk chunk, Iterable<Entity> entities) {
        java.util.Set<String> present = new java.util.HashSet<>();
        for (Entity e : entities) {
            String id = idOf(e);
            if (id == null) continue;
            if (!npcs.containsKey(id) || !present.add(id)) e.remove(); // deleted NPC or duplicate
        }
        for (NpcData n : npcs.values()) {
            if (!n.world().equals(chunk.getWorld().getName()) || n.chunkX() != chunk.getX() || n.chunkZ() != chunk.getZ()) continue;
            if (!present.contains(n.id())) spawn(n);
        }
    }

    // ------------------------------------------------------------------ NPCs of other plugins

    /**
     * Is this a villager-type NPC made by another plugin? Only entity types from
     * config.yml {@code npcs.foreign-cleanup.entity-types}, never our own NPCs, and only when it matches
     * one of the enabled markers (no AI, invulnerable, Citizens "NPC" metadata, scoreboard tags,
     * other plugins' persistent data). Ordinary villagers - even renamed ones - never match.
     */
    public boolean isForeignNpc(Entity e) {
        if (isNpc(e) || !(e instanceof LivingEntity le)) return false;
        var cfg = plugin.configs().main();
        String base = "npcs.foreign-cleanup.";
        boolean typeOk = false;
        for (String t : cfg.getStringList(base + "entity-types")) {
            EntityType et = plugin.compat().entityType(t);
            if (et != null && et == e.getType()) typeOk = true;
        }
        if (!typeOk) return false;
        if (cfg.getBoolean(base + "match.no-ai", true) && !le.hasAI()) return true;
        if (cfg.getBoolean(base + "match.invulnerable", true) && e.isInvulnerable()) return true;
        if (cfg.getBoolean(base + "match.citizens-metadata", true) && e.hasMetadata("NPC")) return true;
        if (cfg.getBoolean(base + "match.scoreboard-tags", false) && !e.getScoreboardTags().isEmpty()) return true;
        if (cfg.getBoolean(base + "match.other-plugin-data", false)) {
            for (org.bukkit.NamespacedKey k : e.getPersistentDataContainer().getKeys()) {
                if (!k.getNamespace().equals(plugin.getName().toLowerCase(Locale.ROOT))) return true;
            }
        }
        return false;
    }

    /**
     * Foreign NPCs in loaded chunks: around {@code center} within {@code radius} blocks, or in every
     * world when {@code center} is null. Entities in unloaded chunks can't be reached.
     */
    public java.util.List<Entity> findForeignNpcs(Location center, double radius) {
        java.util.List<Entity> out = new java.util.ArrayList<>();
        if (center != null) {
            // a cylinder: every height, horizontal distance up to radius
            for (Entity e : center.getWorld().getNearbyEntities(center, radius, center.getWorld().getMaxHeight(), radius)) {
                double dx = e.getLocation().getX() - center.getX(), dz = e.getLocation().getZ() - center.getZ();
                if (dx * dx + dz * dz <= radius * radius && isForeignNpc(e)) out.add(e);
            }
            return out;
        }
        for (World w : plugin.getServer().getWorlds()) {
            for (Entity e : w.getEntities()) if (isForeignNpc(e)) out.add(e);
        }
        return out;
    }

    public void open(Player player, NpcData npc) {
        switch (npc.type()) {
            case TOWN -> Menus.town(player);
            case BANKER -> Menus.treasury(player);
            case MARKET -> Menus.market(player, 0);
            case QUEST -> Menus.quests(player, npc.questGroup());
            case UPGRADES -> Menus.upgrades(player);
            case STATS -> Menus.stats(player);
            case CLAIM -> Menus.claim(player);
            case TOWN_MANAGER -> plugin.founding().openManager(player, npc);
        }
    }
}
