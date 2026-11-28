package com.definitivetowns.claim;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.block.Block;

/** Immutable chunk coordinate, used as the claim key. */
public record ChunkPos(String world, int x, int z) {

    public static ChunkPos of(Location loc) {
        return new ChunkPos(loc.getWorld() == null ? "" : loc.getWorld().getName(), loc.getBlockX() >> 4, loc.getBlockZ() >> 4);
    }

    public static ChunkPos of(Block block) {
        return new ChunkPos(block.getWorld().getName(), block.getX() >> 4, block.getZ() >> 4);
    }

    public static ChunkPos of(Chunk chunk) {
        return new ChunkPos(chunk.getWorld().getName(), chunk.getX(), chunk.getZ());
    }

    public ChunkPos offset(int dx, int dz) {
        return new ChunkPos(world, x + dx, z + dz);
    }
}
