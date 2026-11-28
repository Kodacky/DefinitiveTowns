package com.definitivetowns.mods;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads mod metadata (NeoForge / Forge mods.toml, Fabric fabric.mod.json) from jars in the mods folder. */
final class ModScanner {
    private static final Pattern TOML_VALUE = Pattern.compile("^\\s*(modId|displayName|version)\\s*=\\s*\"([^\"]*)\"");

    private ModScanner() {
    }

    static List<ModInfo> scanFolder(File folder, Logger log) {
        List<ModInfo> out = new ArrayList<>();
        File[] jars = folder.listFiles((d, n) -> n.toLowerCase().endsWith(".jar"));
        if (jars == null) return out;
        for (File jar : jars) {
            try (ZipFile zip = new ZipFile(jar)) {
                ZipEntry toml = zip.getEntry("META-INF/neoforge.mods.toml");
                String loader = "neoforge";
                if (toml == null) {
                    toml = zip.getEntry("META-INF/mods.toml");
                    loader = "forge";
                }
                if (toml != null) {
                    out.addAll(readToml(zip, toml, loader, jar.getName()));
                    continue;
                }
                ZipEntry fabric = zip.getEntry("fabric.mod.json");
                if (fabric != null) {
                    ModInfo info = readFabric(zip, fabric, jar.getName());
                    if (info != null) out.add(info);
                }
            } catch (IOException | RuntimeException e) {
                log.warning("Could not read mod jar " + jar.getName() + ": " + e.getMessage());
            }
        }
        return out;
    }

    private static List<ModInfo> readToml(ZipFile zip, ZipEntry entry, String loader, String source) throws IOException {
        List<ModInfo> mods = new ArrayList<>();
        String id = null, name = null, version = null;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.trim().startsWith("[[mods]]")) {
                    if (id != null) mods.add(new ModInfo(id, name == null ? id : name, version == null ? "?" : version, loader, source));
                    id = name = version = null;
                    continue;
                }
                if (line.trim().startsWith("[[") || line.trim().startsWith("[")) {
                    // left the mods block (dependencies etc.)
                    if (id != null) {
                        mods.add(new ModInfo(id, name == null ? id : name, version == null ? "?" : version, loader, source));
                        id = name = version = null;
                    }
                    continue;
                }
                Matcher m = TOML_VALUE.matcher(line);
                if (!m.find()) continue;
                switch (m.group(1)) {
                    case "modId" -> id = m.group(2);
                    case "displayName" -> name = m.group(2);
                    case "version" -> version = m.group(2);
                    default -> { }
                }
            }
        }
        if (id != null) mods.add(new ModInfo(id, name == null ? id : name, version == null ? "?" : version, loader, source));
        return mods;
    }

    private static ModInfo readFabric(ZipFile zip, ZipEntry entry, String source) throws IOException {
        try (InputStreamReader r = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)) {
            JsonElement el = JsonParser.parseReader(r);
            if (!el.isJsonObject()) return null;
            JsonObject o = el.getAsJsonObject();
            if (!o.has("id")) return null;
            String id = o.get("id").getAsString();
            String name = o.has("name") ? o.get("name").getAsString() : id;
            String version = o.has("version") ? o.get("version").getAsString() : "?";
            return new ModInfo(id, name, version, "fabric", source);
        }
    }
}
