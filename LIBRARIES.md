# Required libraries and plugins

## Build (developer)

| Library | Version | Scope | Repository |
|---|---|---|---|
| Java JDK | 21 | toolchain | — |
| Spigot API | 1.21.1-R0.1-SNAPSHOT | compileOnly (server provides it) | hub.spigotmc.org/nexus |
| VaultAPI | 1.7.1 | compileOnly | jitpack.io |
| PlaceholderAPI | 2.11.6 | compileOnly | repo.extendedclip.com |

Gson (used for the JourneyMap packets and Fabric mod metadata) ships with every Bukkit server, so nothing
is shaded into the jar. Build with `./gradlew build` → `build/libs/DefinitiveTowns-<version>.jar`.

## Server (runtime)

| Plugin / mod | Needed for | Required? |
|---|---|---|
| Spigot, Paper or Arclight 1.21.1 | the plugin itself | **required** |
| [Vault](https://www.spigotmc.org/resources/vault.34315/) | treasury, cash, market, paid claims / towns | **required** for economy |
| An economy plugin for Vault (EssentialsX, CMI, ...) | actual player balances | **required** for economy |
| [PlaceholderAPI](https://www.spigotmc.org/resources/placeholderapi.6245/) | `%dtowns_...%` placeholders in other plugins | optional |
| JourneyMap (client mod) + Definitive Towns JourneyMap addon (client) | town border overlay | optional — see [docs/JOURNEYMAP.md](docs/JOURNEYMAP.md) |

NPCs are built in (no Citizens needed). Without Vault the plugin still loads; money features answer
"economy not available".
