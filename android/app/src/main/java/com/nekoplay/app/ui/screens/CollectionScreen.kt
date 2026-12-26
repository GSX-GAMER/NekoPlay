package com.nekoplay.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nekoplay.app.domain.CollectionDetail
import com.nekoplay.app.domain.Track
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.ui.components.AeriTrackListSkeleton
import com.nekoplay.app.ui.components.ArtworkImage
import com.nekoplay.app.ui.components.ErrorView
import com.nekoplay.app.ui.components.LoadingView
import com.nekoplay.app.ui.components.TrackRow
import com.nekoplay.app.ui.components.aeriArrive
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CollectionUiState(
    val loading: Boolean = true,
    val detail: CollectionDetail? = null,
    val saved: Boolean = false,
    val statusNote: String? = null,
    val error: String? = null
)

@HiltViewModel
class CollectionViewModel @Inject constructor(
    private val repository: NekoplayRepository,
    val playbackController: PlaybackController
) : ViewModel() {

    private val _uiState = MutableStateFlow(CollectionUiState())
    val uiState: StateFlow<CollectionUiState> = _uiState.asStateFlow()

    val downloads = repository.downloads
    val account = repository.account

    fun load(id: String, isAlbum: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            val result = if (isAlbum) repository.getAlbum(id) else repository.getPlaylist(id, limit = 250)
            result.onSuccess { col ->
                _uiState.update { it.copy(loading = false, detail = col, error = null) }
            }.onFailure { err ->
                _uiState.update { it.copy(loading = false, error = err.message ?: "Failed to load collection") }
            }
        }
    }

    fun toggleSaveToLibrary() {
        val detail = _uiState.value.detail ?: return
        val saveId = detail.saveId ?: detail.id
        val next = !_uiState.value.saved
        _uiState.update { it.copy(saved = next) }
        viewModelScope.launch {
            repository.saveCollection(saveId, save = next).onFailure {
                _uiState.update { it.copy(saved = !next) }
            }
        }
    }

    fun downloadTrack(track: Track) {
        viewModelScope.launch { repository.downloadTrack(track, preferOpus = true) }
    }

    fun downloadAll() {
        val tracks = _uiState.value.detail?.tracks.orEmpty()
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(statusNote = "Downloading ${tracks.size} tracks offline…") }
            var done = 0
            for (t in tracks) {
                if (repository.downloadTrack(t, preferOpus = true).isSuccess) done++
            }
            _uiState.update { it.copy(statusNote = "Saved $done / ${tracks.size} tracks offline") }
        }
    }

    fun removeTrackFromPlaylist(track: Track) {
        val detail = _uiState.value.detail ?: return
        val setId = track.setVideoId ?: return
        viewModelScope.launch {
            repository.removeFromPlaylist(detail.id, track.id, setId).onSuccess {
                _uiState.update { state ->
                    state.copy(
                        detail = state.detail?.copy(
                            tracks = state.detail.tracks.filterNot { it.id == track.id && it.setVideoId == setId }
                        )
                    )
                }
            }
        }
    }

    fun deleteOwnedPlaylist(onDeleted: () -> Unit) {
        val detail = _uiState.value.detail ?: return
        viewModelScope.launch {
            repository.deletePlaylist(detail.id).onSuccess { onDeleted() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionScreen(
    id: String,
    isAlbum: Boolean,
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    viewModel: CollectionViewModel = hiltViewModel()
) {
    LaunchedEffect(id, isAlbum) { viewModel.load(id, isAlbum) }

    val uiState by viewModel.uiState.collectAsState()
    val playback by viewModel.playbackController.state.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val account by viewModel.account.collectAsState()
    val downloadedIds = downloads.map { it.track.id }.toSet()
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        Text(
                            text = uiState.detail?.title ?: if (isAlbum) "Album" else "Playlist",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (uiState.detail != null) {
                            IconButton(onClick = { viewModel.downloadAll() }) {
                                Icon(Icons.Rounded.Download, contentDescription = "Download all offline", tint = MaterialTheme.colorScheme.tertiary)
                            }
                            if (account.signedIn && !uiState.detail!!.owned) {
                                IconButton(onClick = { viewModel.toggleSaveToLibrary() }) {
                                    Icon(
                                        imageVector = if (uiState.saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = "Save to library",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (account.signedIn && uiState.detail!!.owned) {
                                IconButton(onClick = { showDeleteConfirm = true }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete playlist", tint = MaterialTheme.colorScheme.error)
                                }
                            }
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
                message = uiState.error ?: "Failed to load",
                onRetry = { viewModel.load(id, isAlbum) },
                modifier = Modifier.padding(padding)
            )
            uiState.detail != null -> {
                val detail = uiState.detail!!
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(top = 16.dp, bottom = 140.dp)
                ) {
                    item(key = "header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ArtworkImage(
                                url = detail.thumbnailUrl,
                                contentDescription = detail.title,
                                size = 212.dp,
                                cornerRadius = 24.dp,
                                modifier = Modifier
                                    .shadow(18.dp, RoundedCornerShape(24.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = detail.title,
                                style = MaterialTheme.typography.headlineMedium,
                                textAlign = TextAlign.Center
                            )
                            if (!detail.description.isNullOrBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = detail.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            val firstArtist = detail.artists.firstOrNull()
                            val metaLine = listOfNotNull(
                                firstArtist?.name,
                                detail.subtitle.takeIf { it.isNotBlank() },
                                "${detail.tracks.size} tracks"
                            ).joinToString(" • ")
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (firstArtist?.id != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.clickable(enabled = firstArtist?.id != null) {
                                    firstArtist?.id?.let(onOpenArtist)
                                }
                            )
                            uiState.statusNote?.let { note ->
                                Spacer(Modifier.height(6.dp))
                                Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Button(
                                    enabled = detail.tracks.isNotEmpty(),
                                    shape = CircleShape,
                                    onClick = {
                                        viewModel.playbackController.playTrack(detail.tracks.first(), detail.tracks, 0)
                                    },
                                    modifier = Modifier.weight(1f).height(46.dp)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Play", style = MaterialTheme.typography.labelLarge)
                                }
                                OutlinedButton(
                                    enabled = detail.tracks.isNotEmpty(),
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    onClick = {
                                        val shuffled = detail.tracks.shuffled()
                                        viewModel.playbackController.playTrack(shuffled.first(), shuffled, 0)
                                    },
                                    modifier = Modifier.weight(1f).height(46.dp)
                                ) {
                                    Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Shuffle", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            Spacer(Modifier.height(20.dp))
                        }
                    }

                    itemsIndexed(
                        items = detail.tracks,
                        key = { idx, t -> "col_${t.id}_$idx" }
                    ) { idx, track ->
                        TrackRow(
                            track = track,
                            isPlaying = playback.currentTrack?.id == track.id,
                            isActivelyPlaying = playback.isPlaying,
                            isDownloaded = track.id in downloadedIds,
                            onClick = { viewModel.playbackController.playTrack(track, detail.tracks, idx) },
                            onPlayNext = { viewModel.playbackController.playNextInQueue(track) },
                            onAddToQueue = { viewModel.playbackController.addToQueue(track) },
                            onDownload = { viewModel.downloadTrack(track) },
                            onRemoveFromPlaylist = if (detail.owned && track.setVideoId != null) {
                                { viewModel.removeTrackFromPlaylist(track) }
                            } else null,
                            onOpenAlbum = onOpenAlbum,
                            onOpenArtist = onOpenArtist,
                            modifier = Modifier.aeriArrive(seq = idx, riseDp = 12.dp, groupKey = "col_${detail.id}")
                        )
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Playlist?") },
            text = { Text("This will permanently remove \"${uiState.detail?.title}\" from your YouTube Music library.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    viewModel.deleteOwnedPlaylist(onDeleted = onBack)
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
