package com.nekoplay.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.nekoplay.app.domain.CardTarget
import com.nekoplay.app.domain.ExplorePage
import com.nekoplay.app.domain.MoodCategoryPage
import com.nekoplay.app.domain.ShelfContent
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.ui.components.AeriHomeSkeleton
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

data class ExploreUiState(
    val loading: Boolean = true,
    val page: ExplorePage? = null,
    val selectedCountry: String? = null,
    val error: String? = null
)

@HiltViewModel
class ExploreViewModel @Inject constructor(
    private val repository: NekoplayRepository,
    val playbackController: PlaybackController
) : ViewModel() {

    private val _uiState = MutableStateFlow(ExploreUiState())
    val uiState: StateFlow<ExploreUiState> = _uiState.asStateFlow()

    val downloads = repository.downloads

    init {
        load(null)
    }

    fun load(country: String? = _uiState.value.selectedCountry) {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, selectedCountry = country, error = null) }
            repository.getExplore(country)
                .onSuccess { p -> _uiState.update { it.copy(loading = false, page = p) } }
                .onFailure { err ->
                    _uiState.update { it.copy(loading = false, error = err.message ?: "Failed to load Explore") }
                }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenMood: (String, String) -> Unit,
    viewModel: ExploreViewModel = hiltViewModel()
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
                    Text("Explore", style = MaterialTheme.typography.headlineMedium)
                }
            },
            actions = {
                IconButton(onClick = { viewModel.load() }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Explore", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        when {
            uiState.loading && uiState.page == null -> AeriHomeSkeleton()
            uiState.error != null && uiState.page == null -> ErrorView(
                message = uiState.error ?: "Unable to load Explore",
                onRetry = { viewModel.load() }
            )
            uiState.page != null -> {
                val page = uiState.page!!
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    if (page.newAlbums.isNotEmpty()) {
                        item(key = "new_releases") {
                            Column {
                                Text(
                                    "New Releases",
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                                Spacer(Modifier.height(4.dp))
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    itemsIndexed(page.newAlbums) { cIdx, card ->
                                        MediaCard(
                                            card = card,
                                            modifier = Modifier.aeriArrive(seq = cIdx, riseDp = 14.dp, groupKey = "explore_new"),
                                            onClick = {
                                                when (val t = card.target) {
                                                    is CardTarget.Album -> onOpenAlbum(t.id)
                                                    is CardTarget.Playlist -> onOpenPlaylist(t.id)
                                                    is CardTarget.Artist -> onOpenArtist(t.id)
                                                    is CardTarget.Song -> viewModel.playbackController.playTrack(t.track)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (page.countries.isNotEmpty() || page.chartPlaylists.isNotEmpty()) {
                        item(key = "charts_section") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "Charts",
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                                if (page.countries.isNotEmpty()) {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(page.countries.take(20)) { c ->
                                            NekoPillChip(
                                                label = if (c.code == "ZZ") "Global" else c.code,
                                                selected = c.selected,
                                                onClick = { viewModel.load(c.code) }
                                            )
                                        }
                                    }
                                }
                                if (page.chartPlaylists.isNotEmpty()) {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(page.chartPlaylists) { card ->
                                            MediaCard(
                                                card = card,
                                                width = 172.dp,
                                                onClick = {
                                                    when (val t = card.target) {
                                                        is CardTarget.Playlist -> onOpenPlaylist(t.id)
                                                        is CardTarget.Album -> onOpenAlbum(t.id)
                                                        is CardTarget.Artist -> onOpenArtist(t.id)
                                                        is CardTarget.Song -> viewModel.playbackController.playTrack(t.track)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (page.topSongs.isNotEmpty()) {
                        item(key = "top_songs_block") {
                            Column {
                                Text(
                                    "Top Chart Songs",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                )
                                page.topSongs.take(15).forEachIndexed { idx, track ->
                                    TrackRow(
                                        track = track,
                                        rank = idx + 1,
                                        isPlaying = playback.currentTrack?.id == track.id,
                                        isActivelyPlaying = playback.isPlaying,
                                        isDownloaded = track.id in downloadedIds,
                                        onClick = { viewModel.playbackController.playTrack(track, page.topSongs, idx) },
                                        onPlayNext = { viewModel.playbackController.playNextInQueue(track) },
                                        onAddToQueue = { viewModel.playbackController.addToQueue(track) },
                                        onOpenAlbum = onOpenAlbum,
                                        onOpenArtist = onOpenArtist,
                                        modifier = Modifier.aeriArrive(seq = idx, riseDp = 12.dp, groupKey = "explore_charts")
                                    )
                                }
                            }
                        }
                    }

                    // Redesigned 2-column Moods & Genres pill-accent grid!
                    items(page.moodGroups, key = { it.title }) { group ->
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(group.title, style = MaterialTheme.typography.titleLarge)
                            group.moods.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pair.forEach { mood ->
                                        val stripe = if (mood.colorArgb != 0L) {
                                            Color(mood.colorArgb.toInt())
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        }
                                        Surface(
                                            onClick = { onOpenMood(mood.params, mood.title) },
                                            shape = RoundedCornerShape(16.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                            modifier = Modifier.weight(1f).height(58.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(5.dp)
                                                        .height(32.dp)
                                                        .clip(CircleShape)
                                                        .background(stripe)
                                                )
                                                Spacer(Modifier.width(10.dp))
                                                Text(
                                                    text = mood.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

data class MoodCategoryUiState(
    val loading: Boolean = true,
    val page: MoodCategoryPage? = null,
    val error: String? = null
)

@HiltViewModel
class MoodCategoryViewModel @Inject constructor(
    private val repository: NekoplayRepository,
    val playbackController: PlaybackController
) : ViewModel() {

    private val _uiState = MutableStateFlow(MoodCategoryUiState())
    val uiState: StateFlow<MoodCategoryUiState> = _uiState.asStateFlow()

    fun load(params: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            repository.getMoodCategory(params)
                .onSuccess { p -> _uiState.update { it.copy(loading = false, page = p) } }
                .onFailure { err ->
                    _uiState.update { it.copy(loading = false, error = err.message ?: "Failed to load category") }
                }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoodCategoryScreen(
    params: String,
    fallbackTitle: String,
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    viewModel: MoodCategoryViewModel = hiltViewModel()
) {
    LaunchedEffect(params) { viewModel.load(params) }
    val uiState by viewModel.uiState.collectAsState()
    val playback by viewModel.playbackController.state.collectAsState()
    val displayTitle = uiState.page?.title?.ifBlank { fallbackTitle } ?: fallbackTitle

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = { Text(displayTitle, style = MaterialTheme.typography.titleLarge) },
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
            uiState.loading -> LoadingView("Loading mood playlists…", Modifier.padding(padding))
            uiState.error != null -> ErrorView(uiState.error!!, onRetry = { viewModel.load(params) }, Modifier.padding(padding))
            uiState.page != null -> {
                val page = uiState.page!!
                val heroThumb = page.shelves.firstNotNullOfOrNull { s ->
                    when (val c = s.content) {
                        is ShelfContent.Cards -> c.cards.firstOrNull()?.thumbnailUrl
                        is ShelfContent.Songs -> c.tracks.firstOrNull()?.thumbnailUrl
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // Redesigned Featured Mood Hero Banner
                    item(key = "mood_hero") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(168.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (!heroThumb.isNullOrBlank()) {
                                    AsyncImage(
                                        model = heroThumb,
                                        contentDescription = displayTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                                                    MaterialTheme.colorScheme.background.copy(alpha = 0.96f)
                                                )
                                            )
                                        )
                                )
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(16.dp)
                                ) {
                                    Text(
                                        "MOOD & GENRE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(displayTitle, style = MaterialTheme.typography.headlineMedium)
                                    Text(
                                        "Curated playlists and tracks tailored for $displayTitle.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(page.shelves, key = { i, s -> "${s.title}_$i" }) { _, shelf ->
                        Column {
                            Text(
                                shelf.title,
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                            when (val c = shelf.content) {
                                is ShelfContent.Cards -> {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(c.cards) { card ->
                                            MediaCard(card = card, onClick = {
                                                when (val t = card.target) {
                                                    is CardTarget.Playlist -> onOpenPlaylist(t.id)
                                                    is CardTarget.Album -> onOpenAlbum(t.id)
                                                    is CardTarget.Artist -> onOpenArtist(t.id)
                                                    is CardTarget.Song -> viewModel.playbackController.playTrack(t.track)
                                                }
                                            })
                                        }
                                    }
                                }
                                is ShelfContent.Songs -> {
                                    c.tracks.forEachIndexed { idx, track ->
                                        TrackRow(
                                            track = track,
                                            isPlaying = playback.currentTrack?.id == track.id,
                                            onClick = { viewModel.playbackController.playTrack(track, c.tracks, idx) },
                                            onOpenAlbum = onOpenAlbum,
                                            onOpenArtist = onOpenArtist
                                        )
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
