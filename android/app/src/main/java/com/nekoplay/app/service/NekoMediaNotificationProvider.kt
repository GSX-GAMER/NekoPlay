package com.nekoplay.app.service

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import coil.imageLoader
import coil.request.ImageRequest
import com.google.common.collect.ImmutableList
import com.nekoplay.app.player.PlaybackTransportBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Custom Media3 [MediaNotification.Provider] that preserves Media3's standard `MediaStyle`
 * transport controls & artwork while applying [OriginIslandHelper] enhancements for:
 * - Vivo / iQOO OriginOS 4/5/6 Origin Island (`notification.superx.*` + `MEDIA_PLAYBACK` CREATE/UPDATE/END)
 * - Android 16 / OriginOS 6 Live Updates (`android.requestPromotedOngoing` + `android.shortCriticalText`)
 * - OPPO ColorOS Fluid Cloud, Realme UI Live Alerts, and OnePlus OxygenOS Live Alerts
 *   (`IMPORTANCE_LOW` channel, `VISIBILITY_PUBLIC`, persistent `FLAG_ONGOING_EVENT | FLAG_NO_CLEAR`)
 * - Guaranteed cached album artwork [Bitmap] loaded asynchronously via Coil so OEM live capsules
 *   always render cover art cleanly on first and subsequent updates.
 */
@OptIn(UnstableApi::class)
class NekoMediaNotificationProvider(
    private val context: Context,
    private val transportBridge: PlaybackTransportBridge,
    private val contentIntentProvider: () -> PendingIntent?
) : MediaNotification.Provider {

    private val delegate = DefaultMediaNotificationProvider.Builder(context)
        .setChannelId(OriginIslandHelper.MEDIA_CHANNEL_ID)
        .setNotificationId(NOTIFICATION_ID)
        .build()

    private val artworkScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val artworkCache = object : LruCache<String, Bitmap>(12) {}

    @Volatile
    private var inFlightArtUrl: String? = null

    init {
        OriginIslandHelper.ensureMediaNotificationChannel(context)
    }

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback
    ): MediaNotification {
        OriginIslandHelper.ensureMediaNotificationChannel(context)

        val wrappedCallback = MediaNotification.Provider.Callback { updated ->
            applyCapsuleExtras(mediaSession, updated, onNotificationChangedCallback)
            onNotificationChangedCallback.onNotificationChanged(updated)
        }

        val mediaNotification = delegate.createNotification(
            mediaSession,
            customLayout,
            actionFactory,
            wrappedCallback
        )
        applyCapsuleExtras(mediaSession, mediaNotification, onNotificationChangedCallback)
        return mediaNotification
    }

    override fun handleCustomCommand(
        session: MediaSession,
        action: String,
        extras: Bundle
    ): Boolean = delegate.handleCustomCommand(session, action, extras)

    private fun applyCapsuleExtras(
        mediaSession: MediaSession,
        mediaNotification: MediaNotification,
        onNotificationChangedCallback: MediaNotification.Provider.Callback
    ) {
        val player = mediaSession.player
        val item = player.currentMediaItem
        val meta = item?.mediaMetadata ?: player.mediaMetadata
        val hasTrack = item != null && player.playbackState != Player.STATE_IDLE
        val extras = mediaNotification.notification.extras
        var artworkBitmap: Bitmap? = if (extras != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(NotificationCompat.EXTRA_LARGE_ICON, Bitmap::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelable(NotificationCompat.EXTRA_LARGE_ICON)
            }
        } else {
            null
        }

        val artUri: Uri? = meta.artworkUri
        val artUrl = artUri?.toString()?.takeIf { it.isNotBlank() }
        if (artworkBitmap != null && artUrl != null) {
            artworkCache.put(artUrl, artworkBitmap)
        } else if (artworkBitmap == null && artUrl != null) {
            artworkBitmap = artworkCache.get(artUrl)
            if (artworkBitmap == null && inFlightArtUrl != artUrl && hasTrack) {
                inFlightArtUrl = artUrl
                val expectedMediaId = item?.mediaId
                artworkScope.launch {
                    val loaded = runCatching {
                        val req = ImageRequest.Builder(context)
                            .data(artUrl)
                            .size(256, 256)
                            .allowHardware(false)
                            .build()
                        val drawable = context.imageLoader.execute(req).drawable
                        (drawable as? BitmapDrawable)?.bitmap
                    }.getOrNull()
                    if (inFlightArtUrl == artUrl) inFlightArtUrl = null
                    if (loaded != null && !loaded.isRecycled) {
                        artworkCache.put(artUrl, loaded)
                        // Re-post updated notification with bitmap on main/session thread
                        artworkScope.launch(Dispatchers.Main.immediate) {
                            if (mediaSession.player.currentMediaItem?.mediaId == expectedMediaId) {
                                val updatedNotif = mediaNotification.notification
                                if (updatedNotif.extras == null) updatedNotif.extras = Bundle()
                                updatedNotif.extras.putParcelable(NotificationCompat.EXTRA_LARGE_ICON, loaded)
                                applyCapsuleExtras(mediaSession, mediaNotification, onNotificationChangedCallback)
                                onNotificationChangedCallback.onNotificationChanged(mediaNotification)
                            }
                        }
                    }
                }
            }
        }

        val durationMs = player.duration.takeIf { it > 0L }
            ?: meta.durationMs
            ?: 0L

        val payload = if (hasTrack) {
            MediaCapsulePayload(
                mediaId = item!!.mediaId.ifBlank { meta.title?.toString().orEmpty() },
                title = meta.title?.toString().orEmpty(),
                artist = meta.artist?.toString().orEmpty(),
                album = meta.albumTitle?.toString(),
                isPlaying = player.isPlaying,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = durationMs,
                playbackSpeed = player.playbackParameters.speed,
                artwork = artworkBitmap,
                contentIntent = contentIntentProvider() ?: mediaNotification.notification.contentIntent,
                lyricLine = transportBridge.activeLyricLine,
                lyricNextLine = transportBridge.activeLyricNextLine,
                lyricSequence = transportBridge.activeLyricSeq
            )
        } else {
            null
        }

        OriginIslandHelper.enhanceNotification(
            notification = mediaNotification.notification,
            payload = payload,
            ending = !hasTrack
        )
    }

    companion object {
        const val NOTIFICATION_ID = 1001
    }
}
