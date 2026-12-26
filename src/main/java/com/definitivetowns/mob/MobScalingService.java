package com.definitivetowns.mob;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Text;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Mob levels that grow with distance from the world centre (default 0,0). Settings in mobs.yml. */
public final class MobScalingService {
    private final DefinitiveTowns plugin;

    public MobScalingService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private YamlConfiguration cfg() {
        return plugin.configs().mobs();
    }

    /**
     * Level range of the mobs at a location. mobs.yml level-by-distance (default): start-level within safe-radius of
     * the centre, then +1 every blocks-per-level, +/- spread. Otherwise level-zones: a random level in a range
     * that widens with distance. Capped at max-level; a world's level-offset is added. Null when mobs don't scale here.
     */
    public int[] levelRange(Location loc) {
        if (loc.getWorld() == null) return null;
        YamlConfiguration c = cfg();
        String world = loc.getWorld().getName();
        if (!c.getStringList("worlds").isEmpty() && !c.getStringList("worlds").contains(world)) return null;
        ConfigurationSection w = c.getConfigurationSection("world-overrides." + world);
        double cx = w != null ? w.getDouble("center-x", c.getDouble("center-x", 0)) : c.getDouble("center-x", 0);
        double cz = w != null ? w.getDouble("center-z", c.getDouble("center-z", 0)) : c.getDouble("center-z", 0);
        int offset = w != null ? w.getInt("level-offset", 0) : 0;
        double dist = Math.hypot(loc.getX() - cx, loc.getZ() - cz);
        int max = c.getInt("max-level", 100);
        if (c.getBoolean("level-by-distance.enabled", true)) {
            // one level per blocks-per-level after safe-radius, then a random level within +/- spread of it
            String d = "level-by-distance.";
            int steps = (int) Math.floor(Math.max(0, dist - c.getDouble(d + "safe-radius", 250))
                    / Math.max(1, c.getDouble(d + "blocks-per-level", 100)));
            int level = Math.max(1, Math.min(max, c.getInt(d + "start-level", 1) + steps + offset));
            int spread = Math.max(0, c.getInt(d + "spread", 1)); // a little variety: the level +/- spread
            return new int[]{Math.max(1, level - spread), Math.min(max, level + spread)};
        }
        String z = "level-zones.";
        int steps = (int) Math.ceil(Math.max(0, dist - c.getDouble(z + "inner-radius", 1000)) / Math.max(1, c.getDouble(z + "step-blocks", 250)));
        int lo = c.getInt(z + "inner-min", 1) + steps * c.getInt(z + "min-per-step", 2) + offset;
        int hi = c.getInt(z + "inner-max", 10) + steps * c.getInt(z + "max-per-step", 3) + offset;
        lo = Math.max(1, Math.min(max, lo));
        hi = Math.max(lo, Math.min(max, hi));
        return new int[]{lo, hi};
    }

    /** A random level for a mob spawning here (0 when mobs don't scale in this world). */
    public int levelAt(Location loc) {
        int[] r = levelRange(loc);
        return r == null ? 0 : r[0] + ThreadLocalRandom.current().nextInt(r[1] - r[0] + 1);
    }

    public boolean shouldScale(LivingEntity e) {
        if (e instanceof Player || plugin.npcs().isNpc(e) || e.getScoreboardTags().contains(com.definitivetowns.npc.NpcManager.NPC_TAG)) return false;
        YamlConfiguration c = cfg();
        String key = plugin.compat().key(e.getType());
        for (String ex : c.getStringList("excluded-types")) if (plugin.compat().matches(ex, e.getType())) return false;
        if (modded(e)) return c.getBoolean("scale-modded-mobs", false); // only vanilla mobs get levels
        if (c.getBoolean("hostile-only", true)) return e instanceof Enemy;
        return !key.isEmpty();
    }

    /** Mob ranks: NORMAL, ELITE, BOSS (mobs.yml ranks). */
    public enum Rank {NORMAL, ELITE, BOSS}

    private String rankPath(Rank r) {
        return "ranks." + r.name().toLowerCase(java.util.Locale.ROOT) + ".";
    }

    /** Where and when Elites / Bosses last appeared (rank-limits cooldown). */
    private record RankSpawn(java.util.UUID world, double x, double z, long at) {
    }

    private final java.util.Map<Rank, java.util.List<RankSpawn>> recentRanks = new java.util.EnumMap<>(Rank.class);

    /**
     * Rolls Elite / Boss with their chance (mobs.yml rank-limits.<rank>.chance x ranks.chance-multiplier). A rank
     * can't appear again within radius blocks of the last one for cooldown-minutes - mobs spawn many times a minute,
     * so without it even a tiny chance comes up again and again in the same area.
     */
    private Rank rollRank(Location loc) {
        YamlConfiguration c = cfg();
        double mult = c.getDouble("ranks.chance-multiplier", 1);
        double roll = ThreadLocalRandom.current().nextDouble(100);
        double boss = rankChance(Rank.BOSS, 0.03) * mult;
        double elite = rankChance(Rank.ELITE, 3) * mult;
        Rank rank = roll < boss ? Rank.BOSS : roll < boss + elite ? Rank.ELITE : Rank.NORMAL;
        if (rank == Rank.NORMAL || loc == null || loc.getWorld() == null) return rank;
        String path = "rank-limits." + rank.name().toLowerCase(java.util.Locale.ROOT) + ".";
        long cooldown = (long) (c.getDouble(path + "cooldown-minutes", rank == Rank.BOSS ? 30 : 0) * 60_000);
        if (cooldown <= 0) return rank;
        double radius = c.getDouble(path + "radius", rank == Rank.BOSS ? 512 : 64);
        long now = System.currentTimeMillis();
        var list = recentRanks.computeIfAbsent(rank, r -> new java.util.ArrayList<>());
        list.removeIf(s -> now - s.at() >= cooldown);
        java.util.UUID world = loc.getWorld().getUID();
        for (RankSpawn s : list) {
            if (s.world().equals(world) && Math.hypot(s.x() - loc.getX(), s.z() - loc.getZ()) <= radius) return Rank.NORMAL;
        }
        list.add(new RankSpawn(world, loc.getX(), loc.getZ(), now));
        return rank;
    }

    private double rankChance(Rank rank, double fallback) {
        YamlConfiguration c = cfg();
        String limit = "rank-limits." + rank.name().toLowerCase(java.util.Locale.ROOT) + ".chance";
        return c.isSet(limit) ? c.getDouble(limit) : c.getDouble(rankPath(rank) + "chance", fallback);
    }

    public Rank rank(Entity e) {
        String r = e.getPersistentDataContainer().get(plugin.keys().key("mob_rank"), PersistentDataType.STRING);
        try {
            return r == null ? Rank.NORMAL : Rank.valueOf(r);
        } catch (IllegalArgumentException ex) {
            return Rank.NORMAL;
        }
    }

    private double rankValue(Entity e, String key, double normal) {
        Rank r = rank(e);
        return r == Rank.NORMAL ? normal : cfg().getDouble(rankPath(r) + key, normal);
    }

    public double rankDamage(Entity e) {
        return rankValue(e, "damage", 1);
    }

    /** The rank fire and freezing go by: vanilla's own bosses (mobs.yml boss-types) have no rank but count as one. */
    public Rank standing(Entity e) {
        Rank rank = rank(e);
        if (rank != Rank.NORMAL || e instanceof Player) return rank;
        for (String type : cfg().getStringList("boss-types")) if (plugin.compat().matches(type, e.getType())) return Rank.BOSS;
        return Rank.NORMAL;
    }

    /** Percent of a hit the armour of a mob of this level stops (mobs.yml armor-levels). */
    public double armorOfLevel(int level) {
        return Math.max(0, Math.min(95, levelCurve(cfg().getConfigurationSection("armor-levels"), level)));
    }

    /**
     * Percent of a hit this mob's own armour stops. It was fixed together with its HP when it spawned; mobs from before
     * 0.28.24 still have their full HP and no armour. Mobs without a level: the level 1 value.
     */
    public double armor(LivingEntity e) {
        if (e instanceof Player || modded(e) || !plugin.health().enabled()) return 0;
        Double v = e.getPersistentDataContainer().get(plugin.keys().key("mob_armor"), PersistentDataType.DOUBLE);
        return v != null ? v : level(e) > 0 ? 0 : armorOfLevel(1);
    }

    /**
     * Toughness of a mob, the damage it takes to kill it (its HP before {@link #armor} takes its share): hp-curve.base-hp x (vanilla max health / 20) x the hp-levels multiplier x rank:
     * a level 1 zombie has 100, level 10 150, 20 260, 30 550, 35 900, 50 2,200, 100 17,700 (spiders 80%, endermen 200%...).
     */
    private double toughness(LivingEntity e, int level, Rank rank) {
        YamlConfiguration c = cfg();
        Attribute a = plugin.compat().attribute("max_health");
        AttributeInstance inst = a == null ? null : e.getAttribute(a);
        double vanilla = inst == null ? 20 : inst.getBaseValue();
        double hp = c.getDouble("hp-curve.base-hp", 100) * (vanilla / 20.0) * hpMultiplier(level);
        return hp * (rank == Rank.NORMAL ? 1 : c.getDouble(rankPath(rank) + "hp", 1));
    }

    /** Custom max HP stored on a scaled mob (custom health), or -1. */
    public double storedMaxHp(Entity e) {
        Double v = e.getPersistentDataContainer().get(plugin.keys().key("mob_max_hp"), PersistentDataType.DOUBLE);
        return v == null ? -1 : v;
    }

    public void apply(LivingEntity e, int level) {
        apply(e, level, null);
    }

    /** Gives a mob its level and rank (null = rolled with the rank chances). */
    public void apply(LivingEntity e, int level, Rank forced) {
        YamlConfiguration c = cfg();
        level = Math.max(1, Math.min(c.getInt("max-level", 100), level));
        Rank rank = forced != null ? forced : rollRank(e.getLocation());
        var pdc = e.getPersistentDataContainer();
        pdc.set(plugin.keys().mobLevel, PersistentDataType.INTEGER, level);
        pdc.set(plugin.keys().key("mob_rank"), PersistentDataType.STRING, rank.name());
        double hp = toughness(e, level, rank);
        if (plugin.health().enabled()) {
            double armor = armorOfLevel(level);
            hp *= 1 - armor / 100.0; // what the armour stops is not needed as HP: the same number of hits kills it
            pdc.set(plugin.keys().key("mob_armor"), PersistentDataType.DOUBLE, armor);
            pdc.set(plugin.keys().key("mob_max_hp"), PersistentDataType.DOUBLE, hp);
        } else {
            // without custom health the vanilla max health carries it (/5)
            Attribute maxHealth = plugin.compat().attribute("max_health");
            AttributeInstance inst = maxHealth == null ? null : e.getAttribute(maxHealth);
            if (inst != null) {
                for (AttributeModifier m : new java.util.ArrayList<>(inst.getModifiers())) {
                    if (plugin.keys().mobHealth.equals(m.getKey())) inst.removeModifier(m);
                }
                double factor = hp / 5.0 / Math.max(1, inst.getBaseValue()) - 1;
                if (factor > 0) inst.addModifier(new AttributeModifier(plugin.keys().mobHealth, factor,
                        AttributeModifier.Operation.ADD_SCALAR, EquipmentSlotGroup.ANY));
                e.setHealth(inst.getValue());
            }
        }
        e.setRemoveWhenFarAway(rank == Rank.NORMAL);
        refreshName(e, hp);
        if (rank != Rank.NORMAL) showRank(e, rank);
    }

    // ------------------------------------------------------------------ Elite / Boss looks

    /** Elites and Bosses on loaded chunks, for their particles. */
    private final java.util.Set<LivingEntity> ranked = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /**
     * Makes an Elite / Boss stand out (mobs.yml ranks.<rank>): bigger (scale-min..scale-max, +25% = 0.25), glowing
     * if set, and particles around it (see {@link #startRankEffects}).
     */
    private void showRank(LivingEntity e, Rank rank) {
        YamlConfiguration c = cfg();
        String path = rankPath(rank);
        double min = c.getDouble(path + "scale-min", rank == Rank.BOSS ? 0.5 : 0.25);
        double max = Math.max(min, c.getDouble(path + "scale-max", rank == Rank.BOSS ? 1.5 : 0.25));
        double bonus = min + ThreadLocalRandom.current().nextDouble() * (max - min);
        Attribute scale = plugin.compat().attribute("scale");
        AttributeInstance inst = scale == null ? null : e.getAttribute(scale);
        NamespacedKey key = plugin.keys().key("rank_scale");
        if (inst != null && bonus > 0) {
            for (AttributeModifier m : new java.util.ArrayList<>(inst.getModifiers())) if (key.equals(m.getKey())) inst.removeModifier(m);
            inst.addModifier(new AttributeModifier(key, bonus, AttributeModifier.Operation.ADD_SCALAR, EquipmentSlotGroup.ANY));
        }
        e.setGlowing(c.getBoolean(path + "glowing", rank == Rank.BOSS));
        ranked.add(e);
    }

    /** Elites / Bosses of a freshly loaded chunk get their particles again. */
    public void track(LivingEntity e) {
        if (rank(e) != Rank.NORMAL) ranked.add(e);
    }

    /** Particles around Elites and Bosses (mobs.yml ranks.<rank>.particle / particle-count), every 10 ticks. */
    public org.bukkit.scheduler.BukkitTask startRankEffects() {
        return org.bukkit.Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            var it = ranked.iterator();
            while (it.hasNext()) {
                LivingEntity e = it.next();
                if (e == null || !e.isValid()) {
                    it.remove();
                    continue;
                }
                Rank rank = rank(e);
                String path = rankPath(rank);
                org.bukkit.Particle particle = particle(cfg().getString(path + "particle", rank == Rank.BOSS ? "SOUL_FIRE_FLAME" : "WAX_ON"));
                if (particle == null) continue;
                double h = e.getHeight();
                e.getWorld().spawnParticle(particle, e.getLocation().add(0, h / 2, 0), cfg().getInt(path + "particle-count", rank == Rank.BOSS ? 12 : 6),
                        e.getWidth() * 0.6, h * 0.4, e.getWidth() * 0.6, 0.01);
            }
        }, 10L, 10L);
    }

    private static org.bukkit.Particle particle(String name) {
        try {
            return org.bukkit.Particle.valueOf(name.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException ex) {
            return null;
        }
    }

    /** Stored level of a mob, 0 if unscaled. */
    public int level(Entity e) {
        Integer l = e.getPersistentDataContainer().get(plugin.keys().mobLevel, PersistentDataType.INTEGER);
        return l == null ? 0 : l;
    }

    /**
     * XP for killing a mob (mobs.yml xp): (base + per-level x level ^ level-power) x rank, +higher-level-bonus % per
     * level the mob is above the killer (up to max-higher-bonus %), -lower-level-penalty % per level below (down to
     * min-percent %). Level 1: 8.5 XP, level 50: 185, level 100: 508 - about 165 hours of same-level kills to 100.
     */
    public double xpReward(Entity mob, int mobLevel, int playerLevel) {
        YamlConfiguration c = cfg();
        String x = "xp.";
        double xp = c.getDouble(x + "base", 8) + c.getDouble(x + "per-level", 0.5) * Math.pow(mobLevel, c.getDouble(x + "level-power", 1.5));
        int diff = mobLevel - playerLevel;
        double percent = diff >= 0
                ? 100 + Math.min(c.getDouble(x + "max-higher-bonus", 100), diff * c.getDouble(x + "higher-level-bonus", 10))
                : Math.max(c.getDouble(x + "min-percent", 10), 100 + diff * c.getDouble(x + "lower-level-penalty", 10));
        return xp * percent / 100.0 * rankValue(mob, "xp", 1);
    }

    /**
     * Coins for a kill (mobs.yml kill-rewards.coins.<rank>: [min, max]): min at level 1 rising evenly to max at
     * max-level, a whole number.
     */
    public double moneyReward(Entity mob, int level) {
        YamlConfiguration c = cfg();
        List<Double> r = c.getDoubleList("kill-rewards.coins." + rank(mob).name().toLowerCase(java.util.Locale.ROOT));
        if (r.size() < 2) return 0;
        int max = Math.max(2, c.getInt("max-level", 100));
        double t = Math.max(0, Math.min(1, (level - 1) / (double) (max - 1)));
        return Math.round(r.get(0) + (r.get(1) - r.get(0)) * t);
    }

    /** "Lv.12 Elite Zombie" for chat (mobs.yml kill-rewards.mob-name). */
    public String chatName(Entity mob) {
        YamlConfiguration c = cfg();
        Rank rank = rank(mob);
        return Text.replace(c.getString("kill-rewards.mob-name", "&7Lv.%level% %rank%&f%name%"), "level", level(mob),
                "rank", rank == Rank.NORMAL ? "" : c.getString(rankPath(rank) + "name", ""), "name", Text.pretty(mob.getType().name()));
    }

    /** Damage of a mob's plain melee hit before armour (vanilla attack damage x level scaling x rank), for /dt admin mob info. */
    public double meleeDamage(LivingEntity e) {
        Attribute a = plugin.compat().attribute("attack_damage");
        AttributeInstance inst = a == null ? null : e.getAttribute(a);
        double vanilla = inst == null ? 0 : inst.getValue();
        var c = plugin.configs().get("combat.yml");
        int level = Math.max(1, level(e));
        return vanilla * c.getDouble("mob-damage-curve.damage-scale", 5) * damageMultiplier(level) * rankDamage(e);
    }

    /** HP x of a level (mobs.yml hp-levels; old servers without it: the hp-curve power formula). */
    public double hpMultiplier(int level) {
        YamlConfiguration c = cfg();
        double v = levelCurve(c.getConfigurationSection("hp-levels"), level);
        return v > 0 ? v : Math.pow(1 + c.getDouble("hp-curve.growth", 0.07) * (level - 1), c.getDouble("hp-curve.power", 2.5));
    }

    /** Damage x of a level (combat.yml mob-damage-levels; without it: the mob-damage-curve power formula). */
    public double damageMultiplier(int level) {
        var c = plugin.configs().get("combat.yml");
        double v = levelCurve(c.getConfigurationSection("mob-damage-levels"), level);
        return v > 0 ? v : Math.pow(1 + c.getDouble("mob-damage-curve.growth", 0.06) * (level - 1), c.getDouble("mob-damage-curve.power", 1.8));
    }

    /**
     * A curve given as "level: multiplier" points. Between two points the multiplier grows by the same percent every
     * level (geometric), below the first / above the last point it stays at that point. -1 when there are no points.
     */
    public static double levelCurve(org.bukkit.configuration.ConfigurationSection points, int level) {
        if (points == null) return -1;
        java.util.TreeMap<Integer, Double> map = new java.util.TreeMap<>();
        for (String k : points.getKeys(false)) {
            try {
                double v = points.getDouble(k);
                if (v > 0) map.put(Integer.parseInt(k.trim()), v);
            } catch (NumberFormatException ignored) {
                // not a level
            }
        }
        if (map.isEmpty()) return -1;
        var lo = map.floorEntry(level);
        var hi = map.ceilingEntry(level);
        if (lo == null) return hi.getValue();
        if (hi == null || hi.getKey().equals(lo.getKey())) return lo.getValue();
        double t = (level - lo.getKey()) / (double) (hi.getKey() - lo.getKey());
        return Math.exp(Math.log(lo.getValue()) * (1 - t) + Math.log(hi.getValue()) * t);
    }

    /** A mob from a mod (its id isn't minecraft:...). */
    public boolean modded(Entity e) {
        String key = plugin.compat().key(e.getType());
        return key.contains(":") && !key.startsWith("minecraft:");
    }

    /**
     * Name tag of a scaled mob (mobs.yml name-tag): "[Lv.12] Elite Zombie" and, with show-health, its HP
     * ("❤ 1.2k/3.5k"), always visible when show-health is on.
     */
    public void refreshName(LivingEntity e, double hp) {
        YamlConfiguration c = cfg();
        int level = level(e);
        if (level <= 0 || !c.getBoolean("name-tag.enabled", true)) return;
        Rank rank = rank(e);
        String rankName = rank == Rank.NORMAL ? "" : c.getString(rankPath(rank) + "name", "");
        String name = Text.replace(c.getString("name-tag.display", "&7[Lv.%level%] %rank%&f%name%"),
                "level", level, "rank", rankName, "name", Text.pretty(e.getType().name()));
        boolean health = c.getBoolean("name-tag.show-health", true) && plugin.health().tracks(e);
        if (health) {
            name += Text.replace(c.getString("name-tag.health", " &c❤ %health%&7/&c%max_health%"),
                    "health", compact(Math.ceil(hp)), "max_health", compact(Math.ceil(plugin.health().max(e))));
        }
        e.setCustomName(Text.color(name));
        e.setCustomNameVisible(health || c.getBoolean("name-tag.always-visible", false)
                || (rank != Rank.NORMAL && c.getBoolean("ranks.name-always-visible", true)));
    }

    /** 950, 1.2k, 17.7k, 1.5m */
    public static String compact(double v) {
        if (v >= 1_000_000) return String.format(java.util.Locale.ROOT, "%.1fm", v / 1_000_000).replace(".0m", "m");
        if (v >= 10_000) return String.format(java.util.Locale.ROOT, "%.1fk", v / 1_000).replace(".0k", "k");
        return String.valueOf((long) v);
    }
}
