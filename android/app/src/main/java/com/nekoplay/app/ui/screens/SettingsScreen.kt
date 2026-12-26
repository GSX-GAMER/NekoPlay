package com.nekoplay.app.ui.screens

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import com.nekoplay.app.auth.MonochromeSessionHelper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.nekoplay.app.ui.theme.NekoMonoStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nekoplay.app.BuildConfig
import com.nekoplay.app.discord.DiscordConnectionStatus
import com.nekoplay.app.discord.DiscordPresenceManager
import com.nekoplay.app.discord.DiscordSettings
import com.nekoplay.app.domain.ChannelItem
import com.nekoplay.app.domain.DspSettings
import com.nekoplay.app.domain.EqPreset
import com.nekoplay.app.domain.MonochromeStatus
import com.nekoplay.app.domain.NekoThemePreset
import com.nekoplay.app.domain.RefreshRateMode
import com.nekoplay.app.party.ListeningPartyManager
import com.nekoplay.app.party.PartyProtocol
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.service.OriginIslandHelper
import com.nekoplay.app.settings.AppSettings
import com.nekoplay.app.settings.SettingsDataStore
import com.nekoplay.app.ui.components.NekoEmblem
import com.nekoplay.app.ui.theme.inspectDisplayRefreshInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsDataStore: SettingsDataStore,
    private val repository: NekoplayRepository,
    val playbackController: PlaybackController,
    val discordManager: DiscordPresenceManager,
    val listeningPartyManager: ListeningPartyManager
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsDataStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val account = repository.account
    val downloads = repository.downloads
    val discordStatus = discordManager.connectionStatus
    val lastDiscordPresence = discordManager.lastSyncedPresence
    val partyState = listeningPartyManager.state

    val eqPresets: List<EqPreset> = repository.getEqPresets()
    val eqBandsHz: List<Float> = repository.getEqBandsHz()

    private val _channels = MutableStateFlow<List<ChannelItem>>(emptyList())
    val channels: StateFlow<List<ChannelItem>> = _channels.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    private val _hasLbToken = MutableStateFlow(repository.hasListenBrainzToken())
    val hasLbToken: StateFlow<Boolean> = _hasLbToken.asStateFlow()

    private val _monochromeStatus = MutableStateFlow<MonochromeStatus?>(null)
    val monochromeStatus: StateFlow<MonochromeStatus?> = _monochromeStatus.asStateFlow()

    private val _testingMonochrome = MutableStateFlow(false)
    val testingMonochrome: StateFlow<Boolean> = _testingMonochrome.asStateFlow()

    fun setNekoTheme(preset: NekoThemePreset) = viewModelScope.launch {
        settingsDataStore.setNekoTheme(preset)
    }

    fun setDynamicColor(on: Boolean) = viewModelScope.launch { settingsDataStore.setDynamicColor(on) }
    fun setShowNekoCompanion(on: Boolean) = viewModelScope.launch { settingsDataStore.setShowNekoCompanion(on) }
    fun setExpressiveMotion(on: Boolean) = viewModelScope.launch { settingsDataStore.setExpressiveMotion(on) }
    fun setRefreshRateMode(mode: RefreshRateMode) = viewModelScope.launch { settingsDataStore.setRefreshRateMode(mode) }
    fun setPreferOpus(on: Boolean) = viewModelScope.launch { settingsDataStore.setPreferOpus(on) }
    fun setPreferFlac(on: Boolean) = viewModelScope.launch { settingsDataStore.setPreferFlac(on) }
    fun setHiResFlac(on: Boolean) = viewModelScope.launch { settingsDataStore.setHiResFlac(on) }
    fun setMonochromeInstanceUrl(url: String) = viewModelScope.launch {
        settingsDataStore.setMonochromeInstanceUrl(url)
        _statusToast.value = if (url.isBlank()) {
            "Using automatic lossless FLAC servers"
        } else {
            "Saved custom lossless FLAC server"
        }
    }

    fun testMonochromeMirrors(customUrl: String) = viewModelScope.launch {
        _testingMonochrome.value = true
        val result = repository.testMonochromeSource(customUrl)
        _monochromeStatus.value = result
        _testingMonochrome.value = false
    }
    fun setAutoplay(on: Boolean) = viewModelScope.launch { settingsDataStore.setAutoplay(on) }
    fun setVolumeNormalization(on: Boolean) = viewModelScope.launch { settingsDataStore.setVolumeNormalization(on) }
    fun setSkipSilence(on: Boolean) = viewModelScope.launch { settingsDataStore.setSkipSilence(on) }
    fun setSponsorBlock(on: Boolean) = viewModelScope.launch { settingsDataStore.setSponsorBlock(on) }

    fun setShowPodcasts(on: Boolean) = viewModelScope.launch {
        settingsDataStore.setShowPodcasts(on)
        repository.applyBackendSettings(on, settings.value.restrictedMode)
    }

    fun setRestrictedMode(on: Boolean) = viewModelScope.launch {
        settingsDataStore.setRestrictedMode(on)
        repository.applyBackendSettings(settings.value.showPodcasts, on)
    }

    fun updateListenBrainz(enabled: Boolean, serverUrl: String, newToken: String?) = viewModelScope.launch {
        if (newToken != null) {
            repository.saveListenBrainzToken(newToken)
            _hasLbToken.value = repository.hasListenBrainzToken()
        }
        settingsDataStore.setListenBrainz(enabled, serverUrl)
        _statusToast.value = if (enabled) "ListenBrainz scrobbling saved" else "ListenBrainz scrobbling disabled"
    }

    fun clearListenBrainzToken() = viewModelScope.launch {
        repository.saveListenBrainzToken("")
        _hasLbToken.value = false
        settingsDataStore.setListenBrainz(false, settings.value.listenBrainzServerUrl)
        _statusToast.value = "ListenBrainz token cleared"
    }

    fun updateDsp(dsp: DspSettings) = viewModelScope.launch {
        settingsDataStore.updateDsp(dsp)
    }

    fun updateDiscord(discord: DiscordSettings) = viewModelScope.launch {
        settingsDataStore.updateDiscord(discord)
        if (discord.enabled) {
            discordManager.connect(discord)
        } else {
            discordManager.disconnect()
        }
    }

    fun testDiscordBridge(discord: DiscordSettings) = viewModelScope.launch {
        settingsDataStore.updateDiscord(discord)
        val result = discordManager.testConnection(discord)
        _statusToast.value = result.fold(
            onSuccess = { it },
            onFailure = { "Discord bridge check failed: ${it.message ?: "unreachable"}" }
        )
    }

    fun loadChannels() = viewModelScope.launch {
        repository.getChannels().onSuccess { _channels.value = it }
    }

    fun switchChannel(pageId: String?) = viewModelScope.launch {
        repository.switchChannel(pageId)
            .onSuccess {
                _statusToast.value = "Switched YouTube channel"
                loadChannels()
            }
            .onFailure { _statusToast.value = it.message ?: "Failed to switch channel" }
    }

    fun signOut() = viewModelScope.launch {
        repository.signOut()
        _channels.value = emptyList()
        _statusToast.value = "Signed out of YouTube Music"
    }

    fun clearCache() = viewModelScope.launch {
        val freed = repository.clearCache()
        val mb = freed / (1024.0 * 1024.0)
        _statusToast.value = "Cleared %.1f MB of cache".format(mb)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenSignIn: () -> Unit,
    onOpenConnectedServices: () -> Unit,
    onOpenMonochromeVerify: () -> Unit = {},
    onOpenListeningParty: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsState()
    val account by viewModel.account.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val channels by viewModel.channels.collectAsState()
    val discordStatus by viewModel.discordStatus.collectAsState()
    val lastDiscordPresence by viewModel.lastDiscordPresence.collectAsState()
    val partyState by viewModel.partyState.collectAsState()
    val statusToast by viewModel.statusToast.collectAsState()
    val hasLbToken by viewModel.hasLbToken.collectAsState()
    val monochromeStatus by viewModel.monochromeStatus.collectAsState()
    val testingMonochrome by viewModel.testingMonochrome.collectAsState()
    val context = LocalContext.current
    val displayInfo = remember(context, settings.refreshRateMode) {
        (context as? Activity)?.let { inspectDisplayRefreshInfo(it) }
    }
    var customMonoUrl by remember(settings.monochromeInstanceUrl) {
        mutableStateOf(settings.monochromeInstanceUrl)
    }

    var showLicenseDialog by remember { mutableStateOf(false) }
    var bridgeUrlInput by remember(settings.discord.companionBridgeUrl) {
        mutableStateOf(settings.discord.companionBridgeUrl)
    }
    var lbTokenInput by remember { mutableStateOf("") }
    var lbServerInput by remember(settings.listenBrainzServerUrl) {
        mutableStateOf(settings.listenBrainzServerUrl)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NekoEmblem(size = 32.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Settings", style = MaterialTheme.typography.headlineMedium)
                }
            }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 130.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (statusToast != null) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Text(
                            text = statusToast!!,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            // ---- Account & Connected Music Services ----
            item(key = "account") {
                SettingsCard("Accounts & Connected Services") {
                    if (account.signedIn) {
                        Text(
                            text = "YouTube Music: ${account.name ?: "Signed in"}",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Session cookies are encrypted with Android Keystore (AES-256-GCM).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { viewModel.loadChannels() }) {
                                Text("Switch channel")
                            }
                            Button(onClick = { viewModel.signOut() }) {
                                Text("Sign out")
                            }
                        }
                        if (channels.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            channels.forEach { ch ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(ch.name, style = MaterialTheme.typography.bodyMedium)
                                    FilterChip(
                                        selected = ch.selected,
                                        onClick = { viewModel.switchChannel(ch.pageId) },
                                        label = { Text(if (ch.selected) "Active" else "Use") }
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Connect Google (YouTube Music), Spotify, Amazon Music, Deezer, or Apple Music to load your playlists and sync your library.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onOpenSignIn) { Text("Google Sign-In") }
                            OutlinedButton(onClick = onOpenConnectedServices) { Text("All Services") }
                        }
                    }
                    if (account.signedIn) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = onOpenConnectedServices, modifier = Modifier.fillMaxWidth()) {
                            Text("Manage Spotify, Amazon Music, Deezer & Apple Music")
                        }
                    }
                }
            }

            // ---- Neko Themes & Appearance (Redesigned 2x2 Theme Grid) ----
            item(key = "appearance") {
                SettingsCard("Neko Themes & Appearance") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        NekoThemePreset.entries.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { preset ->
                                    val selected = settings.nekoTheme == preset && !settings.dynamicColor
                                    val (bg, dots) = when (preset) {
                                        NekoThemePreset.SAKURA_NEKO -> Color(0xFF16111D) to listOf(Color(0xFFFF6FA5), Color(0xFFC7A6FF), Color(0xFF6EE7C8))
                                        NekoThemePreset.CALICO_CREAM -> Color(0xFFFFF8F4) to listOf(Color(0xFFD9467A), Color(0xFFC2783C), Color(0xFF2A9D8F))
                                        NekoThemePreset.MIDNIGHT_CAT -> Color(0xFF060509) to listOf(Color(0xFFFF4E6B), Color(0xFFA78BFA), Color(0xFF4FD1C5))
                                        NekoThemePreset.MATCHA_MOCHI -> Color(0xFF0E1511) to listOf(Color(0xFF7EE09B), Color(0xFFF5D59C), Color(0xFFFF8FAB))
                                    }
                                    val accent = dots.first()
                                    val modeText = if (preset.isDark) "Dark" else "Light"
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(bg)
                                            .border(
                                                width = if (selected) 2.dp else 1.dp,
                                                color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant,
                                                shape = RoundedCornerShape(16.dp)
                                            )
                                            .clickable {
                                                viewModel.setDynamicColor(false)
                                                viewModel.setNekoTheme(preset)
                                            }
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            dots.forEach { c ->
                                                Box(Modifier.size(14.dp).clip(CircleShape).background(c))
                                            }
                                        }
                                        Text(
                                            text = preset.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (preset.isDark) Color(0xFFF2EBF8) else Color(0xFF2B1E1A),
                                            maxLines = 1
                                        )
                                        Text(
                                            text = if (selected) "Active • $modeText" else modeText,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) accent else if (preset.isDark) Color(0xFFC8BDD6) else Color(0xFF63504B),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    ToggleRow(
                        title = "Interactive 3D Neko Companion",
                        subtitle = "Floating draggable anime Neko buddy that reacts to touch & music",
                        checked = settings.showNekoCompanion,
                        onCheckedChange = viewModel::setShowNekoCompanion
                    )
                    ToggleRow(
                        title = "Material 3 Expressive Motion",
                        subtitle = "Spring physics, morphing Play/Pause squircle, and fluid transitions",
                        checked = settings.expressiveMotion,
                        onCheckedChange = viewModel::setExpressiveMotion
                    )
                    ToggleRow(
                        title = "Material You dynamic colors",
                        subtitle = "Override Neko palette with Android 12+ wallpaper colors",
                        checked = settings.dynamicColor,
                        onCheckedChange = viewModel::setDynamicColor
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = buildString {
                            append("Display Refresh Rate")
                            if (displayInfo != null) {
                                append(" · Active ${displayInfo.activeHz.roundToInt()} Hz")
                                if (displayInfo.supportedRatesHz.isNotEmpty()) {
                                    append(" (Max ${displayInfo.maxSupportedHz.roundToInt()} Hz)")
                                }
                            }
                        },
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RefreshRateMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.refreshRateMode == mode,
                                onClick = { viewModel.setRefreshRateMode(mode) },
                                label = { Text(mode.displayName, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }
            }

            // ---- Lossless FLAC Audio ----
            item(key = "monochrome_flac") {
                var flacSessionActive by remember { mutableStateOf(MonochromeSessionHelper.hasActiveSession(context)) }
                SettingsCard("Lossless FLAC Audio") {
                    Text(
                        text = "Streams 16-bit & 24-bit Hi-Res FLAC audio with automatic fallback to Opus/AAC.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (flacSessionActive) {
                            "Lossless FLAC Session: Active ✓"
                        } else {
                            "Lossless FLAC Session: Verification needed for full catalog FLAC"
                        },
                        style = NekoMonoStyle,
                        color = if (flacSessionActive) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onOpenMonochromeVerify) {
                            Text(if (flacSessionActive) "Re-verify FLAC" else "Enable Lossless FLAC")
                        }
                        if (flacSessionActive) {
                            OutlinedButton(onClick = {
                                MonochromeSessionHelper.clearSession(context)
                                flacSessionActive = false
                            }) {
                                Text("Clear")
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { viewModel.playbackController.playLiveFlacTestTrack() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Play Live FLAC Audio Test (16-bit / 44.1 kHz)")
                    }
                    Spacer(Modifier.height(8.dp))
                    ToggleRow(
                        title = "Prefer Lossless FLAC",
                        subtitle = "Play songs in 16/24-bit FLAC automatically; falls back to Opus/AAC if unavailable",
                        checked = settings.preferFlac,
                        onCheckedChange = viewModel::setPreferFlac
                    )
                    if (settings.preferFlac) {
                        ToggleRow(
                            title = "Hi-Res 24-bit FLAC (DASH)",
                            subtitle = "Request 24-bit / up to 192 kHz Hi-Res FLAC when available",
                            checked = settings.hiResFlac,
                            onCheckedChange = viewModel::setHiResFlac
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = customMonoUrl,
                            onValueChange = { customMonoUrl = it },
                            label = { Text("Custom Lossless Server URL (Optional)") },
                            placeholder = { Text("https://your-flac-server.example") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { viewModel.setMonochromeInstanceUrl(customMonoUrl) }) {
                                Text("Save Server")
                            }
                            OutlinedButton(
                                onClick = { viewModel.testMonochromeMirrors(customMonoUrl) },
                                enabled = !testingMonochrome
                            ) {
                                Text(if (testingMonochrome) "Testing…" else "Test Connection")
                            }
                        }
                        monochromeStatus?.let { st ->
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = st.summary,
                                style = NekoMonoStyle,
                                color = if (st.reachableCount > 0) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }

            // ---- Playback & Content ----
            item(key = "playback") {
                SettingsCard("Playback & Content") {
                    ToggleRow(
                        title = "Prefer Opus audio",
                        subtitle = "Highest quality Opus stream when available (falls back to AAC)",
                        checked = settings.preferOpus,
                        onCheckedChange = viewModel::setPreferOpus
                    )
                    ToggleRow(
                        title = "Autoplay Radio",
                        subtitle = "Automatically queue related songs when the queue ends",
                        checked = settings.autoplayEnabled,
                        onCheckedChange = viewModel::setAutoplay
                    )
                    ToggleRow(
                        title = "Volume normalization",
                        subtitle = "Match track loudness using YouTube's loudness metadata",
                        checked = settings.volumeNormalization,
                        onCheckedChange = viewModel::setVolumeNormalization
                    )
                    ToggleRow(
                        title = "Skip silence",
                        subtitle = "Automatically trim silent gaps in podcasts and tracks",
                        checked = settings.skipSilence,
                        onCheckedChange = viewModel::setSkipSilence
                    )
                    ToggleRow(
                        title = "SponsorBlock auto-skip",
                        subtitle = "Skip non-music intros, outros, and talking segments on music videos",
                        checked = settings.sponsorBlockEnabled,
                        onCheckedChange = viewModel::setSponsorBlock
                    )
                    ToggleRow(
                        title = "Show podcasts",
                        subtitle = "Include podcast shows and episodes on Home and Library",
                        checked = settings.showPodcasts,
                        onCheckedChange = viewModel::setShowPodcasts
                    )
                    ToggleRow(
                        title = "YouTube Restricted Mode",
                        subtitle = "Filter explicit and mature content in YouTube Music responses",
                        checked = settings.restrictedMode,
                        onCheckedChange = viewModel::setRestrictedMode
                    )
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Spacer(Modifier.height(8.dp))
                    val capsulePlatform = remember { OriginIslandHelper.detectPlatform() }
                    val isAllowlisted = remember(context.packageName) {
                        OriginIslandHelper.isAllowlistedCapsulePackage(context.packageName)
                    }
                    Text(
                        text = "OEM Live Media Capsule",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Detected: ${capsulePlatform.displayName} · Package: ${context.packageName}",
                        style = NekoMonoStyle,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Text(
                        text = if (isAllowlisted) {
                            "Allowlisted OEM capsule package active · Vivo OriginOS SuperX (`notification.superx.*`), Android 16 Promoted Ongoing, and ColorOS/Realme/OnePlus Live Alerts enabled."
                        } else {
                            "Persistent Media3 MediaStyle + Vivo OriginOS SuperX (`notification.superx.*`) & Android 16 Live Updates active. Note: Global Vivo/iQOO OriginOS & ColorOS ROMs may restrict third-party islands by package ID — install the `oemCapsuleTest` APK (`com.apple.android.music`) if Origin Island is filtered."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }
                        }
                    ) {
                        Text("Open Notification & Island Settings")
                    }
                }
            }

            // ---- Rust Audio DSP & Equalizer ----
            item(key = "audio_dsp") {
                val dsp = settings.dsp
                SettingsCard("Audio DSP & Equalizer (Rust Engine)") {
                    ToggleRow(
                        title = "10-Band Equalizer",
                        subtitle = "Powered by Aeri's native Rust RBJ biquad filter bank",
                        checked = dsp.eqEnabled,
                        onCheckedChange = { viewModel.updateDsp(dsp.copy(eqEnabled = it)) }
                    )

                    if (dsp.eqEnabled) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(viewModel.eqPresets) { preset ->
                                FilterChip(
                                    selected = dsp.eqPresetName == preset.name,
                                    onClick = {
                                        viewModel.updateDsp(
                                            dsp.copy(eqPresetName = preset.name, eqGainsDb = preset.gainsDb)
                                        )
                                    },
                                    label = { Text(preset.name) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        viewModel.eqBandsHz.forEachIndexed { idx, hz ->
                            val gain = dsp.eqGainsDb.getOrElse(idx) { 0f }
                            val label = if (hz >= 1000f) "${(hz / 1000f).roundToInt()} kHz" else "${hz.roundToInt()} Hz"
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(label, style = NekoMonoStyle, modifier = Modifier.fillMaxWidth(0.18f))
                                Slider(
                                    value = gain,
                                    onValueChange = { v ->
                                        val next = dsp.eqGainsDb.toMutableList()
                                        while (next.size < 10) next.add(0f)
                                        next[idx] = v
                                        viewModel.updateDsp(dsp.copy(eqPresetName = "Custom", eqGainsDb = next))
                                    },
                                    valueRange = -12f..12f,
                                    modifier = Modifier.weight(1f)
                                )
                                Text("%+.1f dB".format(gain), style = NekoMonoStyle)
                            }
                        }
                        ToggleRow(
                            title = "Auto-headroom (no-clip)",
                            subtitle = "Automatically attenuates pre-amp by highest boost",
                            checked = dsp.eqNoClip,
                            onCheckedChange = { viewModel.updateDsp(dsp.copy(eqNoClip = it)) }
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    Text("Reverb (${dsp.reverbAmount}%)", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = dsp.reverbAmount.toFloat(),
                        onValueChange = { viewModel.updateDsp(dsp.copy(reverbAmount = it.roundToInt())) },
                        valueRange = 0f..100f
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("room" to "Room", "hall" to "Hall", "big_hall" to "Big Hall").forEach { (key, label) ->
                            FilterChip(
                                selected = dsp.reverbRoom == key,
                                onClick = { viewModel.updateDsp(dsp.copy(reverbRoom = key)) },
                                label = { Text(label) }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text("Headphone Crossfeed", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("off" to "Off", "light" to "Light", "medium" to "Medium", "strong" to "Strong").forEach { (key, label) ->
                            FilterChip(
                                selected = dsp.crossfeed == key,
                                onClick = { viewModel.updateDsp(dsp.copy(crossfeed = key)) },
                                label = { Text(label) }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text("Stereo Balance (${dsp.balance})", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = dsp.balance.toFloat(),
                        onValueChange = { viewModel.updateDsp(dsp.copy(balance = it.roundToInt())) },
                        valueRange = -100f..100f
                    )

                    ToggleRow(
                        title = "Mono audio",
                        subtitle = "Mix left and right channels together",
                        checked = dsp.mono,
                        onCheckedChange = { viewModel.updateDsp(dsp.copy(mono = it)) }
                    )
                    ToggleRow(
                        title = "Peak Limiter (-1 dBFS)",
                        subtitle = "Prevents clipping when EQ or stereo boosts are enabled",
                        checked = dsp.limiterEnabled,
                        onCheckedChange = { viewModel.updateDsp(dsp.copy(limiterEnabled = it)) }
                    )
                }
            }

            // ---- ListenBrainz Scrobbling ----
            item(key = "listenbrainz") {
                SettingsCard("ListenBrainz Scrobbling") {
                    ToggleRow(
                        title = "Enable ListenBrainz scrobbling",
                        subtitle = "Submit now-playing and completed listens (encrypted user token in Android Keystore)",
                        checked = settings.listenBrainzEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.updateListenBrainz(enabled, lbServerInput, null)
                        }
                    )
                    OutlinedTextField(
                        value = lbTokenInput,
                        onValueChange = { lbTokenInput = it },
                        label = { Text(if (hasLbToken) "User Token (saved — enter to replace)" else "ListenBrainz User Token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = lbServerInput,
                        onValueChange = { lbServerInput = it },
                        label = { Text("Custom Server URL (optional)") },
                        placeholder = { Text("https://api.listenbrainz.org") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = {
                            viewModel.updateListenBrainz(
                                enabled = settings.listenBrainzEnabled || lbTokenInput.isNotBlank(),
                                serverUrl = lbServerInput,
                                newToken = lbTokenInput.takeIf { it.isNotBlank() }
                            )
                            lbTokenInput = ""
                        }) { Text("Save ListenBrainz") }
                        if (hasLbToken) {
                            OutlinedButton(onClick = { viewModel.clearListenBrainzToken() }) {
                                Text("Clear token")
                            }
                        }
                    }
                }
            }

            // ---- Listening Party (Up to 8 listeners + compact chat) ----
            item(key = "listening_party") {
                SettingsCard("Listening Party") {
                    Text(
                        text = if (partyState.isInParty) {
                            "Active party ${partyState.roomCode ?: ""} · ${partyState.members.size}/${PartyProtocol.MAX_PARTICIPANTS} listeners"
                        } else {
                            "Create or join a synchronized listening party with up to ${PartyProtocol.MAX_PARTICIPANTS} participants, invite links, and compact party chat."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (partyState.isInParty) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onOpenListeningParty,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (partyState.isInParty) "Open Active Party & Chat" else "Create or Join Listening Party")
                    }
                }
            }

            // ---- Discord Activity Sync (Opt-in) ----
            item(key = "discord") {
                val dc = settings.discord
                SettingsCard("Discord Activity Sync (Opt-In)") {
                    ToggleRow(
                        title = "Enable Discord Activity Sync",
                        subtitle = "Sync now-playing track, audio quality, progress, and party status when a companion bridge is available",
                        checked = dc.enabled,
                        onCheckedChange = { viewModel.updateDiscord(dc.copy(enabled = it)) }
                    )

                    val statusText = when (val st = discordStatus) {
                        DiscordConnectionStatus.Disabled -> "Status: Disabled (opt-in)"
                        DiscordConnectionStatus.UnsupportedNativeOnAndroid ->
                            "Status: Native Discord IPC is not exposed by Discord Android. Configure a local companion bridge URL below to forward activity to desktop Discord."
                        DiscordConnectionStatus.Connecting -> "Status: Connecting…"
                        is DiscordConnectionStatus.Connected -> "Status: Connected to ${st.endpoint}"
                        is DiscordConnectionStatus.Error -> "Status: Disconnected (${st.reason}) — music playback continues normally"
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (dc.enabled) {
                        lastDiscordPresence?.let { presence ->
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "ACTIVITY PREVIEW · ${presence.activityType.uppercase()}",
                                        style = NekoMonoStyle,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                    Text(
                                        text = presence.details ?: "Listening to music",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    if (!presence.state.isNullOrBlank()) {
                                        Text(
                                            text = presence.state,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!presence.largeImageText.isNullOrBlank()) {
                                        Text(
                                            text = presence.largeImageText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = bridgeUrlInput,
                            onValueChange = { bridgeUrlInput = it },
                            label = { Text("Companion RPC Bridge URL (optional)") },
                            placeholder = { Text("http://192.168.1.10:8942/presence") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                viewModel.updateDiscord(dc.copy(companionBridgeUrl = bridgeUrlInput.trim()))
                            }) {
                                Text("Save Bridge")
                            }
                            Button(onClick = {
                                viewModel.testDiscordBridge(dc.copy(companionBridgeUrl = bridgeUrlInput.trim()))
                            }) {
                                Text("Test Connection")
                            }
                        }
                        ToggleRow("Show song title", null, dc.showSongTitle) {
                            viewModel.updateDiscord(dc.copy(showSongTitle = it))
                        }
                        ToggleRow("Show artist", null, dc.showArtist) {
                            viewModel.updateDiscord(dc.copy(showArtist = it))
                        }
                        ToggleRow("Show album", null, dc.showAlbum) {
                            viewModel.updateDiscord(dc.copy(showAlbum = it))
                        }
                        ToggleRow("Show playback progress", null, dc.showPlaybackProgress) {
                            viewModel.updateDiscord(dc.copy(showPlaybackProgress = it))
                        }
                        ToggleRow("Show while paused", "Keep activity visible as Paused instead of clearing immediately", dc.showWhenPaused) {
                            viewModel.updateDiscord(dc.copy(showWhenPaused = it))
                        }
                        ToggleRow("Show audio format", "Display FLAC / Opus quality badge in Discord activity", dc.showAudioFormat) {
                            viewModel.updateDiscord(dc.copy(showAudioFormat = it))
                        }
                        ToggleRow("Show Listening Party status", "Include room size (N/8) when in a party", dc.showPartyStatus) {
                            viewModel.updateDiscord(dc.copy(showPartyStatus = it))
                        }
                        ToggleRow("Clear presence on exit", null, dc.clearOnExit) {
                            viewModel.updateDiscord(dc.copy(clearOnExit = it))
                        }
                    }

                    Text(
                        text = "Privacy: Nekoplay never asks for your Discord password or token, never uses unsafe private Gateway endpoints, and never sends your listening history.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }

            // ---- Downloads & Storage ----
            item(key = "storage") {
                SettingsCard("Downloads & Storage") {
                    Text(
                        text = "Downloaded tracks: ${downloads.size}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { viewModel.clearCache() }) {
                        Text("Clear lyrics & metadata cache")
                    }
                }
            }

            // ---- About & Attribution (GPL-3.0) ----
            item(key = "about") {
                val uriHandler = LocalUriHandler.current
                SettingsCard("About Nekoplay") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NekoEmblem(size = 32.dp)
                        Column {
                            Text("Nekoplay ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Created by ${BuildConfig.CREATOR_NAME}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Nekoplay Android port & Neko Edition created by ${BuildConfig.CREATOR_NAME} (${BuildConfig.CREATOR_GITHUB}).\n\n" +
                            "Built as an independent Android port and adaptation of the original open-source ytm-rs / Aeri project by grapedjuice (https://github.com/grapedjuice/ytm-rs).\n\n" +
                            "Original implementation and upstream contributions are credited to their respective authors. Nekoplay's Android-specific implementation and modifications are maintained separately.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Licensed under GNU General Public License v3.0 (GPL-3.0-only). Comes with ABSOLUTELY NO WARRANTY.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { runCatching { uriHandler.openUri(BuildConfig.CREATOR_GITHUB) } }) {
                            Text("GitHub · ${BuildConfig.CREATOR_NAME}")
                        }
                        OutlinedButton(onClick = { showLicenseDialog = true }) {
                            Text("Licenses")
                        }
                    }
                }
            }
        }
    }

    if (showLicenseDialog) {
        AlertDialog(
            onDismissRequest = { showLicenseDialog = false },
            title = { Text("Open-Source Credits & Licenses") },
            text = {
                Text(
                    "• Nekoplay Android Port by ${BuildConfig.CREATOR_NAME} (${BuildConfig.CREATOR_GITHUB}) — GNU GPL v3.0 only\n" +
                        "• ytm-rs / Aeri by grapedjuice — GNU GPL v3.0 only\n" +
                        "• yt-dlp/ejs solver (Unlicense) & QuickJS/rquickjs (MIT)\n" +
                        "• UniFFI (MPL-2.0) & JNA (Apache-2.0 / LGPL-2.1)\n" +
                        "• AndroidX Jetpack Compose, Material 3, Media3 ExoPlayer, Hilt (Apache-2.0)\n" +
                        "• Coil, OkHttp, Kotlin Coroutines & Serialization (Apache-2.0)\n" +
                        "• Tokio, Reqwest, Rustls, Serde, Fluent (MIT / Apache-2.0)\n" +
                        "• Community APIs: Better Lyrics, Unison, BiniLyrics, LRCLib, SponsorBlock, ListenBrainz",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicenseDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
