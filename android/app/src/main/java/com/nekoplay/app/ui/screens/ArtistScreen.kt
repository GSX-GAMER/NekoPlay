package com.nekoplay.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nekoplay.app.domain.ArtistDetail
import com.nekoplay.app.domain.CardTarget
import com.nekoplay.app.domain.Track
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.ui.components.AeriTrackListSkeleton
import com.nekoplay.app.ui.components.ArtworkImage
import com.nekoplay.app.ui.components.ErrorView
import com.nekoplay.app.ui.components.LoadingView
import com.nekoplay.app.ui.components.MediaCard
import com.nekoplay.app.ui.components.TrackRow
import com.nekoplay.app.ui.components.aeriArrive
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ArtistUiState(
    val loading: Boolean = true,
    val artist: ArtistDetail? = null,
    val error: String? = null
)

@HiltViewModel
class ArtistViewModel @Inject constructor(
    private val repository: NekoplayRepository,
    val playbackController: PlaybackController
) : ViewModel() {

    private val _uiState = MutableStateFlow(ArtistUiState())
    val uiState: StateFlow<ArtistUiState> = _uiState.asStateFlow()

    val account = repository.account
    val downloads = repository.downloads

    fun load(artistId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            repository.getArtist(artistId)
                .onSuccess { a -> _uiState.update { it.copy(loading = false, artist = a) } }
                .onFailure { err ->
                    _uiState.update { it.copy(loading = false, error = err.message ?: "Failed to load artist") }
                }
        }
    }

    fun toggleSubscribe() {
        val artist = _uiState.value.artist ?: return
        val channelId = artist.channelId ?: artist.id
        val next = !artist.subscribed
        viewModelScope.launch {
            repository.setSubscribed(channelId, next).onSuccess {
                _uiState.update { state ->
                    state.copy(artist = state.artist?.copy(subscribed = next))
                }
            }
        }
    }

    fun downloadTrack(track: Track) {
        viewModelScope.launch { repository.downloadTrack(track, preferOpus = true) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistScreen(
    artistId: String,
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    viewModel: ArtistViewModel = hiltViewModel()
) {
    LaunchedEffect(artistId) { viewModel.load(artistId) }

    val uiState by viewModel.uiState.collectAsState()
    val playback by viewModel.playbackController.state.collectAsState()
    val account by viewModel.account.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val downloadedIds = downloads.map { it.track.id }.toSet()

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = { Text("Artist", style = MaterialTheme.typography.titleLarge) },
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
        when {
            uiState.loading -> AeriTrackListSkeleton(modifier = Modifier.padding(padding))
            uiState.error != null -> ErrorView(
                message = uiState.error ?: "Failed to load artist",
                onRetry = { viewModel.load(artistId) },
                modifier = Modifier.padding(padding)
            )
            uiState.artist != null -> {
                val artist = uiState.artist!!
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(top = 18.dp, bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    item(key = "artist_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(136.dp)
                                    .shadow(16.dp, CircleShape)
                                    .clip(CircleShape)
                                    .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                    .padding(2.dp)
                            ) {
                                ArtworkImage(
                                    url = artist.bannerUrl,
                                    contentDescription = artist.name,
                                    size = 132.dp,
                                    round = true
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                artist.name,
                                style = MaterialTheme.typography.headlineLarge,
                                textAlign = TextAlign.Center
                            )
                            val stats = listOfNotNull(
                                artist.monthlyAudience?.let { "${formatCompact(it)} monthly audience" },
                                artist.subscribers?.let { "${formatCompact(it)} subscribers" }
                            ).joinToString(" • ")
                            if (stats.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    stats,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (artist.topTracks.isNotEmpty()) {
                                    Button(
                                        shape = CircleShape,
                                        onClick = {
                                            viewModel.playbackController.playTrack(
                                                artist.topTracks.first(),
                                                artist.topTracks,
                                                0
                                            )
                                        },
                                        modifier = Modifier.weight(1f).height(44.dp)
                                    ) {
                                        Icon(Icons.Rounded.Radio, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Play Radio", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                                if (account.signedIn) {
                                    OutlinedButton(
                                        shape = CircleShape,
                                        border = if (artist.subscribed) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        colors = if (artist.subscribed) {
                                            ButtonDefaults.outlinedButtonColors(
                                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        } else {
                                            ButtonDefaults.outlinedButtonColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                contentColor = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        onClick = { viewModel.toggleSubscribe() },
                                        modifier = Modifier.weight(1f).height(44.dp)
                                    ) {
                                        Text(
                                            if (artist.subscribed) "Subscribed" else "Subscribe",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (artist.topTracks.isNotEmpty()) {
                        item(key = "top_songs") {
                            Column {
                                Text(
                                    "Top Songs",
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                                artist.topTracks.take(8).forEachIndexed { idx, track ->
                                    TrackRow(
                                        track = track,
                                        isPlaying = playback.currentTrack?.id == track.id,
                                        isActivelyPlaying = playback.isPlaying,
                                        isDownloaded = track.id in downloadedIds,
                                        onClick = {
                                            viewModel.playbackController.playTrack(track, artist.topTracks, idx)
                                        },
                                        onPlayNext = { viewModel.playbackController.playNextInQueue(track) },
                                        onAddToQueue = { viewModel.playbackController.addToQueue(track) },
                                        onDownload = { viewModel.downloadTrack(track) },
                                        onOpenAlbum = onOpenAlbum,
                                        onOpenArtist = onOpenArtist,
                                        modifier = Modifier.aeriArrive(seq = idx, riseDp = 12.dp, groupKey = "artist_${artist.id}")
                                    )
                                }
                            }
                        }
                    }

                    items(artist.releases, key = { it.title }) { shelf ->
                        Column {
                            Text(
                                shelf.title,
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(shelf.cards) { card ->
                                    MediaCard(card = card, width = 148.dp, onClick = {
                                        when (val t = card.target) {
                                            is CardTarget.Album -> onOpenAlbum(t.id)
                                            is CardTarget.Playlist -> onOpenPlaylist(t.id)
                                            is CardTarget.Artist -> onOpenArtist(t.id)
                                            is CardTarget.Song -> viewModel.playbackController.playTrack(t.track)
                                        }
                                    })
                                }
                            }
                        }
                    }

                    if (artist.playlists.isNotEmpty()) {
                        item(key = "artist_playlists") {
                            Column {
                                Text(
                                    "Playlists",
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(artist.playlists) { card ->
                                        MediaCard(card = card, width = 148.dp, onClick = {
                                            if (card.target is CardTarget.Playlist) onOpenPlaylist(card.target.id)
                                        })
                                    }
                                }
                            }
                        }
                    }

                    if (artist.similarArtists.isNotEmpty()) {
                        item(key = "similar_artists") {
                            Column {
                                Text(
                                    "Similar Artists",
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(artist.similarArtists) { card ->
                                        MediaCard(card = card, onClick = {
                                            if (card.target is CardTarget.Artist) onOpenArtist(card.target.id)
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatCompact(n: Long): String = when {
    n >= 1_000_000_000 -> "%.1fB".format(n / 1_000_000_000.0)
    n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0)
    n >= 1_000 -> "%.1fK".format(n / 1_000.0)
    else -> n.toString()
}
