package com.definitivetowns.gear;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.SmallFireball;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** What elemental weapons leave on an enemy: burning, poison (damage over time) and freezing. */
public final class ElementalStatusService {
    private enum Kind {BURN, POISON}

    private record Target(UUID entity, Kind kind) {
    }

    /** One running damage over time. A new hit only starts its time again, so it never stacks and never skips a second. */
    private static final class Running {
        UUID owner;
        int secondsLeft;
        double amount;
        int ownerLevel;
    }

    /** Game ticks between particles; the damage comes once a second. */
    private static final int STEP = 5;
    private static final Particle.DustOptions POISON_DUST = new Particle.DustOptions(Color.fromRGB(0x4CAF2A), 1.1f);

    private final DefinitiveTowns plugin;
    private final Map<Target, Running> running = new HashMap<>();
    /** frozen creature -> game ticks left */
    private final Map<UUID, Long> frozen = new HashMap<>();

    public ElementalStatusService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    /** Burning: every second takes {@code percent} of the target's full health, less what its armour stops. */
    public void burn(Player owner, LivingEntity target, double percent, int seconds) {
        apply(owner, target, Kind.BURN, percent, seconds);
    }

    /** Poison: every second takes {@code damage}, whatever armour is worn. */
    public void poison(Player owner, LivingEntity target, double damage, int seconds) {
        apply(owner, target, Kind.POISON, damage, seconds);
    }

    private void apply(Player owner, LivingEntity target, Kind kind, double amount, int seconds) {
        if (amount <= 0 || seconds <= 0) return;
        Target key = new Target(target.getUniqueId(), kind);
        Running r = running.get(key);
        boolean fresh = r == null;
        if (fresh) running.put(key, r = new Running());
        r.owner = owner.getUniqueId();
        r.secondsLeft = seconds;
        r.amount = amount;
        r.ownerLevel = plugin.profiles().get(owner).level();
        if (!fresh) return;
        Running state = r;
        new BukkitRunnable() {
            int steps = 0;

            @Override
            public void run() {
                if (!target.isValid() || target.isDead() || protectedNow(target, kind)) {
                    stop();
                    return;
                }
                particles(target, kind);
                if (++steps % (20 / STEP) != 0) return;
                state.secondsLeft--;
                plugin.damage().overTime(Bukkit.getPlayer(state.owner), target, damage(target, kind, state));
                if (state.secondsLeft <= 0) stop();
            }

            private void stop() {
                running.remove(key);
                cancel();
            }
        }.runTaskTimer(plugin, STEP, STEP);
    }

    private double damage(LivingEntity target, Kind kind, Running r) {
        boolean tracked = plugin.health().tracks(target);
        double gap = plugin.damage().gapDealt(r.ownerLevel, target);
        if (kind == Kind.POISON) return (tracked ? r.amount : r.amount / 5) * gap; // / 5: vanilla-sized HP (a Pokemon)
        double max = tracked ? plugin.health().max(target) : plugin.health().vanillaMax(target);
        return max * r.amount / 100.0 * gap * fireFactor(target) * plugin.damage().fireShare(target)
                * (1 - plugin.damage().reduction(target, r.ownerLevel));
    }

    private static boolean protectedNow(LivingEntity target, Kind kind) {
        if (target instanceof Player p && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR)) return true;
        return kind == Kind.BURN && target.hasPotionEffect(PotionEffectType.FIRE_RESISTANCE);
    }

    private static void particles(LivingEntity t, Kind kind) {
        Location at = t.getLocation().add(0, t.getHeight() / 2, 0);
        double w = t.getWidth() / 2.5, h = t.getHeight() / 3.5;
        if (kind == Kind.BURN) t.getWorld().spawnParticle(Particle.FLAME, at, 6, w, h, w, 0.01);
        else t.getWorld().spawnParticle(Particle.DUST, at, 5, w, h, w, 0, POISON_DUST);
    }

    /** What fire does to a creature: less with the full Burned set, more while it is frozen. */
    public double fireFactor(LivingEntity e) {
        double factor = frozenBonus(e);
        if (!plugin.gear().fullSet(e, "burned-set")) return factor;
        return factor * Math.max(0, 1 - plugin.gear().effect("burned-set").getDouble("fire-resistance-percent", 50) / 100.0);
    }

    /** Fire attacks - burning weapons and staffs, flaming arrows, blaze fireballs - hit the frozen harder. */
    public double hitFactor(LivingEntity victim, EntityDamageByEntityEvent e) {
        if (!frozen(victim)) return 1;
        Entity by = e.getDamager();
        boolean fire = by instanceof Projectile ? by instanceof SmallFireball || by.getFireTicks() > 0
                : plugin.gear().has(plugin.damage().weapon(e), "burn");
        return fire ? frozenBonus(victim) : 1;
    }

    private double frozenBonus(LivingEntity e) {
        return frozen(e) ? 1 + plugin.gear().effect("freeze").getDouble("fire-bonus-percent", 50) / 100.0 : 1;
    }

    // ------------------------------------------------------------------ freezing

    public boolean frozen(Entity e) {
        return e != null && frozen.containsKey(e.getUniqueId());
    }

    /**
     * Holds a creature in place: no walking, jumping, hitting or shooting ({@link GearCombatListener}). Elites and Bosses
     * thaw sooner (elemental-gear.yml effects.freeze elite-percent / boss-percent).
     */
    public void freeze(LivingEntity target, double seconds) {
        double percent = switch (plugin.mobs().standing(target)) {
            case NORMAL -> 100;
            case ELITE -> plugin.gear().effect("freeze").getDouble("elite-percent", 100);
            case BOSS -> plugin.gear().effect("freeze").getDouble("boss-percent", 50);
        };
        int ticks = (int) Math.round(seconds * 20 * percent / 100.0);
        if (ticks <= 0) return;
        boolean fresh = !frozen.containsKey(target.getUniqueId());
        frozen.put(target.getUniqueId(), (long) ticks);
        // ends on its own, so nothing stays slow after a crash
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 9, false, false, false));
        target.getWorld().playSound(target.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.7f, 1.5f);
        if (target instanceof Player p) Text.actionBar(p, plugin.messages().get("elemental-gear.frozen"));
        if (!fresh) return;
        new BukkitRunnable() {
            @Override
            public void run() {
                long left = frozen.getOrDefault(target.getUniqueId(), 0L) - 1;
                if (left < 0 || !target.isValid() || target.isDead()) {
                    frozen.remove(target.getUniqueId());
                    cancel();
                    return;
                }
                frozen.put(target.getUniqueId(), left);
                if (!(target instanceof Player)) target.setVelocity(new Vector(0, Math.min(0, target.getVelocity().getY()), 0));
                if (left % 4 == 0) {
                    target.getWorld().spawnParticle(Particle.SNOWFLAKE, target.getLocation().add(0, target.getHeight() / 2, 0), 8,
                            target.getWidth() / 2, target.getHeight() / 3, target.getWidth() / 2, 0.01);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }
}
