package com.nekoplay.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat

/**
 * Detected OEM live media capsule platform for the current Android device.
 */
enum class OemCapsulePlatform(val displayName: String) {
    VIVO_ORIGIN_ISLAND("Vivo / iQOO OriginOS Origin Island"),
    OPPO_FLUID_CLOUD("OPPO ColorOS Fluid Cloud"),
    REALME_LIVE_ALERTS("Realme UI Live Alerts"),
    ONEPLUS_LIVE_ALERTS("OnePlus OxygenOS Live Alerts"),
    STANDARD_ANDROID("Standard Android Media3")
}

/**
 * Vivo OriginOS Origin Island `MEDIA_PLAYBACK` lifecycle operation.
 */
enum class OriginIslandOperation(val wireName: String, val opCode: Int) {
    CREATE("CREATE", 1),
    UPDATE("UPDATE", 2),
    END("END", 3)
}

/**
 * Snapshot of active track state attached to OEM media capsule notifications.
 */
data class MediaCapsulePayload(
    val mediaId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val playbackSpeed: Float = 1.0f,
    val artwork: Bitmap? = null,
    val contentIntent: PendingIntent? = null
)

/**
 * Isolated OEM Live Media Capsule helper supporting:
 * - **Vivo / iQOO** (OriginOS Origin Island `MEDIA_PLAYBACK` scene extras: `CREATE` / `UPDATE` / `END`)
 * - **OPPO** (ColorOS Fluid Cloud)
 * - **Realme** (Realme UI Live Alerts)
 * - **OnePlus** (OxygenOS Live Alerts)
 * - **All other Android OEMs** (safe standard Jetpack Media3 `MediaStyle` baseline)
 *
 * All proprietary extras are strictly guarded by device detection and `runCatching` so they
 * never affect or crash standard Android notifications on non-matching OEMs.
 */
object OriginIslandHelper {

    const val MEDIA_CHANNEL_ID = "nekoplay_media_playback"
    const val MEDIA_CHANNEL_NAME = "Nekoplay Media Playback"

    // Vivo OriginOS Origin Island scene keys
    internal const val VIVO_SCENE_KEY = "notification.origin.island.scene"
    internal const val VIVO_OPERATION_KEY = "notification.origin.island.operation"
    internal const val VIVO_OP_CODE_KEY = "notification.origin.island.operation_code"
    internal const val VIVO_SCENE_MEDIA_PLAYBACK = "MEDIA_PLAYBACK"
    internal const val VIVO_ENABLED_KEY = "origin_island_enabled"
    internal const val VIVO_TITLE_KEY = "origin_island_title"
    internal const val VIVO_SUBTITLE_KEY = "origin_island_subtitle"
    internal const val VIVO_ALBUM_KEY = "origin_island_album"
    internal const val VIVO_IS_PLAYING_KEY = "origin_island_is_playing"
    internal const val VIVO_DURATION_KEY = "origin_island_duration_ms"
    internal const val VIVO_POSITION_KEY = "origin_island_position_ms"
    internal const val VIVO_CLICK_INTENT_KEY = "origin_island_click_intent"
    internal const val VIVO_ARTWORK_KEY = "origin_island_artwork"

    // Oplus (OPPO ColorOS / Realme UI / OnePlus OxygenOS) Fluid Cloud / Live Alerts hints
    internal const val OPLUS_CAPSULE_ENABLED_KEY = "oplus_live_alerts_media"
    internal const val OPLUS_CAPSULE_SCENE_KEY = "oplus_live_alerts_scene"
    internal const val OPLUS_CAPSULE_PLAYING_KEY = "oplus_live_alerts_playing"

    @Volatile
    private var activeVivoMediaId: String? = null

    /**
     * Pure, case-insensitive OEM detection across `Build.MANUFACTURER` and `Build.BRAND`.
     */
    fun detectPlatform(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty()
    ): OemCapsulePlatform {
        val m = manufacturer.trim().lowercase()
        val b = brand.trim().lowercase()
        return when {
            m.contains("vivo") || m.contains("iqoo") || b.contains("vivo") || b.contains("iqoo") ->
                OemCapsulePlatform.VIVO_ORIGIN_ISLAND
            m.contains("realme") || b.contains("realme") ->
                OemCapsulePlatform.REALME_LIVE_ALERTS
            m.contains("oneplus") || b.contains("oneplus") ->
                OemCapsulePlatform.ONEPLUS_LIVE_ALERTS
            m.contains("oppo") || b.contains("oppo") ->
                OemCapsulePlatform.OPPO_FLUID_CLOUD
            else -> OemCapsulePlatform.STANDARD_ANDROID
        }
    }

    fun isVivoOrIqoo(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty()
    ): Boolean = detectPlatform(manufacturer, brand) == OemCapsulePlatform.VIVO_ORIGIN_ISLAND

    fun isOplusFamily(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty()
    ): Boolean = when (detectPlatform(manufacturer, brand)) {
        OemCapsulePlatform.OPPO_FLUID_CLOUD,
        OemCapsulePlatform.REALME_LIVE_ALERTS,
        OemCapsulePlatform.ONEPLUS_LIVE_ALERTS -> true
        else -> false
    }

    /**
     * Ensures the playback notification channel exists with at least [NotificationManager.IMPORTANCE_LOW]
     * (never `IMPORTANCE_NONE`) and [Notification.VISIBILITY_PUBLIC] so lock-screen and AOD
     * Fluid Cloud / Live Alerts / Origin Island capsules render reliably.
     */
    fun ensureMediaNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = nm.getNotificationChannel(MEDIA_CHANNEL_ID)
        if (existing != null && existing.importance != NotificationManager.IMPORTANCE_NONE) {
            return
        }
        val channel = NotificationChannel(
            MEDIA_CHANNEL_ID,
            MEDIA_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent media playback controls & OEM live capsules"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)
    }

    /**
     * Determines the next Vivo Origin Island lifecycle operation (`CREATE` -> `UPDATE` -> `END`).
     */
    @Synchronized
    fun nextVivoOperation(mediaId: String?, ending: Boolean): OriginIslandOperation {
        if (ending || mediaId.isNullOrBlank()) {
            activeVivoMediaId = null
            return OriginIslandOperation.END
        }
        val prev = activeVivoMediaId
        activeVivoMediaId = mediaId
        return if (prev == null) OriginIslandOperation.CREATE else OriginIslandOperation.UPDATE
    }

    /**
     * Resets Vivo capsule tracking state (called when playback stops or service shuts down).
     */
    @Synchronized
    fun resetLifecycle() {
        activeVivoMediaId = null
    }

    /**
     * Builds the Vivo OriginOS Origin Island `MEDIA_PLAYBACK` extras bundle cleanly.
     */
    fun buildVivoOriginIslandExtras(
        payload: MediaCapsulePayload,
        operation: OriginIslandOperation
    ): Bundle = Bundle().apply {
        putBoolean(VIVO_ENABLED_KEY, operation != OriginIslandOperation.END)
        putString(VIVO_SCENE_KEY, VIVO_SCENE_MEDIA_PLAYBACK)
        putString(VIVO_OPERATION_KEY, operation.wireName)
        putInt(VIVO_OP_CODE_KEY, operation.opCode)
        putString(VIVO_TITLE_KEY, payload.title)
        putString(VIVO_SUBTITLE_KEY, payload.artist)
        if (!payload.album.isNullOrBlank()) {
            putString(VIVO_ALBUM_KEY, payload.album)
        }
        putBoolean(VIVO_IS_PLAYING_KEY, payload.isPlaying && operation != OriginIslandOperation.END)
        putLong(VIVO_DURATION_KEY, payload.durationMs.coerceAtLeast(0L))
        putLong(VIVO_POSITION_KEY, payload.positionMs.coerceAtLeast(0L))
        payload.contentIntent?.let { putParcelable(VIVO_CLICK_INTENT_KEY, it) }
        payload.artwork?.let { putParcelable(VIVO_ARTWORK_KEY, it) }
    }

    /**
     * Builds ColorOS / Realme UI / OxygenOS Live Alerts compatibility extras.
     */
    fun buildOplusCapsuleExtras(payload: MediaCapsulePayload): Bundle = Bundle().apply {
        putBoolean(OPLUS_CAPSULE_ENABLED_KEY, true)
        putString(OPLUS_CAPSULE_SCENE_KEY, VIVO_SCENE_MEDIA_PLAYBACK)
        putBoolean(OPLUS_CAPSULE_PLAYING_KEY, payload.isPlaying)
    }

    /**
     * Enhances a Media3 foreground [Notification] in-place for:
     * 1. Universal Media3 + OEM baseline (`VISIBILITY_PUBLIC`, `CATEGORY_TRANSPORT`, `FLAG_ONGOING_EVENT`
     *    even while paused so Origin Island / Fluid Cloud / Live Alerts don't dismiss the capsule).
     * 2. Vivo / iQOO OriginOS proprietary `MEDIA_PLAYBACK` extras (`CREATE` / `UPDATE` / `END`).
     * 3. OPPO / Realme / OnePlus Live Alerts / Fluid Cloud metadata hints.
     */
    fun enhanceNotification(
        notification: Notification,
        payload: MediaCapsulePayload?,
        ending: Boolean = false,
        platform: OemCapsulePlatform = detectPlatform()
    ) {
        runCatching {
            notification.visibility = NotificationCompat.VISIBILITY_PUBLIC
            notification.category = NotificationCompat.CATEGORY_TRANSPORT

            if (!ending && payload != null) {
                // Keep ongoing even while paused so ColorOS, Realme UI, OxygenOS & OriginOS
                // SystemUI do not prematurely drop the media capsule on pause.
                notification.flags = (notification.flags or Notification.FLAG_ONGOING_EVENT) and
                    Notification.FLAG_AUTO_CANCEL.inv()
            } else {
                notification.flags = notification.flags and Notification.FLAG_ONGOING_EVENT.inv()
            }

            if (notification.extras == null) {
                notification.extras = Bundle()
            }

            when (platform) {
                OemCapsulePlatform.VIVO_ORIGIN_ISLAND -> {
                    val effectivePayload = payload ?: MediaCapsulePayload(
                        mediaId = "",
                        title = "",
                        artist = "",
                        isPlaying = false,
                        positionMs = 0L,
                        durationMs = 0L
                    )
                    val op = nextVivoOperation(payload?.mediaId, ending)
                    notification.extras.putAll(buildVivoOriginIslandExtras(effectivePayload, op))
                }
                OemCapsulePlatform.OPPO_FLUID_CLOUD,
                OemCapsulePlatform.REALME_LIVE_ALERTS,
                OemCapsulePlatform.ONEPLUS_LIVE_ALERTS -> {
                    if (!ending && payload != null) {
                        notification.extras.putAll(buildOplusCapsuleExtras(payload))
                    }
                }
                OemCapsulePlatform.STANDARD_ANDROID -> Unit
            }
        }
    }
}
