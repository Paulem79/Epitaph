pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/")
    }
}

rootProject.name = "Epitaph"

include("fabric")
include("fabric-legacy")
include("paper")
include("common")
