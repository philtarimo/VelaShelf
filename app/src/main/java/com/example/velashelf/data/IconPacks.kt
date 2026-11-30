package com.example.velashelf.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Log
import android.util.Xml
import androidx.core.content.res.ResourcesCompat
import org.xmlpull.v1.XmlPullParser
import java.util.concurrent.ConcurrentHashMap

data class IconPackInfo(val packageName: String, val label: String)

/**
 * Reads the icon packs made for phone launchers. They all ship an "appfilter" map from
 * ComponentInfo{package/class} to a drawable name, either as res/xml/appfilter or assets/appfilter.xml.
 */
class IconPacks(private val context: Context) {

    private val pm: PackageManager = context.packageManager

    /** pack package → (component "pkg/cls" or bare "pkg") → drawable name. */
    private val maps = ConcurrentHashMap<String, Map<String, String>>()

    fun installed(): List<IconPackInfo> {
        val found = LinkedHashMap<String, IconPackInfo>()
        for (action in PACK_ACTIONS) {
            val intent = Intent(action)
            val list = if (Build.VERSION.SDK_INT >= 33) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            for (info in list) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg !in found) found[pkg] = IconPackInfo(pkg, info.loadLabel(pm)?.toString().orEmpty().ifBlank { pkg })
            }
        }
        return found.values.sortedBy { it.label.lowercase() }
    }

    fun label(pack: String): String? = runCatching {
        pm.getApplicationLabel(pm.getApplicationInfo(pack, 0)).toString()
    }.getOrNull()

    /** The pack's icon for this app, or null when the pack doesn't theme it. */
    // Icon packs are other apps: their drawables can only be found by name.
    @SuppressLint("DiscouragedApi")
    fun iconFor(pack: String, packageName: String, className: String): Drawable? = runCatching {
        val map = maps.getOrPut(pack) { load(pack) }
        val name = map["$packageName/$className"] ?: map[packageName] ?: return null
        val res = pm.getResourcesForApplication(pack)
        val id = res.getIdentifier(name, "drawable", pack).takeIf { it != 0 }
            ?: res.getIdentifier(name, "mipmap", pack).takeIf { it != 0 }
            ?: return null
        ResourcesCompat.getDrawable(res, id, null)
    }.onFailure { Log.w(TAG, "icon from $pack failed", it) }.getOrNull()

    fun clear() = maps.clear()

    @SuppressLint("DiscouragedApi") // the appfilter map is looked up by name in the pack's resources
    private fun load(pack: String): Map<String, String> {
        val result = HashMap<String, String>()
        val res: Resources = pm.getResourcesForApplication(pack)
        val parser: XmlPullParser = res.getIdentifier("appfilter", "xml", pack).takeIf { it != 0 }
            ?.let { res.getXml(it) }
            ?: runCatching {
                Xml.newPullParser().apply { setInput(res.assets.open("appfilter.xml"), null) }
            }.getOrNull()
            ?: return result
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "item") {
                val component = parser.getAttributeValue(null, "component").orEmpty()
                val drawable = parser.getAttributeValue(null, "drawable").orEmpty()
                val inner = component.substringAfter("ComponentInfo{", "").substringBefore('}')
                val pkg = inner.substringBefore('/', "")
                var cls = inner.substringAfter('/', "")
                if (pkg.isNotEmpty() && drawable.isNotEmpty()) {
                    if (cls.startsWith('.')) cls = pkg + cls
                    if ("$pkg/$cls" !in result) result["$pkg/$cls"] = drawable
                    if (pkg !in result) result[pkg] = drawable
                }
            }
            event = parser.next()
        }
        return result
    }

    private companion object {
        const val TAG = "IconPacks"
        val PACK_ACTIONS = listOf(
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.teslacoilsw.launcher.THEME",
            "com.anddoes.launcher.THEME",
            "com.gau.go.launcherex.theme",
        )
    }
}
