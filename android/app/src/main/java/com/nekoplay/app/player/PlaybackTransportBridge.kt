package com.nekoplay.app.player

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Decoupled transport, stream-header, and live-lyric bridge connecting
 * [com.nekoplay.app.service.MusicPlaybackService] (ForwardingPlayer + OkHttpDataSource +
 * NekoMediaNotificationProvider) directly with [PlaybackController] and
 * [com.nekoplay.app.service.LyricsSurfaceCoordinator].
 *
 * Also synchronizes the active stream's exact `User-Agent` and `Origin` so progressive and HLS
 * segment HTTP requests match the InnerTube client that issued the URL (preventing HTTP 403 source errors).
 */
@Singleton
class PlaybackTransportBridge @Inject constructor() {
    @Volatile
    var onSkipNext: (() -> Unit)? = null

    @Volatile
    var onSkipPrevious: (() -> Unit)? = null

    @Volatile
    var onSeekBack: (() -> Unit)? = null

    @Volatile
    var onSeekForward: (() -> Unit)? = null

    @Volatile
    var onLiveLyricChanged: (() -> Unit)? = null

    @Volatile
    var activeStreamUserAgent: String? = null

    @Volatile
    var activeStreamOrigin: String? = null

    @Volatile
    var activeLyricLine: String? = null

    @Volatile
    var activeLyricNextLine: String? = null

    @Volatile
    var activeLyricSeq: Long = 0L
}
