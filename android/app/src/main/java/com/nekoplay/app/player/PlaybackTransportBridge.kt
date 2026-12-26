package com.nekoplay.app.player

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Decoupled transport & stream-header bridge connecting [com.nekoplay.app.service.MusicPlaybackService]
 * (ForwardingPlayer + OkHttpDataSource) directly with [PlaybackController].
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
    var activeStreamUserAgent: String? = null

    @Volatile
    var activeStreamOrigin: String? = null
}
