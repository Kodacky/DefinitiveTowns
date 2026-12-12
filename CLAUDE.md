# Definitive Towns — project notes

Minecraft 1.21.1 Bukkit plugin (economy / claims / towns / RPG progression). Java 21, Gradle Kotlin DSL.

## Rules
- **Versioning** (`gradle.properties` → `pluginVersion`, see VERSIONING.md): +0.0.1 for bugfixes, tweaks,
  balance, small admin / debug tools AND every change or extension of an existing feature (more gems, armour
  support, redesigns, follow-up wishes) - however big. +0.1.0 (bugfix number back to 0) ONLY for a brand-new
  system the user asks for. When in doubt: +0.0.1. Add a CHANGELOG.md entry for every bump.
- **No dead code**: when something is replaced or removed, delete everything that only served it - Java
  classes / methods / fields / imports, config.yml sections, messages.yml keys, whole YAML files, API methods,
  README / docs lines. Never leave a feature "switched off" for later, never keep an unreachable code path,
  config key or text. If removing one thing strands another (nothing can reach it any more), remove that too or
  ask the user what it should become.
- **Everything configurable**: every feature has a `modules.<key>` switch in config.yml and its values in a
  config file. No hard-coded gameplay numbers or player-facing text (text goes in messages.yml).
- **Bukkit by default, Arclight-compatible**: compile against spigot-api only (no Paper-only API, no NMS).
  Hybrid behaviour is switched by `platform.mode`. Modded content goes through `ModRegistry`.
- **Version-sensitive API** (attribute names, registries, materials) goes through `compat/VersionAdapter`,
  so upgrading Minecraft versions means changing `minecraftVersion` and fixing that one class.
- Soft dependencies (Vault, PlaceholderAPI) are only touched from isolated classes
  (`economy/VaultEconomy`, `hook/PapiExpansion`) so the plugin loads without them.

## Layout (`src/main/java/com/definitivetowns`)
`DefinitiveTowns` (bootstrap, accessors) · `Feature` (module switches) · `api/` public API + events ·
`town/` · `claim/` · `upgrade/` · `economy/` (Vault, treasury, cash) · `player/` (levels, stats, mana) · `combat/` (custom health) ·
`item/` · `mob/` · `mods/` · `market/` (the Flea Market) · `forge/` · `magic/` · `npc/` · `quest/` · `gui/Menus` (all GUIs) · `hook/` (PAPI,
JourneyMap) · `command/DtCommand` · `storage/` (YAML, ordered async writes) · `compat/` · `platform/`.

## Build
`./gradlew build` → `build/libs/DefinitiveTowns-<version>.jar`

`journeymap-addon/` is a separate NeoForge 1.21.1 **client** mod (JourneyMap 6+, API v2) that draws claim
borders from the plugin's `definitivetowns:claims` packets (docs/JOURNEYMAP.md). Build it with
`./gradlew -p journeymap-addon build`; its version is `addonVersion` in `journeymap-addon/gradle.properties`.
