package com.definitivetowns.storage;

import com.definitivetowns.DefinitiveTowns;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * Data storage. Currently YAML files under plugins/DefinitiveTowns/data/.
 * Writes go through one ordered background thread so saves never block the server tick
 * and never overtake each other. Swap this class for an SQL backend later (storage.type).
 */
public final class Storage {
    private final DefinitiveTowns plugin;
    private final File dataDir;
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

    public void write(File file, String data, boolean async) {
        Runnable task = () -> {
            try {
                File parent = file.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                File tmp = new File(parent, file.getName() + ".tmp");
                Files.writeString(tmp.toPath(), data, StandardCharsets.UTF_8);
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Could not save " + file.getName(), e);
            }
        };
        if (async && !io.isShutdown()) io.execute(task);
        else task.run();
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
