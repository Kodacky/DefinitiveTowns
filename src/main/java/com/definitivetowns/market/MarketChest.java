package com.definitivetowns.market;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.UUID;

/** A container a player added to their market pool. */
public record MarketChest(UUID owner, String world, int x, int y, int z) {

    public static String key(Location loc) {
        return loc.getWorld().getName() + ";" + loc.getBlockX() + ";" + loc.getBlockY() + ";" + loc.getBlockZ();
    }

    public String key() {
        return world + ";" + x + ";" + y + ";" + z;
    }

    public boolean isLoaded() {
        World w = Bukkit.getWorld(world);
        return w != null && w.isChunkLoaded(x >> 4, z >> 4);
    }

    /** Returns the block (loads the chunk if needed), or null when the world is gone. */
    public Block block() {
        World w = Bukkit.getWorld(world);
        return w == null ? null : w.getBlockAt(x, y, z);
    }
}
