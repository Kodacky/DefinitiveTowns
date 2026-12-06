package com.definitivetowns.town;

import com.definitivetowns.DefinitiveTowns;
import com.definitivetowns.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Admin tool to see that Crop Growth works ({@code /dt admin crops}). Counts every vanilla growth step of the
 * crops Crop Growth handles and the bonus steps it added, split by the bonus on the crop's land, and measures the
 * game time between a crop's growth steps. The inspector (toggle) shows the crop you look at on the action bar:
 * its stage, a smooth percentage (the part of the current stage is estimated from the measured average time per
 * stage) and the time left until it is ripe. Times are game time (20 ticks = 1 second), so /tick rate changes them.
 */
public final class CropWatchService {
    /** Totals for one crop type at one bonus level. */
    public static final class Stats {
        public long vanillaSteps;
        public long bonusSteps;
        long measuredTicks;
        long measuredStages;

        /** Average game ticks per growth stage, or -1 before anything was measured. */
        public double ticksPerStage() {
            return measuredStages <= 0 ? -1 : (double) measuredTicks / measuredStages;
        }
    }

    private static final int MAX_TRACKED = 50_000;
    /** Gaps longer than this (chunk unloaded, server off) are not counted as growth time. */
    private static final long MAX_GAP_TICKS = 20L * 60 * 60;

    private final DefinitiveTowns plugin;
    /** crop type -> bonus percent -> totals */
    private final Map<Material, Map<Integer, Stats>> stats = new LinkedHashMap<>();
    /** block -> game time of its last growth step */
    private final Map<String, Long> lastStep = new HashMap<>();
    private final Set<UUID> inspectors = ConcurrentHashMap.newKeySet();
    private BukkitTask task;

    public CropWatchService(DefinitiveTowns plugin) {
        this.plugin = plugin;
    }

    private static String key(Block b) {
        return b.getWorld().getName() + ':' + b.getX() + ':' + b.getY() + ':' + b.getZ();
    }

    /**
     * A vanilla growth step happened ({@code bonus} extra steps were added by Crop Growth on land with
     * {@code bonusPercent}). {@code timed} = a crop that ripens by age (its stage times are measured).
     */
    public void record(Block block, Material type, int bonusPercent, int bonus, boolean timed) {
        Stats s = stats.computeIfAbsent(type, t -> new LinkedHashMap<>()).computeIfAbsent(bonusPercent, p -> new Stats());
        s.vanillaSteps++;
        s.bonusSteps += Math.max(0, bonus);
        if (!timed) return;
        long now = block.getWorld().getGameTime();
        if (lastStep.size() > MAX_TRACKED) lastStep.clear();
        Long before = lastStep.put(key(block), now);
        if (before != null && now > before && now - before < MAX_GAP_TICKS) {
            s.measuredTicks += now - before;
            s.measuredStages += 1 + Math.max(0, bonus);
        }
    }

    public Map<Material, Map<Integer, Stats>> stats() {
        return stats;
    }

    public void reset() {
        stats.clear();
        lastStep.clear();
    }

    // ------------------------------------------------------------------ inspector

    /** Toggles the inspector for an admin; returns the new state. */
    public boolean toggle(Player p) {
        boolean on;
        if (inspectors.remove(p.getUniqueId())) on = false;
        else {
            inspectors.add(p.getUniqueId());
            on = true;
        }
        if (!inspectors.isEmpty() && task == null) task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 5L, 5L);
        if (inspectors.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
        return on;
    }

    /** The crop inspector owns this player's action bar (the HP / level bar pauses meanwhile). */
    public boolean inspecting(UUID player) {
        return inspectors.contains(player);
    }

    public void stop() {
        inspectors.clear();
        if (task != null) task.cancel();
        task = null;
    }

    private void tick() {
        for (UUID id : inspectors) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            Block b = p.getTargetBlockExact(8);
            var timer = plugin.cropTimer();
            if (b != null && timer.enabled() && timer.rule(b.getType()) != null) {
                Text.actionBar(p, describeTimed(b));
                continue;
            }
            if (b == null || !(b.getBlockData() instanceof Ageable)) {
                Text.actionBar(p, plugin.messages().get("crop-inspector.none"));
                continue;
            }
            Text.actionBar(p, describe(b));
        }
    }

    /** Action bar text for a timed crop (crops.yml): exact share grown and time left from the timer. */
    private String describeTimed(Block b) {
        var msg = plugin.messages();
        var timer = plugin.cropTimer();
        var entry = timer.track(b); // starts timing a crop that wasn't known yet
        String name = Text.pretty(b.getType().name());
        int bonusPercent = timer.bonusPercent(b);
        String bonusText = bonusPercent > 0 ? msg.get("crop-inspector.bonus", "percent", bonusPercent) : msg.get("crop-inspector.no-bonus");
        var rule = timer.rule(b.getType());
        if (entry == null || rule == null) return msg.get("crop-inspector.none");
        // the entry of a stacking plant is its lowest block
        Block base = b;
        if (rule.kind() == com.definitivetowns.farming.CropTimerService.Kind.STACK) {
            while (base.getRelative(org.bukkit.block.BlockFace.DOWN).getType() == b.getType()) base = base.getRelative(org.bukkit.block.BlockFace.DOWN);
        }
        double share = timer.share(base, entry);
        double left = timer.ticksLeft(base, entry);
        String percent = String.format(java.util.Locale.ROOT, "%.1f", share * 100);
        if (rule.kind() == com.definitivetowns.farming.CropTimerService.Kind.STACK) {
            int height = 1;
            for (Block up = base.getRelative(org.bukkit.block.BlockFace.UP); up.getType() == b.getType(); up = up.getRelative(org.bukkit.block.BlockFace.UP)) height++;
            if (height >= rule.maxHeight()) return msg.get("crop-inspector.stack-full", "crop", name, "height", height, "max", rule.maxHeight(), "bonus", bonusText);
            return msg.get("crop-inspector.stack", "crop", name, "height", height, "max", rule.maxHeight(), "percent", percent,
                    "left", left < 0 ? msg.get("crop-inspector.paused") : time(left), "bonus", bonusText);
        }
        int stage = base.getBlockData() instanceof Ageable a ? a.getAge() : 0;
        int max = base.getBlockData() instanceof Ageable a ? a.getMaximumAge() : 0;
        if (share >= 1) return msg.get("crop-inspector.ripe", "crop", name, "stage", stage, "max", max, "bonus", bonusText);
        return msg.get("crop-inspector.bar", "crop", name, "stage", stage, "max", max, "percent", percent,
                "left", left < 0 ? msg.get("crop-inspector.paused") : time(left), "bonus", bonusText);
    }

    /** Action bar text for a crop. */
    private String describe(Block b) {
        var msg = plugin.messages();
        Ageable a = (Ageable) b.getBlockData();
        Material type = b.getType();
        int bonusPercent = bonusAt(b);
        String name = Text.pretty(type.name());
        String bonusText = bonusPercent > 0 ? msg.get("crop-inspector.bonus", "percent", bonusPercent) : msg.get("crop-inspector.no-bonus");
        if (a.getAge() >= a.getMaximumAge()) {
            return msg.get("crop-inspector.ripe", "crop", name, "stage", a.getAge(), "max", a.getMaximumAge(), "bonus", bonusText);
        }
        Stats s = stats.getOrDefault(type, Map.of()).get(bonusPercent);
        double perStage = s == null ? -1 : s.ticksPerStage();
        Long last = lastStep.get(key(b));
        long since = last == null ? -1 : b.getWorld().getGameTime() - last;
        double part = perStage > 0 && since >= 0 ? Math.min(0.99, since / perStage) : 0;
        double percent = (a.getAge() + part) * 100.0 / a.getMaximumAge();
        String left = perStage > 0
                ? time((a.getMaximumAge() - a.getAge() - part) * perStage)
                : msg.get("crop-inspector.measuring");
        return msg.get("crop-inspector.bar", "crop", name, "stage", a.getAge(), "max", a.getMaximumAge(),
                "percent", String.format(java.util.Locale.ROOT, "%.1f", percent), "left", left, "bonus", bonusText);
    }

    private int bonusAt(Block b) {
        var c = plugin.claims().at(b.getLocation());
        if (c == null || !c.townLand() || c.townId() == null) return 0;
        Town town = plugin.towns().byId(c.townId());
        return town == null ? 0 : (int) Math.round(plugin.villageUpgrades().cropBonus(town));
    }

    /** "1m 20s" from game ticks. */
    public static String time(double ticks) {
        long seconds = Math.max(0, Math.round(ticks / 20.0));
        long m = seconds / 60, s = seconds % 60;
        return m > 0 ? m + "m " + s + "s" : s + "s";
    }

    /** Chat lines for /dt admin crops stats. */
    public List<String> report() {
        var msg = plugin.messages();
        List<String> out = new ArrayList<>();
        var timer = plugin.cropTimer();
        if (timer.enabled()) {
            double speed = plugin.configs().get("crops.yml").getDouble("speed-multiplier", 1);
            for (var r : timer.rules().entrySet()) {
                int count = timer.count(r.getKey());
                if (count == 0) continue;
                double ticks = r.getValue().ticks() / Math.max(0.0001, speed);
                out.add(msg.get(r.getValue().kind() == com.definitivetowns.farming.CropTimerService.Kind.STACK
                                ? "admin.crops-timed-stack-line" : "admin.crops-timed-line",
                        "crop", Text.pretty(r.getKey().name()), "count", count, "time", time(ticks), "half", time(ticks / 2)));
            }
        }
        for (var e : stats.entrySet()) {
            for (var lvl : e.getValue().entrySet()) {
                Stats s = lvl.getValue();
                double perStage = s.ticksPerStage();
                double extra = s.vanillaSteps == 0 ? 0 : s.bonusSteps * 100.0 / s.vanillaSteps;
                out.add(msg.get("admin.crops-stats-line", "crop", Text.pretty(e.getKey().name()),
                        "land", lvl.getKey() > 0 ? msg.get("crop-inspector.bonus", "percent", lvl.getKey()) : msg.get("crop-inspector.no-bonus"),
                        "steps", s.vanillaSteps, "bonus", s.bonusSteps,
                        "extra", String.format(java.util.Locale.ROOT, "%.0f", extra),
                        "per_stage", perStage > 0 ? time(perStage) : msg.get("crop-inspector.measuring")));
            }
        }
        return out;
    }
}
