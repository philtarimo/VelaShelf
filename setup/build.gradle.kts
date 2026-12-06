// VelaShelf Setup: a small app that installs VelaShelf the way an app store does.
//
// From Android 13, an app installed from a file (a USB stick, Downloader, a file manager) gets
// "restricted settings": Android won't let its accessibility service stay on, and many TVs (Google
// TV, Sony) have no "Allow restricted settings" option to lift it. Setup downloads VelaShelf from
// the GitHub releases and installs it through Android's installer as a store would, so VelaShelf
// isn't restricted and can replace the TV's home screen. Setup itself needs nothing restricted.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.velashelf.setup"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.example.velashelf.setup"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        // The same repository VelaShelf's Software Update reads (see app/build.gradle.kts).
        val local = rootProject.file("local.properties").takeIf { it.exists() }?.readLines().orEmpty()
        val updateRepo = local.firstOrNull { it.startsWith("update.repo=") }?.substringAfter("=")?.trim() ?: "philtarimo/VelaShelf"
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
    }

    // Signed with VelaShelf's release key, from the same place (see app/build.gradle.kts).
    val local = rootProject.file("local.properties").takeIf { it.exists() }?.readLines().orEmpty()
    fun signingValue(property: String, env: String) =
        System.getenv(env)?.takeIf { it.isNotBlank() }
            ?: local.firstOrNull { it.startsWith("$property=") }?.substringAfter("=")?.trim()?.takeIf { it.isNotBlank() }
    val releaseStore = signingValue("release.storeFile", "VELASHELF_STORE_FILE")
    signingConfigs {
        if (releaseStore != null) create("release") {
            storeFile = rootProject.file(releaseStore)
            storePassword = signingValue("release.storePassword", "VELASHELF_STORE_PASSWORD")
            keyAlias = signingValue("release.keyAlias", "VELASHELF_KEY_ALIAS")
            keyPassword = signingValue("release.keyPassword", "VELASHELF_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
            signingConfig = if (releaseStore != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        buildConfig = true
    }
}
