package com.definitivetowns.npc;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.gui.Menus;
import com.definitivetowns.storage.YamlFile;
import com.definitivetowns.town.Town;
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
                NpcType type = typeOf(s.getString("type", "TOWN"));
                // a Mayor shows its leader's name (nameOf); this one is only for a Mayor without a settlement
                String name = type == NpcType.TOWN_MANAGER ? defaultName(type) : s.getString("name", id);
                npcs.put(id, new NpcData(id, type, name,
                        s.getString("world"), s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                        (float) s.getDouble("yaw"), (float) s.getDouble("pitch"),
                        entityTypeOr(s.getString("entity", "VILLAGER")), s.getString("quest-group", "default")));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Skipping invalid NPC " + id + ": " + e.getMessage());
                file.entrySkipped();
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
            c.set(p + "entity", n.entityType().getKey().toString());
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

    private String defaultName(NpcType type) {
        return plugin.configs().main().getString("npcs.default-names." + type.name(), Text.pretty(type.name()));
    }

    public NpcData create(NpcType type, Location loc, String name, String questGroup) {
        String id = type.name().toLowerCase(Locale.ROOT) + "_" + UUID.randomUUID().toString().substring(0, 8);
        EntityType et = type == NpcType.TOWN_NPC ? plugin.townNpcs().entityType(questGroup) : desiredType(type);
        String display = name != null ? name : defaultName(type);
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

    /** Scoreboard tag on every Definitive Towns NPC (also lets other systems skip them). */
    public static final String NPC_TAG = "definitivetowns_npc";

    private EntityType entityTypeOr(String name) {
        EntityType et = plugin.compat().entityType(name);
        return et == null ? EntityType.VILLAGER : et;
    }

    private static boolean modded(EntityType et) {
        return et.getKey() != null && !"minecraft".equals(et.getKey().getNamespace());
    }

    /**
     * Entity type for an NPC type: config.yml npcs.entity-types.&lt;TYPE&gt;, else npcs.entity-type
     * (default "easy_npc:humanoid" = Easy NPC). Falls back to a villager when the type does not exist
     * (e.g. Easy NPC not installed). Modded types are always accepted; they are spawned with /summon.
     */
    public EntityType desiredType(NpcType type) {
        var cfg = plugin.configs().main();
        String name = cfg.getString("npcs.entity-types." + type.name(), cfg.getString("npcs.entity-type", "VILLAGER"));
        EntityType et = plugin.compat().entityType(name);
        if (et == null || (!modded(et) && (!et.isAlive() || !et.isSpawnable()))) {
            if (warnedTypes.add(String.valueOf(name))) {
                plugin.getLogger().warning("NPC entity type '" + name + "' does not exist on this server; using VILLAGER. "
                        + "Easy NPC types available: " + easyNpcTypes());
            }
            return EntityType.VILLAGER;
        }
        return et;
    }

    /** A player's skin: address ("" = none), thin arms, and whether the lookup is done. */
    private record PlayerSkin(String url, boolean slim, boolean known) {
        static final PlayerSkin PENDING = new PlayerSkin("", false, false);
    }

    private final java.util.Map<String, PlayerSkin> playerSkins = new java.util.HashMap<>();
    private final java.util.Set<String> warnedTypes = new java.util.HashSet<>();

    /** Entity ids registered by the NPC mods of config.yml npcs.foreign-cleanup.npc-mods (for the log). */
    public java.util.List<String> easyNpcTypes() {
        java.util.List<String> out = new java.util.ArrayList<>();
        java.util.List<String> mods = plugin.configs().main().getStringList("npcs.foreign-cleanup.npc-mods");
        for (EntityType t : EntityType.values()) {
            if (t.getKey() != null && mods.contains(t.getKey().getNamespace())) out.add(t.getKey().toString());
        }
        return out;
    }

    /** Turns any freshly spawned entity into our NPC. */
    private void apply(Entity e, NpcData data) {
        var cfg = plugin.configs().main();
        e.getPersistentDataContainer().set(plugin.keys().npcId, PersistentDataType.STRING, data.id());
        e.addScoreboardTag(NPC_TAG);
        e.setCustomName(nameOf(data));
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
    }

    private static final String HUMANOID = "easy_npc:humanoid", HUMANOID_SLIM = "easy_npc:humanoid_slim";

    /**
     * Entity type of an NPC: town NPCs have their own (town-npcs.yml), the rest follow config.yml npcs. A Mayor that
     * is an Easy NPC humanoid gets the thin-armed body when the leader's skin is made for it.
     */
    private EntityType typeFor(NpcData data) {
        if (data.type() == NpcType.TOWN_NPC) return plugin.townNpcs().entityType(data.questGroup());
        EntityType et = desiredType(data.type());
        PlayerSkin skin = isType(et, HUMANOID) ? leaderSkin(data) : null;
        EntityType slim = skin != null && skin.slim() ? plugin.compat().entityType(HUMANOID_SLIM) : null;
        return slim == null ? et : slim;
    }

    private static boolean isType(EntityType et, String key) {
        return et.getKey() != null && et.getKey().toString().equals(key);
    }

    /** Whether this entity may stay for the NPC; while a leader's skin is looked up, a thin-armed Mayor is left alone. */
    private boolean rightType(Entity e, NpcData data) {
        if (e.getType() == typeFor(data)) return true;
        PlayerSkin skin = isType(e.getType(), HUMANOID_SLIM) && isType(desiredType(data.type()), HUMANOID) ? leaderSkin(data) : null;
        return skin != null && !skin.known();
    }

    private void spawn(NpcData data) {
        Location loc = data.location();
        if (loc == null) return;
        EntityType et = typeFor(data);
        Class<? extends Entity> type = et.getEntityClass();
        if (modded(et) || type == null) {
            summon(data, loc, et);
            return;
        }
        // The consumer runs before the entity joins the world, so spawn listeners already see the NPC tag.
        loc.getWorld().spawn(loc, type, e -> apply(e, data));
    }

    /**
     * Modded entities (Easy NPC...) are created with the vanilla /summon command, which works for every
     * registered entity on hybrid servers, then found by a one-off scoreboard tag and set up.
     */
    private void summon(NpcData data, Location loc, EntityType et) {
        String marker = "dtnpc_" + data.id();
        String nbt = String.format(Locale.ROOT,
                "{Tags:[\"%s\",\"%s\"],NoAI:1b,Invulnerable:1b,PersistenceRequired:1b,Silent:1b,NoGravity:1b,Rotation:[%.1ff,%.1ff]%s}",
                NPC_TAG, marker, loc.getYaw(), loc.getPitch(),
                look(data));
        String cmd = String.format(Locale.ROOT, "execute in %s run summon %s %.3f %.3f %.3f %s",
                loc.getWorld().getKey(), et.getKey(), loc.getX(), loc.getY(), loc.getZ(), nbt);
        plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(), cmd);
        for (Entity e : loc.getWorld().getNearbyEntities(loc, 2, 2, 2)) {
            if (e.getScoreboardTags().contains(marker)) {
                e.removeScoreboardTag(marker);
                apply(e, data);
                applyLookLater(e, data);
                return;
            }
        }
        plugin.getLogger().warning("Could not summon " + et.getKey() + " for NPC " + data.id() + "; spawning a villager instead.");
        loc.getWorld().spawn(loc, org.bukkit.entity.Villager.class, e -> apply(e, data));
    }

    /**
     * Gives an NPC its Easy NPC look ({@link #look}). Easy NPC resets a freshly summoned NPC
     * to its default variant (Steve) when it finishes spawning, which wipes the look passed to /summon, so the
     * look is merged into the entity again a moment later. Also used for NPCs already standing in a loaded chunk,
     * so a changed look shows without moving them.
     */
    private void applyLookLater(Entity e, NpcData data) {
        if (!modded(e.getType())) return;
        String look = look(data);
        if (look.isEmpty()) return;
        String cmd = "data merge entity " + e.getUniqueId() + " {" + look.substring(1) + "}";
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (e.isValid()) plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(), cmd);
        }, 5L);
    }

    /** /summon NBT of an NPC's Easy NPC look: town NPCs from town-npcs.yml, the Mayor / King wears the leader's own skin. */
    private String look(NpcData data) {
        if (data.type() == NpcType.TOWN_NPC) return plugin.townNpcs().extraNbt(data);
        PlayerSkin skin = leaderSkin(data);
        if (skin == null || !skin.known()) return "";
        return skin.url().isEmpty() ? ",SkinData:{Type:\"DEFAULT\"}" : urlNbt(skin.url());
    }

    /** /summon NBT of an own skin (type URL or PLAYER), "" = none, or a player's skin that is still being looked up. */
    public String skinNbt(String type, String value) {
        String url = value.trim();
        if (type.equalsIgnoreCase("PLAYER") && !url.isEmpty()) url = playerSkin(url).url();
        else if (!type.equalsIgnoreCase("URL")) url = "";
        return url.isEmpty() ? "" : urlNbt(url);
    }

    private static String urlNbt(String address) {
        String url = address.replaceFirst("^http:", "https:").replace("\\", "").replace("\"", "");
        // Easy NPC shows its default look for a skin without an id; it derives the id from the address like this
        UUID id = UUID.nameUUIDFromBytes(url.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        long hi = id.getMostSignificantBits(), lo = id.getLeastSignificantBits();
        return ",SkinData:{Type:\"SECURE_REMOTE_URL\",URL:\"" + url + "\",UUID:[I;" + (int) (hi >> 32) + "," + (int) hi + ","
                + (int) (lo >> 32) + "," + (int) lo + "]}";
    }

    /** A player's skin; the first call starts the lookup, the NPCs are refreshed once it is there. */
    private PlayerSkin playerSkin(String player) {
        PlayerSkin known = playerSkins.putIfAbsent(player, PlayerSkin.PENDING);
        if (known != null) return known;
        plugin.getServer().createPlayerProfile(player).update().whenComplete((profile, error) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (error != null) {
                        // stays pending: the NPC keeps the look it was saved with
                        plugin.getLogger().warning("Could not look up the skin of " + player + " for an NPC: " + error.getMessage());
                        return;
                    }
                    var textures = profile.getTextures();
                    playerSkins.put(player, new PlayerSkin(textures.getSkin() == null ? "" : textures.getSkin().toString(),
                            textures.getSkinModel() == org.bukkit.profile.PlayerTextures.SkinModel.SLIM, true));
                    spawnAllLoaded();
                }));
        return PlayerSkin.PENDING;
    }

    // ------------------------------------------------------------------ the Mayor / King

    /** Name of the player a Mayor stands for: the town's leader, before the founding its founder; null when unknown. */
    private String leader(NpcData data) {
        if (data.type() != NpcType.TOWN_MANAGER) return null;
        Town town = plugin.towns().byManagerNpc(data.id());
        var project = town == null ? plugin.founding().byNpc(data.id()) : null;
        UUID id = town != null ? town.mayor() : project != null ? project.owner() : null;
        return id == null ? null : plugin.getServer().getOfflinePlayer(id).getName();
    }

    private PlayerSkin leaderSkin(NpcData data) {
        String player = leader(data);
        return player == null ? null : playerSkin(player);
    }

    /** "Mayor Name", for a Kingdom "King Name" (messages.yml npc.leader-names: the settlement's tier or the next lower one). */
    public String leaderTitle(int tier, String player) {
        for (int t = tier; t > 1; t--) {
            if (plugin.messages().has("npc.leader-names." + t)) return plugin.messages().get("npc.leader-names." + t, "player", player);
        }
        return plugin.messages().get("npc.leader-names.1", "player", player);
    }

    /** The name above an NPC. */
    private String nameOf(NpcData data) {
        String player = leader(data);
        if (player == null) return Text.color(data.name());
        Town town = plugin.towns().byManagerNpc(data.id());
        return leaderTitle(town == null ? 1 : town.tier(), player);
    }

    /** Name and look of one NPC again: its town has a new leader or rank, or it has just been placed. */
    public void refresh(String id) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            NpcData data = id == null ? null : npcs.get(id);
            Location loc = data == null ? null : data.location();
            if (loc == null || !loc.getWorld().isChunkLoaded(data.chunkX(), data.chunkZ())) return;
            Chunk c = loc.getChunk();
            if (c.isEntitiesLoaded()) handleChunk(c, java.util.Arrays.asList(c.getEntities()));
        });
    }

    /** After /dt reload: changed looks show at once, player skins are looked up again. */
    public void refreshLooks() {
        playerSkins.clear();
        spawnAllLoaded();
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
            NpcData known = npcs.get(id);
            if (known == null || !present.add(id)) {
                e.remove(); // deleted NPC or duplicate
            } else if (!rightType(e, known)) {
                e.remove(); // other entity type now (config, the arms of a leader's skin): respawn below
                present.remove(id);
            } else {
                e.setCustomName(nameOf(known));
                applyLookLater(e, known); // NPCs placed before the look was applied (or with a changed look)
            }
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
        if (isNpc(e) || e.getScoreboardTags().contains(NPC_TAG)) return false;
        // every entity of an NPC mod (Easy NPC...) is an NPC by definition
        if (e.getType().getKey() != null
                && plugin.configs().main().getStringList("npcs.foreign-cleanup.npc-mods").contains(e.getType().getKey().getNamespace())) return true;
        if (!(e instanceof LivingEntity le)) return false;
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

    /** Saved type; NPCs of a removed type (the old UPGRADES tree) become town-menu NPCs. */
    private static NpcType typeOf(String name) {
        try {
            return NpcType.valueOf(name);
        } catch (IllegalArgumentException e) {
            return NpcType.TOWN;
        }
    }

    public void open(Player player, NpcData npc) {
        switch (npc.type()) {
            case TOWN -> Menus.town(player);
            case BANKER -> Menus.treasury(player);
            case MARKET -> com.definitivetowns.gui.FleaMarketMenus.market(player, 0, null);
            case QUEST -> Menus.quests(player, npc.questGroup());
            case STATS -> Menus.stats(player);
            case CLAIM -> Menus.claim(player);
            case TOWN_MANAGER -> plugin.founding().openManager(player, npc);
            case TOWN_NPC -> plugin.townNpcs().open(player, npc);
        }
    }
}
