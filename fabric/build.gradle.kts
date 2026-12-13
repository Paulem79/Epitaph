plugins {
    id("net.fabricmc.fabric-loom") version "1.18-SNAPSHOT"
    java
}

repositories {
    maven("https://maven.maxhenkel.de/repository/public")
}

dependencies {
    compileOnly("de.maxhenkel.voicechat:voicechat-api:${property("voicechat_api_version")}")
    implementation(project(":common"))

    minecraft("com.mojang:minecraft:26.3")
    implementation("net.fabricmc:fabric-loader:0.19.5")
    implementation("net.fabricmc.fabric-api:fabric-api:0.162.0+26.3")
}

tasks.processResources {
    val props = mapOf(
        "version" to project.version,
        "description" to project.property("mod_description"),
        "minecraft" to ">=26.1",
        "java" to ">=25"
    )
    inputs.properties(props)
    filesMatching("fabric.mod.json") {
        expand(props)
    }
}
