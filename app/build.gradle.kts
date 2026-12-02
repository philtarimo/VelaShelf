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
        versionCode = 3
        versionName = "1.2"

        // TMDB key for "Popular on …" in the top shelf, kept out of git in local.properties as
        // tmdb.apiKey=… . Without one the feature simply stays hidden. It goes into the app
        // scrambled (see TmdbKey), so it isn't sitting in the APK as plain text for anyone or any
        // key-scanning tool to pick up. That deters casual copying, not a determined person: the
        // real protection is keeping the key on a server.
        val tmdbKey = rootProject.file("local.properties").takeIf { it.exists() }
            ?.readLines()?.firstOrNull { it.startsWith("tmdb.apiKey=") }?.substringAfter("=")?.trim().orEmpty()
        val tmdbMask = "VelaShelf/tv-shelf/2026"
        val tmdbScrambled = tmdbKey.mapIndexed { i, c -> "%02x".format(c.code xor tmdbMask[i % tmdbMask.length].code) }.joinToString("")
        buildConfigField("String", "TMDB_KEY_X", "\"$tmdbScrambled\"")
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
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}