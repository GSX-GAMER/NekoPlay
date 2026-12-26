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
    val contentIntent: PendingIntent? = null,
    val lyricLine: String? = null,
    val lyricNextLine: String? = null,
    val lyricSequence: Long = 0L
)

/**
 * Isolated OEM Live Media Capsule helper supporting:
 * - **Vivo / iQOO** (OriginOS 4/5/6 Origin Island `notification.superx.*` + legacy `origin_island_*`
 *   `MEDIA_PLAYBACK` scene extras: `CREATE` / `UPDATE` / `END`, capsule sub-bundle, artwork bitmap,
 *   and `FLAG_ONGOING_EVENT | FLAG_NO_CLEAR`)
 * - **Android 16 / OriginOS 6 Live Updates** (`android.requestPromotedOngoing` + `android.shortCriticalText`)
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

    // Android 16 / OriginOS 6 Promoted Ongoing (Live Updates) standard extras
    internal const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    internal const val EXTRA_SHORT_CRITICAL_TEXT = "android.shortCriticalText"

    // Vivo OriginOS 4/5/6 real SuperX / Atomic Island extras (`notification.superx.*`)
    internal const val SUPERX_SCENE_KEY = "notification.superx.scene"
    internal const val SUPERX_OPERATION_KEY = "notification.superx.operation"
    internal const val SUPERX_OP_CODE_KEY = "notification.superx.operationCode"
    internal const val SUPERX_TEMPLATE_KEY = "notification.superx.template"
    internal const val SUPERX_SHOW_CAPSULE_KEY = "notification.superx.showCapsule"
    internal const val SUPERX_CAPSULE_KEY = "notification.superx.capsule"
    internal const val SUPERX_TITLE_KEY = "notification.superx.title"
    internal const val SUPERX_CONTENT_KEY = "notification.superx.content"
    internal const val SUPERX_SUBTITLE_KEY = "notification.superx.subTitle"
    internal const val SUPERX_ICON_KEY = "notification.superx.icon"
    internal const val SUPERX_CLICK_INTENT_KEY = "notification.superx.clickIntent"
    internal const val SUPERX_KEEP_DURATION_KEY = "notification.superx.keepDuration"
    internal const val SUPERX_IS_PLAYING_KEY = "notification.superx.isPlaying"
    internal const val SUPERX_LYRIC_KEY = "notification.superx.lyric"
    internal const val SUPERX_LYRIC_NEXT_KEY = "notification.superx.lyricNext"
    internal const val SUPERX_LYRIC_SEQ_KEY = "notification.superx.lyricSeq"
    internal const val SUPERX_LYRIC_ANIMATION_KEY = "notification.superx.lyricAnimation"
    internal const val VIVO_LYRIC_KEY = "origin_island_lyric"

    // Capsule sub-bundle keys read by Vivo OriginOS SystemUI
    internal const val CAPSULE_TYPE_KEY = "capsule_type"
    internal const val CAPSULE_TITLE_KEY = "capsule_title"
    internal const val CAPSULE_CONTENT_KEY = "capsule_content"
    internal const val CAPSULE_ICON_KEY = "capsule_icon"
    internal const val CAPSULE_CLICK_INTENT_KEY = "capsule_click_intent"
    internal const val CAPSULE_PLAYING_KEY = "capsule_playing"

    // Backward-compatible Vivo Origin Island keys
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

    private val ALLOWLISTED_CAPSULE_PACKAGES = setOf(
        "com.apple.android.music",
        "com.spotify.music",
        "com.google.android.apps.youtube.music",
        "org.videolan.vlc",
        "com.soundcloud.android"
    )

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
     * Returns true when the installed package name matches an OEM SystemUI allowlisted music
     * package ID (such as the `oemCapsuleTest` build flavor with `com.apple.android.music`).
     */
    fun isAllowlistedCapsulePackage(packageName: String): Boolean =
        packageName.trim().lowercase() in ALLOWLISTED_CAPSULE_PACKAGES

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
     * Builds Vivo OriginOS 4/5/6 Origin Island `notification.superx.*` + compatibility extras.
     */
    fun buildVivoOriginIslandExtras(
        payload: MediaCapsulePayload,
        operation: OriginIslandOperation
    ): Bundle = Bundle().apply {
        val active = operation != OriginIslandOperation.END
        val isPlayingActive = payload.isPlaying && active
        val activeLyric = if (isPlayingActive) payload.lyricLine?.trim()?.takeIf { it.isNotEmpty() } else null
        val displayContent = activeLyric?.let { "♪ $it" } ?: payload.artist
        val capsuleTitle = LyricsSyncEngine.formatCapsuleText(
            lyricLine = activeLyric,
            fallbackTitle = payload.title,
            isPlaying = isPlayingActive,
            maxChars = 28
        )

        // 1. Official OriginOS SuperX / Atomic Island extras (`notification.superx.*`)
        putString(SUPERX_SCENE_KEY, VIVO_SCENE_MEDIA_PLAYBACK)
        putString(SUPERX_OPERATION_KEY, operation.wireName)
        putInt(SUPERX_OP_CODE_KEY, operation.opCode)
        putInt(SUPERX_TEMPLATE_KEY, 1)
        putBoolean(SUPERX_SHOW_CAPSULE_KEY, active)
        putString(SUPERX_TITLE_KEY, payload.title)
        putString(SUPERX_CONTENT_KEY, displayContent)
        putString(SUPERX_SUBTITLE_KEY, activeLyric ?: payload.album?.takeIf { it.isNotBlank() } ?: payload.artist)
        putBoolean(SUPERX_IS_PLAYING_KEY, isPlayingActive)
        putLong(SUPERX_KEEP_DURATION_KEY, 0L)
        if (activeLyric != null) {
            putString(SUPERX_LYRIC_KEY, activeLyric)
            payload.lyricNextLine?.trim()?.takeIf { it.isNotEmpty() }?.let { putString(SUPERX_LYRIC_NEXT_KEY, it) }
            putLong(SUPERX_LYRIC_SEQ_KEY, payload.lyricSequence)
            putString(SUPERX_LYRIC_ANIMATION_KEY, "fade_slide")
        }
        payload.contentIntent?.let { putParcelable(SUPERX_CLICK_INTENT_KEY, it) }
        payload.artwork?.let { putParcelable(SUPERX_ICON_KEY, it) }

        val capsuleBundle = Bundle().apply {
            putInt(CAPSULE_TYPE_KEY, 1)
            putString(CAPSULE_TITLE_KEY, capsuleTitle)
            putString(CAPSULE_CONTENT_KEY, displayContent.take(40))
            putBoolean(CAPSULE_PLAYING_KEY, isPlayingActive)
            if (activeLyric != null) {
                putString(SUPERX_LYRIC_KEY, activeLyric)
                putLong(SUPERX_LYRIC_SEQ_KEY, payload.lyricSequence)
            }
            payload.contentIntent?.let { putParcelable(CAPSULE_CLICK_INTENT_KEY, it) }
            payload.artwork?.let { putParcelable(CAPSULE_ICON_KEY, it) }
        }
        putBundle(SUPERX_CAPSULE_KEY, capsuleBundle)

        // 2. Legacy / companion `origin_island_*` keys
        putBoolean(VIVO_ENABLED_KEY, active)
        putString(VIVO_SCENE_KEY, VIVO_SCENE_MEDIA_PLAYBACK)
        putString(VIVO_OPERATION_KEY, operation.wireName)
        putInt(VIVO_OP_CODE_KEY, operation.opCode)
        putString(VIVO_TITLE_KEY, payload.title)
        putString(VIVO_SUBTITLE_KEY, displayContent)
        if (activeLyric != null) {
            putString(VIVO_LYRIC_KEY, activeLyric)
        }
        if (!payload.album.isNullOrBlank()) {
            putString(VIVO_ALBUM_KEY, payload.album)
        }
        putBoolean(VIVO_IS_PLAYING_KEY, isPlayingActive)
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
     * 1. Universal Media3 + OEM baseline (`VISIBILITY_PUBLIC`, `CATEGORY_TRANSPORT`,
     *    `FLAG_ONGOING_EVENT | FLAG_NO_CLEAR` even while paused so Origin Island / Fluid Cloud /
     *    Live Alerts don't dismiss the capsule, plus Android 16 / OriginOS 6 Promoted Ongoing extras).
     * 2. Vivo / iQOO OriginOS `notification.superx.*` + `MEDIA_PLAYBACK` (`CREATE` / `UPDATE` / `END`).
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

            if (notification.extras == null) {
                notification.extras = Bundle()
            }

            if (!ending && payload != null) {
                // Keep ongoing & non-dismissable even while paused so OriginOS, ColorOS, Realme UI,
                // and OxygenOS SystemUI do not prematurely drop the media capsule on pause.
                notification.flags = (notification.flags or
                    Notification.FLAG_ONGOING_EVENT or
                    Notification.FLAG_NO_CLEAR) and
                    Notification.FLAG_AUTO_CANCEL.inv()

                // Android 16 / OriginOS 6 Live Updates (Promoted Ongoing) + Notification Area Lyrics
                notification.extras.putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
                val shortLabel = LyricsSyncEngine.formatCapsuleText(
                    lyricLine = payload.lyricLine,
                    fallbackTitle = payload.title,
                    isPlaying = payload.isPlaying,
                    maxChars = 28
                )
                notification.extras.putString(EXTRA_SHORT_CRITICAL_TEXT, shortLabel)

                val lyricSubText = if (payload.isPlaying) {
                    LyricsSyncEngine.formatNotificationLyricSubText(payload.lyricLine)
                } else {
                    null
                }
                if (lyricSubText != null) {
                    notification.extras.putCharSequence(NotificationCompat.EXTRA_SUB_TEXT, lyricSubText)
                } else {
                    notification.extras.remove(NotificationCompat.EXTRA_SUB_TEXT)
                }

                // Guarantee artwork & contentIntent are present on the base notification too
                if (payload.artwork != null && !notification.extras.containsKey(NotificationCompat.EXTRA_LARGE_ICON)) {
                    notification.extras.putParcelable(NotificationCompat.EXTRA_LARGE_ICON, payload.artwork)
                }
                if (notification.contentIntent == null && payload.contentIntent != null) {
                    notification.contentIntent = payload.contentIntent
                }
            } else {
                notification.flags = notification.flags and
                    Notification.FLAG_ONGOING_EVENT.inv() and
                    Notification.FLAG_NO_CLEAR.inv()
                notification.extras.putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, false)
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
