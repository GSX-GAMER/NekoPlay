package com.nekoplay.app.discord

import android.util.Log
import com.nekoplay.app.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android implementation of [DiscordPresenceManager].
 *
 * Architectural notes (see `docs/ANDROID_ARCHITECTURE.md` §6):
 * - Discord's official Android app does NOT expose a desktop-style local IPC socket
 *   (`discord-ipc-0`) to third-party apps due to Android sandboxing.
 * - Nekoplay never requests Discord passwords/tokens and never calls unsupported private
 *   Discord Gateway APIs.
 * - When enabled without a local companion RPC bridge URL, this manager honestly reports
 *   [DiscordConnectionStatus.UnsupportedNativeOnAndroid].
 * - When the user opts in and configures a trusted local companion RPC bridge URL on their
 *   LAN (forwarding to desktop Discord IPC), Nekoplay publishes sanitized, user-selected
 *   currently playing metadata with throttling and safe failure isolation.
 */
@Singleton
class AndroidDiscordManager @Inject constructor(
    private val okHttpClient: OkHttpClient
) : DiscordPresenceManager {

    private val json = Json { encodeDefaults = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val _connectionStatus = MutableStateFlow<DiscordConnectionStatus>(DiscordConnectionStatus.Disabled)
    override val connectionStatus: StateFlow<DiscordConnectionStatus> = _connectionStatus.asStateFlow()

    @Volatile
    private var activeSettings: DiscordSettings = DiscordSettings()

    @Volatile
    private var lastTrack: Track? = null

    @Volatile
    private var lastPositionMs: Long = 0L

    @Volatile
    private var lastSentAtMs: Long = 0L

    @Volatile
    private var backoffUntilMs: Long = 0L

    @Volatile
    private var consecutiveFailures: Int = 0

    override suspend fun connect(settings: DiscordSettings) {
        activeSettings = settings
        if (!settings.enabled) {
            _connectionStatus.value = DiscordConnectionStatus.Disabled
            return
        }
        val bridgeUrl = settings.companionBridgeUrl.trim()
        if (bridgeUrl.isEmpty()) {
            _connectionStatus.value = DiscordConnectionStatus.UnsupportedNativeOnAndroid
            return
        }
        if (!bridgeUrl.startsWith("http://") && !bridgeUrl.startsWith("https://")) {
            _connectionStatus.value = DiscordConnectionStatus.Error("Bridge URL must start with http:// or https://")
            return
        }
        consecutiveFailures = 0
        backoffUntilMs = 0L
        _connectionStatus.value = DiscordConnectionStatus.Connected(bridgeUrl)
    }

    override suspend fun disconnect() {
        if (activeSettings.clearOnExit) {
            clearPresence()
        }
        activeSettings = activeSettings.copy(enabled = false)
        lastTrack = null
        _connectionStatus.value = DiscordConnectionStatus.Disabled
    }

    override suspend fun updatePresence(
        track: Track,
        positionMs: Long,
        isPlaying: Boolean,
        settings: DiscordSettings
    ) {
        activeSettings = settings
        lastTrack = track
        lastPositionMs = positionMs

        if (!settings.enabled) {
            _connectionStatus.value = DiscordConnectionStatus.Disabled
            return
        }
        val bridgeUrl = settings.companionBridgeUrl.trim()
        if (bridgeUrl.isEmpty()) {
            _connectionStatus.value = DiscordConnectionStatus.UnsupportedNativeOnAndroid
            return
        }

        val now = System.currentTimeMillis()
        if (now < backoffUntilMs) return
        if (now - lastSentAtMs < MIN_UPDATE_INTERVAL_MS) return

        val startTs = if (isPlaying && settings.showPlaybackProgress) now - positionMs else null
        val endTs = if (isPlaying && settings.showPlaybackProgress && track.durationMs > 0L) {
            startTs?.plus(track.durationMs)
        } else {
            null
        }

        val payload = DiscordPresence(
            applicationName = "Nekoplay",
            songTitle = if (settings.showSongTitle) track.title else null,
            artistName = if (settings.showArtist) track.artistLine else null,
            albumName = if (settings.showAlbum) track.albumName else null,
            artworkUrl = track.thumbnailUrl,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = track.durationMs,
            startTimestampMs = startTs,
            endTimestampMs = endTs
        )

        postToBridge(bridgeUrl, json.encodeToString(payload))
    }

    override suspend fun updatePlaybackState(isPlaying: Boolean) {
        val track = lastTrack ?: return
        updatePresence(track, lastPositionMs, isPlaying, activeSettings)
    }

    override suspend fun clearPresence() {
        val bridgeUrl = activeSettings.companionBridgeUrl.trim()
        if (bridgeUrl.isEmpty() || (!bridgeUrl.startsWith("http://") && !bridgeUrl.startsWith("https://"))) {
            return
        }
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(bridgeUrl)
                    .delete()
                    .build()
                okHttpClient.newCall(request).execute().close()
            }.onFailure { err ->
                Log.d(TAG, "Discord companion clear failed safely: ${err.message}")
            }
        }
    }

    private suspend fun postToBridge(url: String, bodyJson: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .post(bodyJson.toRequestBody(jsonMediaType))
                    .build()
                okHttpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Bridge returned HTTP ${resp.code}")
                    }
                }
                consecutiveFailures = 0
                lastSentAtMs = System.currentTimeMillis()
                _connectionStatus.value = DiscordConnectionStatus.Connected(url)
            }.onFailure { err ->
                consecutiveFailures = (consecutiveFailures + 1).coerceAtMost(5)
                val backoffMs = 5_000L shl (consecutiveFailures - 1)
                backoffUntilMs = System.currentTimeMillis() + backoffMs
                _connectionStatus.value = DiscordConnectionStatus.Error(
                    err.message ?: "Companion bridge unreachable"
                )
                Log.d(TAG, "Discord bridge update skipped (backoff ${backoffMs}ms): ${err.message}")
            }
        }
    }

    companion object {
        private const val TAG = "AndroidDiscordManager"
        private const val MIN_UPDATE_INTERVAL_MS = 2_000L
    }
}
