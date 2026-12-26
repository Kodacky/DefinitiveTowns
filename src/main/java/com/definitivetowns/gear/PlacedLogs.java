package com.definitivetowns.gear;

import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;

/** Remembers the logs players placed, in the chunk itself (saved with the world), so the Treecapitator leaves them alone. */
final class PlacedLogs {
    private final NamespacedKey key;

    PlacedLogs(NamespacedKey key) {
        this.key = key;
    }

    /** x and z in the chunk (4 bits each) and the height. */
    static int pack(int x, int y, int z) {
        return (y << 8) | ((x & 15) << 4) | (z & 15);
    }

    private static int pack(Block b) {
        return pack(b.getX(), b.getY(), b.getZ());
    }

    private int[] read(Chunk c) {
        int[] logs = c.getPersistentDataContainer().get(key, PersistentDataType.INTEGER_ARRAY);
        return logs == null ? new int[0] : logs;
    }

    boolean contains(Block b) {
        int wanted = pack(b);
        for (int log : read(b.getChunk())) if (log == wanted) return true;
        return false;
    }

    void add(Block b) {
        if (contains(b)) return;
        int[] logs = read(b.getChunk());
        int[] more = Arrays.copyOf(logs, logs.length + 1);
        more[logs.length] = pack(b);
        b.getChunk().getPersistentDataContainer().set(key, PersistentDataType.INTEGER_ARRAY, more);
    }

    void remove(Block b) {
        int gone = pack(b);
        int[] logs = read(b.getChunk());
        int[] rest = Arrays.stream(logs).filter(l -> l != gone).toArray();
        if (rest.length == logs.length) return;
        if (rest.length == 0) b.getChunk().getPersistentDataContainer().remove(key);
        else b.getChunk().getPersistentDataContainer().set(key, PersistentDataType.INTEGER_ARRAY, rest);
    }
}
