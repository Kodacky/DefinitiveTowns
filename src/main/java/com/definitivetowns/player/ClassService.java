package com.definitivetowns.player;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.util.Result;
import com.definitivetowns.util.Text;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Player classes (classes.yml): Gatherer, Warrior, Paladin, Huntsman, Wizard, Necromancer. Chosen once from
 * level 10 in the Stats menu (armor stand). Every class has base bonuses that add to the stat points; class points
 * (1 at level 10, then 1 per level) are for the class upgrades that come later. Players without a class are
 * "Adepts".
 */
public final class ClassService {
    public record PlayerClass(String id, String color, Material icon, int slot, Map<String, Double> bonuses) {
    }

    private final DefinitiveTowns plugin;
    private final Map<String, PlayerClass> classes = new LinkedHashMap<>();

    public ClassService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public void load() {
        classes.clear();
        ConfigurationSection root = plugin.configs().get("classes.yml").getConfigurationSection("classes");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            Map<String, Double> bonuses = new LinkedHashMap<>();
            ConfigurationSection b = s.getConfigurationSection("bonuses");
            if (b != null) for (String k : b.getKeys(false)) bonuses.put(k, b.getDouble(k));
            classes.put(id, new PlayerClass(id, s.getString("color", "&f"),
                    plugin.compat().material(s.getString("icon"), Material.ARMOR_STAND), s.getInt("slot", -1), bonuses));
        }
        plugin.getLogger().info("Loaded " + classes.size() + " classes.");
    }

    public List<PlayerClass> all() {
        return Collections.unmodifiableList(new ArrayList<>(classes.values()));
    }

    public PlayerClass get(String id) {
        return id == null ? null : classes.get(id);
    }

    public PlayerClass of(OfflinePlayer p) {
        return get(plugin.profiles().get(p.getUniqueId()).playerClass());
    }

    /** A class bonus of the player's class (0 without a class). */
    public double bonus(OfflinePlayer p, String key) {
        if (!plugin.isEnabled(Feature.LEVELS)) return 0;
        PlayerClass c = of(p);
        return c == null ? 0 : c.bonuses().getOrDefault(key, 0.0);
    }

    public int levelRequired() {
        return plugin.configs().get("classes.yml").getInt("level-required", 10);
    }

    /** Class points: 1 at the required level and per level after, minus the ones spent. */
    public int classPoints(PlayerProfile prof) {
        int earned = prof.level() < levelRequired() ? 0
                : (prof.level() - levelRequired() + 1) * Math.max(0, plugin.configs().get("classes.yml").getInt("class-points-per-level", 1));
        return Math.max(0, earned - prof.classPointsSpent());
    }

    /** "Warrior" in its colour, or "Adept" for players without a class. */
    public String displayName(OfflinePlayer p) {
        PlayerClass c = of(p);
        return c == null ? plugin.messages().get("classes.adept") : name(c);
    }

    public String name(PlayerClass c) {
        return Text.color(c.color() + plugin.messages().raw("classes." + c.id() + ".name"));
    }

    /** Picks a class (once, from the required level). */
    public Result choose(Player p, PlayerClass c) {
        if (!plugin.isEnabled(Feature.LEVELS)) return Result.fail("module-disabled");
        PlayerProfile prof = plugin.profiles().get(p);
        if (prof.playerClass() != null && get(prof.playerClass()) != null) return Result.fail("classes.already-chosen", "class", displayName(p));
        if (prof.level() < levelRequired()) return Result.fail("classes.level-too-low", "level", levelRequired());
        prof.setPlayerClass(c.id());
        plugin.profiles().save(prof);
        plugin.stats().apply(p, true);
        p.sendTitle(plugin.messages().get("classes.title", "class", name(c)), plugin.messages().get("classes.subtitle", "class", name(c)), 10, 70, 20);
        return Result.ok("classes.chosen", "class", name(c));
    }
}
