package com.example.velashelf.data

import androidx.core.graphics.get
import androidx.core.graphics.scale
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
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

    val iconPacks = IconPacks(context)

    fun invalidateArtwork() {
        artworkCache.clear()
        iconPacks.clear()
    }

    /** @param iconPack package of the icon pack to theme the icon with, if any. */
    suspend fun artwork(app: LauncherApp, iconPack: String? = null, iconShape: IconShape = IconShape.ROUNDED): AppArtwork {
        if (app.isLiveTv) return AppArtwork(null, null, LiveTvTint)
        if (app.isFolder) return AppArtwork(null, null)
        val custom = customArtFile(app.id).takeIf { it.exists() }
        // The name is part of it: phone-app cards show it, and it changes with the TV's language.
        val cacheKey = "${app.id}@${app.version}|${app.label}|$iconPack|$iconShape|${custom?.lastModified()}"
        artworkCache[cacheKey]?.let { return it }
        return withContext(Dispatchers.IO) {
            val art = runCatching {
                val info = activityInfo(app)
                val banner = info?.loadBanner(pm) ?: pm.getApplicationBanner(app.packageName)
                val packIcon = iconPack?.let { iconPacks.iconFor(it, app.packageName, app.className) }
                val icon = packIcon ?: info?.loadIcon(pm) ?: pm.getApplicationIcon(app.packageName)
                val chosen = custom?.let { BitmapFactory.decodeFile(it.path) }
                val card = if (chosen != null) CardArt.cover(chosen) else CardArt.compose(banner, icon, app.id.hashCode(), app.label, iconShape)
                AppArtwork(
                    icon = icon?.let { it.toBitmap(192, 192).asImageBitmap() },
                    card = card?.asImageBitmap(),
                    tint = card?.let { tintOf(it) },
                    custom = chosen != null,
                )
            }.getOrElse {
                Log.w(TAG, "artwork failed for ${app.id}", it)
                AppArtwork(null, null)
            }
            artworkCache[cacheKey] = art
            art
        }
    }

    private fun customArtFile(appId: String) = File(File(context.filesDir, "art"), "${appId.replace('/', '_')}.png")

    /** Saves the picture at [uri] as [appId]'s card art (cover-cropped to 16:9). */
    suspend fun setCustomArt(appId: String, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) return@runCatching false
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= CardArt.WIDTH * 2) sample *= 2
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching false
            val card = CardArt.cover(decoded, CardArt.WIDTH * 2, CardArt.HEIGHT * 2)
            decoded.recycle()
            val file = customArtFile(appId)
            file.parentFile?.mkdirs()
            file.outputStream().use { card.compress(Bitmap.CompressFormat.PNG, 100, it) }
            card.recycle()
            artworkCache.keys.removeAll { it.startsWith("$appId@") }
            true
        }.getOrElse {
            Log.w(TAG, "custom art failed for $appId", it)
            false
        }
    }

    fun clearCustomArt(appId: String) {
        customArtFile(appId).delete()
        artworkCache.keys.removeAll { it.startsWith("$appId@") }
    }

    fun hasCustomArt(appId: String) = customArtFile(appId).exists()

    /**
     * What Uninstall can do for [app]: an app someone installed can be removed; one that came with
     * the TV only loses its updates, and only if it has some.
     */
    fun uninstallKind(app: LauncherApp): UninstallKind = runCatching {
        val flags = context.packageManager.getApplicationInfo(app.packageName, 0).flags
        when {
            flags and ApplicationInfo.FLAG_SYSTEM == 0 -> UninstallKind.APP
            flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0 -> UninstallKind.UPDATES
            else -> UninstallKind.NONE
        }
    }.getOrDefault(UninstallKind.NONE)

    /** Opens the system uninstall prompt for [app]. */
    fun uninstall(app: LauncherApp): Boolean =
        startSafely(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null)))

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
        val small = card.scale(8, 4)
        val hsv = FloatArray(3)
        var best: FloatArray? = null
        for (y in 0 until small.height) for (x in 0 until small.width) {
            android.graphics.Color.colorToHSV(small[x, y], hsv)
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
