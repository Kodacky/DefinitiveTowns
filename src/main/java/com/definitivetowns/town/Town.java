package com.definitivetowns.town;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class Town {
    private final UUID id;
    private String name;
    private final long createdAt;
    private UUID mayor;
    /** Internal ledger balance (used when treasury.use-vault-bank is false). */
    private double balance;
    private final Map<UUID, TownRole> members = new LinkedHashMap<>();
    /** When each member joined (millis), for the land deadline. */
    private final Map<UUID, Long> joined = new HashMap<>();
    private final Map<String, Integer> upgrades = new HashMap<>();
    /** Mayor NPC and the chunk the town core was built around (null for towns created without founding). */
    private String managerNpc;
    /** Tier (1 = Village) and the materials already delivered towards the next tier. */
    private int tier = 1;
    private final Map<String, Integer> tierDelivered = new LinkedHashMap<>();
    /** Money given to undecided community votes: law id -> player -> amount (LawService). */
    private final Map<String, Map<UUID, Double>> lawFunds = new HashMap<>();
    private String centerWorld;
    private int centerX;
    private int centerZ;

    public Town(UUID id, String name, UUID mayor, long createdAt) {
        this.id = id;
        this.name = name;
        this.mayor = mayor;
        this.createdAt = createdAt;
        members.put(mayor, TownRole.MAYOR);
    }

    public UUID id() { return id; }
    public String name() { return name; }
    void setName(String name) { this.name = name; }
    public long createdAt() { return createdAt; }
    public UUID mayor() { return mayor; }
    public double ledgerBalance() { return balance; }
    public void setLedgerBalance(double balance) { this.balance = Math.max(0, balance); }

    public Set<UUID> members() {
        return Collections.unmodifiableSet(members.keySet());
    }

    public Map<UUID, TownRole> roles() {
        return Collections.unmodifiableMap(members);
    }

    public boolean isMember(UUID player) {
        return members.containsKey(player);
    }

    public TownRole role(UUID player) {
        return members.get(player);
    }

    void putMember(UUID player, TownRole role) {
        if (role == TownRole.MAYOR) {
            if (mayor != null && !mayor.equals(player)) members.put(mayor, TownRole.ASSISTANT);
            mayor = player;
        }
        members.put(player, role);
    }

    public long joinedAt(UUID player) {
        return joined.getOrDefault(player, 0L);
    }

    public void setJoinedAt(UUID player, long time) {
        joined.put(player, time);
    }

    void removeMember(UUID player) {
        joined.remove(player);
        members.remove(player);
    }

    public int upgradeLevel(String upgradeId) {
        return upgrades.getOrDefault(upgradeId, 0);
    }

    public void setUpgradeLevel(String upgradeId, int level) {
        if (level <= 0) upgrades.remove(upgradeId);
        else upgrades.put(upgradeId, level);
    }

    public String managerNpc() { return managerNpc; }
    public String centerWorld() { return centerWorld; }
    public int centerX() { return centerX; }
    public int centerZ() { return centerZ; }

    public void setCore(String managerNpc, String world, int chunkX, int chunkZ) {
        this.managerNpc = managerNpc;
        this.centerWorld = world;
        this.centerX = chunkX;
        this.centerZ = chunkZ;
    }

    public int tier() { return tier; }
    public void setTier(int tier) { this.tier = Math.max(1, tier); }

    public int tierDelivered(MaterialRequirement req) {
        return tierDelivered.getOrDefault(req.key(), 0);
    }

    public void addTierDelivered(String key, int amount) {
        tierDelivered.merge(key, amount, Integer::sum);
    }

    public void clearTierDelivered() {
        tierDelivered.clear();
    }

    public Map<String, Integer> tierDeliveredMap() {
        return Collections.unmodifiableMap(tierDelivered);
    }

    /** Changed by LawService only. */
    Map<String, Map<UUID, Double>> lawFunds() {
        return lawFunds;
    }

    public Map<String, Integer> upgrades() {
        return Collections.unmodifiableMap(upgrades);
    }
}
