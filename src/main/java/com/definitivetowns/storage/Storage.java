package com.definitivetowns.storage;

import com.definitivetowns.DefinitiveTowns;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * Data storage. Currently YAML files under plugins/DefinitiveTowns/data/.
 * Writes go through one ordered background thread so saves never block the server tick
 * and never overtake each other. {@link SafeFile} keeps a backup of every file and repairs damaged ones from it.
 * Swap this class for an SQL backend later (storage.type).
 */
public final class Storage {
    private final DefinitiveTowns plugin;
    private final File dataDir;
    /** Set when a data file can't be read: nothing is written any more, so the files stay as they are. */
    private volatile boolean locked;
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "DefinitiveTowns-IO");
        t.setDaemon(true);
        return t;
    });

    public Storage(DefinitiveTowns plugin) {
        this.plugin = plugin;
        this.dataDir = new File(plugin.getDataFolder(), "data");
        if (!dataDir.exists() && !dataDir.mkdirs()) plugin.getLogger().warning("Could not create data folder");
        String type = plugin.configs().main().getString("storage.type", "YAML").toUpperCase(Locale.ROOT);
        if (!type.equals("YAML")) {
            plugin.getLogger().warning("Storage type '" + type + "' is not implemented yet, falling back to YAML.");
        }
    }

    public YamlFile file(String name) {
        return new YamlFile(this, new File(dataDir, name));
    }

    public File folder(String name) {
        File f = new File(dataDir, name);
        if (!f.exists() && !f.mkdirs()) plugin.getLogger().warning("Could not create " + f);
        return f;
    }

    /** Reads a data file, from its backup when it is damaged. Throws UnreadableDataException when both are. */
    public YamlConfiguration read(File file) {
        return SafeFile.read(file, plugin.getLogger());
    }

    /** From now on no data file is changed (a file could not be read and the plugin is about to stop). */
    public void lock() {
        locked = true;
    }

    public boolean locked() {
        return locked;
    }

    /** {@code async = false} waits until this and every earlier write is on the disk. */
    public void write(File file, String data, boolean async) {
        if (locked) return;
        Runnable task = () -> {
            try {
                SafeFile.write(file, data);
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Could not save " + file.getName(), e);
            }
        };
        if (io.isShutdown()) {
            task.run();
            return;
        }
        var written = io.submit(task);
        if (async) return;
        try {
            written.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not save " + file.getName(), e.getCause());
        }
    }

    /** Some entries of a file could not be used and will be missing from the next save: keep the original. */
    void keepCopy(File file) {
        try {
            plugin.getLogger().severe("Some entries of " + file.getName() + " could not be loaded. The original file was kept as "
                    + SafeFile.keepCopy(file) + ".");
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not keep a copy of " + file.getName(), e);
        }
    }

    public void shutdown() {
        io.shutdown();
        try {
            if (!io.awaitTermination(10, TimeUnit.SECONDS)) io.shutdownNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
