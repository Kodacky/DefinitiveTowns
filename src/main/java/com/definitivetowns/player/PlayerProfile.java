package com.definitivetowns.player;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Per-player plugin data: level, stats, mana, quest progress. */
public final class PlayerProfile {
    private final UUID uuid;
    private int level = 1;
    private double xp;
    private int unspentPoints;
    private double mana;
    /** Personal bank balance (money stored with the town, outside the Vault wallet). */
    private double bank;
    /** Daily dividend waiting for [COLLECT], and when the last one was earned (millis). */
    private double dividendPending;
    /** Personal account money from a disbanded village, waiting for [COLLECT]. */
    private double refundPending;
    private String refundTown = "";
    private long dividendLast;
    /** Chosen class id (classes.yml), null = Adept. */
    private String playerClass;
    private int classPointsSpent;
    private final EnumMap<Stat, Integer> stats = new EnumMap<>(Stat.class);
    /** quest id -> progress per objective index */
    private final Map<String, int[]> activeQuests = new LinkedHashMap<>();
    /** quest id -> last completion time (millis) */
    private final Map<String, Long> completedQuests = new HashMap<>();

    public PlayerProfile(UUID uuid) {
        this.uuid = uuid;
    }

    public UUID uuid() { return uuid; }
    public int level() { return level; }
    public void setLevel(int level) { this.level = Math.max(1, level); }
    public double xp() { return xp; }
    public void setXp(double xp) { this.xp = Math.max(0, xp); }
    public int unspentPoints() { return unspentPoints; }
    public void setUnspentPoints(int points) { this.unspentPoints = Math.max(0, points); }
    public double refundPending() { return refundPending; }
    public void setRefundPending(double v) { this.refundPending = Math.max(0, v); }
    public String refundTown() { return refundTown; }
    public void setRefundTown(String v) { this.refundTown = v == null ? "" : v; }
    public double dividendPending() { return dividendPending; }
    public void setDividendPending(double v) { this.dividendPending = Math.max(0, v); }
    public long dividendLast() { return dividendLast; }
    public void setDividendLast(long v) { this.dividendLast = v; }
    public double bank() { return bank; }
    public void setBank(double bank) { this.bank = Math.max(0, bank); }
    public String playerClass() { return playerClass; }
    public void setPlayerClass(String id) { this.playerClass = id == null || id.isBlank() ? null : id; }
    public int classPointsSpent() { return classPointsSpent; }
    public void setClassPointsSpent(int v) { this.classPointsSpent = Math.max(0, v); }

    /** Stat points spent on all stats. */
    public int spentPoints() {
        int sum = 0;
        for (int v : stats.values()) sum += v;
        return sum;
    }

    public double mana() { return mana; }
    public void setMana(double mana) { this.mana = Math.max(0, mana); }

    public int stat(Stat stat) {
        return stats.getOrDefault(stat, 0);
    }

    public void setStat(Stat stat, int value) {
        stats.put(stat, Math.max(0, value));
    }

    public Map<String, int[]> activeQuests() {
        return activeQuests;
    }

    public Map<String, Long> completedQuests() {
        return completedQuests;
    }
}
