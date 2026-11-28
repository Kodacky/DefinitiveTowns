package com.definitivetowns.api.event;

import com.definitivetowns.claim.ChunkPos;
import com.definitivetowns.town.Town;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;

/** Fired before a chunk is claimed. Town may be null when claims.require-town is false. */
public final class ClaimCreateEvent extends DtEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final ChunkPos chunk;
    private final Town town;

    public ClaimCreateEvent(Player player, ChunkPos chunk, Town town) {
        this.player = player;
        this.chunk = chunk;
        this.town = town;
    }

    public Player getPlayer() { return player; }
    public ChunkPos getChunk() { return chunk; }
    public Town getTown() { return town; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
