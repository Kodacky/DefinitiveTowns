plugins {
    java
}

group = "com.definitivetowns"
version = providers.gradleProperty("pluginVersion").get()
val minecraftVersion = providers.gradleProperty("minecraftVersion").get()

repositories {
    mavenCentral()
    maven("https://hub.spigotmc.org/nexus/content/repositories/snapshots/") // Spigot / Bukkit API
    maven("https://hub.spigotmc.org/nexus/content/groups/public/")          // bungeecord-chat (Spigot API dep)
    maven("https://jitpack.io")                                             // VaultAPI
    maven("https://repo.extendedclip.com/releases/")                        // PlaceholderAPI
}

dependencies {
    // Plain Bukkit/Spigot API on purpose: it runs on Spigot, Paper and hybrid (Arclight) servers.
    compileOnly("org.spigotmc:spigot-api:$minecraftVersion-R0.1-SNAPSHOT")

    // Soft dependencies, provided by the server at runtime (never shaded).
    compileOnly("com.github.MilkBowl:VaultAPI:1.7.1") { isTransitive = false }
    compileOnly("me.clip:placeholderapi:2.11.6") { isTransitive = false }
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") { expand(props) }
}

tasks.jar {
    archiveFileName.set("DefinitiveTowns-${project.version}.jar")
}
