package com.nekoplay.app.party

import android.util.Log
import com.nekoplay.app.discord.DiscordPartyContext
import com.nekoplay.app.domain.ArtistLink
import com.nekoplay.app.domain.Track
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URLEncoder
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Native Android Listening Party coordinator built on the repository's Jam WebSocket relay
 * protocol (`server/src/lib.rs`) using the app's shared [OkHttpClient].
 *
 * Capabilities:
 * - Host creates a 6-character party room & invite link, capped at 8 participants total.
 * - Guests join via room code or invite link (`https://nekoplay.app/party?c=CODE` / `nekoplay://party/CODE`).
 * - NTP-style clock offset sync + drift correction keep playback aligned when joining,
 *   reconnecting, seeking, or falling behind (>1.8s drift).
 * - Compact validated room chat (up to 280 chars, sanitized, rate-guarded) with graceful fallback
 *   if connected to a legacy relay without chat support.
 * - Automatic exponential-backoff reconnect on transient disconnects; clean teardown on leave/end.
 */
@Singleton
class ListeningPartyManager @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val playbackController: PlaybackController,
    private val repository: NekoplayRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow(PartyUiState())
    val state: StateFlow<PartyUiState> = _state.asStateFlow()

    private val _discordPartyContext = MutableStateFlow<DiscordPartyContext?>(null)
    val discordPartyContext: StateFlow<DiscordPartyContext?> = _discordPartyContext.asStateFlow()

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var activeRelayUrl: String = PartyProtocol.DEFAULT_RELAY_URL

    @Volatile
    private var activeCode: String? = null

    @Volatile
    private var activeDisplayName: String = "Neko Listener"

    @Volatile
    private var activeCreateFlag: Boolean = false

    @Volatile
    private var intentionalClose: Boolean = false

    @Volatile
    private var clockOffsetMs: Long = 0L

    @Volatile
    private var lastChatSentAtMs: Long = 0L

    @Volatile
    private var applyingRemoteSync: Boolean = false

    @Volatile
    private var lastRemoteTrackId: String? = null

    @Volatile
    private var lastRemotePosMs: Long = 0L

    @Volatile
    private var lastRemoteServerTsMs: Long = 0L

    @Volatile
    private var lastRemotePlaying: Boolean = false

    @Volatile
    private var lastRemoteTrackMeta: Track? = null

    private var hostBroadcastJob: Job? = null
    private var hostTickJob: Job? = null
    private var keepaliveJob: Job? = null
    private var reconnectJob: Job? = null

    fun createParty(displayName: String, relayUrlInput: String = "") {
        val relay = PartyProtocol.validateRelayUrl(relayUrlInput)
        if (relay == null) {
            _state.update {
                it.copy(
                    status = PartyConnectionStatus.Error("Invalid relay URL (use wss:// or local ws://)"),
                    errorMessage = "Relay URL must use wss:// (or ws:// on localhost/LAN)."
                )
            }
            return
        }
        val code = PartyProtocol.generateRoomCode()
        connectInternal(
            code = code,
            displayName = PartyProtocol.sanitizeDisplayName(displayName),
            create = true,
            relayUrl = relay,
            attempt = 0
        )
    }

    fun joinParty(codeOrLink: String, displayName: String, relayUrlInput: String = "") {
        val code = PartyProtocol.normalizeRoomCodeOrLink(codeOrLink)
        if (code == null) {
            _state.update {
                it.copy(
                    errorMessage = "Enter a valid 6-character party code or invite link."
                )
            }
            return
        }
        val relay = PartyProtocol.validateRelayUrl(relayUrlInput)
        if (relay == null) {
            _state.update {
                it.copy(
                    errorMessage = "Relay URL must use wss:// (or ws:// on localhost/LAN)."
                )
            }
            return
        }
        connectInternal(
            code = code,
            displayName = PartyProtocol.sanitizeDisplayName(displayName),
            create = false,
            relayUrl = relay,
            attempt = 0
        )
    }

    fun sendChatMessage(rawText: String) {
        val clean = PartyProtocol.sanitizeChatText(rawText) ?: return
        val ws = webSocket
        if (ws == null || _state.value.status != PartyConnectionStatus.Connected) {
            _state.update { it.copy(notice = "Reconnect to send chat messages.") }
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastChatSentAtMs < MIN_CHAT_INTERVAL_MS) {
            _state.update { it.copy(notice = "Slow down — wait a moment before sending again.") }
            return
        }
        lastChatSentAtMs = now
        val payload = buildJsonObject {
            put("t", JsonPrimitive("chat"))
            put("text", JsonPrimitive(clean))
        }
        ws.send(payload.toString())
    }

    fun setGuestControls(allowControls: Boolean, allowQueue: Boolean = _state.value.guestQueueAllowed) {
        if (!_state.value.isHost) return
        val ws = webSocket ?: return
        val payload = buildJsonObject {
            put("t", JsonPrimitive("control"))
            put("on", JsonPrimitive(allowControls))
            put("queue", JsonPrimitive(allowQueue))
        }
        ws.send(payload.toString())
        _state.update { it.copy(guestControlsAllowed = allowControls, guestQueueAllowed = allowQueue) }
    }

    fun resyncNow() {
        val st = _state.value
        if (!st.isInParty || st.isHost) return
        val vid = lastRemoteTrackId ?: return
        scope.launch {
            applyGuestSync(
                vid = vid,
                reportedPosMs = lastRemotePosMs,
                reportedServerTsMs = lastRemoteServerTsMs,
                isPlaying = lastRemotePlaying,
                fallbackTrack = lastRemoteTrackMeta,
                forceSeek = true
            )
        }
    }

    fun dismissNotice() {
        _state.update { it.copy(notice = null, errorMessage = null) }
    }

    fun leaveParty() {
        intentionalClose = true
        runCatching { webSocket?.send("""{"t":"bye"}""") }
        teardownConnection(resetState = true)
    }

    fun endParty() {
        intentionalClose = true
        if (_state.value.isHost) {
            runCatching { webSocket?.send("""{"t":"end"}""") }
        } else {
            runCatching { webSocket?.send("""{"t":"bye"}""") }
        }
        teardownConnection(resetState = true)
    }

    private fun connectInternal(
        code: String,
        displayName: String,
        create: Boolean,
        relayUrl: String,
        attempt: Int
    ) {
        teardownConnection(resetState = false)
        intentionalClose = false
        activeCode = code
        activeDisplayName = displayName
        activeCreateFlag = create
        activeRelayUrl = relayUrl

        _state.update {
            it.copy(
                status = if (attempt == 0) PartyConnectionStatus.Connecting else PartyConnectionStatus.Reconnecting(attempt),
                roomCode = code,
                inviteLink = PartyProtocol.buildInviteLink(code),
                errorMessage = null,
                notice = if (attempt > 0) "Reconnecting to party $code…" else null
            )
        }

        val encodedName = runCatching { URLEncoder.encode(displayName, "UTF-8") }.getOrDefault("Guest")
        val createFlag = if (create && attempt == 0) "1" else "0"
        val wsUrl = "$relayUrl/jam/$code?create=$createFlag&name=$encodedName&v=1"

        val request = Request.Builder()
            .url(wsUrl)
            .header("User-Agent", "NekoPlay-Android/1.4")
            .build()

        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                sendClockPing(webSocket)
                startKeepaliveLoop(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text == "pong") return
                scope.launch {
                    runCatching { handleServerMessage(text) }
                        .onFailure { err -> Log.w(TAG, "Ignored malformed party frame: ${err.message}") }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                handleDisconnect(closeCode = code, reason = reason)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val msg = t.message ?: response?.message ?: "Connection lost"
                handleDisconnect(closeCode = response?.code ?: 0, reason = msg)
            }
        })
    }

    private suspend fun handleServerMessage(raw: String) {
        val obj = json.parseToJsonElement(raw).jsonObject
        val type = obj["t"]?.jsonPrimitive?.contentOrNull ?: return
        when (type) {
            "welcome" -> handleWelcome(obj)
            "members" -> handleMembers(obj)
            "control" -> {
                val on = obj["on"]?.jsonPrimitive?.booleanOrNull ?: false
                val queue = obj["queue"]?.jsonPrimitive?.booleanOrNull ?: true
                _state.update { it.copy(guestControlsAllowed = on, guestQueueAllowed = queue) }
            }
            "state" -> handleIncomingState(obj)
            "tick" -> handleIncomingTick(obj)
            "chat" -> handleIncomingChat(obj)
            "req" -> handleIncomingRequest(obj)
            "pong" -> {
                val clientSent = obj["c"]?.jsonPrimitive?.longOrNull ?: return
                val serverMs = obj["s"]?.jsonPrimitive?.longOrNull ?: return
                clockOffsetMs = PartySyncMath.computeClockOffsetMs(
                    clientSendMs = clientSent,
                    clientRecvMs = System.currentTimeMillis(),
                    serverMs = serverMs
                )
            }
            "ended" -> {
                intentionalClose = true
                teardownConnection(resetState = false)
                _state.value = PartyUiState(
                    status = PartyConnectionStatus.Idle,
                    notice = "The host ended the listening party."
                )
                _discordPartyContext.value = null
            }
            "error" -> {
                val code = obj["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val msg = obj["msg"]?.jsonPrimitive?.contentOrNull ?: "Party error ($code)"
                when (code) {
                    "not_found", "taken", "full" -> {
                        intentionalClose = true
                        teardownConnection(resetState = false)
                        val friendly = when (code) {
                            "not_found" -> "Party room not found — check the code or link."
                            "taken" -> "That room code is already in use — try creating again."
                            "full" -> "Party is full (${PartyProtocol.MAX_PARTICIPANTS}/${PartyProtocol.MAX_PARTICIPANTS} participants)."
                            else -> msg
                        }
                        _state.value = PartyUiState(
                            status = PartyConnectionStatus.Error(friendly),
                            errorMessage = friendly
                        )
                        _discordPartyContext.value = null
                    }
                    "bad" -> {
                        if (msg.contains("unknown message", ignoreCase = true)) {
                            _state.update {
                                it.copy(
                                    chatSupported = false,
                                    notice = "Connected relay doesn't support chat yet — playback sync stays active."
                                )
                            }
                        } else {
                            _state.update { it.copy(notice = msg) }
                        }
                    }
                    else -> _state.update { it.copy(notice = msg) }
                }
            }
        }
    }

    private suspend fun handleWelcome(obj: JsonObject) {
        val you = obj["you"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val host = obj["host"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val control = obj["control"]?.jsonPrimitive?.booleanOrNull ?: false
        val queueAllowed = obj["queue"]?.jsonPrimitive?.booleanOrNull ?: true
        val maxMem = (obj["max_members"]?.jsonPrimitive?.intOrNull ?: PartyProtocol.MAX_PARTICIPANTS)
            .coerceIn(2, PartyProtocol.MAX_PARTICIPANTS)
        val serverNow = obj["now"]?.jsonPrimitive?.longOrNull
        if (serverNow != null) {
            clockOffsetMs = serverNow - System.currentTimeMillis()
        }

        val members = parseMembers(obj["members"] as? JsonArray, host).take(maxMem)
        val history = parseChatHistory(obj["chat"] as? JsonArray, you)
        val isHost = you.isNotEmpty() && you == host

        _state.update {
            it.copy(
                status = PartyConnectionStatus.Connected,
                selfId = you,
                hostId = host,
                isHost = isHost,
                guestControlsAllowed = control,
                guestQueueAllowed = queueAllowed,
                members = members,
                maxParticipants = maxMem,
                chatMessages = if (history.isNotEmpty()) history else it.chatMessages,
                notice = if (isHost) "Party live — share code ${it.roomCode}!" else "Joined party ${it.roomCode}",
                errorMessage = null
            )
        }
        publishDiscordPartyContext()

        if (isHost) {
            startHostSyncLoops()
            broadcastCurrentHostState()
        } else {
            stopHostSyncLoops()
            val stateObj = obj["state"] as? JsonObject
            val tickObj = obj["tick"] as? JsonObject
            if (stateObj != null) {
                handleIncomingState(stateObj)
            }
            if (tickObj != null) {
                handleIncomingTick(tickObj)
            }
        }
    }

    private fun handleMembers(obj: JsonObject) {
        val host = obj["host"]?.jsonPrimitive?.contentOrNull ?: _state.value.hostId.orEmpty()
        val maxMem = _state.value.maxParticipants
        val members = parseMembers(obj["members"] as? JsonArray, host).take(maxMem)
        val wasHost = _state.value.isHost
        val nowHost = !_state.value.selfId.isNullOrBlank() && _state.value.selfId == host

        _state.update {
            it.copy(
                hostId = host,
                isHost = nowHost,
                members = members,
                notice = if (!wasHost && nowHost) "You are now the party host." else it.notice
            )
        }
        publishDiscordPartyContext()
        if (!wasHost && nowHost) {
            startHostSyncLoops()
            broadcastCurrentHostState()
        } else if (wasHost && !nowHost) {
            stopHostSyncLoops()
        }
    }

    private suspend fun handleIncomingState(obj: JsonObject) {
        if (_state.value.isHost) return
        val vid = obj["vid"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val pos = obj["pos"]?.jsonPrimitive?.longOrNull ?: 0L
        val playing = obj["playing"]?.jsonPrimitive?.booleanOrNull ?: false
        val ts = obj["ts"]?.jsonPrimitive?.longOrNull ?: 0L
        val queueTracks = parseQueueTracks(obj["queue"] as? JsonArray)
        val idx = obj["index"]?.jsonPrimitive?.intOrNull ?: 0
        val matchedTrack = queueTracks.getOrNull(idx)?.takeIf { it.id == vid }
            ?: queueTracks.firstOrNull { it.id == vid }

        if (vid.isBlank()) return
        applyGuestSync(
            vid = vid,
            reportedPosMs = pos,
            reportedServerTsMs = ts,
            isPlaying = playing,
            fallbackTrack = matchedTrack,
            forceSeek = false
        )
    }

    private suspend fun handleIncomingTick(obj: JsonObject) {
        if (_state.value.isHost) return
        val vid = obj["vid"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val pos = obj["pos"]?.jsonPrimitive?.longOrNull ?: 0L
        val playing = obj["playing"]?.jsonPrimitive?.booleanOrNull ?: false
        val ts = obj["ts"]?.jsonPrimitive?.longOrNull ?: 0L
        if (vid.isBlank()) return
        applyGuestSync(
            vid = vid,
            reportedPosMs = pos,
            reportedServerTsMs = ts,
            isPlaying = playing,
            fallbackTrack = lastRemoteTrackMeta?.takeIf { it.id == vid },
            forceSeek = false
        )
    }

    private suspend fun applyGuestSync(
        vid: String,
        reportedPosMs: Long,
        reportedServerTsMs: Long,
        isPlaying: Boolean,
        fallbackTrack: Track?,
        forceSeek: Boolean
    ) {
        lastRemoteTrackId = vid
        lastRemotePosMs = reportedPosMs
        lastRemoteServerTsMs = reportedServerTsMs
        lastRemotePlaying = isPlaying
        if (fallbackTrack != null) lastRemoteTrackMeta = fallbackTrack

        val current = playbackController.state.value
        val targetPos = PartySyncMath.computeTargetPositionMs(
            reportedPosMs = reportedPosMs,
            reportedServerTsMs = reportedServerTsMs,
            isPlaying = isPlaying,
            clockOffsetMs = clockOffsetMs,
            nowClientMs = System.currentTimeMillis(),
            maxDurationMs = current.durationMs.takeIf { current.currentTrack?.id == vid } ?: (fallbackTrack?.durationMs ?: 0L)
        )

        applyingRemoteSync = true
        try {
            if (current.currentTrack?.id != vid) {
                val resolvedTrack = fallbackTrack
                    ?: repository.resolveLink("https://music.youtube.com/watch?v=$vid").getOrNull()?.let { link ->
                        (link as? com.nekoplay.app.domain.ResolvedLink.Song)?.track
                    }
                    ?: Track(
                        id = vid,
                        title = "Party Track",
                        artistLine = "Synced with Host"
                    )
                lastRemoteTrackMeta = resolvedTrack
                _state.update { it.copy(syncedTrackTitle = resolvedTrack.title, lastSyncDriftMs = 0L) }
                playbackController.playTrack(resolvedTrack, listOf(resolvedTrack), 0)
                if (targetPos > 1_500L) {
                    delay(900L)
                    playbackController.seekTo(targetPos)
                }
                if (!isPlaying) {
                    delay(350L)
                    playbackController.pause()
                }
            } else {
                val drift = abs(current.positionMs - targetPos)
                _state.update {
                    it.copy(
                        syncedTrackTitle = current.currentTrack.title,
                        lastSyncDriftMs = drift
                    )
                }
                if (forceSeek || PartySyncMath.needsSeekCorrection(current.positionMs, targetPos)) {
                    playbackController.seekTo(targetPos)
                }
                if (isPlaying && !current.isPlaying) {
                    playbackController.resume()
                } else if (!isPlaying && current.isPlaying) {
                    playbackController.pause()
                }
            }
        } finally {
            applyingRemoteSync = false
        }
    }

    private fun handleIncomingChat(obj: JsonObject) {
        val text = obj["text"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return
        val senderId = obj["from"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val senderName = obj["name"]?.jsonPrimitive?.contentOrNull?.ifBlank { "Guest" } ?: "Guest"
        val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: UUID.randomUUID().toString()
        val ts = obj["ts"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis()
        val msg = PartyChatMessage(
            id = id,
            senderId = senderId,
            senderName = senderName,
            text = text,
            timestampMs = ts,
            isLocal = senderId == _state.value.selfId
        )
        _state.update { st ->
            if (st.chatMessages.any { it.id == msg.id }) return@update st
            st.copy(chatMessages = (st.chatMessages + msg).takeLast(PartyProtocol.MAX_CHAT_HISTORY))
        }
    }

    private fun handleIncomingRequest(obj: JsonObject) {
        if (!_state.value.isHost) return
        val cmd = obj["cmd"] as? JsonObject ?: return
        val kind = cmd["k"]?.jsonPrimitive?.contentOrNull ?: return
        val senderName = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Guest"
        when (kind) {
            "toggle" -> if (_state.value.guestControlsAllowed) playbackController.togglePlayPause()
            "skip" -> if (_state.value.guestControlsAllowed) playbackController.skipNext()
            "prev" -> if (_state.value.guestControlsAllowed) playbackController.skipPrevious()
            "seek" -> if (_state.value.guestControlsAllowed) {
                cmd["pos"]?.jsonPrimitive?.longOrNull?.let { playbackController.seekTo(it.coerceAtLeast(0L)) }
            }
            "add" -> if (_state.value.guestQueueAllowed) {
                (cmd["track"] as? JsonObject)?.let(::parseSingleTrack)?.let { track ->
                    playbackController.addToQueue(track)
                    _state.update { it.copy(notice = "$senderName added ${track.title}") }
                }
            }
        }
    }

    private fun startHostSyncLoops() {
        stopHostSyncLoops()
        hostBroadcastJob = scope.launch {
            var lastVid: String? = null
            var lastPlaying: Boolean? = null
            var lastPos = 0L
            var lastTime = 0L
            playbackController.state.collectLatest { pb ->
                if (!_state.value.isHost || applyingRemoteSync) return@collectLatest
                val track = pb.currentTrack ?: return@collectLatest
                val now = System.currentTimeMillis()
                val expected = if (lastPlaying == true && lastTime > 0L) lastPos + (now - lastTime) else lastPos
                val seeked = abs(pb.positionMs - expected) > 2_000L
                val changed = track.id != lastVid || pb.isPlaying != lastPlaying || seeked
                lastVid = track.id
                lastPlaying = pb.isPlaying
                lastPos = pb.positionMs
                lastTime = now
                if (changed) {
                    broadcastCurrentHostState()
                }
            }
        }

        hostTickJob = scope.launch {
            while (isActive) {
                delay(HOST_TICK_INTERVAL_MS)
                if (!_state.value.isHost) break
                val pb = playbackController.state.value
                val track = pb.currentTrack ?: continue
                if (PartyProtocol.isValidYouTubeVideoId(track.id)) {
                    val tick = buildJsonObject {
                        put("t", JsonPrimitive("tick"))
                        put("vid", JsonPrimitive(track.id))
                        put("pos", JsonPrimitive(pb.positionMs.coerceAtLeast(0L)))
                        put("playing", JsonPrimitive(pb.isPlaying))
                    }
                    webSocket?.send(tick.toString())
                }
            }
        }
    }

    private fun broadcastCurrentHostState() {
        val ws = webSocket ?: return
        if (!_state.value.isHost) return
        val pb = playbackController.state.value
        val track = pb.currentTrack ?: return
        if (!PartyProtocol.isValidYouTubeVideoId(track.id)) return

        val validQueue = pb.queue.filter { PartyProtocol.isValidYouTubeVideoId(it.id) }.take(40)
        val queueToSend = if (validQueue.any { it.id == track.id }) validQueue else listOf(track) + validQueue
        val idx = queueToSend.indexOfFirst { it.id == track.id }.coerceAtLeast(0)

        val stateJson = buildJsonObject {
            put("t", JsonPrimitive("state"))
            put("vid", JsonPrimitive(track.id))
            put("pos", JsonPrimitive(pb.positionMs.coerceAtLeast(0L)))
            put("playing", JsonPrimitive(pb.isPlaying))
            put("index", JsonPrimitive(idx))
            put("by", buildJsonObject {})
            put(
                "queue",
                buildJsonArray {
                    queueToSend.forEach { t ->
                        add(
                            buildJsonObject {
                                put("id", JsonPrimitive(t.id))
                                put("title", JsonPrimitive(t.title))
                                put(
                                    "artists",
                                    buildJsonArray {
                                        if (t.artists.isNotEmpty()) {
                                            t.artists.forEach { a ->
                                                add(buildJsonObject { put("name", JsonPrimitive(a.name)) })
                                            }
                                        } else {
                                            add(buildJsonObject { put("name", JsonPrimitive(t.artistLine)) })
                                        }
                                    }
                                )
                                t.durationSecs?.let { put("duration", JsonPrimitive(it)) }
                                t.thumbnailUrl?.takeIf { it.startsWith("https://") }?.let { thumb ->
                                    put(
                                        "thumbs",
                                        buildJsonArray {
                                            add(buildJsonObject { put("url", JsonPrimitive(thumb)) })
                                        }
                                    )
                                }
                            }
                        )
                    }
                }
            )
        }
        ws.send(stateJson.toString())
        _state.update { it.copy(syncedTrackTitle = track.title) }
    }

    private fun stopHostSyncLoops() {
        hostBroadcastJob?.cancel()
        hostBroadcastJob = null
        hostTickJob?.cancel()
        hostTickJob = null
    }

    private fun startKeepaliveLoop(ws: WebSocket) {
        keepaliveJob?.cancel()
        keepaliveJob = scope.launch {
            while (isActive) {
                delay(KEEPALIVE_INTERVAL_MS)
                if (webSocket !== ws) break
                ws.send("ping")
            }
        }
    }

    private fun sendClockPing(ws: WebSocket) {
        val payload = buildJsonObject {
            put("t", JsonPrimitive("ping"))
            put("c", JsonPrimitive(System.currentTimeMillis()))
        }
        ws.send(payload.toString())
    }

    private fun handleDisconnect(closeCode: Int, reason: String) {
        stopHostSyncLoops()
        keepaliveJob?.cancel()
        keepaliveJob = null
        webSocket = null

        val terminal = intentionalClose || closeCode in setOf(4000, 4004, 4009, 4029)
        if (terminal) {
            if (!intentionalClose) {
                _state.update {
                    it.copy(
                        status = PartyConnectionStatus.Error(reason.ifBlank { "Disconnected" }),
                        errorMessage = reason.ifBlank { "Disconnected from listening party" }
                    )
                }
            }
            publishDiscordPartyContext()
            return
        }

        val code = activeCode ?: return
        val nextAttempt = ((_state.value.status as? PartyConnectionStatus.Reconnecting)?.attempt ?: 0) + 1
        if (nextAttempt > MAX_RECONNECT_ATTEMPTS) {
            _state.update {
                it.copy(
                    status = PartyConnectionStatus.Error("Connection lost — tap Join to reconnect"),
                    errorMessage = "Could not reconnect after $MAX_RECONNECT_ATTEMPTS attempts ($reason)."
                )
            }
            publishDiscordPartyContext()
            return
        }

        val waitMs = PartySyncMath.reconnectBackoffMs(nextAttempt)
        _state.update {
            it.copy(
                status = PartyConnectionStatus.Reconnecting(nextAttempt),
                notice = "Connection interrupted — reconnecting in ${waitMs / 1000}s…"
            )
        }
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(waitMs)
            if (!intentionalClose && activeCode == code) {
                connectInternal(
                    code = code,
                    displayName = activeDisplayName,
                    create = false,
                    relayUrl = activeRelayUrl,
                    attempt = nextAttempt
                )
            }
        }
    }

    private fun teardownConnection(resetState: Boolean) {
        reconnectJob?.cancel()
        reconnectJob = null
        keepaliveJob?.cancel()
        keepaliveJob = null
        stopHostSyncLoops()
        runCatching { webSocket?.close(1000, "leave") }
        webSocket = null
        if (resetState) {
            activeCode = null
            lastRemoteTrackId = null
            lastRemoteTrackMeta = null
            _state.value = PartyUiState()
            _discordPartyContext.value = null
        }
    }

    private fun publishDiscordPartyContext() {
        val st = _state.value
        _discordPartyContext.value = if (st.status == PartyConnectionStatus.Connected && !st.roomCode.isNullOrBlank()) {
            DiscordPartyContext(
                roomCode = st.roomCode,
                memberCount = st.members.size.coerceAtLeast(1),
                maxMembers = st.maxParticipants
            )
        } else {
            null
        }
    }

    private fun parseMembers(arr: JsonArray?, hostId: String): List<PartyMember> {
        if (arr == null) return emptyList()
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val name = o["name"]?.jsonPrimitive?.contentOrNull?.ifBlank { "Guest" } ?: "Guest"
            PartyMember(id = id, name = name, isHost = id == hostId)
        }
    }

    private fun parseChatHistory(arr: JsonArray?, selfId: String): List<PartyChatMessage> {
        if (arr == null) return emptyList()
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val text = o["text"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val senderId = o["from"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val senderName = o["name"]?.jsonPrimitive?.contentOrNull?.ifBlank { "Guest" } ?: "Guest"
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: UUID.randomUUID().toString()
            val ts = o["ts"]?.jsonPrimitive?.longOrNull ?: 0L
            PartyChatMessage(id, senderId, senderName, text, ts, isLocal = senderId == selfId)
        }.takeLast(PartyProtocol.MAX_CHAT_HISTORY)
    }

    private fun parseQueueTracks(arr: JsonArray?): List<Track> {
        if (arr == null) return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.let(::parseSingleTrack) }
    }

    private fun parseSingleTrack(o: JsonObject): Track? {
        val id = o["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val title = o["title"]?.jsonPrimitive?.contentOrNull?.ifBlank { "Party Track" } ?: "Party Track"
        val artists = (o["artists"] as? JsonArray)?.mapNotNull { a ->
            (a as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.let { ArtistLink(it, null) }
        }.orEmpty()
        val artistLine = if (artists.isNotEmpty()) artists.joinToString(", ") { it.name } else "Synced with Host"
        val thumb = (o["thumbs"] as? JsonArray)?.lastOrNull()?.let { th ->
            (th as? JsonObject)?.get("url")?.jsonPrimitive?.contentOrNull
        }
        val duration = o["duration"]?.jsonPrimitive?.intOrNull
        return Track(
            id = id,
            title = title,
            artistLine = artistLine,
            artists = artists,
            durationSecs = duration,
            thumbnailUrl = thumb
        )
    }

    companion object {
        private const val TAG = "ListeningPartyManager"
        private const val HOST_TICK_INTERVAL_MS = 4_000L
        private const val KEEPALIVE_INTERVAL_MS = 25_000L
        private const val MIN_CHAT_INTERVAL_MS = 400L
        private const val MAX_RECONNECT_ATTEMPTS = 5
    }
}
