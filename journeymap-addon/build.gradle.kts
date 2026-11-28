plugins {
    java
    id("net.neoforged.moddev") version "2.0.149"
}

group = "com.definitivetowns"
version = property("addonVersion") as String

base {
    archivesName.set("DefinitiveTowns-JourneyMap")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

repositories {
    mavenCentral()
    // JourneyMap API (never shipped inside our jar; JourneyMap provides it at runtime)
    maven("https://jm.gserv.me/repository/maven-public/")
}

neoForge {
    version = property("neoForgeVersion") as String
    mods {
        create("definitivetowns_jm") {
            sourceSet(sourceSets.main.get())
        }
    }
}

dependencies {
    compileOnly("info.journeymap:journeymap-api-neoforge:${property("journeymapApiVersion")}")
}

tasks.processResources {
    val props = mapOf("version" to project.version.toString(), "minecraftVersion" to project.property("minecraftVersion").toString())
    inputs.properties(props)
    filesMatching("META-INF/neoforge.mods.toml") {
        expand(props)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}
