package com.definitivetowns.combat;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.TextDisplay;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Floating HP numbers (config.yml damage-indicators, text: messages.yml damage-indicator): every time a mob loses
 * or gains HP - hits, fire, poison, healing - "-45" (a critical "-67!", healing "+12") comes out of it, rises and is
 * gone after a second. Players only with damage-indicators.players. Never saved with the world.
 */
public final class DamageIndicators {
    private final DefinitiveTowns plugin;

    public DamageIndicators(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    /** @param change HP change: negative = lost, positive = healed */
    public void show(LivingEntity target, double change, boolean critical) {
        var cfg = plugin.configs().main();
        if (!cfg.getBoolean("damage-indicators.enabled", true)) return;
        if (target instanceof org.bukkit.entity.Player && !cfg.getBoolean("damage-indicators.players", false)) return;
        double damage = Math.abs(change);
        String key = change > 0 ? "damage-indicator.heal" : critical ? "damage-indicator.critical" : "damage-indicator.normal";
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Location at = target.getLocation().add(r.nextDouble(-0.4, 0.4), target.getHeight() + 0.2, r.nextDouble(-0.4, 0.4));
        String text = Text.color(plugin.messages().raw(key)
                .replace("%damage%", com.definitivetowns.mob.MobScalingService.compact(Math.max(1, Math.round(damage)))));
        int life = Math.max(5, cfg.getInt("damage-indicators.ticks", 20));
        TextDisplay d = at.getWorld().spawn(at, TextDisplay.class, t -> {
            t.setPersistent(false);
            t.setText(text);
            t.setBillboard(Display.Billboard.CENTER);
            t.setShadowed(true);
            t.setDefaultBackground(false);
            t.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            t.setTeleportDuration(3);
        });
        // rise a little, then vanish
        for (int i = 1; i <= 3; i++) {
            final int step = i;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (d.isValid()) d.teleport(at.clone().add(0, 0.25 * step, 0));
            }, (long) life * step / 4);
        }
        Bukkit.getScheduler().runTaskLater(plugin, d::remove, life);
    }
}
