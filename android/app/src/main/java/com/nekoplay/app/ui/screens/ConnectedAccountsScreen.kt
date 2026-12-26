package com.nekoplay.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nekoplay.app.domain.ExternalPlaylistDetail
import com.nekoplay.app.domain.ExternalPlaylistSummary
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.ui.components.ArtworkImage
import com.nekoplay.app.ui.components.NekoEmblem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConnectedAccountsUiState(
    val busy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val selectedPlaylist: ExternalPlaylistDetail? = null,
    val matchingTracks: Boolean = false
)

@HiltViewModel
class ConnectedAccountsViewModel @Inject constructor(
    private val repository: NekoplayRepository,
    val playbackController: PlaybackController
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConnectedAccountsUiState())
    val uiState: StateFlow<ConnectedAccountsUiState> = _uiState.asStateFlow()

    val ytmAccount = repository.account
    val spotifyAccount = repository.spotifyAccount
    val deezerAccount = repository.deezerAccount

    init {
        viewModelScope.launch { repository.refreshExternalAccounts() }
    }

    fun setExtractedPlaylist(detail: ExternalPlaylistDetail) {
        _uiState.update {
            it.copy(
                selectedPlaylist = detail,
                statusMessage = "Loaded '${detail.name}' (${detail.tracks.size} tracks) from ${detail.service}",
                errorMessage = null
            )
        }
    }

    fun openSpotifyPlaylist(item: ExternalPlaylistSummary) {
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, errorMessage = null, statusMessage = "Loading '${item.name}'…") }
            repository.loadSpotifyPlaylist(item.id, item.isLiked)
                .onSuccess { detail ->
                    _uiState.update {
                        it.copy(
                            busy = false,
                            selectedPlaylist = detail,
                            statusMessage = "Loaded ${detail.tracks.size} tracks from Spotify"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(busy = false, errorMessage = err.message ?: "Failed to load Spotify playlist") }
                }
        }
    }

    fun connectDeezer(userIdOrUrl: String) {
        val clean = userIdOrUrl.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, errorMessage = null, statusMessage = "Connecting Deezer profile…") }
            repository.connectDeezerUser(clean)
                .onSuccess { acc ->
                    _uiState.update {
                        it.copy(
                            busy = false,
                            statusMessage = "Connected Deezer as ${acc.displayName} (${acc.playlists.size} playlists)"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(busy = false, errorMessage = err.message ?: "Failed to connect Deezer") }
                }
        }
    }

    fun openDeezerPlaylist(item: ExternalPlaylistSummary) {
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, errorMessage = null, statusMessage = "Loading '${item.name}'…") }
            repository.loadDeezerPlaylist(item.id)
                .onSuccess { detail ->
                    _uiState.update {
                        it.copy(
                            busy = false,
                            selectedPlaylist = detail,
                            statusMessage = "Loaded ${detail.tracks.size} tracks from Deezer"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(busy = false, errorMessage = err.message ?: "Failed to load Deezer playlist") }
                }
        }
    }

    fun fetchPlaylistByUrl(url: String) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, errorMessage = null, statusMessage = "Fetching playlist tracks…") }
            repository.fetchPublicPlaylistUrl(clean)
                .onSuccess { detail ->
                    _uiState.update {
                        it.copy(
                            busy = false,
                            selectedPlaylist = detail,
                            statusMessage = "Loaded '${detail.name}' (${detail.tracks.size} tracks)"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(busy = false, errorMessage = err.message ?: "Could not fetch playlist link") }
                }
        }
    }

    fun playSelectedPlaylist() {
        val detail = _uiState.value.selectedPlaylist ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    matchingTracks = true,
                    errorMessage = null,
                    statusMessage = "Matching ${detail.tracks.size.coerceAtMost(60)} tracks on YouTube Music…"
                )
            }
            repository.matchExternalTracks(detail.tracks)
                .onSuccess { tracks ->
                    if (tracks.isEmpty()) {
                        _uiState.update {
                            it.copy(matchingTracks = false, errorMessage = "No matching tracks found on YouTube Music")
                        }
                    } else {
                        playbackController.playTrack(tracks.first(), tracks, 0)
                        _uiState.update {
                            it.copy(
                                matchingTracks = false,
                                statusMessage = "Now playing ${tracks.size} matched tracks from '${detail.name}'!"
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(matchingTracks = false, errorMessage = err.message ?: "Track matching failed") }
                }
        }
    }

    fun saveSelectedPlaylistToYouTubeMusic() {
        val detail = _uiState.value.selectedPlaylist ?: return
        if (!ytmAccount.value.signedIn) {
            _uiState.update { it.copy(errorMessage = "Sign in to YouTube Music (Google) first to save playlists.") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    matchingTracks = true,
                    errorMessage = null,
                    statusMessage = "Matching tracks & creating '${detail.name}' on YouTube Music…"
                )
            }
            repository.matchExternalTracks(detail.tracks)
                .onSuccess { matched ->
                    if (matched.isEmpty()) {
                        _uiState.update { it.copy(matchingTracks = false, errorMessage = "No tracks matched to save") }
                        return@onSuccess
                    }
                    repository.createPlaylist(detail.name, matched.map { it.id })
                        .onSuccess {
                            _uiState.update {
                                it.copy(
                                    matchingTracks = false,
                                    statusMessage = "Saved '${detail.name}' (${matched.size} songs) to your YouTube Music library!"
                                )
                            }
                        }
                        .onFailure { err ->
                            _uiState.update { it.copy(matchingTracks = false, errorMessage = err.message ?: "Failed to create playlist") }
                        }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(matchingTracks = false, errorMessage = err.message ?: "Matching failed") }
                }
        }
    }

    fun clearSelectedPlaylist() {
        _uiState.update { it.copy(selectedPlaylist = null) }
    }

    fun disconnectSpotify() = viewModelScope.launch {
        repository.disconnectSpotify()
        _uiState.update { it.copy(statusMessage = "Disconnected Spotify account") }
    }

    fun disconnectDeezer() = viewModelScope.launch {
        repository.disconnectDeezer()
        _uiState.update { it.copy(statusMessage = "Disconnected Deezer profile") }
    }

    fun signOutGoogle() = viewModelScope.launch {
        repository.signOut()
        _uiState.update { it.copy(statusMessage = "Signed out of YouTube Music") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectedAccountsScreen(
    pendingAmazonPlaylist: ExternalPlaylistDetail?,
    onConsumeAmazonPlaylist: () -> Unit,
    onBack: () -> Unit,
    onOpenGoogleSignIn: () -> Unit,
    onOpenSpotifySignIn: () -> Unit,
    onOpenAmazonSignIn: () -> Unit,
    viewModel: ConnectedAccountsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val ytmAccount by viewModel.ytmAccount.collectAsState()
    val spotifyAccount by viewModel.spotifyAccount.collectAsState()
    val deezerAccount by viewModel.deezerAccount.collectAsState()

    var deezerInput by remember { mutableStateOf("") }
    var playlistUrlInput by remember { mutableStateOf("") }

    LaunchedEffect(pendingAmazonPlaylist) {
        if (pendingAmazonPlaylist != null) {
            viewModel.setExtractedPlaylist(pendingAmazonPlaylist)
            onConsumeAmazonPlaylist()
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            NekoEmblem(size = 28.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Connected Services", style = MaterialTheme.typography.titleLarge)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 130.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (uiState.busy || uiState.matchingTracks) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Text(uiState.statusMessage ?: "Working…", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            } else if (uiState.errorMessage != null) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Text(
                            text = uiState.errorMessage!!,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else if (uiState.statusMessage != null) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Text(
                            text = uiState.statusMessage!!,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            // ---- Active Fetched Playlist Preview ----
            uiState.selectedPlaylist?.let { detail ->
                item(key = "selected_playlist") {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ArtworkImage(url = detail.thumbnailUrl, contentDescription = detail.name, size = 56.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(detail.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${detail.owner} · ${detail.tracks.size} tracks",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                TextButton(onClick = { viewModel.clearSelectedPlaylist() }) { Text("Close") }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = !uiState.matchingTracks,
                                    onClick = { viewModel.playSelectedPlaylist() }
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Play All")
                                }
                                OutlinedButton(
                                    enabled = !uiState.matchingTracks,
                                    onClick = { viewModel.saveSelectedPlaylistToYouTubeMusic() }
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save to YTM")
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider()
                            Spacer(Modifier.height(8.dp))
                            detail.tracks.take(12).forEachIndexed { idx, t ->
                                Text(
                                    text = "${idx + 1}. ${t.title}${if (t.artist.isNotBlank()) " — ${t.artist}" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                            if (detail.tracks.size > 12) {
                                Text(
                                    text = "… and ${detail.tracks.size - 12} more tracks",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // ---- 1. YouTube Music (Google Account) ----
            item(key = "service_google") {
                ServiceCard(
                    title = "YouTube Music (Google)",
                    subtitle = if (ytmAccount.signedIn) {
                        "Connected as ${ytmAccount.name ?: "Google Account"} — full Library, Liked Songs, Uploads & Premium audio"
                    } else {
                        "Sign in with Google for your playlists, Liked Songs, uploads, and Premium audio quality."
                    },
                    connected = ytmAccount.signedIn
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (ytmAccount.signedIn) {
                            OutlinedButton(onClick = { viewModel.signOutGoogle() }) { Text("Sign out") }
                        } else {
                            Button(onClick = onOpenGoogleSignIn) { Text("Sign in with Google") }
                        }
                    }
                }
            }

            // ---- 2. Spotify ----
            item(key = "service_spotify") {
                val sp = spotifyAccount
                ServiceCard(
                    title = "Spotify",
                    subtitle = if (sp != null) {
                        "Connected as ${sp.displayName} · ${sp.playlists.size} playlists & Liked Songs ready"
                    } else {
                        "Sign in to Spotify to fetch your personal playlists & Liked Songs and play or import them into Nekoplay."
                    },
                    connected = sp != null
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (sp == null) {
                            Button(onClick = onOpenSpotifySignIn) { Text("Sign in with Spotify") }
                        } else {
                            OutlinedButton(onClick = onOpenSpotifySignIn) { Text("Reconnect") }
                            OutlinedButton(onClick = { viewModel.disconnectSpotify() }) { Text("Disconnect") }
                        }
                    }
                    if (sp != null && sp.playlists.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        sp.playlists.take(15).forEach { pl ->
                            ExternalPlaylistRow(pl, onClick = { viewModel.openSpotifyPlaylist(pl) })
                        }
                    }
                }
            }

            // ---- 3. Amazon Music ----
            item(key = "service_amazon") {
                ServiceCard(
                    title = "Amazon Music",
                    subtitle = "Sign in to Amazon Music in-app, open any of your playlists, and tap 'Fetch Playlist' to import and play its tracks inside Nekoplay.",
                    connected = false
                ) {
                    Button(onClick = onOpenAmazonSignIn) { Text("Open Amazon Music Sign-In") }
                }
            }

            // ---- 4. Deezer ----
            item(key = "service_deezer") {
                val dz = deezerAccount
                ServiceCard(
                    title = "Deezer",
                    subtitle = if (dz != null) {
                        "Connected as ${dz.displayName} · ${dz.playlists.size} playlists loaded"
                    } else {
                        "Enter your Deezer numeric User ID or Profile URL to load all your Deezer playlists instantly."
                    },
                    connected = dz != null
                ) {
                    if (dz == null) {
                        OutlinedTextField(
                            value = deezerInput,
                            onValueChange = { deezerInput = it },
                            label = { Text("Deezer User ID or Profile URL") },
                            placeholder = { Text("e.g. 2529 or deezer.com/profile/2529") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            enabled = deezerInput.isNotBlank() && !uiState.busy,
                            onClick = { viewModel.connectDeezer(deezerInput) }
                        ) { Text("Load Deezer Playlists") }
                    } else {
                        OutlinedButton(onClick = { viewModel.disconnectDeezer() }) { Text("Disconnect Deezer") }
                        Spacer(Modifier.height(8.dp))
                        dz.playlists.take(15).forEach { pl ->
                            ExternalPlaylistRow(pl, onClick = { viewModel.openDeezerPlaylist(pl) })
                        }
                    }
                }
            }

            // ---- 5. Apple Music & Universal Playlist Link Importer ----
            item(key = "service_url") {
                ServiceCard(
                    title = "Apple Music & Playlist Link Import",
                    subtitle = "Paste any public Spotify, Apple Music, Deezer, or Amazon Music playlist link to fetch its songs and play or save them.",
                    connected = false
                ) {
                    OutlinedTextField(
                        value = playlistUrlInput,
                        onValueChange = { playlistUrlInput = it },
                        leadingIcon = { Icon(Icons.Rounded.Link, null) },
                        label = { Text("Playlist URL") },
                        placeholder = { Text("https://open.spotify.com/playlist/… or music.apple.com/…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        enabled = playlistUrlInput.isNotBlank() && !uiState.busy,
                        onClick = { viewModel.fetchPlaylistByUrl(playlistUrlInput) }
                    ) { Text("Fetch Playlist") }
                }
            }
        }
    }
}

@Composable
private fun ServiceCard(
    title: String,
    subtitle: String,
    connected: Boolean,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (connected) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = "Connected",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun ExternalPlaylistRow(
    item: ExternalPlaylistSummary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArtworkImage(url = item.thumbnailUrl, contentDescription = item.name, size = 44.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                item.owner.takeIf { it.isNotBlank() },
                item.trackCount?.let { "$it songs" }
            ).joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text("Open", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}
