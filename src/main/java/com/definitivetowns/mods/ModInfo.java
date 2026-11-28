package com.definitivetowns.mods;

/** A mod found on the server. {@code source} is the jar file name, or "registry" if only seen in registries. */
public record ModInfo(String id, String name, String version, String loader, String source) {
}
