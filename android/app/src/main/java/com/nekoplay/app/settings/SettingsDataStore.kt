package com.nekoplay.app.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.compose.runtime.Immutable
import com.nekoplay.app.discord.DiscordSettings
import com.nekoplay.app.domain.DspSettings
import com.nekoplay.app.domain.NekoThemePreset
import com.nekoplay.app.domain.RefreshRateMode
import com.nekoplay.app.domain.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.nekoplayDataStore: DataStore<Preferences> by preferencesDataStore(name = "nekoplay_settings")

@Immutable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val nekoTheme: NekoThemePreset = NekoThemePreset.SAKURA_NEKO,
    val dynamicColor: Boolean = false,
    val showNekoCompanion: Boolean = true,
    val expressiveMotion: Boolean = true,
    val refreshRateMode: RefreshRateMode = RefreshRateMode.AUTO_MAX,
    val preferOpus: Boolean = true,
    val preferFlac: Boolean = true,
    val hiResFlac: Boolean = true,
    val monochromeInstanceUrl: String = "",
    val autoplayEnabled: Boolean = true,
    val volumeNormalization: Boolean = true,
    val skipSilence: Boolean = false,
    val sponsorBlockEnabled: Boolean = true,
    val showPodcasts: Boolean = false,
    val restrictedMode: Boolean = false,
    val listenBrainzEnabled: Boolean = false,
    val listenBrainzServerUrl: String = "",
    val recentSearches: List<String> = emptyList(),
    val partyDisplayName: String = "",
    val partyRelayUrl: String = "",
    val dsp: DspSettings = DspSettings(),
    val discord: DiscordSettings = DiscordSettings()
)

@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val NEKO_THEME = stringPreferencesKey("neko_theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val SHOW_NEKO_COMPANION = booleanPreferencesKey("show_neko_companion")
        val EXPRESSIVE_MOTION = booleanPreferencesKey("expressive_motion")
        val REFRESH_RATE_MODE = stringPreferencesKey("refresh_rate_mode")
        val PREFER_OPUS = booleanPreferencesKey("prefer_opus")
        val PREFER_FLAC = booleanPreferencesKey("prefer_flac")
        val HIRES_FLAC = booleanPreferencesKey("hires_flac")
        val MONOCHROME_INSTANCE_URL = stringPreferencesKey("monochrome_instance_url")
        val AUTOPLAY = booleanPreferencesKey("autoplay_enabled")
        val VOLUME_NORM = booleanPreferencesKey("volume_normalization")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val SPONSORBLOCK = booleanPreferencesKey("sponsorblock_enabled")
        val SHOW_PODCASTS = booleanPreferencesKey("show_podcasts")
        val RESTRICTED_MODE = booleanPreferencesKey("restricted_mode")
        val LB_ENABLED = booleanPreferencesKey("listenbrainz_enabled")
        val LB_SERVER = stringPreferencesKey("listenbrainz_server")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")

        // Rust DSP
        val EQ_ENABLED = booleanPreferencesKey("dsp_eq_enabled")
        val EQ_PRESET = stringPreferencesKey("dsp_eq_preset")
        val EQ_GAINS = stringPreferencesKey("dsp_eq_gains")
        val EQ_NO_CLIP = booleanPreferencesKey("dsp_eq_no_clip")
        val REVERB_AMOUNT = intPreferencesKey("dsp_reverb_amount")
        val REVERB_ROOM = stringPreferencesKey("dsp_reverb_room")
        val CROSSFEED = stringPreferencesKey("dsp_crossfeed")
        val MONO = booleanPreferencesKey("dsp_mono")
        val BALANCE = intPreferencesKey("dsp_balance")
        val LIMITER = booleanPreferencesKey("dsp_limiter")

        // Discord Activity Sync (opt-in)
        val DISCORD_ENABLED = booleanPreferencesKey("discord_enabled")
        val DISCORD_SHOW_TITLE = booleanPreferencesKey("discord_show_title")
        val DISCORD_SHOW_ARTIST = booleanPreferencesKey("discord_show_artist")
        val DISCORD_SHOW_ALBUM = booleanPreferencesKey("discord_show_album")
        val DISCORD_SHOW_PROGRESS = booleanPreferencesKey("discord_show_progress")
        val DISCORD_SHOW_WHEN_PAUSED = booleanPreferencesKey("discord_show_when_paused")
        val DISCORD_SHOW_AUDIO_FORMAT = booleanPreferencesKey("discord_show_audio_format")
        val DISCORD_SHOW_PARTY_STATUS = booleanPreferencesKey("discord_show_party_status")
        val DISCORD_CLEAR_ON_EXIT = booleanPreferencesKey("discord_clear_on_exit")
        val DISCORD_BRIDGE_URL = stringPreferencesKey("discord_bridge_url")

        // Listening Party preferences
        val PARTY_DISPLAY_NAME = stringPreferencesKey("party_display_name")
        val PARTY_RELAY_URL = stringPreferencesKey("party_relay_url")
    }

    val settingsFlow: Flow<AppSettings> = context.nekoplayDataStore.data.map { prefs ->
        val gains = prefs[Keys.EQ_GAINS]
            ?.split(",")
            ?.mapNotNull { it.toFloatOrNull() }
            ?.take(10)
            ?.let { list -> if (list.size == 10) list else List(10) { i -> list.getOrElse(i) { 0f } } }
            ?: List(10) { 0f }

        val recent = prefs[Keys.RECENT_SEARCHES]
            ?.split("\n")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?.take(12)
            ?: emptyList()

        AppSettings(
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name)
            }.getOrDefault(ThemeMode.DARK),
            nekoTheme = runCatching {
                NekoThemePreset.valueOf(prefs[Keys.NEKO_THEME] ?: NekoThemePreset.SAKURA_NEKO.name)
            }.getOrDefault(NekoThemePreset.SAKURA_NEKO),
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            showNekoCompanion = prefs[Keys.SHOW_NEKO_COMPANION] ?: true,
            expressiveMotion = prefs[Keys.EXPRESSIVE_MOTION] ?: true,
            refreshRateMode = runCatching {
                RefreshRateMode.valueOf(prefs[Keys.REFRESH_RATE_MODE] ?: RefreshRateMode.AUTO_MAX.name)
            }.getOrDefault(RefreshRateMode.AUTO_MAX),
            preferOpus = prefs[Keys.PREFER_OPUS] ?: true,
            preferFlac = prefs[Keys.PREFER_FLAC] ?: true,
            hiResFlac = prefs[Keys.HIRES_FLAC] ?: true,
            monochromeInstanceUrl = prefs[Keys.MONOCHROME_INSTANCE_URL] ?: "",
            autoplayEnabled = prefs[Keys.AUTOPLAY] ?: true,
            volumeNormalization = prefs[Keys.VOLUME_NORM] ?: true,
            skipSilence = prefs[Keys.SKIP_SILENCE] ?: false,
            sponsorBlockEnabled = prefs[Keys.SPONSORBLOCK] ?: true,
            showPodcasts = prefs[Keys.SHOW_PODCASTS] ?: false,
            restrictedMode = prefs[Keys.RESTRICTED_MODE] ?: false,
            listenBrainzEnabled = prefs[Keys.LB_ENABLED] ?: false,
            listenBrainzServerUrl = prefs[Keys.LB_SERVER] ?: "",
            recentSearches = recent,
            partyDisplayName = prefs[Keys.PARTY_DISPLAY_NAME] ?: "",
            partyRelayUrl = prefs[Keys.PARTY_RELAY_URL] ?: "",
            dsp = DspSettings(
                eqEnabled = prefs[Keys.EQ_ENABLED] ?: false,
                eqPresetName = prefs[Keys.EQ_PRESET] ?: "Flat",
                eqGainsDb = gains,
                eqNoClip = prefs[Keys.EQ_NO_CLIP] ?: true,
                reverbAmount = prefs[Keys.REVERB_AMOUNT] ?: 0,
                reverbRoom = prefs[Keys.REVERB_ROOM] ?: "room",
                crossfeed = prefs[Keys.CROSSFEED] ?: "off",
                mono = prefs[Keys.MONO] ?: false,
                balance = prefs[Keys.BALANCE] ?: 0,
                limiterEnabled = prefs[Keys.LIMITER] ?: true
            ),
            discord = DiscordSettings(
                enabled = prefs[Keys.DISCORD_ENABLED] ?: false,
                showSongTitle = prefs[Keys.DISCORD_SHOW_TITLE] ?: true,
                showArtist = prefs[Keys.DISCORD_SHOW_ARTIST] ?: true,
                showAlbum = prefs[Keys.DISCORD_SHOW_ALBUM] ?: true,
                showPlaybackProgress = prefs[Keys.DISCORD_SHOW_PROGRESS] ?: true,
                showWhenPaused = prefs[Keys.DISCORD_SHOW_WHEN_PAUSED] ?: true,
                showAudioFormat = prefs[Keys.DISCORD_SHOW_AUDIO_FORMAT] ?: true,
                showPartyStatus = prefs[Keys.DISCORD_SHOW_PARTY_STATUS] ?: true,
                clearOnExit = prefs[Keys.DISCORD_CLEAR_ON_EXIT] ?: true,
                companionBridgeUrl = prefs[Keys.DISCORD_BRIDGE_URL] ?: ""
            )
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.nekoplayDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setNekoTheme(preset: NekoThemePreset) {
        context.nekoplayDataStore.edit {
            it[Keys.NEKO_THEME] = preset.name
            it[Keys.THEME_MODE] = if (preset.isDark) ThemeMode.DARK.name else ThemeMode.LIGHT.name
        }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.nekoplayDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setShowNekoCompanion(enabled: Boolean) {
        context.nekoplayDataStore.edit { it[Keys.SHOW_NEKO_COMPANION] = enabled }
    }

    suspend fun setExpressiveMotion(enabled: Boolean) {
        context.nekoplayDataStore.edit { it[Keys.EXPRESSIVE_MOTION] = enabled }
    }

    suspend fun setRefreshRateMode(mode: RefreshRateMode) {
        context.nekoplayDataStore.edit { it[Keys.REFRESH_RATE_MODE] = mode.name }
    }

    suspend fun setPreferFlac(enabled: Boolean) {
        context.nekoplayDataStore.edit { it[Keys.PREFER_FLAC] = enabled }
    }

    suspend fun setHiResFlac(enabled: Boolean) {
        context.nekoplayDataStore.edit { it[Keys.HIRES_FLAC] = enabled }
    }

    suspend fun setMonochromeInstanceUrl(url: String) {
        context.nekoplayDataStore.edit { it[Keys.MONOCHROME_INSTANCE_URL] = url.trim() }
    }

    suspend fun setPreferOpus(enabled: Boolean) {
        context.nekoplayDataStore.edit { it[Keys.PREFER_OPUS] = enabled }
    }

    suspend fun setAutoplay(enabled: Boolean) {
        context.nekoplayDataStore.edit { it[Keys.AUTOPLAY] = enabled }
    }

    suspend fun setVolumeNormalization(enabled: Boolean) {
        context.nekoplayDataStore.edit { it[Keys.VOLUME_NORM] = enabled }
    }

    suspend fun setSkipSilence(enabled: Boolean) {
        context.nekoplayDataStore.edit { it[Keys.SKIP_SILENCE] = enabled }
    }

    suspend fun setSponsorBlock(enabled: Boolean) {
        context.nekoplayDataStore.edit { it[Keys.SPONSORBLOCK] = enabled }
    }

    suspend fun setShowPodcasts(enabled: Boolean) {
        context.nekoplayDataStore.edit { it[Keys.SHOW_PODCASTS] = enabled }
    }

    suspend fun setRestrictedMode(enabled: Boolean) {
        context.nekoplayDataStore.edit { it[Keys.RESTRICTED_MODE] = enabled }
    }

    suspend fun setListenBrainz(enabled: Boolean, serverUrl: String) {
        context.nekoplayDataStore.edit {
            it[Keys.LB_ENABLED] = enabled
            it[Keys.LB_SERVER] = serverUrl.trim()
        }
    }

    suspend fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        context.nekoplayDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_SEARCHES]
                ?.split("\n")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() && !it.equals(clean, ignoreCase = true) }
                ?: emptyList()
            val updated = (listOf(clean) + current).take(12)
            prefs[Keys.RECENT_SEARCHES] = updated.joinToString("\n")
        }
    }

    suspend fun removeRecentSearch(query: String) {
        context.nekoplayDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_SEARCHES]
                ?.split("\n")
                ?.filter { it.isNotBlank() && !it.equals(query, ignoreCase = true) }
                ?: emptyList()
            prefs[Keys.RECENT_SEARCHES] = current.joinToString("\n")
        }
    }

    suspend fun updateDsp(dsp: DspSettings) {
        context.nekoplayDataStore.edit {
            it[Keys.EQ_ENABLED] = dsp.eqEnabled
            it[Keys.EQ_PRESET] = dsp.eqPresetName
            it[Keys.EQ_GAINS] = dsp.eqGainsDb.joinToString(",")
            it[Keys.EQ_NO_CLIP] = dsp.eqNoClip
            it[Keys.REVERB_AMOUNT] = dsp.reverbAmount.coerceIn(0, 100)
            it[Keys.REVERB_ROOM] = dsp.reverbRoom
            it[Keys.CROSSFEED] = dsp.crossfeed
            it[Keys.MONO] = dsp.mono
            it[Keys.BALANCE] = dsp.balance.coerceIn(-100, 100)
            it[Keys.LIMITER] = dsp.limiterEnabled
        }
    }

    suspend fun updateDiscord(discord: DiscordSettings) {
        context.nekoplayDataStore.edit {
            it[Keys.DISCORD_ENABLED] = discord.enabled
            it[Keys.DISCORD_SHOW_TITLE] = discord.showSongTitle
            it[Keys.DISCORD_SHOW_ARTIST] = discord.showArtist
            it[Keys.DISCORD_SHOW_ALBUM] = discord.showAlbum
            it[Keys.DISCORD_SHOW_PROGRESS] = discord.showPlaybackProgress
            it[Keys.DISCORD_SHOW_WHEN_PAUSED] = discord.showWhenPaused
            it[Keys.DISCORD_SHOW_AUDIO_FORMAT] = discord.showAudioFormat
            it[Keys.DISCORD_SHOW_PARTY_STATUS] = discord.showPartyStatus
            it[Keys.DISCORD_CLEAR_ON_EXIT] = discord.clearOnExit
            it[Keys.DISCORD_BRIDGE_URL] = discord.companionBridgeUrl.trim()
        }
    }

    suspend fun updatePartyPreferences(displayName: String, relayUrl: String) {
        context.nekoplayDataStore.edit {
            it[Keys.PARTY_DISPLAY_NAME] = displayName.trim()
            it[Keys.PARTY_RELAY_URL] = relayUrl.trim()
        }
    }
}
