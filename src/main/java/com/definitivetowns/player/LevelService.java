package com.definitivetowns.player;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.Feature;
import com.definitivetowns.api.event.PlayerLevelUpEvent;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Plugin levels (replace vanilla XP levels). Formula and rewards in levels.yml. */
public final class LevelService {
    /** levels.yml vanilla-xp.mode */
    public enum VanillaMode { CONVERT, DISABLE }

    /** What the plugin last put on a player's XP bar. Any other change was made by vanilla code or a mod. */
    private record Shown(int level, float exp, int total) {
    }

    private final DefinitiveTowns plugin;
    private final Map<UUID, Shown> shown = new ConcurrentHashMap<>();

    public LevelService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    public int maxLevel() {
        return plugin.configs().levels().getInt("max-level", 100);
    }

    /** XP needed to go from {@code level} to {@code level + 1}. */
    /**
     * XP from {@code level} to the next: multiplier x (square x level^2 + linear x level) (levels.yml xp-curve).
     * Default f(x) = x^2 + 3x scaled by 25: level 1 -> 2 costs 100, 2 -> 3 costs 250, 99 -> 100 costs 252,450.
     */
    public double xpRequired(int level) {
        var c = plugin.configs().levels();
        return Math.max(1, c.getDouble("xp-curve.multiplier", 25)
                * (c.getDouble("xp-curve.square", 1) * level * level + c.getDouble("xp-curve.linear", 3) * level));
    }

    public double progress(PlayerProfile p) {
        if (p.level() >= maxLevel()) return 1;
        return Math.min(1, p.xp() / xpRequired(p.level()));
    }

    /** @return the XP actually added (after xp-sources.multiplier and the visit boost of a town), 0 when none */
    public double addXp(Player player, double amount) {
        if (!plugin.isEnabled(Feature.LEVELS) || amount <= 0) return 0;
        PlayerProfile p = plugin.profiles().get(player);
        int max = maxLevel();
        if (p.level() >= max) return 0;
        amount *= plugin.configs().levels().getDouble("xp-sources.multiplier", 1.0)
                * (1 + plugin.visitBoosts().of(player).xpPercent() / 100.0);
        int old = p.level();
        double xp = p.xp() + amount;
        while (p.level() < max && xp >= xpRequired(p.level())) {
            xp -= xpRequired(p.level());
            p.setLevel(p.level() + 1);
        }
        syncPoints(p);
        p.setXp(p.level() >= max ? 0 : xp);
        if (p.level() > old) {
            Bukkit.getPluginManager().callEvent(new PlayerLevelUpEvent(player, old, p.level()));
            plugin.messages().send(player, "level.up", "level", p.level(), "points", p.unspentPoints());
            int classPoints = plugin.classes().classPoints(p);
            if (p.level() >= plugin.classes().levelRequired() && classPoints > 0) {
                plugin.messages().send(player, p.playerClass() == null && old < plugin.classes().levelRequired()
                        ? "classes.unlocked" : "classes.point-gained", "points", classPoints);
            }
            if (plugin.configs().levels().getBoolean("level-up.sound", true)) {
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
            }
            if (plugin.configs().levels().getBoolean("level-up.full-heal", true)) {
                p.setMana(plugin.stats().maxMana(player));
            }
        }
        syncDisplay(player);
        return amount;
    }

    /**
     * Stat points always match the level: levels.yml starting-points + stat-points-per-level (1) for every level
     * after the first. Unspent points are topped up; if more were spent than the level allows (e.g. the old 3 per
     * level), every stat is reset and all points are given back to spend again.
     */
    public void syncPoints(PlayerProfile p) {
        var c = plugin.configs().levels();
        int allowed = c.getInt("starting-points", 0) + (p.level() - 1) * Math.max(0, c.getInt("stat-points-per-level", 1));
        int spent = p.spentPoints();
        if (spent > allowed) {
            for (Stat s : Stat.values()) p.setStat(s, 0);
            spent = 0;
        }
        p.setUnspentPoints(allowed - spent);
    }

    public void setLevel(Player player, int level) {
        PlayerProfile p = plugin.profiles().get(player);
        p.setLevel(Math.min(maxLevel(), Math.max(1, level)));
        p.setXp(0);
        syncPoints(p);
        plugin.stats().apply(player, true);
        syncDisplay(player);
    }

    public VanillaMode vanillaMode() {
        String m = plugin.configs().levels().getString("vanilla-xp.mode", "CONVERT");
        try {
            return VanillaMode.valueOf(m.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return VanillaMode.CONVERT;
        }
    }

    /**
     * Shows the plugin level/progress in the vanilla XP bar (levels.yml display.xp-bar), or an empty bar
     * when that display is off, and remembers what was shown for {@link #watch(Player)}.
     */
    public void syncDisplay(Player player) {
        if (!plugin.isEnabled(Feature.LEVELS)) return;
        if (plugin.configs().levels().getBoolean("display.xp-bar", true)) {
            PlayerProfile p = plugin.profiles().get(player);
            player.setLevel(p.level());
            player.setExp((float) Math.max(0, Math.min(0.999, progress(p))));
        } else {
            player.setLevel(0);
            player.setExp(0f);
        }
        shown.put(player.getUniqueId(), new Shown(player.getLevel(), player.getExp(), player.getTotalExperience()));
    }

    public void forget(UUID player) {
        shown.remove(player);
    }

    /**
     * Catches experience that did not come from an orb: mods (e.g. Cobblemon battle XP), other plugins and
     * {@code /xp} change the vanilla XP directly without any event. Gains are converted at
     * {@code vanilla-xp.other-rate}; losses (enchanting, anvil) are ignored. The bar is then restored.
     */
    public void watch(Player player) {
        Shown s = shown.get(player.getUniqueId());
        if (s == null) {
            syncDisplay(player);
            return;
        }
        int total = player.getTotalExperience();
        int level = player.getLevel();
        float exp = player.getExp();
        if (total == s.total() && level == s.level() && exp == s.exp()) return;
        double gained = 0;
        if (total > s.total()) {
            gained = total - s.total(); // points added with giveExp / giveExperiencePoints
        } else {
            double diff = vanillaPoints(level, exp) - vanillaPoints(s.level(), s.exp());
            if (diff > 0) gained = diff; // levels added with giveExpLevels / setLevel
        }
        if (gained > 0 && vanillaMode() == VanillaMode.CONVERT) {
            double xp = gained * plugin.configs().levels().getDouble("vanilla-xp.other-rate", 0.05);
            if (xp > 0) addXp(player, xp);
        }
        syncDisplay(player); // addXp skips this at max level
    }

    /** Vanilla XP points a level + bar progress stands for (vanilla 1.21 formulas). */
    static double vanillaPoints(int level, float progress) {
        double l = Math.max(0, level);
        double base = level <= 16 ? l * l + 6 * l
                : level <= 31 ? 2.5 * l * l - 40.5 * l + 360
                : 4.5 * l * l - 162.5 * l + 2220;
        double next = level <= 15 ? 2 * l + 7 : level <= 30 ? 5 * l - 38 : 9 * l - 158;
        return base + Math.max(0, Math.min(1, progress)) * next;
    }
}
