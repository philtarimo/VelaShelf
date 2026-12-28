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
 * ([PlaylistTrial]). Settings already chosen before Premium existed stay.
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
 * M3U playlists in Live TV: free for 7 days from the first one saved, then part of Premium.
 * Antenna channels, single streams, the guide and channel favorites stay free. After the 7 days
 * the playlists stay saved (nothing to set up again after buying) but their channels don't load.
 *
 * The start isn't part of Save & Restore, so restoring a backup doesn't restart it.
 *
 * Many TV boxes have no battery for their clock: they start up years in the past until the network
 * sets the time. Such a time ([CLOCK_FLOOR]) never starts the 7 days and never ends them.
 */
class PlaylistTrial(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("premium", Context.MODE_PRIVATE)

    /** When the 7 days began; null until a playlist is first saved. */
    val startedAt: Long? get() = prefs.getLong(KEY_START, 0L).takeIf { it > 0L }

    /** Starts the 7 days, if they haven't begun and the clock is set. */
    fun start(now: Long = System.currentTimeMillis()) {
        if (startedAt == null && now >= CLOCK_FLOOR) prefs.edit().putLong(KEY_START, now).apply()
    }

    /** Within the 7 days, or not begun yet. */
    fun open(now: Long = System.currentTimeMillis()): Boolean = isOpen(startedAt, now)

    /** Whole days left (1 on the last day); 0 once over; [DAYS] before they begin. */
    fun daysLeft(now: Long = System.currentTimeMillis()): Int = daysLeft(startedAt, now)

    companion object {
        const val DAYS = 7
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val LENGTH_MS = DAYS * DAY_MS
        private const val KEY_START = "playlist_trial_start"

        /** December 1, 2026, before Premium existed: a clock earlier than this isn't set yet. */
        internal const val CLOCK_FLOOR = 1_796_083_200_000L

        /** A clock put back more than a day before the start counts as over; less is a correction. */
        internal fun isOpen(start: Long?, now: Long): Boolean =
            start == null || now < CLOCK_FLOOR || now in (start - DAY_MS) until (start + LENGTH_MS)

        internal fun daysLeft(start: Long?, now: Long): Int = when {
            start == null || now < CLOCK_FLOOR -> DAYS
            !isOpen(start, now) -> 0
            else -> ((start + LENGTH_MS - now + DAY_MS - 1) / DAY_MS).toInt().coerceAtMost(DAYS)
        }
    }
}
