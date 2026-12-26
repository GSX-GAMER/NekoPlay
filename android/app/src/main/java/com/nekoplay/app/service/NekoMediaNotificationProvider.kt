package com.nekoplay.app.service

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList

/**
 * Custom Media3 [MediaNotification.Provider] that preserves Media3's standard `MediaStyle`
 * transport controls & artwork while applying [OriginIslandHelper] enhancements for:
 * - Vivo / iQOO OriginOS Origin Island (`MEDIA_PLAYBACK` CREATE / UPDATE / END extras)
 * - OPPO ColorOS Fluid Cloud, Realme UI Live Alerts, and OnePlus OxygenOS Live Alerts
 *   (`IMPORTANCE_LOW` channel, `VISIBILITY_PUBLIC`, persistent `setOngoing(true)` while paused)
 */
@OptIn(UnstableApi::class)
class NekoMediaNotificationProvider(
    private val context: Context,
    private val contentIntentProvider: () -> PendingIntent?
) : MediaNotification.Provider {

    private val delegate = DefaultMediaNotificationProvider.Builder(context)
        .setChannelId(OriginIslandHelper.MEDIA_CHANNEL_ID)
        .setNotificationId(NOTIFICATION_ID)
        .build()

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
            applyCapsuleExtras(mediaSession, updated)
            onNotificationChangedCallback.onNotificationChanged(updated)
        }

        val mediaNotification = delegate.createNotification(
            mediaSession,
            customLayout,
            actionFactory,
            wrappedCallback
        )
        applyCapsuleExtras(mediaSession, mediaNotification)
        return mediaNotification
    }

    override fun handleCustomCommand(
        session: MediaSession,
        action: String,
        extras: Bundle
    ): Boolean = delegate.handleCustomCommand(session, action, extras)

    private fun applyCapsuleExtras(
        mediaSession: MediaSession,
        mediaNotification: MediaNotification
    ) {
        val player = mediaSession.player
        val item = player.currentMediaItem
        val meta = item?.mediaMetadata ?: player.mediaMetadata
        val hasTrack = item != null && player.playbackState != Player.STATE_IDLE
        val extras = mediaNotification.notification.extras
        val artworkBitmap: Bitmap? = if (extras != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(NotificationCompat.EXTRA_LARGE_ICON, Bitmap::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.getParcelable(NotificationCompat.EXTRA_LARGE_ICON)
            }
        } else {
            null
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
                contentIntent = contentIntentProvider() ?: mediaNotification.notification.contentIntent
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
