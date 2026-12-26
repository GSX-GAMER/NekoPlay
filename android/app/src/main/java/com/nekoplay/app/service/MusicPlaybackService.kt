package com.nekoplay.app.service

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.session.CacheBitmapLoader
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executors
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.nekoplay.app.MainActivity
import com.nekoplay.app.player.PlaybackTransportBridge
import com.nekoplay.app.player.RustDspAudioProcessor
import com.nekoplay.app.settings.SettingsDataStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

/**
 * Foreground Media3 [MediaSessionService] (v3.0 Optimized):
 * - Matches exact per-stream `User-Agent` and `Origin` from [PlaybackTransportBridge] on every
 *   progressive and HLS segment request to eliminate HTTP 403 Source Errors.
 * - Uses memory-capped [DefaultLoadControl] (4 MB target buffer, 1s playback start) for fast music
 *   startup with minimal Android RAM usage.
 * - Routes lock-screen, notification, Bluetooth, and headset controls via custom [ForwardingPlayer].
 */
@AndroidEntryPoint
class MusicPlaybackService : MediaSessionService() {

    @Inject
    lateinit var okHttpClient: OkHttpClient

    @Inject
    lateinit var settingsDataStore: SettingsDataStore

    @Inject
    lateinit var transportBridge: PlaybackTransportBridge

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var openAppPendingIntent: PendingIntent? = null

    @UnstableApi
    private var dspProcessor: RustDspAudioProcessor? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        OriginIslandHelper.ensureMediaNotificationChannel(this)

        val processor = RustDspAudioProcessor()
        dspProcessor = processor

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(processor))
                    .build()
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        // Synchronize exact User-Agent & Origin headers per resolved stream (works for both progressive & HLS segments).
        val httpFactory = OkHttpDataSource.Factory { request ->
            val targetUa = transportBridge.activeStreamUserAgent ?: DEFAULT_STREAM_UA
            val builder = request.newBuilder()
                .header("User-Agent", targetUa)
            val origin = transportBridge.activeStreamOrigin
            if (!origin.isNullOrBlank()) {
                builder.header("Origin", origin)
                builder.header("Referer", "$origin/")
            }
            okHttpClient.newCall(builder.build())
        }
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        // Tuned LoadControl: ~500ms ultra-snappy start + 8 MB RAM cap (handles 24-bit FLAC bursts & mid-song switches cleanly).
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 45_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_200
            )
            .setTargetBufferBytes(8 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
            .build()

        exoPlayer = player

        val sessionPlayer = object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(COMMAND_SEEK_TO_NEXT)
                    .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(COMMAND_SEEK_TO_PREVIOUS)
                    .add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .add(COMMAND_SEEK_BACK)
                    .add(COMMAND_SEEK_FORWARD)
                    .add(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean = when (command) {
                COMMAND_SEEK_TO_NEXT,
                COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                COMMAND_SEEK_TO_PREVIOUS,
                COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                COMMAND_SEEK_BACK,
                COMMAND_SEEK_FORWARD,
                COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> true
                else -> super.isCommandAvailable(command)
            }

            override fun hasNextMediaItem(): Boolean = true
            override fun hasPreviousMediaItem(): Boolean = true

            override fun seekToNext() {
                transportBridge.onSkipNext?.invoke() ?: super.seekToNext()
            }

            override fun seekToNextMediaItem() {
                transportBridge.onSkipNext?.invoke() ?: super.seekToNextMediaItem()
            }

            override fun seekToPrevious() {
                transportBridge.onSkipPrevious?.invoke() ?: super.seekToPrevious()
            }

            override fun seekToPreviousMediaItem() {
                transportBridge.onSkipPrevious?.invoke() ?: super.seekToPreviousMediaItem()
            }

            override fun seekBack() {
                transportBridge.onSeekBack?.invoke() ?: run {
                    val target = (currentPosition - SEEK_INCREMENT_MS).coerceAtLeast(0L)
                    seekTo(target)
                }
            }

            override fun seekForward() {
                transportBridge.onSeekForward?.invoke() ?: run {
                    val maxDur = duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                    val target = (currentPosition + SEEK_INCREMENT_MS).coerceAtMost(maxDur)
                    seekTo(target)
                }
            }
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        openAppPendingIntent = openAppIntent

        // Register custom MediaNotification.Provider for Vivo/iQOO Origin Island + OPPO/Realme/OnePlus Fluid Cloud & Live Alerts
        setMediaNotificationProvider(
            NekoMediaNotificationProvider(this, transportBridge) { openAppPendingIntent }
        )

        val bitmapLoader = CacheBitmapLoader(
            DataSourceBitmapLoader(
                MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor()),
                dataSourceFactory
            )
        )

        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(openAppIntent)
            .setBitmapLoader(bitmapLoader)
            .build()

        // Refresh notification & Origin Island cleanly whenever synchronized lyrics advance to a new line.
        transportBridge.onLiveLyricChanged = {
            serviceScope.launch {
                val session = mediaSession ?: return@launch
                val p = session.player
                if (p.currentMediaItem != null && p.playbackState != Player.STATE_IDLE) {
                    onUpdateNotification(session, true)
                }
            }
        }

        serviceScope.launch {
            settingsDataStore.settingsFlow.collectLatest { settings ->
                dspProcessor?.updateSettings(settings.dsp)
                exoPlayer?.skipSilenceEnabled = settings.skipSilence
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    /**
     * Keep the foreground MediaStyle notification & MediaSession active even while paused
     * whenever a track is loaded, so Vivo Origin Island, OPPO ColorOS Fluid Cloud, Realme UI
     * Live Alerts, and OnePlus OxygenOS Live Alerts do not dismiss the capsule on pause.
     */
    @OptIn(UnstableApi::class)
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        val player = session.player
        val keepAlive = startInForegroundRequired ||
            (player.currentMediaItem != null && player.playbackState != Player.STATE_IDLE)
        super.onUpdateNotification(session, keepAlive)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            OriginIslandHelper.resetLifecycle()
            stopSelf()
        }
    }

    @OptIn(UnstableApi::class)
    override fun onDestroy() {
        transportBridge.onLiveLyricChanged = null
        OriginIslandHelper.resetLifecycle()
        serviceScope.cancel()
        mediaSession?.run {
            exoPlayer?.release()
            release()
        }
        mediaSession = null
        exoPlayer = null
        dspProcessor = null
        super.onDestroy()
    }

    companion object {
        const val SEEK_INCREMENT_MS = 10_000L
        private const val DEFAULT_STREAM_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"
    }
}
