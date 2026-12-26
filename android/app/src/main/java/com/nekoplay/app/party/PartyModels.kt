package com.nekoplay.app.party

import androidx.compose.runtime.Immutable
import java.net.URI
import java.security.SecureRandom
import kotlin.math.abs

@Immutable
data class PartyMember(
    val id: String,
    val name: String,
    val isHost: Boolean = false
)

@Immutable
data class PartyChatMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val timestampMs: Long,
    val isLocal: Boolean = false
)

sealed interface PartyConnectionStatus {
    data object Idle : PartyConnectionStatus
    data object Connecting : PartyConnectionStatus
    data object Connected : PartyConnectionStatus
    data class Reconnecting(val attempt: Int) : PartyConnectionStatus
    data class Error(val reason: String) : PartyConnectionStatus
}

@Immutable
data class PartyUiState(
    val status: PartyConnectionStatus = PartyConnectionStatus.Idle,
    val roomCode: String? = null,
    val inviteLink: String? = null,
    val selfId: String? = null,
    val hostId: String? = null,
    val isHost: Boolean = false,
    val guestControlsAllowed: Boolean = false,
    val guestQueueAllowed: Boolean = true,
    val members: List<PartyMember> = emptyList(),
    val maxParticipants: Int = PartyProtocol.MAX_PARTICIPANTS,
    val chatMessages: List<PartyChatMessage> = emptyList(),
    val chatSupported: Boolean = true,
    val syncedTrackTitle: String? = null,
    val lastSyncDriftMs: Long = 0L,
    val notice: String? = null,
    val errorMessage: String? = null
) {
    val isInParty: Boolean
        get() = roomCode != null && status != PartyConnectionStatus.Idle
}

/**
 * Pure, unit-testable protocol, validation, and security helpers for NekoPlay Listening Parties.
 * Compatible with the repository's Jam WebSocket relay (`server/src/lib.rs`).
 */
object PartyProtocol {
    const val DEFAULT_RELAY_URL = "wss://jam.aerimusic.app"
    const val CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val CODE_LEN = 6
    const val MAX_PARTICIPANTS = 8
    const val MAX_NAME_LEN = 32
    const val MAX_CHAT_LEN = 280
    const val MAX_CHAT_HISTORY = 60

    private val secureRandom = SecureRandom()

    fun generateRoomCode(): String {
        val sb = StringBuilder(CODE_LEN)
        repeat(CODE_LEN) {
            sb.append(CODE_ALPHABET[secureRandom.nextInt(CODE_ALPHABET.length)])
        }
        return sb.toString()
    }

    fun buildInviteLink(code: String): String = "https://nekoplay.app/party?c=$code"

    /**
     * Extracts and validates a 6-character party room code from either:
     * - Raw code (`ABC234`, `abc-234`, `JMAB-C234`)
     * - Share/deep link (`https://nekoplay.app/party?c=ABC234`, `nekoplay://party/ABC234`,
     *   `https://aerimusic.app/jam/?c=ABC234`)
     */
    fun normalizeRoomCodeOrLink(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        // Extract code from invite URL or custom URI if present
        val candidate = if (trimmed.contains("://") || trimmed.contains("?c=") || trimmed.contains("&c=")) {
            extractCodeFromLink(trimmed) ?: return null
        } else {
            trimmed
        }

        val cleaned = candidate
            .filter { !it.isWhitespace() && it != '-' }
            .uppercase()

        val key = if (cleaned.length == CODE_LEN + 2 && cleaned.startsWith("JM")) {
            cleaned.removePrefix("JM")
        } else {
            cleaned
        }

        return if (key.length == CODE_LEN && key.all { it in CODE_ALPHABET }) key else null
    }

    private fun extractCodeFromLink(link: String): String? {
        return runCatching {
            val uri = URI(link)
            val query = uri.rawQuery.orEmpty()
            val queryCode = query.split("&")
                .mapNotNull { pair ->
                    val parts = pair.split("=", limit = 2)
                    if (parts.size == 2 && (parts[0].equals("c", true) || parts[0].equals("code", true))) {
                        parts[1]
                    } else null
                }
                .firstOrNull()
            if (!queryCode.isNullOrBlank()) return@runCatching queryCode

            val pathSeg = uri.path.orEmpty()
                .trim('/')
                .split("/")
                .lastOrNull()
            pathSeg?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun sanitizeDisplayName(raw: String): String {
        val cleaned = raw
            .filterNot { it.isISOControl() }
            .trim()
            .take(MAX_NAME_LEN)
            .trimEnd()
        return cleaned.ifEmpty { "Neko Listener" }
    }

    fun sanitizeChatText(raw: String): String? {
        val collapsed = raw
            .map { if (it == '\n' || it == '\r' || it == '\t') ' ' else it }
            .filterNot { it.isISOControl() }
            .joinToString("")
            .trim()
            .take(MAX_CHAT_LEN)
            .trimEnd()
        return collapsed.takeIf { it.isNotEmpty() }
    }

    /**
     * Security validation for relay server URLs:
     * - Always allows `wss://` (TLS-encrypted WebSocket).
     * - Allows `ws://` ONLY for local/private development hosts (`localhost`, `127.0.0.1`,
     *   `10.x`, `192.168.x`, `172.16-31.x`).
     * - Rejects non-WebSocket schemes or plaintext public hosts.
     */
    fun validateRelayUrl(raw: String): String? {
        val clean = raw.trim().trimEnd('/')
        if (clean.isEmpty()) return DEFAULT_RELAY_URL
        val uri = runCatching { URI(clean) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        return when (scheme) {
            "wss" -> clean
            "ws" -> if (isLocalOrPrivateHost(host)) clean else null
            else -> null
        }
    }

    private fun isLocalOrPrivateHost(host: String): Boolean {
        if (host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2") return true
        if (host.startsWith("10.") || host.startsWith("192.168.")) return true
        if (host.startsWith("172.")) {
            val second = host.split(".").getOrNull(1)?.toIntOrNull() ?: return false
            if (second in 16..31) return true
        }
        return false
    }

    fun isValidYouTubeVideoId(id: String): Boolean =
        id.length == 11 && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }

    fun canAcceptParticipant(currentCount: Int, maxParticipants: Int = MAX_PARTICIPANTS): Boolean =
        currentCount < maxParticipants.coerceIn(2, MAX_PARTICIPANTS)
}

/**
 * Pure, unit-testable playback synchronization & drift compensation math for Listening Parties.
 */
object PartySyncMath {
    const val DRIFT_RESYNC_THRESHOLD_MS: Long = 1_800L
    const val MAX_BACKOFF_MS: Long = 15_000L

    /**
     * Estimates `serverClockMs - clientClockMs` using NTP midpoint formula.
     */
    fun computeClockOffsetMs(clientSendMs: Long, clientRecvMs: Long, serverMs: Long): Long {
        val midpoint = clientSendMs + (clientRecvMs - clientSendMs) / 2L
        return serverMs - midpoint
    }

    /**
     * Computes where the host playhead is right now on the local client's clock.
     */
    fun computeTargetPositionMs(
        reportedPosMs: Long,
        reportedServerTsMs: Long,
        isPlaying: Boolean,
        clockOffsetMs: Long,
        nowClientMs: Long,
        maxDurationMs: Long = 0L
    ): Long {
        val base = reportedPosMs.coerceAtLeast(0L)
        val estimatedServerNow = nowClientMs + clockOffsetMs
        val elapsed = if (isPlaying && reportedServerTsMs > 0L) {
            (estimatedServerNow - reportedServerTsMs).coerceIn(0L, 120_000L)
        } else {
            0L
        }
        val raw = base + elapsed
        return if (maxDurationMs > 1_000L) raw.coerceIn(0L, maxDurationMs - 500L) else raw
    }

    fun needsSeekCorrection(
        localPosMs: Long,
        targetPosMs: Long,
        thresholdMs: Long = DRIFT_RESYNC_THRESHOLD_MS
    ): Boolean = abs(localPosMs - targetPosMs) >= thresholdMs

    fun reconnectBackoffMs(attempt: Int): Long {
        val shift = (attempt - 1).coerceIn(0, 4)
        return (1_000L shl shift).coerceAtMost(MAX_BACKOFF_MS)
    }
}
