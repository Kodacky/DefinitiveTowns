package com.definitivetowns.town;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A town under construction: the chosen name, the placed Town Manager NPC (null until the egg is
 * placed) and the building materials delivered so far.
 */
public final class FoundingProject {
    private final UUID owner;
    private final String townName;
    private final long createdAt;
    private String npcId;
    private String world;
    private int chunkX;
    private int chunkZ;
    private final Map<String, Integer> delivered = new LinkedHashMap<>();
    /** Exactly what was handed in, for refunds: material name -> count, and money. */
    private final Map<String, Integer> refundItems = new LinkedHashMap<>();
    private double refundMoney;

    public FoundingProject(UUID owner, String townName, long createdAt) {
        this.owner = owner;
        this.townName = townName;
        this.createdAt = createdAt;
    }

    public UUID owner() { return owner; }
    public String townName() { return townName; }
    public long createdAt() { return createdAt; }
    public String npcId() { return npcId; }
    public String world() { return world; }
    public int chunkX() { return chunkX; }
    public int chunkZ() { return chunkZ; }

    public boolean placed() {
        return npcId != null;
    }

    public void place(String npcId, String world, int chunkX, int chunkZ) {
        this.npcId = npcId;
        this.world = world;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    public int delivered(MaterialRequirement req) {
        return delivered.getOrDefault(req.key(), 0);
    }

    public void addDelivered(String key, int amount) {
        delivered.merge(key, amount, Integer::sum);
    }

    public Map<String, Integer> refundItems() {
        return refundItems;
    }

    public double refundMoney() { return refundMoney; }
    public void addRefundMoney(double amount) { refundMoney += amount; }

    public Map<String, Integer> deliveredMap() {
        return Collections.unmodifiableMap(delivered);
    }
}
