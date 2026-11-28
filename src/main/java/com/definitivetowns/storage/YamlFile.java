package com.definitivetowns.storage;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

public final class YamlFile {
    private final Storage storage;
    private final File file;
    private YamlConfiguration cfg;

    YamlFile(Storage storage, File file) {
        this.storage = storage;
        this.file = file;
        load();
    }

    public void load() {
        cfg = YamlConfiguration.loadConfiguration(file);
    }

    public YamlConfiguration cfg() {
        return cfg;
    }

    /** Starts a fresh, empty document (used before writing a full snapshot). */
    public YamlConfiguration clear() {
        cfg = new YamlConfiguration();
        return cfg;
    }

    public void save(boolean async) {
        storage.write(file, cfg.saveToString(), async);
    }

    public boolean exists() {
        return file.exists();
    }
}
