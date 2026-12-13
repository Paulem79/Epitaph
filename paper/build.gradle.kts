plugins {
    java
    id("com.gradleup.shadow")
    id("xyz.jpenilla.run-paper") version "3.+"
}

// Mannequin: 1.21.9+. Override: -PpaperApi=<version>
val paperApi = providers.gradleProperty("paperApi").getOrElse("1.21.9-R0.1-SNAPSHOT")

repositories {
    maven("https://maven.maxhenkel.de/repository/public")
}

dependencies {
    implementation(project(":common"))
    compileOnly("io.papermc.paper:paper-api:$paperApi")
    compileOnly("de.maxhenkel.voicechat:voicechat-api:${property("voicechat_api_version")}")
}

tasks {
    withType<JavaCompile>().configureEach {
        options.release.set(21)
    }

    processResources {
        val props = mapOf(
            "version" to project.version,
            "description" to project.property("mod_description")
        )
        inputs.properties(props)
        filesMatching("plugin.yml") {
            expand(props)
        }
    }

    jar {
        archiveClassifier.set("plain")
    }

    shadowJar {
        archiveBaseName.set("Epitaph-paper")
        archiveClassifier.set("")

        from(project(":common").sourceSets.main.get().output)

        configurations = emptyList()
    }

    build {
        dependsOn(shadowJar)
    }

    runServer {
        minecraftVersion("26.3")
        downloadPlugins {
            modrinth("simple-voice-chat", "bukkit-2.6.0")
        }
    }
}
