import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.temenossavant.lattice"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.temenossavant.lattice"
        minSdk = 30
        targetSdk = 35
        versionCode = 102
        versionName = "1.0.2"
        // Native OCR libraries: phones (ARM) and x86_64 emulators/Chromebooks only, to keep the APK small.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    // English OCR model, fetched at build time (see fetchTessdata below) and packed as an asset.
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/tessdata"))

    signingConfigs {
        // Shared, public test key so every CI debug build can update the previous one in place
        // (a vault app must not force an uninstall, which would wipe the data). NOT a release key.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // Release key comes only from the environment (GitHub secrets in the release workflow).
        // F-Droid builds unsigned and signs with its own key, so it needs none of this.
        val ks = System.getenv("LATTICE_KEYSTORE")
        if (ks != null && file(ks).exists()) {
            create("release") {
                storeFile = file(ks)
                storePassword = System.getenv("LATTICE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("LATTICE_KEY_ALIAS") ?: "lattice"
                keyPassword = System.getenv("LATTICE_KEY_PASSWORD") ?: System.getenv("LATTICE_KEYSTORE_PASSWORD")
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        debug {
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // F-Droid: no Google dependency metadata blob in the APK.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        // Report, don't block the build; the HTML report is uploaded by CI.
        abortOnError = false
        // Also write a text report, which CI prints into the log.
        textReport = true
    }
    packaging {
        // Compress the OCR engine's native libraries: a much smaller download, unpacked once on install.
        jniLibs.useLegacyPackaging = true
        resources.excludes += setOf("META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.tesseract4android)
    implementation(libs.androidx.exifinterface)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.documentfile)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.zxing.core)
    implementation(libs.zxing.android.embedded)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// Tesseract's English model ("fast" variant, Apache-2.0) from the official tessdata_fast repo,
// pinned to the 4.1.0 tag. Downloaded once into build/ rather than committed (it's ~4 MB).
val fetchTessdata by tasks.registering {
    val out = layout.buildDirectory.file("generated/tessdata/tessdata/eng.traineddata")
    outputs.file(out)
    doLast {
        val f = out.get().asFile
        if (f.exists() && f.length() > 1_000_000) return@doLast
        f.parentFile.mkdirs()
        val url = URI("https://github.com/tesseract-ocr/tessdata_fast/raw/4.1.0/eng.traineddata").toURL()
        url.openStream().use { input -> f.outputStream().use { input.copyTo(it) } }
        if (f.length() < 1_000_000) throw GradleException("Downloading eng.traineddata failed (${f.length()} bytes)")
        val sha = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
        if (sha != "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2") {
            f.delete()
            throw GradleException("eng.traineddata checksum mismatch: $sha")
        }
    }
}
tasks.named("preBuild") { dependsOn(fetchTessdata) }
