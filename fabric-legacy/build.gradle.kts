plugins {
    id("net.fabricmc.fabric-loom-remap") version "1.18-SNAPSHOT"
    java
}

val minecraftVersion = "1.21.11"

sourceSets.main {
    java {
        srcDir("../fabric/src/main/java")
        // 1.21.x specific code
        exclude { it.file.invariantSeparatorsPath.contains("/fabric/src/main/java/") && it.name == "FabricCompat.java" }
    }
    resources.srcDir("../fabric/src/main/resources")
}

repositories {
    maven("https://maven.maxhenkel.de/repository/public")
}

dependencies {
    compileOnly("de.maxhenkel.voicechat:voicechat-api:${property("voicechat_api_version")}")
    implementation(project(":common"))

    minecraft("com.mojang:minecraft:$minecraftVersion")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:0.19.5")
    modImplementation("net.fabricmc.fabric-api:fabric-api:0.141.6+$minecraftVersion")
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
}

tasks.processResources {
    val props = mapOf(
        "version" to project.version,
        "description" to project.property("mod_description"),
        "minecraft" to ">=1.21.9 <26",
        "java" to ">=21"
    )
    inputs.properties(props)
    filesMatching("fabric.mod.json") {
        expand(props)
    }
}
