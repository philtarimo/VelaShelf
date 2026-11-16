package com.example.velashelf.data

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.Color
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Queries installed TV + mobile apps and loads their icon / banner artwork. */
class AppRepository(private val context: Context) {

    private val pm: PackageManager = context.packageManager
    private val artworkCache = ConcurrentHashMap<String, AppArtwork>()

    suspend fun loadInstalledApps(): List<LauncherApp> = withContext(Dispatchers.IO) {
        val byPackage = LinkedHashMap<String, LauncherApp>()
        // Leanback activities first so they win over the phone launcher activity of the same package.
        for ((category, leanback) in listOf(
            Intent.CATEGORY_LEANBACK_LAUNCHER to true,
            Intent.CATEGORY_LAUNCHER to false,
        )) {
            for (info in queryActivities(category)) {
                if (info.packageName == context.packageName) continue
                if (byPackage.containsKey(info.packageName)) continue
                byPackage[info.packageName] = LauncherApp(
                    id = info.packageName,
                    label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { info.packageName },
                    packageName = info.packageName,
                    className = info.name,
                    isLeanback = leanback,
                    version = lastUpdate(info.packageName),
                )
            }
        }
        byPackage.values.sortedBy { it.label.lowercase() }
    }

    fun invalidateArtwork() = artworkCache.clear()

    suspend fun artwork(app: LauncherApp): AppArtwork {
        if (app.isLiveTv) return AppArtwork(null, null, LiveTvTint)
        val cacheKey = "${app.id}@${app.version}"
        artworkCache[cacheKey]?.let { return it }
        return withContext(Dispatchers.IO) {
            val art = runCatching {
                val info = activityInfo(app)
                val banner = info?.loadBanner(pm) ?: pm.getApplicationBanner(app.packageName)
                val icon = info?.loadIcon(pm) ?: pm.getApplicationIcon(app.packageName)
                val card = CardArt.compose(banner, icon, app.id.hashCode())
                AppArtwork(
                    icon = icon?.let { it.toBitmap(192, 192).asImageBitmap() },
                    card = card?.asImageBitmap(),
                    tint = card?.let { tintOf(it) },
                )
            }.getOrElse {
                Log.w(TAG, "artwork failed for ${app.id}", it)
                AppArtwork(null, null)
            }
            artworkCache[cacheKey] = art
            art
        }
    }

    fun launch(app: LauncherApp): Boolean {
        val category = if (app.isLeanback) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(category)
            .setComponent(ComponentName(app.packageName, app.className))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            val fallback = pm.getLeanbackLaunchIntentForPackage(app.packageName)
                ?: pm.getLaunchIntentForPackage(app.packageName)
            fallback?.let { startSafely(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } ?: false
        } catch (e: SecurityException) {
            false
        }
    }

    fun openAppInfo(app: LauncherApp): Boolean = startSafely(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    fun startSafely(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        Log.w(TAG, "Unable to start $intent", e)
        false
    }

    private fun queryActivities(category: String): List<ActivityInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
        val list = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return list.mapNotNull { it.activityInfo }
    }

    /**
     * The card's signature colour: its most saturated broad region, toned to glow softly on a
     * dark screen. Near-white or grey cards get a neutral cool tint instead of a muddy one.
     */
    private fun tintOf(card: Bitmap): Color {
        val small = Bitmap.createScaledBitmap(card, 8, 4, true)
        val hsv = FloatArray(3)
        var best: FloatArray? = null
        for (y in 0 until small.height) for (x in 0 until small.width) {
            android.graphics.Color.colorToHSV(small.getPixel(x, y), hsv)
            val score = hsv[1] * (0.35f + hsv[2])
            val current = best
            if (current == null || score > current[1] * (0.35f + current[2])) best = hsv.copyOf()
        }
        if (small !== card) small.recycle()
        val pick = best ?: return Color(0xFF5B6B8C)
        if (pick[1] < 0.18f) return Color(0xFF5B6B8C)
        val toned = floatArrayOf(pick[0], pick[1].coerceIn(0.45f, 0.85f), pick[2].coerceIn(0.6f, 0.9f))
        return Color(android.graphics.Color.HSVToColor(toned))
    }

    private fun lastUpdate(packageName: String): Long = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }.lastUpdateTime
    }.getOrDefault(0L)

    private fun activityInfo(app: LauncherApp): ActivityInfo? = runCatching {
        val component = ComponentName(app.packageName, app.className)
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getActivityInfo(component, PackageManager.ComponentInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getActivityInfo(component, 0)
        }
    }.getOrNull()

    private companion object {
        const val TAG = "AppRepository"
    }
}
