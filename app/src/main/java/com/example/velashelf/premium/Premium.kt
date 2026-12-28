package com.example.velashelf.premium

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.velashelf.data.FrameStyle
import com.example.velashelf.data.GallerySource
import kotlinx.coroutines.flow.StateFlow

/**
 * VelaShelf Premium: one purchase, once, that unlocks every Premium feature. Sold through Google
 * Play in the Play edition ([createPremiumStore] there); the sideload edition has no store and
 * everything is unlocked.
 *
 * Premium: the carved screensaver frames, the gallery collections beyond Famous Paintings, a
 * video wallpaper, more than one viewer, and M3U playlists in Live TV after 7 free days
 * ([PlaylistTrial]). Live TV itself, its guide and channel favorites stay free. Settings already chosen before Premium existed stay.
 *
 * Free for everyone: Home and its top shelf, launching apps, Live TV, the weather, the default
 * screensaver (Famous Paintings, your own photos or wallpaper, in your TV's own frame), every photo
 * and color wallpaper, and the ready-made looks (each is only settings that are free anyway).
 */
object Premium {
    /** The one-time product's id in Play Console (Monetize › In-app products). */
    const val PRODUCT_ID = "velashelf_premium"

    /** Gallery collections that need Premium. Famous Paintings, your photos and your wallpaper don't. */
    fun needs(source: GallerySource): Boolean =
        source != GallerySource.MUSEUM && source != GallerySource.PHOTOS && source != GallerySource.WALLPAPER

    /** The carved frames need Premium; your TV's own frame doesn't. */
    fun needs(frame: FrameStyle): Boolean = frame != FrameStyle.TV
}

/** Where Premium stands on this TV. */
data class PremiumState(
    /** Bought (or the sideload edition, which has no store). */
    val owned: Boolean,
    /** The price in the viewer's currency, as Google Play gives it ("$2.99"); null until known. */
    val price: String? = null,
    /** A purchase is waiting to be paid (some payment methods take a while). */
    val pending: Boolean = false,
    /** Google Play can sell it on this TV right now. */
    val canBuy: Boolean = false,
    /** There's a store at all: false in the sideload edition. */
    val sold: Boolean = true,
)

/** The store behind Premium: Google Play in the Play edition, nothing in the sideload one. */
interface PremiumStore {
    val state: StateFlow<PremiumState>

    /** Asks the store again (on start, on return to VelaShelf, and from Settings › Premium). */
    fun refresh()

    /** Opens Google Play's purchase sheet. */
    fun buy(activity: Activity)

    /** Lets go of the store (when VelaShelf's screen goes for good). */
    fun close() = Unit
}

/**
 * What screens need to know about Premium: whether it's owned, and a way to offer it when the
 * viewer picks something that needs it ([ask] shows the Premium sheet, naming the feature).
 */
class PremiumAccess(val owned: Boolean, val sold: Boolean = true, val ask: (feature: String) -> Unit)

val LocalPremium = staticCompositionLocalOf { PremiumAccess(owned = true, sold = false, ask = {}) }


/**
 * M3U playlists in Live TV: free for 7 days from the first one added, then part of Premium.
 * Antenna channels, single streams, the guide and channel favorites stay free. After the 7 days
 * the playlists stay saved (nothing to set up again after buying) but their channels don't load.
 *
 * The start is kept on this TV only (not in backups), so restoring a backup doesn't restart it.
 */
class PlaylistTrial(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("premium", Context.MODE_PRIVATE)

    /** When the 7 days began; null until a playlist is first added. */
    val startedAt: Long? get() = prefs.getLong(KEY_START, 0L).takeIf { it > 0L }

    /** Starts the 7 days, if they haven't begun. */
    fun start(now: Long = System.currentTimeMillis()) {
        if (startedAt == null) prefs.edit().putLong(KEY_START, now).apply()
    }

    /** Within the 7 days, or not begun yet. A clock set back before the start counts as over. */
    fun open(now: Long = System.currentTimeMillis()): Boolean {
        val start = startedAt ?: return true
        return now in start until start + LENGTH_MS
    }

    /** Whole days left (1 on the last day); 0 once over; [DAYS] before it begins. */
    fun daysLeft(now: Long = System.currentTimeMillis()): Int {
        val start = startedAt ?: return DAYS
        if (!open(now)) return 0
        return ((start + LENGTH_MS - now + DAY_MS - 1) / DAY_MS).toInt()
    }

    companion object {
        const val DAYS = 7
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        const val LENGTH_MS = DAYS * DAY_MS
        private const val KEY_START = "playlist_trial_start"
    }
}
