package com.nekoplay.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nekoplay.app.domain.CardTarget
import com.nekoplay.app.domain.HomePage
import com.nekoplay.app.domain.Shelf
import com.nekoplay.app.domain.ShelfContent
import com.nekoplay.app.domain.Track
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.ui.components.AeriHomeSkeleton
import com.nekoplay.app.ui.components.ArtworkImage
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
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val selectedChipParams: String? = null,
    val home: HomePage? = null,
    val error: String? = null
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: NekoplayRepository,
    val playbackController: PlaybackController
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val downloads = repository.downloads

    init {
        loadHome(params = null)
        // Reload Home automatically whenever Google sign-in, sign-out, or brand channel changes.
        viewModelScope.launch {
            repository.account
                .distinctUntilChangedBy { it.signedIn to it.channelId }
                .drop(1)
                .collect {
                    loadHome(params = null)
                }
        }
    }

    fun loadHome(params: String? = _uiState.value.selectedChipParams) {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, selectedChipParams = params, error = null) }
            repository.getHome(params = params, includeVideos = false)
                .onSuccess { page ->
                    _uiState.update { it.copy(loading = false, home = page, error = null) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(loading = false, error = err.message ?: "Failed to load Home feed")
                    }
                }
        }
    }

    fun loadMore() {
        val current = _uiState.value.home ?: return
        val token = current.continuation ?: return
        if (_uiState.value.loadingMore) return

        viewModelScope.launch {
            _uiState.update { it.copy(loadingMore = true) }
            repository.getHomeMore(token, includeVideos = false)
                .onSuccess { next ->
                    _uiState.update { state ->
                        val merged = state.home?.copy(
                            shelves = state.home.shelves + next.shelves,
                            continuation = next.continuation
                        ) ?: next
                        state.copy(loadingMore = false, home = merged)
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(loadingMore = false) }
                }
        }
    }

    fun downloadTrack(track: Track) {
        viewModelScope.launch { repository.downloadTrack(track, preferOpus = true) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSearch: () -> Unit,
    onOpenExplore: () -> Unit = {},
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenListeningParty: () -> Unit = {},
    activePartyCount: Int = 0,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val playback by viewModel.playbackController.state.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val downloadedIds = downloads.map { it.track.id }.toSet()

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NekoEmblem(size = 32.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Nekoplay", style = MaterialTheme.typography.headlineMedium)
                }
            },
            actions = {
                IconButton(onClick = onOpenListeningParty) {
                    Icon(
                        Icons.Rounded.Groups,
                        contentDescription = if (activePartyCount > 0) {
                            "Listening Party ($activePartyCount members)"
                        } else {
                            "Listening Party"
                        },
                        tint = if (activePartyCount > 0) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                IconButton(onClick = onOpenSearch) {
                    Icon(Icons.Rounded.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { viewModel.loadHome() }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Home", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        when {
            uiState.loading && uiState.home == null -> AeriHomeSkeleton()
            uiState.error != null && uiState.home == null -> ErrorView(
                message = uiState.error ?: "Unable to connect to YouTube Music",
                onRetry = { viewModel.loadHome() }
            )
            uiState.home != null -> {
                val home = uiState.home!!
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 10.dp, bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // Mood filter pills
                    if (home.chips.isNotEmpty()) {
                        item(key = "mood_chips") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(home.chips) { chip ->
                                    NekoPillChip(
                                        label = chip.title,
                                        selected = chip.selected,
                                        onClick = {
                                            val nextParams = if (chip.selected) null else chip.params
                                            viewModel.loadHome(nextParams)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Music shelves (Aeri `arrive.rs` cascade arrival)
                    itemsIndexed(
                        items = home.shelves,
                        key = { idx, shelf -> "${shelf.title}_$idx" }
                    ) { idx, shelf ->
                        HomeShelfSection(
                            shelf = shelf,
                            shelfIndex = idx,
                            isFirstShelf = idx == 0,
                            useCompactGrid = idx == 1 && shelf.content is ShelfContent.Songs,
                            playingTrackId = playback.currentTrack?.id,
                            isActivelyPlaying = playback.isPlaying,
                            downloadedIds = downloadedIds,
                            onSeeAll = onOpenExplore,
                            onPlayTrack = { track, list, trackIdx ->
                                viewModel.playbackController.playTrack(track, list, trackIdx)
                            },
                            onPlayNext = { viewModel.playbackController.playNextInQueue(it) },
                            onAddToQueue = { viewModel.playbackController.addToQueue(it) },
                            onDownload = { viewModel.downloadTrack(it) },
                            onOpenAlbum = onOpenAlbum,
                            onOpenPlaylist = onOpenPlaylist,
                            onOpenArtist = onOpenArtist
                        )
                    }

                    // Load more button
                    if (home.continuation != null) {
                        item(key = "load_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.loadMore() },
                                    enabled = !uiState.loadingMore,
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    )
                                ) {
                                    if (uiState.loadingMore) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text("Load More Shelves", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeShelfSection(
    shelf: Shelf,
    shelfIndex: Int,
    isFirstShelf: Boolean,
    useCompactGrid: Boolean,
    playingTrackId: String?,
    isActivelyPlaying: Boolean,
    downloadedIds: Set<String>,
    onSeeAll: () -> Unit,
    onPlayTrack: (Track, List<Track>, Int) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onDownload: (Track) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .aeriArrive(seq = shelfIndex, riseDp = 16.dp, groupKey = "home_shelves")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (!shelf.strapline.isNullOrBlank()) {
                    Text(
                        text = shelf.strapline.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = shelf.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isFirstShelf) {
                TextButton(onClick = onSeeAll) {
                    Text("See all", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        when (val content = shelf.content) {
            is ShelfContent.Cards -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(content.cards) { cardIdx, card ->
                        MediaCard(
                            card = card,
                            modifier = Modifier.aeriArrive(
                                seq = cardIdx,
                                riseDp = 14.dp,
                                groupKey = "home_card_${shelf.title}"
                            ),
                            onClick = {
                                when (val target = card.target) {
                                    is CardTarget.Song -> onPlayTrack(target.track, listOf(target.track), 0)
                                    is CardTarget.Album -> onOpenAlbum(target.id)
                                    is CardTarget.Playlist -> onOpenPlaylist(target.id)
                                    is CardTarget.Artist -> onOpenArtist(target.id)
                                }
                            }
                        )
                    }
                }
            }

            is ShelfContent.Songs -> {
                if (useCompactGrid && content.tracks.size >= 4) {
                    // Redesigned 2-column Quick-Pick / Recently Played grid
                    val pairs = content.tracks.take(6).chunked(2)
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pairs.forEachIndexed { rowIdx, pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEachIndexed { colIdx, track ->
                                    val idx = rowIdx * 2 + colIdx
                                    Surface(
                                        onClick = { onPlayTrack(track, content.tracks, idx) },
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = if (track.id == playingTrackId) {
                                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                                        } else null,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ArtworkImage(url = track.thumbnailUrl, contentDescription = track.title, size = 46.dp)
                                            Spacer(Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = track.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = if (track.id == playingTrackId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = track.artistLine,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    content.tracks.take(6).forEachIndexed { idx, track ->
                        TrackRow(
                            track = track,
                            isPlaying = track.id == playingTrackId,
                            isActivelyPlaying = isActivelyPlaying,
                            isDownloaded = track.id in downloadedIds,
                            onClick = { onPlayTrack(track, content.tracks, idx) },
                            onPlayNext = { onPlayNext(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            onDownload = { onDownload(track) },
                            onOpenAlbum = onOpenAlbum,
                            onOpenArtist = onOpenArtist,
                            modifier = Modifier.aeriArrive(
                                seq = idx,
                                riseDp = 12.dp,
                                groupKey = "home_track_${shelf.title}"
                            )
                        )
                    }
                }
            }
        }
    }
}
