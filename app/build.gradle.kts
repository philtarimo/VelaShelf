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
        versionCode = 4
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

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
            // Signed with this PC's debug key so it installs over the debug build without wiping
            // settings. Fine for sideloading; the Play Store would need a dedicated upload key.
            signingConfig = signingConfigs.getByName("debug")
            // TV sticks and boxes are ARM; dropping the x86 video libraries halves the APK.
            ndk {
                abiFilters += listOf("armeabi-v7a", "arm64-v8a")
            }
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
    implementation(libs.dadb)
    implementation(libs.androidx.exifinterface)
    // QR code for "Add photos from your phone" in the Gallery.
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
    // Android's own org.json is only a stub in unit tests; the backup format needs the real one.
    testImplementation(libs.json)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}