package com.definitivetowns.claim;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A chunk claim. Personal claims belong to a player and (usually) to that player's town. Town land
 * ({@link #townLand()}) is the core area claimed when a town is founded; it never counts towards a
 * player's personal claim limit and can't be unclaimed by hand.
 */
public final class Claim {
    private final ChunkPos pos;
    private final UUID owner;
    private UUID townId;
    private final long createdAt;
    private final boolean townLand;
    private final EnumMap<ClaimFlag, Boolean> flags = new EnumMap<>(ClaimFlag.class);
    private final Set<UUID> trusted = new HashSet<>();

    public Claim(ChunkPos pos, UUID owner, UUID townId, long createdAt, Map<ClaimFlag, Boolean> flags) {
        this(pos, owner, townId, createdAt, flags, false);
    }

    public Claim(ChunkPos pos, UUID owner, UUID townId, long createdAt, Map<ClaimFlag, Boolean> flags, boolean townLand) {
        this.townLand = townLand;
        this.pos = pos;
        this.owner = owner;
        this.townId = townId;
        this.createdAt = createdAt;
        this.flags.putAll(flags);
    }

    public ChunkPos pos() { return pos; }
    public UUID owner() { return owner; }
    public UUID townId() { return townId; }
    public void setTownId(UUID townId) { this.townId = townId; }
    public long createdAt() { return createdAt; }
    public boolean townLand() { return townLand; }

    public boolean flag(ClaimFlag flag) {
        return flags.getOrDefault(flag, false);
    }

    public void setFlag(ClaimFlag flag, boolean value) {
        flags.put(flag, value);
    }

    public Map<ClaimFlag, Boolean> flags() {
        return Collections.unmodifiableMap(flags);
    }

    public Set<UUID> trusted() {
        return trusted;
    }

    public boolean isTrusted(UUID player) {
        return owner.equals(player) || trusted.contains(player);
    }
}
