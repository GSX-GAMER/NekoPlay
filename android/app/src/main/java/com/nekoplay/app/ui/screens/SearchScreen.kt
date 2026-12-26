package com.nekoplay.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.nekoplay.app.auth.MonochromeSessionHelper
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nekoplay.app.domain.CardItem
import com.nekoplay.app.domain.CardTarget
import com.nekoplay.app.domain.ResolvedLink
import com.nekoplay.app.domain.SearchResults
import com.nekoplay.app.domain.SearchSuggestions
import com.nekoplay.app.domain.Track
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.settings.SettingsDataStore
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

enum class SearchTab(val label: String) {
    ALL("All"),
    SONGS("Songs"),
    FLAC("FLAC"),
    VIDEOS("Videos"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists")
}

data class SearchUiState(
    val query: String = "",
    val suggestions: SearchSuggestions? = null,
    val loading: Boolean = false,
    val loadingMoreSongs: Boolean = false,
    val loadingFlac: Boolean = false,
    val flacTracks: List<Track> = emptyList(),
    val flacSearchedQuery: String = "",
    val results: SearchResults? = null,
    val error: String? = null
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: NekoplayRepository,
    private val settingsDataStore: SettingsDataStore,
    val playbackController: PlaybackController
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    val downloads = repository.downloads
    val recentSearches: StateFlow<List<String>> = settingsDataStore.settingsFlow
        .map { it.recentSearches }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val defaultCodecBadge: StateFlow<String> = settingsDataStore.settingsFlow
        .map { if (it.preferOpus) "OPUS" else "AAC" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "OPUS")

    private var suggestJob: Job? = null
    private var searchJob: Job? = null
    private var flacSearchJob: Job? = null
    private val searchGen = AtomicLong(0L)
    private var lastSubmittedTrimmed: String = ""

    fun formatBadgeForTrack(track: Track, flacTracks: List<Track>, defaultCodec: String): String {
        repository.getCachedFormatTag(track.id)?.let { return it }
        if (track.id.startsWith("arch:") || track.id.startsWith("mono:")) {
            return if (track.albumName?.contains("Hi-Res", ignoreCase = true) == true) {
                "HI-RES FLAC"
            } else {
                "FLAC"
            }
        }
        val normTitle = track.title.lowercase().substringBefore("(").substringBefore("[").substringBefore("|").trim()
        val flacMatch = flacTracks.firstOrNull { flac ->
            val fTitle = flac.title.lowercase().substringBefore("(").trim()
            normTitle.length >= 3 && (fTitle == normTitle || fTitle.contains(normTitle) || normTitle.contains(fTitle))
        }
        if (flacMatch != null) {
            val isHiRes = flacMatch.albumName?.contains("Hi-Res", ignoreCase = true) == true
            return if (isHiRes) "HI-RES FLAC" else "FLAC"
        }
        return defaultCodec
    }

    fun onQueryChange(newQuery: String) {
        val trimmed = newQuery.trim()
        if (trimmed == lastSubmittedTrimmed && (_uiState.value.loading || _uiState.value.results != null)) {
            _uiState.update { it.copy(query = newQuery) }
            return
        }
        _uiState.update { it.copy(query = newQuery, error = null) }
        if (trimmed.isEmpty()) {
            lastSubmittedTrimmed = ""
            suggestJob?.cancel()
            searchJob?.cancel()
            _uiState.update { it.copy(suggestions = null, results = null, loading = false, error = null) }
            return
        }
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            delay(260L)
            if (_uiState.value.loading) return@launch
            repository.getSearchSuggestions(trimmed).onSuccess { s ->
                if (_uiState.value.query.trim() == trimmed && !_uiState.value.loading) {
                    _uiState.update { it.copy(suggestions = s) }
                }
            }
        }
    }

    fun submitSearch(
        query: String = _uiState.value.query,
        onResolvedLink: ((ResolvedLink) -> Unit)? = null
    ) {
        val q = query.trim()
        if (q.isEmpty()) return
        lastSubmittedTrimmed = q
        val gen = searchGen.incrementAndGet()
        suggestJob?.cancel()
        searchJob?.cancel()
        flacSearchJob?.cancel()

        searchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    query = q,
                    loading = true,
                    loadingFlac = true,
                    error = null,
                    suggestions = null,
                    flacTracks = emptyList(),
                    flacSearchedQuery = ""
                )
            }

            if (q.contains("youtube.com", ignoreCase = true) || q.contains("youtu.be", ignoreCase = true)) {
                val resolved = repository.resolveLink(q).getOrNull()
                if (resolved != null && searchGen.get() == gen) {
                    _uiState.update { it.copy(loading = false, loadingFlac = false) }
                    onResolvedLink?.invoke(resolved)
                    return@launch
                }
            }

            settingsDataStore.addRecentSearch(q)
            val settings = settingsDataStore.settingsFlow.first()

            // Parallel search: race YouTube Music AND Lossless FLAC simultaneously so the FLAC tab
            // and song format badges populate instantly without blocking primary search results!
            val ytDeferred = async { repository.search(q) }
            val flacDeferred = async { repository.searchMonochrome(q, settings.monochromeInstanceUrl) }

            flacSearchJob = launch {
                flacDeferred.await()
                    .onSuccess { list ->
                        if (searchGen.get() == gen) {
                            _uiState.update {
                                it.copy(
                                    loadingFlac = false,
                                    flacTracks = list,
                                    flacSearchedQuery = q
                                )
                            }
                        }
                    }
                    .onFailure {
                        if (searchGen.get() == gen) {
                            _uiState.update { it.copy(loadingFlac = false, flacSearchedQuery = q) }
                        }
                    }
            }

            ytDeferred.await()
                .onSuccess { res ->
                    if (searchGen.get() == gen) {
                        _uiState.update { it.copy(loading = false, results = res, error = null) }
                        // Smart second-pass FLAC lookup: if direct FLAC search came back empty due to
                        // severe typo/wording, re-search FLAC using the top matched song's exact title + artist!
                        val directFlac = flacDeferred.await().getOrDefault(emptyList())
                        if (directFlac.isEmpty() && searchGen.get() == gen) {
                            val topSong = res.songs.firstOrNull()
                                ?: (res.topResult?.target as? CardTarget.Song)?.track
                            if (topSong != null) {
                                val smartQuery = "${topSong.title} ${topSong.artists.firstOrNull()?.name ?: topSong.artistLine}".trim()
                                if (smartQuery.isNotBlank() && !smartQuery.equals(q, ignoreCase = true)) {
                                    _uiState.update { it.copy(loadingFlac = true) }
                                    repository.searchMonochrome(smartQuery, settings.monochromeInstanceUrl)
                                        .onSuccess { smartList ->
                                            if (searchGen.get() == gen) {
                                                _uiState.update {
                                                    it.copy(
                                                        loadingFlac = false,
                                                        flacTracks = smartList,
                                                        flacSearchedQuery = smartQuery
                                                    )
                                                }
                                            }
                                        }
                                        .onFailure {
                                            if (searchGen.get() == gen) {
                                                _uiState.update { it.copy(loadingFlac = false) }
                                            }
                                        }
                                }
                            }
                        }
                    }
                }
                .onFailure { err ->
                    if (searchGen.get() == gen) {
                        val fallbackFlac = flacDeferred.await().getOrDefault(emptyList())
                        if (fallbackFlac.isNotEmpty()) {
                            // Never hide valid FLAC search results when primary search has a hiccup!
                            _uiState.update {
                                it.copy(
                                    loading = false,
                                    loadingFlac = false,
                                    flacTracks = fallbackFlac,
                                    flacSearchedQuery = q,
                                    results = SearchResults(
                                        query = q,
                                        topResult = null,
                                        songs = emptyList(),
                                        videos = emptyList(),
                                        albums = emptyList(),
                                        artists = emptyList(),
                                        playlists = emptyList(),
                                        songsContinuation = null
                                    ),
                                    error = null
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(loading = false, error = err.message ?: "Search failed — tap Try again")
                            }
                        }
                    }
                }
        }
    }

    fun loadFlacResults(query: String = _uiState.value.query) {
        val q = query.trim()
        if (q.isEmpty()) return
        if (_uiState.value.loadingFlac) return
        if (_uiState.value.flacSearchedQuery == q && _uiState.value.flacTracks.isNotEmpty()) return
        val gen = searchGen.get()
        viewModelScope.launch {
            _uiState.update { it.copy(loadingFlac = true) }
            val customUrl = settingsDataStore.settingsFlow.first().monochromeInstanceUrl
            repository.searchMonochrome(q, customUrl)
                .onSuccess { list ->
                    if (searchGen.get() == gen) {
                        _uiState.update {
                            it.copy(
                                loadingFlac = false,
                                flacTracks = list,
                                flacSearchedQuery = q
                            )
                        }
                    }
                }
                .onFailure {
                    if (searchGen.get() == gen) {
                        _uiState.update { it.copy(loadingFlac = false, flacSearchedQuery = q) }
                    }
                }
        }
    }

    fun loadMoreSongs() {
        val res = _uiState.value.results ?: return
        val token = res.songsContinuation ?: return
        if (_uiState.value.loadingMoreSongs) return
        val gen = searchGen.get()

        viewModelScope.launch {
            _uiState.update { it.copy(loadingMoreSongs = true) }
            repository.searchMore(token)
                .onSuccess { more ->
                    if (searchGen.get() == gen) {
                        _uiState.update { state ->
                            val updated = state.results?.copy(
                                songs = state.results.songs + more.tracks,
                                songsContinuation = more.continuation
                            )
                            state.copy(loadingMoreSongs = false, results = updated)
                        }
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(loadingMoreSongs = false) }
                }
        }
    }

    fun removeRecent(q: String) {
        viewModelScope.launch { settingsDataStore.removeRecentSearch(q) }
    }

    fun downloadTrack(track: Track) {
        viewModelScope.launch { repository.downloadTrack(track, preferOpus = true) }
    }
}

@Composable
fun SearchScreen(
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenMonochromeVerify: () -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val playback by viewModel.playbackController.state.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val recentSearches by viewModel.recentSearches.collectAsState()
    val defaultCodecBadge by viewModel.defaultCodecBadge.collectAsState()
    val downloadedIds = downloads.map { it.track.id }.toSet()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var activeTab by remember { mutableStateOf(SearchTab.ALL) }

    val handleLink: (ResolvedLink) -> Unit = { link ->
        when (link) {
            is ResolvedLink.Song -> viewModel.playbackController.playTrack(link.track)
            is ResolvedLink.Album -> onOpenAlbum(link.id)
            is ResolvedLink.Playlist -> onOpenPlaylist(link.id)
            is ResolvedLink.Artist -> onOpenArtist(link.id)
        }
    }

    val runSubmit: (String) -> Unit = { q ->
        keyboard?.hide()
        focusManager.clearFocus()
        viewModel.submitSearch(q, onResolvedLink = handleLink)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Redesigned Pill Search Header with inline "Go" button
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (uiState.query.isEmpty()) {
                                Text(
                                    text = "Songs, artists, or paste YouTube link",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.outline,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = uiState.query,
                                onValueChange = viewModel::onQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { runSubmit(uiState.query) }),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (uiState.query.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.onQueryChange("") },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Button(
                            onClick = { runSubmit(uiState.query) },
                            enabled = uiState.query.isNotBlank(),
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text("Go", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }

        when {
            uiState.loading -> AeriTrackListSkeleton()

            uiState.error != null -> ErrorView(
                message = uiState.error ?: "Search failed",
                onRetry = { runSubmit(uiState.query) }
            )

            uiState.results != null -> {
                val res = uiState.results!!
                val noMatches = res.topResult == null &&
                    res.songs.isEmpty() &&
                    res.videos.isEmpty() &&
                    res.albums.isEmpty() &&
                    res.artists.isEmpty() &&
                    res.playlists.isEmpty() &&
                    uiState.flacTracks.isEmpty() &&
                    !uiState.loadingFlac

                if (noMatches) {
                    EmptyView(
                        title = "No results for \"${res.query}\"",
                        subtitle = "Try another spelling, artist name, or paste a direct YouTube Music link."
                    )
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(SearchTab.entries) { tab ->
                            val pillLabel = if (tab == SearchTab.FLAC && uiState.flacTracks.isNotEmpty()) {
                                "FLAC (${uiState.flacTracks.size})"
                            } else {
                                tab.label
                            }
                            NekoPillChip(
                                label = pillLabel,
                                selected = activeTab == tab,
                                onClick = {
                                    activeTab = tab
                                    if (tab == SearchTab.FLAC) {
                                        viewModel.loadFlacResults(res.query)
                                    }
                                }
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 140.dp)
                    ) {
                        // Redesigned Top Result Hero Card
                        if (activeTab == SearchTab.ALL && res.topResult != null) {
                            val top = res.topResult
                            item(key = "top_result") {
                                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                                    Text("Top Result", style = MaterialTheme.typography.titleLarge)
                                    Spacer(Modifier.height(8.dp))
                                    TopResultHeroCard(
                                        card = top,
                                        onClick = { openCard(top, viewModel, onOpenAlbum, onOpenPlaylist, onOpenArtist) }
                                    )
                                }
                            }
                        }

                        if ((activeTab == SearchTab.ALL || activeTab == SearchTab.SONGS) && res.songs.isNotEmpty()) {
                            item(key = "songs_header") {
                                Text(
                                    "Songs",
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
                                )
                            }
                            val displayedSongs = if (activeTab == SearchTab.ALL) res.songs.take(8) else res.songs
                            itemsIndexed(displayedSongs, key = { i, t -> "song_${t.id}_$i" }) { idx, track ->
                                TrackRow(
                                    track = track,
                                    isPlaying = playback.currentTrack?.id == track.id,
                                    isActivelyPlaying = playback.isPlaying,
                                    isDownloaded = track.id in downloadedIds,
                                    formatBadge = viewModel.formatBadgeForTrack(track, uiState.flacTracks, defaultCodecBadge),
                                    onClick = { viewModel.playbackController.playTrack(track, res.songs, idx) },
                                    onPlayNext = { viewModel.playbackController.playNextInQueue(track) },
                                    onAddToQueue = { viewModel.playbackController.addToQueue(track) },
                                    onDownload = { viewModel.downloadTrack(track) },
                                    onOpenAlbum = onOpenAlbum,
                                    onOpenArtist = onOpenArtist,
                                    modifier = Modifier.aeriArrive(seq = idx, riseDp = 12.dp, groupKey = "search_${res.query}")
                                )
                            }
                            if (activeTab == SearchTab.SONGS && res.songsContinuation != null) {
                                item(key = "load_more_songs") {
                                    OutlinedButton(
                                        onClick = { viewModel.loadMoreSongs() },
                                        enabled = !uiState.loadingMoreSongs,
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                    ) {
                                        if (uiState.loadingMoreSongs) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text("Load More Songs")
                                    }
                                }
                            }
                        }

                        if (activeTab == SearchTab.FLAC) {
                            val hasFlacSession = MonochromeSessionHelper.hasActiveSession(context)
                            item(key = "flac_header") {
                                Column(
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Lossless FLAC", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        text = "16-bit & 24-bit lossless FLAC audio with automatic Opus/AAC fallback",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (!hasFlacSession) {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        "Enable Lossless FLAC",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                                    )
                                                    Text(
                                                        "Complete a quick 1-step check to stream native 16/24-bit FLAC (plays in Opus/AAC until enabled).",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                                    )
                                                }
                                                Button(
                                                    onClick = onOpenMonochromeVerify,
                                                    shape = CircleShape,
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                                ) {
                                                    Text("Enable", style = MaterialTheme.typography.labelMedium)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            when {
                                uiState.loadingFlac -> {
                                    item(key = "flac_loading") {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(color = MaterialTheme.colorScheme.tertiary)
                                        }
                                    }
                                }
                                uiState.flacTracks.isNotEmpty() -> {
                                    itemsIndexed(uiState.flacTracks, key = { i, t -> "flac_${t.id}_$i" }) { idx, track ->
                                        TrackRow(
                                            track = track,
                                            isPlaying = playback.currentTrack?.id == track.id,
                                            isActivelyPlaying = playback.isPlaying,
                                            isDownloaded = track.id in downloadedIds,
                                            formatBadge = viewModel.formatBadgeForTrack(track, uiState.flacTracks, "FLAC"),
                                            onClick = { viewModel.playbackController.playTrack(track, uiState.flacTracks, idx) },
                                            onPlayNext = { viewModel.playbackController.playNextInQueue(track) },
                                            onAddToQueue = { viewModel.playbackController.addToQueue(track) },
                                            onDownload = { viewModel.downloadTrack(track) },
                                            modifier = Modifier.aeriArrive(seq = idx, riseDp = 12.dp, groupKey = "search_flac_${res.query}")
                                        )
                                    }
                                }
                                else -> {
                                    item(key = "flac_empty") {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(16.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    "No FLAC matches found yet",
                                                    style = MaterialTheme.typography.titleSmall
                                                )
                                                Text(
                                                    "Check your connection or tap Retry below. You can also play from Songs or configure a custom lossless server in Settings → Lossless FLAC Audio.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                OutlinedButton(
                                                    onClick = { viewModel.loadFlacResults(res.query) },
                                                    shape = CircleShape
                                                ) {
                                                    Text("Retry FLAC Search")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (activeTab == SearchTab.VIDEOS && res.videos.isNotEmpty()) {
                            item(key = "videos_header") {
                                Text(
                                    "Videos",
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
                                )
                            }
                            itemsIndexed(res.videos, key = { i, t -> "vid_${t.id}_$i" }) { idx, track ->
                                TrackRow(
                                    track = track,
                                    isPlaying = playback.currentTrack?.id == track.id,
                                    isActivelyPlaying = playback.isPlaying,
                                    isDownloaded = track.id in downloadedIds,
                                    formatBadge = viewModel.formatBadgeForTrack(track, uiState.flacTracks, defaultCodecBadge),
                                    onClick = { viewModel.playbackController.playTrack(track, res.videos, idx) },
                                    onPlayNext = { viewModel.playbackController.playNextInQueue(track) },
                                    onAddToQueue = { viewModel.playbackController.addToQueue(track) },
                                    onDownload = { viewModel.downloadTrack(track) }
                                )
                            }
                        }

                        if ((activeTab == SearchTab.ALL || activeTab == SearchTab.ALBUMS) && res.albums.isNotEmpty()) {
                            item(key = "albums_shelf") {
                                SearchCardRow("Albums", res.albums) { card ->
                                    openCard(card, viewModel, onOpenAlbum, onOpenPlaylist, onOpenArtist)
                                }
                            }
                        }

                        if ((activeTab == SearchTab.ALL || activeTab == SearchTab.ARTISTS) && res.artists.isNotEmpty()) {
                            item(key = "artists_shelf") {
                                SearchCardRow("Artists", res.artists) { card ->
                                    openCard(card, viewModel, onOpenAlbum, onOpenPlaylist, onOpenArtist)
                                }
                            }
                        }

                        if ((activeTab == SearchTab.ALL || activeTab == SearchTab.PLAYLISTS) && res.playlists.isNotEmpty()) {
                            item(key = "playlists_shelf") {
                                SearchCardRow("Playlists", res.playlists) { card ->
                                    openCard(card, viewModel, onOpenAlbum, onOpenPlaylist, onOpenArtist)
                                }
                            }
                        }
                    }
                }
            }

            // Typing suggestions state
            uiState.suggestions != null && uiState.query.isNotBlank() -> {
                val sug = uiState.suggestions!!
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (sug.queries.isNotEmpty()) {
                        item {
                            Text("SUGGESTIONS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        }
                        items(sug.queries) { q ->
                            Surface(
                                onClick = { runSubmit(q) },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(12.dp))
                                    Text(q, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    if (sug.cards.isNotEmpty()) {
                        item {
                            Spacer(Modifier.height(6.dp))
                            Text("MATCHING ARTISTS & ALBUMS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        }
                        items(sug.cards) { card ->
                            Surface(
                                onClick = { openCard(card, viewModel, onOpenAlbum, onOpenPlaylist, onOpenArtist) },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ArtworkImage(url = card.thumbnailUrl, contentDescription = card.title, size = 44.dp, round = card.round)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(card.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (card.subtitle.isNotBlank()) {
                                            Text(card.subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Redesigned Empty State: Recent Searches + Neko Link Tip Card
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (recentSearches.isNotEmpty()) {
                        item {
                            Text("Recent Searches", style = MaterialTheme.typography.titleLarge)
                        }
                        items(recentSearches, key = { it }) { itemQuery ->
                            Surface(
                                onClick = { runSubmit(itemQuery) },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = itemQuery,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { viewModel.removeRecent(itemQuery) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove recent", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                NekoEmblem(size = 54.dp)
                                Text(
                                    text = "Paste a YouTube or YouTube Music link",
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Drop any track, album, or playlist URL above to stream its audio directly in Nekoplay.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopResultHeroCard(
    card: CardItem,
    onClick: () -> Unit
) {
    val badge = when (card.target) {
        is CardTarget.Song -> "SONG"
        is CardTarget.Album -> "ALBUM"
        is CardTarget.Playlist -> "PLAYLIST"
        is CardTarget.Artist -> "ARTIST"
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArtworkImage(
                url = card.thumbnailUrl,
                contentDescription = card.title,
                size = 64.dp,
                round = card.round
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(card.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (card.subtitle.isNotBlank()) {
                    Text(card.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = onClick,
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.size(44.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Open top result")
            }
        }
    }
}

@Composable
private fun SearchCardRow(
    title: String,
    cards: List<CardItem>,
    onCardClick: (CardItem) -> Unit
) {
    Column(modifier = Modifier.padding(top = 16.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(cards) { card ->
                MediaCard(card = card, onClick = { onCardClick(card) })
            }
        }
    }
}

private fun openCard(
    card: CardItem,
    viewModel: SearchViewModel,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit
) {
    when (val target = card.target) {
        is CardTarget.Song -> viewModel.playbackController.playTrack(target.track)
        is CardTarget.Album -> onOpenAlbum(target.id)
        is CardTarget.Playlist -> onOpenPlaylist(target.id)
        is CardTarget.Artist -> onOpenArtist(target.id)
    }
}
