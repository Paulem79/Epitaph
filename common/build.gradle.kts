plugins {
    java
}

repositories {
    maven("https://maven.maxhenkel.de/repository/public")
}

dependencies {
    compileOnly("com.google.code.gson:gson:2.15.0")
    // Provided by Simple Voice Chat, optional
    compileOnly("de.maxhenkel.voicechat:voicechat-api:${property("voicechat_api_version")}")
}

// Shared by all platforms (Java 21 too)
tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
}
