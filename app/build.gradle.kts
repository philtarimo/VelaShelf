plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.velashelf"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.example.velashelf"
        minSdk = 24
        targetSdk = 37
        versionCode = 12
        versionName = "1.3"

        // "Popular on …" in the top shelf asks VelaShelf's own TMDB proxy (server/tmdb-proxy), which
        // holds the TMDB token, so the app carries no TMDB key. The proxy's address and the password
        // it expects come from local.properties (kept out of git):
        //   tmdbProxy.url=https://….workers.dev
        //   tmdbProxy.appKey=…
        // Without them the feature stays hidden. The password goes in scrambled (see ProxyKey) so it
        // isn't plain text in the APK; it keeps strangers off the proxy, not a determined person.
        val local = rootProject.file("local.properties").takeIf { it.exists() }?.readLines().orEmpty()
        fun localValue(name: String) = local.firstOrNull { it.startsWith("$name=") }?.substringAfter("=")?.trim().orEmpty()
        val proxyMask = "VelaShelf/tv-shelf/2026"
        val proxyKey = localValue("tmdbProxy.appKey").mapIndexed { i, c -> "%02x".format(c.code xor proxyMask[i % proxyMask.length].code) }.joinToString("")
        buildConfigField("String", "TMDB_PROXY_URL", "\"${localValue("tmdbProxy.url").trimEnd('/')}\"")
        buildConfigField("String", "TMDB_PROXY_KEY_X", "\"$proxyKey\"")

        // Software Update looks for a newer APK in this GitHub repository's releases, which must be
        // public (a private one would need a token in the APK). Override in local.properties with
        //   update.repo=owner/name
        // or set it blank to hide Software Update.
        val updateRepo = local.firstOrNull { it.startsWith("update.repo=") }?.substringAfter("=")?.trim() ?: "philtarimo/VelaShelf"
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
    }

    // Release key. Android installs an update only over an app signed with the same key, so every
    // release must use this one: lose it and every TV has to uninstall VelaShelf to update. It comes
    // from local.properties on this PC (release.storeFile / storePassword / keyAlias / keyPassword),
    // or from VELASHELF_STORE_FILE / _STORE_PASSWORD / _KEY_ALIAS / _KEY_PASSWORD in CI. Neither is
    // in git. Without one, release builds fall back to the debug key, fine for trying them out only.
    // Debug builds keep the debug key, so a debug and a release build won't install over each other
    // on the same TV: switching means uninstalling (and losing that TV's setup) first.
    // -PoneApk: one APK carrying both ARM types, as 1.2 was, for sideloading by hand. The TV then
    // picks its own type, instead of whoever installs it having to know which one it needs.
    val oneApk = providers.gradleProperty("oneApk").isPresent
    val local = rootProject.file("local.properties").takeIf { it.exists() }?.readLines().orEmpty()
    fun signingValue(property: String, env: String) =
        System.getenv(env)?.takeIf { it.isNotBlank() }
            ?: local.firstOrNull { it.startsWith("$property=") }?.substringAfter("=")?.trim()?.takeIf { it.isNotBlank() }
    val releaseStore = signingValue("release.storeFile", "VELASHELF_STORE_FILE")
    signingConfigs {
        if (releaseStore != null) create("release") {
            // A relative path counts from the project folder, where local.properties is.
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
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
            signingConfig = if (releaseStore != null) signingConfigs.getByName("release") else {
                // Only when a release build was asked for, so it isn't lost among every debug build.
                if (gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }) {
                    logger.warn("VelaShelf: no release key configured; signing the release build with the debug key. No TV with a released VelaShelf will install it.")
                }
                signingConfigs.getByName("debug")
            }
            if (oneApk) ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
        }
    }

    // Two editions of the same app:
    //  sideload: the APKs on GitHub and the Desktop, which update themselves (Software Update) and can
    //            install apps sent from a phone. Keeps com.example.velashelf so existing TVs update.
    //  play:     the Google Play upload (bundlePlayRelease). Play forbids self-updating and doesn't
    //            allow installing other apps for a launcher, so both are off and the install permission
    //            is removed (src/play/AndroidManifest.xml). Play only accepts a real package name.
    flavorDimensions += "store"
    productFlavors {
        create("sideload") {
            dimension = "store"
            buildConfigField("boolean", "SIDELOAD", "true")
        }
        create("play") {
            dimension = "store"
            applicationId = "com.philtarimo.velashelf"
            buildConfigField("boolean", "SIDELOAD", "false")
            buildConfigField("String", "UPDATE_REPO", "\"\"")
        }
    }

    // One APK per processor type instead of one carrying all of them: the video library alone is
    // ~40 MB per type. Software Update picks the right one for each TV (Updater.pickApk). x86 is
    // here for the emulator and the odd Intel box.
    splits {
        abi {
            // Off with -PoneApk, which makes a single APK for sideloading by hand (see release).
            // Off for an app bundle too: Play makes the per-type downloads itself, and AGP refuses both.
            isEnable = !oneApk && gradle.startParameter.taskNames.none { it.contains("bundle", ignoreCase = true) }
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            isUniversalApk = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        // Android calls the code under test makes in passing (logging) do nothing in unit tests.
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.libvlc.all)
    // Live TV: the full-screen picture and its sound (see LiveVideo).
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui)
    implementation(libs.dadb)
    implementation(libs.androidx.exifinterface)
    // QR code for "Add photos from your phone" in the Gallery.
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
    // Android's own org.json is only a stub in unit tests; the backup format needs the real one.
    testImplementation(libs.json)
    // A plain XML pull parser for the guide tests (Android's own isn't there off the device).
    testImplementation("net.sf.kxml:kxml2:2.3.0")
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}