package com.definitivetowns.farming;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.claim.Claim;
import com.definitivetowns.storage.YamlFile;
import com.definitivetowns.town.Town;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Timed crops (crops.yml, {@code modules.timed-crops}): crops no longer grow by vanilla's random ticks but on a
 * fixed timer - a crop planted at the same moment as another ripens at the same moment. Vanilla's random growth
 * of these crops is cancelled (bone meal still works).
 *
 * <ul>
 *   <li><b>Ripening crops</b> (wheat, carrots, berries, modded crops...): {@code times} = minutes from planted to
 *       fully grown; every stage takes the same share.</li>
 *   <li><b>Stacking plants</b> (sugar cane, cactus, bamboo): {@code stacking} = minutes per new block and their
 *       highest column.</li>
 *   <li><b>Modded crops</b>: {@code modded.times}, filled by {@code /dt admin crops scan}, which finds every
 *       modded block with an "age" and adds it with {@code modded.default-minutes} (25).</li>
 * </ul>
 * Growth speed = {@code speed-multiplier} x the Crop Growth bonus of the land (-50% time = 2x) x
 * {@code dry-farmland-multiplier} on dry farmland; crops that need light don't grow below {@code require-light}
 * (block or sky light, any time of day, like vanilla). Crops keep growing while their chunk is unloaded: they
 * catch up when it loads. Time is game time (20 ticks = 1 s), so /tick rate speeds it up.
 *
 * <p>Crops are found when planted (players, villagers) or the first time vanilla tries to grow them. Saved in
 * data/crops.yml.</p>
 */
public final class CropTimerService {
    public enum Kind {RIPEN, STACK}

    /**
     * @param ticks     RIPEN: game ticks from planted to fully grown; STACK: ticks per new block
     * @param transform block a ripening crop turns into after its last stage (torchflower), or null
     */
    public record Rule(Kind kind, double ticks, int maxHeight, Material transform, boolean needsLight) {
    }

    /** One tracked crop (for stacking plants: the lowest block of the column). */
    public static final class Entry {
        final int x, y, z;
        Material type;
        double progress;
        long last;
        int lastAge;
        long due;

        Entry(int x, int y, int z, Material type) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.type = type;
        }
    }

    /** How often a fully grown crop is checked again (harvested, broken). */
    private static final long RECHECK = 20L * 60 * 5;

    private final DefinitiveTowns plugin;
    private final Map<Material, Rule> rules = new EnumMap<>(Material.class);
    /** world -> chunk key -> block key -> crop */
    private final Map<String, Map<Long, Map<Long, Entry>>> crops = new HashMap<>();
    private YamlFile file;
    private BukkitTask task;

    public CropTimerService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public boolean enabled() {
        return plugin.isEnabled(Feature.TIMED_CROPS);
    }

    private YamlConfiguration cfg() {
        return plugin.configs().get("crops.yml");
    }

    // ------------------------------------------------------------------ rules

    /** Reads crops.yml. */
    public void loadRules() {
        rules.clear();
        YamlConfiguration c = cfg();
        List<String> lightFree = c.getStringList("light-free");
        ConfigurationSection times = c.getConfigurationSection("times");
        if (times != null) {
            for (String k : times.getKeys(false)) {
                Material m = plugin.compat().material(k);
                if (m == null || excluded(m)) continue;
                Material transform = plugin.compat().material(c.getString("transforms." + k, ""));
                rules.put(m, new Rule(Kind.RIPEN, minutes(times.getDouble(k)), 0, transform, !listed(lightFree, m)));
            }
        }
        ConfigurationSection stacking = c.getConfigurationSection("stacking");
        if (stacking != null) {
            for (String k : stacking.getKeys(false)) {
                Material m = plugin.compat().material(k);
                if (m == null || excluded(m)) continue;
                rules.put(m, new Rule(Kind.STACK, minutes(stacking.getDouble(k + ".minutes", 5)),
                        Math.max(1, stacking.getInt(k + ".max-height", 3)), null, !listed(lightFree, m)));
            }
        }
        int modded = 0;
        ConfigurationSection own = c.getConfigurationSection("modded.times");
        if (own != null) {
            for (String k : own.getKeys(false)) {
                Material m = plugin.compat().material(k);
                if (m == null || rules.containsKey(m) || excluded(m)) continue;
                rules.put(m, new Rule(Kind.RIPEN, minutes(own.getDouble(k)), 0, null, false));
                modded++;
            }
        }
        plugin.getLogger().info("Timed crops: " + rules.size() + " crop types (" + modded + " modded).");
    }

    /** Modded blocks with an "age" (ripeness) that are not timed yet. */
    public List<Material> findModdedCrops() {
        List<Material> found = new ArrayList<>();
        for (Material m : Material.values()) {
            if (!m.isBlock() || rules.containsKey(m) || excluded(m)) continue;
            String key = plugin.compat().key(m);
            if (key.startsWith("minecraft:") || !key.contains(":")) continue;
            BlockData data;
            try {
                data = m.createBlockData();
            } catch (Throwable t) {
                continue;
            }
            if (data instanceof Ageable a && a.getMaximumAge() > 0) found.add(m);
        }
        return found;
    }

    /**
     * {@code /dt admin crops scan}: adds every modded crop not timed yet to crops.yml {@code modded.times} with
     * {@code modded.default-minutes}, saves the file and reloads the crop rules. Returns the added crops.
     */
    public List<Material> scanModded() {
        List<Material> found = findModdedCrops();
        if (found.isEmpty()) return found;
        java.io.File f = new java.io.File(plugin.getDataFolder(), "crops.yml");
        YamlConfiguration disk = new YamlConfiguration();
        try {
            disk.load(f);
        } catch (java.io.IOException | org.bukkit.configuration.InvalidConfigurationException e) {
            plugin.getLogger().severe("crops.yml can't be read, so the new crops were not added: " + e.getMessage());
            return List.of();
        }
        double def = cfg().getDouble("modded.default-minutes", 25);
        for (Material m : found) {
            String key = plugin.compat().key(m);
            disk.set("modded.times." + key, def);
            cfg().set("modded.times." + key, def);
        }
        try {
            disk.save(f);
        } catch (java.io.IOException e) {
            plugin.getLogger().warning("Could not save crops.yml: " + e.getMessage());
        }
        loadRules();
        return found;
    }

    private static double minutes(double min) {
        return Math.max(1, min * 60 * 20);
    }

    public Rule rule(Material type) {
        return rules.get(type);
    }

    /** Kelp, vines, chorus and pitcher plants grow differently and are never timed; crops.yml exclude adds more. */
    public boolean excluded(Material m) {
        String n = m.name();
        if (n.contains("KELP") || n.contains("VINES") || n.startsWith("CHORUS_") || n.startsWith("PITCHER_")) return true;
        return listed(cfg().getStringList("exclude"), m);
    }

    /** A block name, a namespaced key, or "namespace:*" for a whole mod. */
    private boolean listed(List<String> entries, Material m) {
        String key = plugin.compat().key(m).toLowerCase(Locale.ROOT);
        for (String entry : entries) {
            String en = entry.trim().toLowerCase(Locale.ROOT);
            if (en.endsWith(":*") ? key.startsWith(en.substring(0, en.length() - 1)) : plugin.compat().matches(entry, m)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ keys

    private static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xffffffffL);
    }

    private static long blockKey(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | ((y + 2048) & 0xFFF);
    }

    public Entry entryAt(Block b) {
        Map<Long, Map<Long, Entry>> w = crops.get(b.getWorld().getName());
        if (w == null) return null;
        Map<Long, Entry> c = w.get(chunkKey(b.getX() >> 4, b.getZ() >> 4));
        return c == null ? null : c.get(blockKey(b.getX(), b.getY(), b.getZ()));
    }

    private void put(World w, Entry e) {
        crops.computeIfAbsent(w.getName(), k -> new HashMap<>())
                .computeIfAbsent(chunkKey(e.x >> 4, e.z >> 4), k -> new HashMap<>())
                .put(blockKey(e.x, e.y, e.z), e);
    }

    /** Lowest block of a stacking plant's column. */
    private static Block base(Block b) {
        Block base = b;
        while (base.getRelative(BlockFace.DOWN).getType() == b.getType()) base = base.getRelative(BlockFace.DOWN);
        return base;
    }

    // ------------------------------------------------------------------ tracking

    /** Starts timing a crop (or returns it when already timed); null when the block is no timed crop. */
    public Entry track(Block block) {
        if (!enabled()) return null;
        Rule r = rules.get(block.getType());
        if (r == null) return null;
        Block b = r.kind() == Kind.STACK ? base(block) : block;
        Entry known = entryAt(b);
        if (known != null) return known;
        Entry e = new Entry(b.getX(), b.getY(), b.getZ(), b.getType());
        long now = b.getWorld().getGameTime();
        e.last = now;
        e.due = now;
        if (r.kind() == Kind.RIPEN && b.getBlockData() instanceof Ageable a) {
            e.lastAge = a.getAge();
            e.progress = a.getAge() * stageTicks(r, a);
        }
        put(b.getWorld(), e);
        return e;
    }

    /** Checks a crop at its next chance (harvested berries, bone meal...). */
    public void recheck(Block b) {
        Entry e = entryAt(b);
        if (e != null) e.due = 0;
    }

    private static int stages(Rule r, Ageable a) {
        return a.getMaximumAge() + (r.transform() != null ? 1 : 0);
    }

    private static double stageTicks(Rule r, Ageable a) {
        return r.ticks() / Math.max(1, stages(r, a));
    }

    // ------------------------------------------------------------------ speed

    /** Growth per game tick (1 = the configured time) for a crop at this block; 0 = not growing (too dark). */
    public double rate(Block b, Rule r) {
        YamlConfiguration c = cfg();
        if (r.needsLight()) {
            int light = Math.max(b.getLightFromSky(), b.getLightFromBlocks());
            if (light < c.getInt("require-light", 9)) return 0;
        }
        double rate = Math.max(0, c.getDouble("speed-multiplier", 1));
        if (b.getRelative(BlockFace.DOWN).getBlockData() instanceof Farmland f && f.getMoisture() == 0) {
            rate *= Math.max(0, c.getDouble("dry-farmland-multiplier", 0.5));
        }
        return rate * bonusFactor(b);
    }

    /** Crop Growth on the land: -X% time = 1 / (1 - X%) speed. */
    public double bonusFactor(Block b) {
        int percent = bonusPercent(b);
        return percent <= 0 ? 1 : 1 / (1 - Math.min(0.95, percent / 100.0));
    }

    public int bonusPercent(Block b) {
        Claim c = plugin.claims().at(b.getLocation());
        if (c == null || !c.townLand() || c.townId() == null) return 0;
        Town town = plugin.towns().byId(c.townId());
        return town == null ? 0 : (int) Math.round(plugin.villageUpgrades().cropBonus(town));
    }

    // ------------------------------------------------------------------ growing

    public BukkitTask start() {
        if (task != null) task.cancel();
        long every = Math.max(1, cfg().getLong("check-interval-ticks", 20));
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, every, every);
        return task;
    }

    private void tick() {
        for (var wEntry : crops.entrySet()) {
            World world = Bukkit.getWorld(wEntry.getKey());
            if (world == null) continue;
            long now = world.getGameTime();
            for (var cEntry : wEntry.getValue().entrySet()) {
                long ck = cEntry.getKey();
                if (!world.isChunkLoaded((int) (ck >> 32), (int) ck)) continue; // unloaded: catches up when loaded
                Iterator<Entry> it = cEntry.getValue().values().iterator();
                while (it.hasNext()) {
                    Entry e = it.next();
                    if (e.due > now) continue;
                    if (!update(world.getBlockAt(e.x, e.y, e.z), e, now)) it.remove();
                }
            }
            wEntry.getValue().values().removeIf(Map::isEmpty);
        }
    }

    /** Grows a crop by the time passed since its last update. False = it is gone (stop tracking). */
    private boolean update(Block b, Entry e, long now) {
        if (b.getType() != e.type) return false;
        Rule r = rules.get(e.type);
        if (r == null) return false;
        long elapsed = Math.max(0, now - e.last);
        e.last = now;
        double rate = rate(b, r);
        return r.kind() == Kind.RIPEN ? ripen(b, e, r, elapsed, rate, now) : stack(b, e, r, elapsed, rate, now);
    }

    private boolean ripen(Block b, Entry e, Rule r, long elapsed, double rate, long now) {
        if (!(b.getBlockData() instanceof Ageable a)) return false;
        double stage = stageTicks(r, a);
        int stages = stages(r, a);
        // something else changed the age (bone meal, harvesting berries, a mod): continue from there
        if (a.getAge() != e.lastAge) e.progress = a.getAge() * stage;
        e.progress = Math.min(r.ticks(), e.progress + elapsed * rate);
        int target = (int) Math.floor(e.progress / stage + 1e-9);
        if (target >= stages && r.transform() != null) {
            b.setType(r.transform());
            return false;
        }
        int age = Math.min(a.getMaximumAge(), target);
        if (age > a.getAge()) {
            a.setAge(age);
            b.setBlockData(a);
        }
        e.lastAge = Math.max(a.getAge(), age);
        if (e.progress >= r.ticks() - 1e-9 || rate <= 0) e.due = now + RECHECK;
        else e.due = now + Math.max(1, (long) Math.ceil(((target + 1) * stage - e.progress) / rate));
        return true;
    }

    private boolean stack(Block base, Entry e, Rule r, long elapsed, double rate, long now) {
        Block top = base;
        int height = 1;
        while (top.getRelative(BlockFace.UP).getType() == e.type) {
            top = top.getRelative(BlockFace.UP);
            height++;
        }
        if (height >= r.maxHeight()) {
            e.progress = 0;
            e.due = now + RECHECK;
            return true;
        }
        e.progress += elapsed * rate;
        BlockData data = e.type.createBlockData();
        while (e.progress >= r.ticks() && height < r.maxHeight()) {
            Block above = top.getRelative(BlockFace.UP);
            if (!above.getType().isAir() || above.getY() >= above.getWorld().getMaxHeight() - 1 || !data.isSupported(above)) {
                e.progress = Math.min(e.progress, r.ticks());
                e.due = now + RECHECK; // blocked: try again later
                return true;
            }
            above.setBlockData(data);
            top = above;
            height++;
            e.progress -= r.ticks();
        }
        if (height >= r.maxHeight()) e.progress = 0;
        e.due = height >= r.maxHeight() || rate <= 0 ? now + RECHECK
                : now + Math.max(1, (long) Math.ceil((r.ticks() - e.progress) / rate));
        return true;
    }

    // ------------------------------------------------------------------ inspector data

    /** Share grown (0..1) of a crop: the whole crop for ripening ones, the next block for stacking plants. */
    public double share(Block b, Entry e) {
        Rule r = rules.get(e.type);
        if (r == null) return 0;
        sync(b, e);
        return Math.max(0, Math.min(1, e.progress / r.ticks()));
    }

    /** Game ticks left until fully grown (ripening) or the next block (stacking); -1 = not growing now. */
    public double ticksLeft(Block b, Entry e) {
        Rule r = rules.get(e.type);
        if (r == null) return -1;
        sync(b, e);
        double rate = rate(b, r);
        if (rate <= 0) return -1;
        return Math.max(0, r.ticks() - e.progress) / rate;
    }

    /** Brings a crop up to now without waiting for the timer (for the inspector). */
    private void sync(Block b, Entry e) {
        long now = b.getWorld().getGameTime();
        if (now > e.last) update(b, e, now);
    }

    public int count(Material type) {
        int n = 0;
        for (var w : crops.values()) for (var c : w.values()) for (Entry e : c.values()) if (e.type == type) n++;
        return n;
    }

    public Map<Material, Rule> rules() {
        return rules;
    }

    // ------------------------------------------------------------------ storage

    public void load() {
        crops.clear();
        file = plugin.storage().file("crops.yml");
        ConfigurationSection root = file.cfg().getConfigurationSection("crops");
        if (root == null) return;
        for (String world : root.getKeys(false)) {
            World w = Bukkit.getWorld(world);
            for (String line : root.getStringList(world)) {
                String[] p = line.split(",");
                if (p.length < 7) continue;
                try {
                    Material type = plugin.compat().material(p[3]);
                    if (type == null) continue;
                    Entry e = new Entry(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), type);
                    e.progress = Double.parseDouble(p[4]);
                    e.last = Long.parseLong(p[5]);
                    e.lastAge = Integer.parseInt(p[6]);
                    e.due = 0;
                    crops.computeIfAbsent(world, k -> new HashMap<>())
                            .computeIfAbsent(chunkKey(e.x >> 4, e.z >> 4), k -> new HashMap<>())
                            .put(blockKey(e.x, e.y, e.z), e);
                } catch (NumberFormatException ignored) {
                    // broken line
                }
            }
            if (w == null) plugin.getLogger().fine("crops.yml: world " + world + " is not loaded yet");
        }
    }

    public void save(boolean async) {
        if (file == null) return;
        YamlConfiguration out = file.clear();
        for (var w : crops.entrySet()) {
            List<String> lines = new ArrayList<>();
            for (var c : w.getValue().values()) {
                for (Entry e : c.values()) {
                    lines.add(e.x + "," + e.y + "," + e.z + "," + plugin.compat().key(e.type) + "," + e.progress + "," + e.last + "," + e.lastAge);
                }
            }
            if (!lines.isEmpty()) out.set("crops." + w.getKey(), lines);
        }
        file.save(async);
    }
}
