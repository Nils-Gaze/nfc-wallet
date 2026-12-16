// Lattice for Linux/Windows/macOS. A separate Gradle build so the Android/F-Droid build never
// has to download Compose Desktop (or its native Skia binaries). Build it with:
//   ./gradlew -p desktop run                     (try it)
//   ./gradlew -p desktop packageLinux            (tar.gz with its own Java runtime)
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        // Compose Desktop pulls a few JVM builds of androidx libraries (lifecycle, collection).
        google()
    }
    versionCatalogs {
        create("libs") { from(files("../gradle/libs.versions.toml")) }
    }
}

rootProject.name = "LatticeDesktop"
include(":core")
project(":core").projectDir = file("../core")
