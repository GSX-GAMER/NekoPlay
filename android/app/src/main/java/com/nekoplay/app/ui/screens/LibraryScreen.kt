package com.nekoplay.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nekoplay.app.domain.CardItem
import com.nekoplay.app.domain.CardTarget
import com.nekoplay.app.domain.CollectionDetail
import com.nekoplay.app.domain.LibraryContent
import com.nekoplay.app.domain.Track
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.ui.components.AeriTrackListSkeleton
import com.nekoplay.app.ui.components.ArtworkImage
import com.nekoplay.app.ui.components.EmptyView
import com.nekoplay.app.ui.components.ErrorView
import com.nekoplay.app.ui.components.LoadingView
import com.nekoplay.app.ui.components.MediaCard
import com.nekoplay.app.ui.components.NekoEmblem
import com.nekoplay.app.ui.components.NekoPillChip
import com.nekoplay.app.ui.components.TrackRow
import com.nekoplay.app.ui.components.aeriArrive
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LibraryTab(val label: String) {
    LIKED("Liked Songs"),
    PLAYLISTS("Playlists"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    UPLOADS("Uploads"),
    HISTORY("History"),
    DOWNLOADS("Downloads")
}

data class LibraryUiState(
    val loading: Boolean = false,
    val content: LibraryContent? = null,
    val likedSongs: CollectionDetail? = null,
    val uploads: List<Track> = emptyList(),
    val history: List<Track> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: NekoplayRepository,
    val playbackController: PlaybackController
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    val account = repository.account
    val downloads = repository.downloads

    fun refresh() {
        if (!account.value.signedIn) return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            val lib = repository.getLibrary()
            val liked = repository.getLikedSongs(limit = 200)
            val uploads = repository.getUploads()
            val hist = repository.getHistory()

            _uiState.update {
                it.copy(
                    loading = false,
                    content = lib.getOrNull() ?: it.content,
                    likedSongs = liked.getOrNull() ?: it.likedSongs,
                    uploads = uploads.getOrNull() ?: it.uploads,
                    history = hist.getOrNull() ?: it.history,
                    error = if (lib.isFailure && liked.isFailure) {
                        lib.exceptionOrNull()?.message ?: "Failed to load library"
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun createPlaylist(title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.createPlaylist(clean).onSuccess { refresh() }
        }
    }

    fun deleteDownload(videoId: String) {
        viewModelScope.launch { repository.deleteDownload(videoId) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenSignIn: () -> Unit,
    onOpenConnectedServices: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val account by viewModel.account.collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val playback by viewModel.playbackController.state.collectAsState()
    val downloadedIds = downloads.map { it.track.id }.toSet()
    var activeTab by remember { mutableStateOf(if (account.signedIn) LibraryTab.LIKED else LibraryTab.LIKED) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    LaunchedEffect(account.signedIn, account.channelId) {
        if (account.signedIn) {
            viewModel.refresh()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NekoEmblem(size = 32.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Library", style = MaterialTheme.typography.headlineMedium)
                }
            },
            actions = {
                IconButton(onClick = onOpenConnectedServices) {
                    Icon(Icons.Rounded.Hub, contentDescription = "Connected services & playlist import", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (account.signedIn) {
                    IconButton(onClick = { showCreatePlaylist = true }) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Create playlist", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Library", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(LibraryTab.entries) { tab ->
                NekoPillChip(
                    label = tab.label,
                    selected = activeTab == tab,
                    onClick = { activeTab = tab }
                )
            }
        }

        if (activeTab == LibraryTab.DOWNLOADS) {
            if (downloads.isEmpty()) {
                EmptyView(
                    title = "No offline downloads yet",
                    subtitle = "Tap any track's menu or the download icon in Now Playing to save audio locally."
                )
            } else {
                val downloadTracks = downloads.map { it.track }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 140.dp)
                ) {
                    itemsIndexed(downloads, key = { _, d -> d.track.id }) { idx, entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackRow(
                                track = entry.track,
                                isPlaying = playback.currentTrack?.id == entry.track.id,
                                isDownloaded = true,
                                onClick = {
                                    viewModel.playbackController.playTrack(entry.track, downloadTracks, idx)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.deleteDownload(entry.track.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove download", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            return
        }

        // Redesigned Signed-Out Library: Friendly Neko Connect Card + Local Offline Downloads right below!
        if (!account.signedIn) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 140.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "connect_card") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            NekoEmblem(size = 58.dp, tint = MaterialTheme.colorScheme.secondary)
                            Text("Connect your music account", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                            Text(
                                "Sign in to sync your Liked Songs, playlists, uploads, and listening history. Offline downloads remain available anytime.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = onOpenConnectedServices,
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) {
                                Text("Connect Google / Spotify / Amazon", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }

                if (downloads.isNotEmpty()) {
                    item(key = "local_dl_header") {
                        Text(
                            "Offline Downloads (Local)",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                    val dlTracks = downloads.map { it.track }
                    itemsIndexed(downloads, key = { _, d -> "loc_${d.track.id}" }) { idx, entry ->
                        TrackRow(
                            track = entry.track,
                            isPlaying = playback.currentTrack?.id == entry.track.id,
                            isDownloaded = true,
                            onClick = { viewModel.playbackController.playTrack(entry.track, dlTracks, idx) }
                        )
                    }
                }
            }
            return
        }

        when {
            uiState.loading && uiState.content == null && uiState.likedSongs == null ->
                AeriTrackListSkeleton()
            uiState.error != null && uiState.content == null ->
                ErrorView(uiState.error ?: "Failed to load library", onRetry = { viewModel.refresh() })
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 140.dp)
                ) {
                    when (activeTab) {
                        LibraryTab.LIKED -> {
                            val likedTracks = uiState.likedSongs?.tracks.orEmpty()
                            if (likedTracks.isEmpty()) {
                                item {
                                    EmptyView(
                                        title = "No liked songs found",
                                        subtitle = "Songs you like on YouTube Music will appear here."
                                    )
                                }
                            } else {
                                // Redesigned Gradient Liked Songs Hero Banner
                                item(key = "liked_banner") {
                                    val offlineCount = likedTracks.count { it.id in downloadedIds }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(
                                                Brush.linearGradient(
                                                    colors = listOf(
                                                        MaterialTheme.colorScheme.primaryContainer,
                                                        MaterialTheme.colorScheme.secondaryContainer
                                                    )
                                                )
                                            )
                                            .padding(16.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(MaterialTheme.colorScheme.primary),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Rounded.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Liked Songs", style = MaterialTheme.typography.titleLarge)
                                                Text(
                                                    "${likedTracks.size} tracks • $offlineCount offline",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            FilledIconButton(
                                                onClick = { viewModel.playbackController.playTrack(likedTracks.first(), likedTracks, 0) },
                                                shape = CircleShape,
                                                colors = IconButtonDefaults.filledIconButtonColors(
                                                    containerColor = MaterialTheme.colorScheme.primary,
                                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                                ),
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play Liked Songs")
                                            }
                                        }
                                    }
                                }
                                itemsIndexed(likedTracks, key = { i, t -> "liked_${t.id}_$i" }) { idx, track ->
                                    TrackRow(
                                        track = track,
                                        isPlaying = playback.currentTrack?.id == track.id,
                                        isActivelyPlaying = playback.isPlaying,
                                        isDownloaded = track.id in downloadedIds,
                                        onClick = { viewModel.playbackController.playTrack(track, likedTracks, idx) },
                                        onPlayNext = { viewModel.playbackController.playNextInQueue(track) },
                                        onAddToQueue = { viewModel.playbackController.addToQueue(track) },
                                        onOpenAlbum = onOpenAlbum,
                                        onOpenArtist = onOpenArtist,
                                        modifier = Modifier.aeriArrive(seq = idx, riseDp = 12.dp, groupKey = "lib_liked")
                                    )
                                }
                            }
                        }

                        LibraryTab.PLAYLISTS -> {
                            val playlists = uiState.content?.playlists.orEmpty()
                            if (playlists.isEmpty()) {
                                item { EmptyView("No saved playlists", "Create a playlist with the + button above.") }
                            } else {
                                item {
                                    LibraryTwoColumnCardGrid(playlists) { card ->
                                        if (card.target is CardTarget.Playlist) onOpenPlaylist(card.target.id)
                                    }
                                }
                            }
                        }

                        LibraryTab.ALBUMS -> {
                            val albums = uiState.content?.albums.orEmpty()
                            if (albums.isEmpty()) {
                                item { EmptyView("No saved albums", "Albums you save in YouTube Music appear here.") }
                            } else {
                                item {
                                    LibraryTwoColumnCardGrid(albums) { card ->
                                        if (card.target is CardTarget.Album) onOpenAlbum(card.target.id)
                                    }
                                }
                            }
                        }

                        LibraryTab.ARTISTS -> {
                            val artists = uiState.content?.artists.orEmpty()
                            if (artists.isEmpty()) {
                                item { EmptyView("No subscribed artists", "Artists you subscribe to appear here.") }
                            } else {
                                item {
                                    LazyRow(
                                        contentPadding = PaddingValues(16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(artists) { card ->
                                            MediaCard(card = card, onClick = {
                                                if (card.target is CardTarget.Artist) onOpenArtist(card.target.id)
                                            })
                                        }
                                    }
                                }
                            }
                        }

                        LibraryTab.UPLOADS -> {
                            if (uiState.uploads.isEmpty()) {
                                item {
                                    EmptyView(
                                        title = "No uploaded songs",
                                        subtitle = "Tracks you uploaded to your YouTube Music library appear here."
                                    )
                                }
                            } else {
                                itemsIndexed(uiState.uploads, key = { i, t -> "up_${t.id}_$i" }) { idx, track ->
                                    TrackRow(
                                        track = track,
                                        isPlaying = playback.currentTrack?.id == track.id,
                                        onClick = { viewModel.playbackController.playTrack(track, uiState.uploads, idx) },
                                        onPlayNext = { viewModel.playbackController.playNextInQueue(track) },
                                        onAddToQueue = { viewModel.playbackController.addToQueue(track) },
                                        onOpenAlbum = onOpenAlbum,
                                        onOpenArtist = onOpenArtist
                                    )
                                }
                            }
                        }

                        LibraryTab.HISTORY -> {
                            if (uiState.history.isEmpty()) {
                                item { EmptyView("No listening history", "Recently played tracks will appear here.") }
                            } else {
                                itemsIndexed(uiState.history, key = { i, t -> "hist_${t.id}_$i" }) { idx, track ->
                                    TrackRow(
                                        track = track,
                                        isPlaying = playback.currentTrack?.id == track.id,
                                        onClick = { viewModel.playbackController.playTrack(track, uiState.history, idx) },
                                        onOpenAlbum = onOpenAlbum,
                                        onOpenArtist = onOpenArtist
                                    )
                                }
                            }
                        }

                        LibraryTab.DOWNLOADS -> Unit
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }

    if (showCreatePlaylist) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylist = false },
            title = { Text("Create Playlist") },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newPlaylistName.isNotBlank(),
                    onClick = {
                        viewModel.createPlaylist(newPlaylistName)
                        newPlaylistName = ""
                        showCreatePlaylist = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylist = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun LibraryTwoColumnCardGrid(
    cards: List<CardItem>,
    onClick: (CardItem) -> Unit
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        cards.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { card ->
                    Surface(
                        onClick = { onClick(card) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            ArtworkImage(
                                url = card.thumbnailUrl,
                                contentDescription = card.title,
                                size = 140.dp,
                                modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(card.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (card.subtitle.isNotBlank()) {
                                Text(card.subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
