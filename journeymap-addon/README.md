# Definitive Towns - JourneyMap Claims (client addon)

NeoForge 1.21.1 client mod for JourneyMap 6.0.0+ that draws Definitive Towns claim borders.
Protocol, colours and install notes: [../docs/JOURNEYMAP.md](../docs/JOURNEYMAP.md).

Build from the repository root: `./gradlew -p journeymap-addon build`
→ `build/libs/DefinitiveTowns-JourneyMap-<version>.jar` (client `mods` folder only).

The JourneyMap API is compile-only and never packed into the jar (JourneyMap ships it).
Version: `addonVersion` in gradle.properties, same rules as the plugin (VERSIONING.md).
