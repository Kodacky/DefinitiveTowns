package com.definitivetowns.storage;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

public final class YamlFile {
    private final Storage storage;
    private final File file;
    private YamlConfiguration cfg;
    private boolean copied;

    YamlFile(Storage storage, File file) {
        this.storage = storage;
        this.file = file;
        this.cfg = storage.read(file);
    }

    /** Call when an entry can't be loaded and is skipped: the original file is kept (once) before a save drops it. */
    public void entrySkipped() {
        if (!copied) storage.keepCopy(file);
        copied = true;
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
}
