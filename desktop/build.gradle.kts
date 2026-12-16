import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
}

// Same version as the Android app: read from app/build.gradle.kts so the two never drift.
val latticeVersion: String = Regex("versionName = \"([^\"]+)\"")
    .find(rootProject.file("../app/build.gradle.kts").readText())!!.groupValues[1]
version = latticeVersion

// Lets the app show its version (Settings > About).
val versionResource = tasks.register("versionResource") {
    val out = layout.buildDirectory.dir("generated/version")
    inputs.property("version", latticeVersion)
    outputs.dir(out)
    doLast { out.get().file("lattice-version.txt").asFile.apply { parentFile.mkdirs(); writeText(latticeVersion) } }
}
sourceSets.main { resources.srcDir(versionResource) }

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.zxing.core)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:${libs.versions.coroutines.get()}")
    testImplementation(libs.junit)
}

compose.desktop {
    application {
        mainClass = "io.github.temenossavant.lattice.desktop.MainKt"
        jvmArgs += listOf("-Xmx512m", "--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED")
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Rpm, TargetFormat.Msi)
            packageName = "lattice-wallet"
            packageVersion = latticeVersion
            description = "Encrypted wallet for cards, IDs, passes and passwords"
            vendor = "Lattice Wallet"
            licenseFile.set(rootProject.file("../LICENSE"))
            // jdk.unsupported is needed by Skiko; java.naming etc. are not.
            modules("java.base", "java.desktop", "jdk.unsupported", "java.datatransfer")
            linux {
                iconFile.set(project.file("src/main/resources/lattice.png"))
                menuGroup = "Office"
                appCategory = "Office"
                shortcut = true
            }
            windows {
                menuGroup = "Lattice Wallet"
                upgradeUuid = "5b3cbe4e-8a4f-4a64-9f6e-2b8c2c3ef1a7"
                shortcut = true
            }
        }
        buildTypes.release.proguard {
            isEnabled.set(false)
        }
    }
}
