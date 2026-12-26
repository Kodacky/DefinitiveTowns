package com.definitivetowns.storage;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.logging.Logger;

/**
 * Reads and writes one data file so that a crash or a damaged file never costs data. Every write goes to a
 * temporary file first, is forced to the disk and then replaces the old file, which stays as {@code <name>.bak}.
 * A file that can't be read is kept as {@code <name>.broken-<time>} and the backup takes its place.
 */
final class SafeFile {
    /** Starts every file, so a file cut down to nothing by a crash differs from one that simply holds no entries. */
    private static final String HEADER = "# Definitive Towns data - stop the server before editing.\n";
    private static final int READ_TRIES = 5;

    private SafeFile() {
    }

    /** @throws UnreadableDataException when neither the file nor its backup can be read (nothing was changed) */
    static YamlConfiguration read(File file, Logger log) {
        if (!file.exists()) return new YamlConfiguration();
        File backup = new File(file.getParentFile(), file.getName() + ".bak");
        try {
            String text = text(file);
            if (text.isEmpty() && !backup.exists()) return new YamlConfiguration(); // written before 0.28.14
            return parse(text);
        } catch (InvalidConfigurationException damaged) {
            log.severe("Data file " + file.getName() + " is damaged: " + damaged.getMessage());
            try {
                if (!backup.exists()) throw new UnreadableDataException(file, damaged);
                YamlConfiguration restored = parse(text(backup));
                log.severe("The damaged file was kept as " + keepCopy(file) + ".");
                Files.copy(backup.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                log.severe(file.getName() + " was restored from its last backup (" + backup.getName() + ").");
                return restored;
            } catch (IOException | InvalidConfigurationException e) {
                throw new UnreadableDataException(file, e);
            }
        } catch (IOException e) {
            throw new UnreadableDataException(file, e);
        }
    }

    static void write(File file, String data) throws IOException {
        File parent = file.getParentFile();
        if (!parent.exists()) parent.mkdirs();
        Path target = file.toPath();
        Path tmp = new File(parent, file.getName() + ".tmp").toPath();
        ByteBuffer bytes = ByteBuffer.wrap((data.startsWith(HEADER) ? data : HEADER + data).getBytes(StandardCharsets.UTF_8));
        try (FileChannel out = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            while (bytes.hasRemaining()) out.write(bytes);
            out.force(true);
        }
        if (file.length() > 0) Files.copy(target, new File(parent, file.getName() + ".bak").toPath(), StandardCopyOption.REPLACE_EXISTING);
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Copies the file next to itself, for repairing by hand; returns the copy's name. */
    static String keepCopy(File file) throws IOException {
        String name = file.getName() + ".broken-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
        Files.copy(file.toPath(), new File(file.getParentFile(), name).toPath(), StandardCopyOption.REPLACE_EXISTING);
        return name;
    }

    private static YamlConfiguration parse(String text) throws InvalidConfigurationException {
        if (text.isBlank()) throw new InvalidConfigurationException("the file is empty");
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.loadFromString(text);
        return cfg;
    }

    /** The file may be replaced by a save at this very moment (Windows then refuses the read): try again shortly. */
    private static String text(File file) throws IOException {
        for (int i = 1; ; i++) {
            try {
                return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            } catch (IOException e) {
                if (i >= READ_TRIES) throw e;
                try {
                    Thread.sleep(20);
                } catch (InterruptedException stop) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }
}
