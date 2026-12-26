package com.nekoplay.app.discord

import android.util.Log
import com.nekoplay.app.domain.StreamSource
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
 * Android implementation of [DiscordPresenceManager] (Opt-In Discord Activity Sync).
 *
 * Architectural notes (see `docs/ANDROID_ARCHITECTURE.md` §6):
 * - Discord's official Android app does NOT expose a desktop-style local IPC socket
 *   (`discord-ipc-0`) to third-party apps due to Android sandboxing.
 * - Nekoplay never requests Discord passwords/tokens and never calls unsupported private
 *   Discord Gateway APIs.
 * - When enabled without a local companion RPC bridge URL, this manager honestly reports
 *   [DiscordConnectionStatus.UnsupportedNativeOnAndroid] while still keeping a live local
 *   activity preview ready for Settings.
 * - When the user opts in and configures a trusted companion RPC bridge URL, Nekoplay publishes
 *   sanitized, user-selected now-playing activity metadata with throttling, exponential backoff,
 *   and strict failure isolation so playback is never affected.
 */
@Singleton
class AndroidDiscordManager @Inject constructor(
    private val okHttpClient: OkHttpClient
) : DiscordPresenceManager {

    private val json = Json { encodeDefaults = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val _connectionStatus = MutableStateFlow<DiscordConnectionStatus>(DiscordConnectionStatus.Disabled)
    override val connectionStatus: StateFlow<DiscordConnectionStatus> = _connectionStatus.asStateFlow()

    private val _lastSyncedPresence = MutableStateFlow<DiscordPresence?>(null)
    override val lastSyncedPresence: StateFlow<DiscordPresence?> = _lastSyncedPresence.asStateFlow()

    @Volatile
    private var activeSettings: DiscordSettings = DiscordSettings()

    @Volatile
    private var lastTrack: Track? = null

    @Volatile
    private var lastPositionMs: Long = 0L

    @Volatile
    private var lastDurationMs: Long = 0L

    @Volatile
    private var lastStream: StreamSource? = null

    @Volatile
    private var lastParty: DiscordPartyContext? = null

    @Volatile
    private var lastSentAtMs: Long = 0L

    @Volatile
    private var backoffUntilMs: Long = 0L

    @Volatile
    private var consecutiveFailures: Int = 0

    override suspend fun connect(settings: DiscordSettings) {
        activeSettings = settings
        if (!settings.enabled) {
            _lastSyncedPresence.value = null
            _connectionStatus.value = DiscordConnectionStatus.Disabled
            return
        }
        val bridgeUrl = settings.companionBridgeUrl.trim()
        if (bridgeUrl.isEmpty()) {
            _connectionStatus.value = DiscordConnectionStatus.UnsupportedNativeOnAndroid
            return
        }
        if (DiscordActivityFormatter.validateBridgeUrl(bridgeUrl) == null) {
            _connectionStatus.value = DiscordConnectionStatus.Error("Bridge URL must start with http:// or https://")
            return
        }
        consecutiveFailures = 0
        backoffUntilMs = 0L
        _connectionStatus.value = DiscordConnectionStatus.Connecting
    }

    override suspend fun disconnect() {
        if (activeSettings.clearOnExit) {
            clearPresence()
        }
        activeSettings = activeSettings.copy(enabled = false)
        lastTrack = null
        _lastSyncedPresence.value = null
        _connectionStatus.value = DiscordConnectionStatus.Disabled
    }

    override suspend fun testConnection(settings: DiscordSettings): Result<String> {
        activeSettings = settings
        if (!settings.enabled) {
            _connectionStatus.value = DiscordConnectionStatus.Disabled
            return Result.failure(IllegalStateException("Discord Activity Sync is disabled"))
        }
        val bridgeUrl = settings.companionBridgeUrl.trim()
        if (bridgeUrl.isEmpty()) {
            _connectionStatus.value = DiscordConnectionStatus.UnsupportedNativeOnAndroid
            return Result.failure(
                IllegalStateException("Enter a local companion RPC bridge URL (Android Discord has no native local IPC socket)")
            )
        }
        if (DiscordActivityFormatter.validateBridgeUrl(bridgeUrl) == null) {
            val msg = "Bridge URL must start with http:// or https://"
            _connectionStatus.value = DiscordConnectionStatus.Error(msg)
            return Result.failure(IllegalArgumentException(msg))
        }

        _connectionStatus.value = DiscordConnectionStatus.Connecting
        val probePayload = _lastSyncedPresence.value ?: DiscordPresence(
            applicationName = "Nekoplay",
            details = "Connected to Nekoplay",
            state = "Ready to sync",
            isPlaying = false
        )
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(bridgeUrl)
                    .post(json.encodeToString(probePayload).toRequestBody(jsonMediaType))
                    .build()
                okHttpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Bridge returned HTTP ${resp.code}")
                    }
                }
                consecutiveFailures = 0
                backoffUntilMs = 0L
                lastSentAtMs = System.currentTimeMillis()
                _connectionStatus.value = DiscordConnectionStatus.Connected(bridgeUrl)
                "Connected to $bridgeUrl"
            }.onFailure { err ->
                val reason = err.message ?: "Companion bridge unreachable"
                _connectionStatus.value = DiscordConnectionStatus.Error(reason)
            }
        }
    }

    override suspend fun updatePresence(
        track: Track,
        positionMs: Long,
        isPlaying: Boolean,
        settings: DiscordSettings,
        durationMs: Long,
        stream: StreamSource?,
        party: DiscordPartyContext?,
        forceImmediate: Boolean
    ) {
        activeSettings = settings
        lastTrack = track
        lastPositionMs = positionMs
        lastDurationMs = durationMs
        lastStream = stream
        lastParty = party

        if (!settings.enabled) {
            _lastSyncedPresence.value = null
            _connectionStatus.value = DiscordConnectionStatus.Disabled
            return
        }

        if (!isPlaying && !settings.showWhenPaused) {
            _lastSyncedPresence.value = null
            clearPresence()
            return
        }

        val payload = DiscordActivityFormatter.buildPresence(
            track = track,
            positionMs = positionMs,
            durationMs = durationMs,
            isPlaying = isPlaying,
            settings = settings,
            stream = stream,
            party = party
        )
        _lastSyncedPresence.value = payload

        val bridgeUrl = settings.companionBridgeUrl.trim()
        if (bridgeUrl.isEmpty()) {
            _connectionStatus.value = DiscordConnectionStatus.UnsupportedNativeOnAndroid
            return
        }
        if (DiscordActivityFormatter.validateBridgeUrl(bridgeUrl) == null) {
            _connectionStatus.value = DiscordConnectionStatus.Error("Bridge URL must start with http:// or https://")
            return
        }

        val now = System.currentTimeMillis()
        if (!forceImmediate) {
            if (now < backoffUntilMs) return
            if (now - lastSentAtMs < MIN_UPDATE_INTERVAL_MS) return
        }

        postToBridge(bridgeUrl, json.encodeToString(payload))
    }

    override suspend fun updatePlaybackState(isPlaying: Boolean) {
        val track = lastTrack ?: return
        updatePresence(
            track = track,
            positionMs = lastPositionMs,
            isPlaying = isPlaying,
            settings = activeSettings,
            durationMs = lastDurationMs,
            stream = lastStream,
            party = lastParty,
            forceImmediate = true
        )
    }

    override suspend fun clearPresence() {
        _lastSyncedPresence.value = null
        val bridgeUrl = activeSettings.companionBridgeUrl.trim()
        if (DiscordActivityFormatter.validateBridgeUrl(bridgeUrl) == null) {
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
                backoffUntilMs = 0L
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
