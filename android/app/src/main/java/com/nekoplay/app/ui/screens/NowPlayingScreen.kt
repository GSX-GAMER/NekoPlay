package com.nekoplay.app.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.nekoplay.app.auth.MonochromeSessionHelper
import com.nekoplay.app.ui.components.BannerDoubleTapAction
import com.nekoplay.app.ui.components.BannerGestureFeedback
import com.nekoplay.app.ui.components.BannerGestureFeedbackOverlay
import com.nekoplay.app.ui.components.PlayerBannerMath
import kotlinx.coroutines.delay
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nekoplay.app.domain.AudioFormatChoice
import com.nekoplay.app.domain.CardTarget
import com.nekoplay.app.domain.LyricsBundle
import com.nekoplay.app.domain.RepeatMode
import com.nekoplay.app.domain.Shelf
import com.nekoplay.app.domain.ShelfContent
import com.nekoplay.app.domain.SongCredit
import com.nekoplay.app.domain.SongRatingState
import com.nekoplay.app.domain.Track
import com.nekoplay.app.party.ListeningPartyManager
import com.nekoplay.app.party.PartyProtocol
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.ui.components.AeriCoverFadeArtwork
import com.nekoplay.app.ui.components.AeriInstrumentalBreakDots
import com.nekoplay.app.ui.components.AeriKaraokeWordLine
import com.nekoplay.app.ui.components.AeriKawarpBackdrop
import com.nekoplay.app.ui.components.AeriMorphLoader
import com.nekoplay.app.ui.components.AeriMotionMath
import com.nekoplay.app.ui.components.AeriSpectrumVisualizer
import com.nekoplay.app.ui.components.LocalAeriMotionEnabled
import com.nekoplay.app.ui.components.MediaCard
import com.nekoplay.app.ui.components.NekoPillChip
import com.nekoplay.app.ui.components.TrackRow
import com.nekoplay.app.ui.components.aeriArrive
import com.nekoplay.app.ui.components.formatDurationMs
import com.nekoplay.app.ui.theme.NekoExpressiveMotion
import com.nekoplay.app.ui.theme.NekoMonoStyle
import kotlin.math.abs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

enum class NowPlayingPanel {
    PLAYER,
    LYRICS,
    QUEUE,
    RELATED
}

data class LyricsUiState(
    val videoId: String? = null,
    val loading: Boolean = false,
    val bundle: LyricsBundle? = null,
    val error: String? = null
)

data class RelatedUiState(
    val videoId: String? = null,
    val loading: Boolean = false,
    val shelves: List<Shelf> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class NowPlayingViewModel @Inject constructor(
    private val repository: NekoplayRepository,
    val playbackController: PlaybackController,
    val listeningPartyManager: ListeningPartyManager
) : ViewModel() {

    val partyState = listeningPartyManager.state

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private val _relatedState = MutableStateFlow(RelatedUiState())
    val relatedState: StateFlow<RelatedUiState> = _relatedState.asStateFlow()

    private val _ratings = MutableStateFlow<Map<String, SongRatingState>>(emptyMap())
    val ratings: StateFlow<Map<String, SongRatingState>> = _ratings.asStateFlow()

    private val _credits = MutableStateFlow<List<SongCredit>>(emptyList())
    val credits: StateFlow<List<SongCredit>> = _credits.asStateFlow()

    private val _creditsLoading = MutableStateFlow(false)
    val creditsLoading: StateFlow<Boolean> = _creditsLoading.asStateFlow()

    val downloads = repository.downloads
    val account = repository.account

    fun loadLyricsIfNeeded(track: Track) {
        if (_lyricsState.value.videoId == track.id && (_lyricsState.value.bundle != null || _lyricsState.value.loading)) {
            return
        }
        viewModelScope.launch {
            _lyricsState.update { LyricsUiState(videoId = track.id, loading = true) }
            repository.getLyrics(track)
                .onSuccess { bundle ->
                    _lyricsState.update { LyricsUiState(videoId = track.id, loading = false, bundle = bundle) }
                }
                .onFailure { err ->
                    _lyricsState.update {
                        LyricsUiState(videoId = track.id, loading = false, error = err.message ?: "Lyrics unavailable")
                    }
                }
        }
    }

    fun searchLyricsManual(track: Track, title: String, artist: String) {
        viewModelScope.launch {
            _lyricsState.update { LyricsUiState(videoId = track.id, loading = true) }
            repository.searchLyricsManual(track.id, title.trim(), artist.trim(), track.albumName, track.durationSecs)
                .onSuccess { bundle ->
                    _lyricsState.update { LyricsUiState(videoId = track.id, loading = false, bundle = bundle) }
                }
                .onFailure { err ->
                    _lyricsState.update {
                        LyricsUiState(videoId = track.id, loading = false, error = err.message ?: "No matching lyrics found")
                    }
                }
        }
    }

    fun loadRelatedIfNeeded(track: Track) {
        if (_relatedState.value.videoId == track.id && (_relatedState.value.shelves.isNotEmpty() || _relatedState.value.loading)) {
            return
        }
        viewModelScope.launch {
            _relatedState.update { RelatedUiState(videoId = track.id, loading = true) }
            repository.getRelated(track.id)
                .onSuccess { shelves ->
                    _relatedState.update { RelatedUiState(videoId = track.id, loading = false, shelves = shelves) }
                }
                .onFailure { err ->
                    _relatedState.update {
                        RelatedUiState(videoId = track.id, loading = false, error = err.message ?: "Related music unavailable")
                    }
                }
        }
    }

    fun loadRatingIfNeeded(videoId: String) {
        if (!account.value.signedIn || videoId in _ratings.value) return
        viewModelScope.launch {
            repository.getSongRating(videoId).onSuccess { rating ->
                _ratings.update { it + (videoId to rating) }
            }
        }
    }

    fun toggleLike(track: Track) {
        val current = _ratings.value[track.id] ?: SongRatingState.NONE
        val nextLike = current != SongRatingState.LIKE
        val nextState = if (nextLike) SongRatingState.LIKE else SongRatingState.NONE
        _ratings.update { it + (track.id to nextState) }
        viewModelScope.launch {
            repository.setLike(track.id, nextLike).onFailure {
                _ratings.update { it + (track.id to current) }
            }
        }
    }

    fun toggleDislike(track: Track) {
        val current = _ratings.value[track.id] ?: SongRatingState.NONE
        val nextDislike = current != SongRatingState.DISLIKE
        val nextState = if (nextDislike) SongRatingState.DISLIKE else SongRatingState.NONE
        _ratings.update { it + (track.id to nextState) }
        viewModelScope.launch {
            val res = if (nextDislike) repository.dislike(track.id) else repository.setLike(track.id, false)
            res.onFailure { _ratings.update { it + (track.id to current) } }
        }
    }

    fun loadCredits(videoId: String) {
        viewModelScope.launch {
            _creditsLoading.value = true
            _credits.value = emptyList()
            repository.getSongCredits(videoId)
                .onSuccess { _credits.value = it }
            _creditsLoading.value = false
        }
    }

    fun downloadTrack(track: Track) {
        viewModelScope.launch { repository.downloadTrack(track, preferOpus = true) }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    initialPanel: NowPlayingPanel = NowPlayingPanel.PLAYER,
    onDismiss: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenMonochromeVerify: () -> Unit = {},
    onOpenListeningParty: () -> Unit = {},
    viewModel: NowPlayingViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val playback by viewModel.playbackController.state.collectAsState()
    val partyState by viewModel.partyState.collectAsState()
    val lyricsState by viewModel.lyricsState.collectAsState()
    val relatedState by viewModel.relatedState.collectAsState()
    val ratings by viewModel.ratings.collectAsState()
    val credits by viewModel.credits.collectAsState()
    val creditsLoading by viewModel.creditsLoading.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val account by viewModel.account.collectAsState()

    var activePanel by remember(initialPanel) { mutableStateOf(initialPanel) }
    var draggingSlider by remember { mutableStateOf(false) }
    var sliderPosMs by remember { mutableFloatStateOf(0f) }
    var lyricsOffsetMs by remember(playback.currentTrack?.id) { mutableLongStateOf(0L) }
    var verticalDragAccum by remember { mutableFloatStateOf(0f) }

    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showAbLoopDialog by remember { mutableStateOf(false) }
    var showCreditsDialog by remember { mutableStateOf(false) }
    var showManualLyricsDialog by remember { mutableStateOf(false) }
    var showFormatSheet by remember { mutableStateOf(false) }

    val track = playback.currentTrack
    LaunchedEffect(track?.id) {
        track?.let { viewModel.loadRatingIfNeeded(it.id) }
    }
    LaunchedEffect(track?.id, activePanel) {
        if (track != null) {
            when (activePanel) {
                NowPlayingPanel.LYRICS -> viewModel.loadLyricsIfNeeded(track)
                NowPlayingPanel.RELATED -> viewModel.loadRelatedIfNeeded(track)
                else -> Unit
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Aeri `shader.rs` Kawarp AGSL simplex noise + crossfading blurred album art backdrop
            AeriKawarpBackdrop(
                artworkUrl = track?.thumbnailUrl,
                isPlaying = playback.isPlaying
            )

            // Aeri `nowplaying.rs::visualizer` subtle 24-band accent equalizer bars along the bottom
            AeriSpectrumVisualizer(
                isPlaying = playback.isPlaying && activePanel == NowPlayingPanel.PLAYER,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top bar (supports swipe-down gesture to collapse Now Playing!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (verticalDragAccum > 90f) onDismiss()
                                    verticalDragAccum = 0f
                                },
                                onDragCancel = { verticalDragAccum = 0f },
                                onVerticalDrag = { _, dragAmount ->
                                    if (dragAmount > 0f) verticalDragAccum += dragAmount
                                }
                            )
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Collapse player",
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = when (activePanel) {
                                NowPlayingPanel.PLAYER -> "Now Playing"
                                NowPlayingPanel.LYRICS -> "Lyrics"
                                NowPlayingPanel.QUEUE -> "Queue (${playback.queue.size})"
                                NowPlayingPanel.RELATED -> "Related"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                        val badgeText = buildList {
                            playback.currentStream?.let { add(it.qualityLabel.uppercase()) } ?: add("AUDIO FORMAT")
                            if (playback.sponsorSegments.isNotEmpty()) add("SB")
                        }.joinToString(" • ")
                        Spacer(Modifier.height(2.dp))
                        // Tappable Audio Format & Monochrome FLAC Switcher Pill
                        Surface(
                            onClick = { if (track != null) showFormatSheet = true },
                            shape = CircleShape,
                            color = if (playback.currentStream?.isFlac == true) {
                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.90f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (playback.currentStream?.isFlac == true) {
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (playback.isSwitchingFormat) {
                                    AeriMorphLoader(
                                        size = 12.dp,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                                Text(
                                    text = badgeText,
                                    style = NekoMonoStyle,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Rounded.SwapHoriz,
                                    contentDescription = "Switch audio format",
                                    tint = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f),
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = {
                            activePanel = if (activePanel == NowPlayingPanel.LYRICS) NowPlayingPanel.PLAYER else NowPlayingPanel.LYRICS
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Lyrics,
                            contentDescription = "Lyrics",
                            tint = if (activePanel == NowPlayingPanel.LYRICS) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            activePanel = if (activePanel == NowPlayingPanel.RELATED) NowPlayingPanel.PLAYER else NowPlayingPanel.RELATED
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = "Related",
                            tint = if (activePanel == NowPlayingPanel.RELATED) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            activePanel = if (activePanel == NowPlayingPanel.QUEUE) NowPlayingPanel.PLAYER else NowPlayingPanel.QUEUE
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "Queue",
                            tint = if (activePanel == NowPlayingPanel.QUEUE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Subtle live banner showing mid-song FLAC lookup / switch / graceful fallback status
                AnimatedVisibility(
                    visible = !playback.formatNotice.isNullOrBlank(),
                    enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 2 },
                    exit = fadeOut(tween(160))
                ) {
                    Surface(
                        onClick = { viewModel.playbackController.dismissFormatNotice() },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .padding(horizontal = 20.dp, vertical = 2.dp)
                            .fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.HighQuality,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = playback.formatNotice.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (track == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Nothing is currently playing.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    return@Column
                }

                val isDownloaded = downloads.any { it.track.id == track.id }
                val rating = ratings[track.id] ?: SongRatingState.NONE
                val motionEnabled = LocalAeriMotionEnabled.current

                // Aeri `nowplaying.rs::panel_motion` smooth cross-transition between Player / Lyrics / Queue / Related
                AnimatedContent(
                    targetState = activePanel,
                    transitionSpec = {
                        if (motionEnabled) {
                            (fadeIn(tween(260, delayMillis = 60, easing = { AeriMotionMath.easeOut(it) })) +
                                slideInVertically(tween(300, easing = { AeriMotionMath.easeOutQuint(it) })) { (it * 0.06f).toInt() })
                                .togetherWith(
                                    fadeOut(tween(150, easing = { AeriMotionMath.easeOut(it) })) +
                                        slideOutVertically(tween(160)) { -(it * 0.04f).toInt() }
                                )
                                .using(SizeTransform(clip = false))
                        } else {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        }
                    },
                    label = "nowPlayingPanelMotion",
                    modifier = Modifier.weight(1f)
                ) { panel ->
                when (panel) {
                    NowPlayingPanel.PLAYER -> {
                        val density = LocalDensity.current
                        val configuration = LocalConfiguration.current
                        val scope = rememberCoroutineScope()
                        val bannerSizeDp = remember(configuration.screenWidthDp, configuration.screenHeightDp) {
                            PlayerBannerMath.computeBannerSizeDp(
                                screenWidthDp = configuration.screenWidthDp.toFloat(),
                                screenHeightDp = configuration.screenHeightDp.toFloat()
                            ).dp
                        }
                        val artDragX = remember { Animatable(0f) }
                        val artDragY = remember { Animatable(0f) }
                        var bannerFeedback by remember { mutableStateOf<BannerGestureFeedback?>(null) }
                        var feedbackSeq by remember { mutableLongStateOf(0L) }

                        LaunchedEffect(bannerFeedback?.seq) {
                            if (bannerFeedback != null) {
                                delay(560L)
                                bannerFeedback = null
                            }
                        }

                        // Subtle Aeri cover scale settle when paused (0.94x) vs playing (1.0x)
                        val artPlayScale by animateFloatAsState(
                            targetValue = if (playback.isPlaying) 1.0f else 0.94f,
                            animationSpec = NekoExpressiveMotion.defaultSpatial(),
                            label = "heroArtPlayScale"
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceEvenly
                        ) {
                            // Modestly larger responsive banner with:
                            // - Single tap: show song lyrics
                            // - Double tap left / center / right: -5s / play-pause / +5s (no single-tap conflict)
                            // - Swipe left/right: skip track; swipe down: collapse player
                            Box(
                                modifier = Modifier
                                    .size(bannerSizeDp)
                                    .graphicsLayer {
                                        val s = if (motionEnabled) artPlayScale else 1f
                                        scaleX = s
                                        scaleY = s
                                        translationX = artDragX.value
                                        translationY = artDragY.value
                                        rotationZ = (artDragX.value / 36f).coerceIn(-6f, 6f)
                                    }
                                    .pointerInput(track.id) {
                                        detectTapGestures(
                                            onTap = {
                                                activePanel = NowPlayingPanel.LYRICS
                                            },
                                            onDoubleTap = { offset ->
                                                val zone = PlayerBannerMath.classifyDoubleTapZone(
                                                    tapX = offset.x,
                                                    widthPx = size.width.toFloat()
                                                )
                                                val seq = ++feedbackSeq
                                                when (PlayerBannerMath.actionForZone(zone)) {
                                                    BannerDoubleTapAction.SEEK_BACK_5S -> {
                                                        viewModel.playbackController.seekBack(PlayerBannerMath.DOUBLE_TAP_SEEK_MS)
                                                        bannerFeedback = BannerGestureFeedback(zone, "-5s", seq = seq)
                                                    }
                                                    BannerDoubleTapAction.TOGGLE_PLAY_PAUSE -> {
                                                        val willPlay = !viewModel.playbackController.state.value.isPlaying
                                                        viewModel.playbackController.togglePlayPause()
                                                        bannerFeedback = BannerGestureFeedback(
                                                            zone = zone,
                                                            label = if (willPlay) "Play" else "Pause",
                                                            isPlayingAfterToggle = willPlay,
                                                            seq = seq
                                                        )
                                                    }
                                                    BannerDoubleTapAction.SEEK_FORWARD_5S -> {
                                                        viewModel.playbackController.seekForward(PlayerBannerMath.DOUBLE_TAP_SEEK_MS)
                                                        bannerFeedback = BannerGestureFeedback(zone, "+5s", seq = seq)
                                                    }
                                                }
                                            }
                                        )
                                    }
                                    .pointerInput(track.id) {
                                        var startMs = 0L
                                        var totalX = 0f
                                        var totalY = 0f
                                        detectDragGestures(
                                            onDragStart = {
                                                startMs = System.currentTimeMillis()
                                                totalX = 0f
                                                totalY = 0f
                                            },
                                            onDragCancel = {
                                                scope.launch {
                                                    artDragX.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 480f))
                                                    artDragY.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 480f))
                                                }
                                            },
                                            onDragEnd = {
                                                val elapsed = System.currentTimeMillis() - startMs
                                                val dxDp = with(density) { totalX.toDp().value }
                                                val dyDp = with(density) { totalY.toDp().value }
                                                if (AeriMotionMath.detectBarVerticalSwipe(dxDp, dyDp, elapsed) == 1) {
                                                    onDismiss()
                                                } else if (abs(dxDp) >= 68f && abs(dxDp) > abs(dyDp) * 1.3f) {
                                                    if (dxDp < 0f) {
                                                        viewModel.playbackController.skipNext()
                                                    } else {
                                                        viewModel.playbackController.skipPrevious()
                                                    }
                                                }
                                                scope.launch {
                                                    artDragX.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 480f))
                                                    artDragY.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 480f))
                                                }
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                totalX += dragAmount.x
                                                totalY += dragAmount.y
                                                scope.launch {
                                                    if (abs(totalX) >= abs(totalY)) {
                                                        artDragX.snapTo((totalX * 0.45f).coerceIn(-160f, 160f))
                                                        artDragY.snapTo(0f)
                                                    } else if (totalY > 0f) {
                                                        artDragY.snapTo((totalY * 0.45f).coerceIn(0f, 140f))
                                                        artDragX.snapTo(0f)
                                                    }
                                                }
                                            }
                                        )
                                    }
                                    .shadow(22.dp, RoundedCornerShape(24.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(24.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                AeriCoverFadeArtwork(
                                    url = track.thumbnailUrl,
                                    contentDescription = track.title,
                                    size = bannerSizeDp,
                                    cornerRadius = 24.dp
                                )
                                BannerGestureFeedbackOverlay(feedback = bannerFeedback)
                            }

                            // Song Info + Like / Dislike / Download
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.headlineMedium,
                                        maxLines = 1,
                                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = track.artistLine,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .weight(1f, fill = false)
                                                .clickable(enabled = track.artists.firstOrNull()?.id != null) {
                                                    track.artists.firstOrNull()?.id?.let {
                                                        onDismiss()
                                                        onOpenArtist(it)
                                                    }
                                                }
                                        )
                                        track.albumName?.let { albumName ->
                                            Text(" • ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(
                                                text = albumName,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .weight(1f, fill = false)
                                                    .clickable(enabled = track.albumId != null) {
                                                        track.albumId?.let {
                                                            onDismiss()
                                                            onOpenAlbum(it)
                                                        }
                                                    }
                                            )
                                        }
                                    }
                                }
                                if (account.signedIn) {
                                    IconButton(onClick = { viewModel.toggleLike(track) }, modifier = Modifier.size(38.dp)) {
                                        Icon(
                                            imageVector = if (rating == SongRatingState.LIKE) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                                            contentDescription = "Like track",
                                            tint = if (rating == SongRatingState.LIKE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { viewModel.toggleDislike(track) }, modifier = Modifier.size(38.dp)) {
                                        Icon(
                                            imageVector = if (rating == SongRatingState.DISLIKE) Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownOffAlt,
                                            contentDescription = "Dislike track",
                                            tint = if (rating == SongRatingState.DISLIKE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(onClick = { viewModel.downloadTrack(track) }, modifier = Modifier.size(38.dp)) {
                                    Icon(
                                        imageVector = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                        contentDescription = "Download track",
                                        tint = if (isDownloaded) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (playback.errorMessage != null) {
                                Text(
                                    text = playback.errorMessage!!,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }

                            // Seek Slider + Monospace Timestamps
                            val duration = playback.durationMs.coerceAtLeast(1L)
                            val displayedPos = if (draggingSlider) sliderPosMs.toLong() else playback.positionMs
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Slider(
                                    value = displayedPos.toFloat().coerceIn(0f, duration.toFloat()),
                                    onValueChange = {
                                        draggingSlider = true
                                        sliderPosMs = it
                                    },
                                    onValueChangeFinished = {
                                        draggingSlider = false
                                        viewModel.playbackController.seekTo(sliderPosMs.toLong())
                                    },
                                    valueRange = 0f..duration.toFloat()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(formatDurationMs(displayedPos), style = NekoMonoStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (playback.abLoop.startMs != null) {
                                        val aStr = formatDurationMs(playback.abLoop.startMs!!)
                                        val bStr = playback.abLoop.endMs?.let { formatDurationMs(it) } ?: "…"
                                        Text("Loop $aStr → $bStr", style = NekoMonoStyle, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Text(formatDurationMs(playback.durationMs), style = NekoMonoStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }

                            // Primary Transport Controls
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { viewModel.playbackController.skipPrevious() }, modifier = Modifier.size(46.dp)) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(32.dp))
                                }
                                IconButton(onClick = { viewModel.playbackController.seekBack() }, modifier = Modifier.size(46.dp)) {
                                    Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10 seconds", modifier = Modifier.size(28.dp))
                                }
                                // Material 3 Expressive morphing Play/Pause hero button (squircle while playing <-> circle while paused)
                                val heroPlayCorner by animateDpAsState(
                                    targetValue = if (playback.isPlaying) 22.dp else 34.dp,
                                    animationSpec = NekoExpressiveMotion.morphCornerSpec(),
                                    label = "heroPlayMorph"
                                )
                                FilledIconButton(
                                    onClick = { viewModel.playbackController.togglePlayPause() },
                                    shape = RoundedCornerShape(heroPlayCorner),
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.size(68.dp)
                                ) {
                                    if (playback.isBuffering) {
                                        AeriMorphLoader(
                                            size = 28.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (playback.isPlaying) "Pause" else "Play",
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }
                                }
                                IconButton(onClick = { viewModel.playbackController.seekForward() }, modifier = Modifier.size(46.dp)) {
                                    Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", modifier = Modifier.size(28.dp))
                                }
                                IconButton(onClick = { viewModel.playbackController.skipNext() }, modifier = Modifier.size(46.dp)) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(32.dp))
                                }
                            }

                            // Secondary Pill Tools Row
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item {
                                    val partyLabel = if (partyState.isInParty) {
                                        "Party ${partyState.members.size}/${PartyProtocol.MAX_PARTICIPANTS}"
                                    } else {
                                        "Party"
                                    }
                                    NowPlayingToolPill(
                                        icon = Icons.Rounded.Groups,
                                        label = partyLabel,
                                        tint = if (partyState.isInParty) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        active = partyState.isInParty,
                                        onClick = onOpenListeningParty
                                    )
                                }
                                item {
                                    NowPlayingToolPill(
                                        icon = Icons.Rounded.Shuffle,
                                        label = "Shuffle",
                                        tint = if (playback.shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        active = playback.shuffleEnabled,
                                        onClick = { viewModel.playbackController.toggleShuffle() }
                                    )
                                }
                                item {
                                    val speedLabel = if (playback.playbackSpeed == 1.0f && playback.playbackPitch == 1.0f) "1.0x" else "%.2gx".format(playback.playbackSpeed)
                                    NowPlayingToolPill(
                                        icon = Icons.Rounded.Speed,
                                        label = speedLabel,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        active = playback.playbackSpeed != 1.0f || playback.playbackPitch != 1.0f,
                                        onClick = { showSpeedDialog = true }
                                    )
                                }
                                item {
                                    val sleepLabel = when {
                                        playback.sleepAtTrackEnd -> "Track end"
                                        playback.sleepTimerEndMs != null -> {
                                            val mins = (((playback.sleepTimerEndMs!! - System.currentTimeMillis()) / 60_000L) + 1L).coerceAtLeast(1L)
                                            "${mins}m"
                                        }
                                        else -> "Sleep Timer"
                                    }
                                    NowPlayingToolPill(
                                        icon = Icons.Rounded.Bedtime,
                                        label = sleepLabel,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        active = playback.sleepAtTrackEnd || playback.sleepTimerEndMs != null,
                                        onClick = { showSleepDialog = true }
                                    )
                                }
                                item {
                                    NowPlayingToolPill(
                                        icon = Icons.Rounded.Loop,
                                        label = if (playback.abLoop.isActive) "A-B On" else "A-B Loop",
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        active = playback.abLoop.isActive,
                                        onClick = { showAbLoopDialog = true }
                                    )
                                }
                                item {
                                    NowPlayingToolPill(
                                        icon = Icons.Rounded.Info,
                                        label = "Credits",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        active = false,
                                        onClick = {
                                            viewModel.loadCredits(track.id)
                                            showCreditsDialog = true
                                        }
                                    )
                                }
                                item {
                                    val (repIcon, repLabel) = when (playback.repeatMode) {
                                        RepeatMode.OFF -> Icons.Rounded.Repeat to "Repeat"
                                        RepeatMode.ALL -> Icons.Rounded.Repeat to "Repeat All"
                                        RepeatMode.ONE -> Icons.Rounded.RepeatOne to "Repeat One"
                                    }
                                    NowPlayingToolPill(
                                        icon = repIcon,
                                        label = repLabel,
                                        tint = if (playback.repeatMode != RepeatMode.OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        active = playback.repeatMode != RepeatMode.OFF,
                                        onClick = { viewModel.playbackController.cycleRepeatMode() }
                                    )
                                }
                            }
                        }
                    }

                    NowPlayingPanel.LYRICS -> {
                        LyricsPanelContent(
                            lyricsState = lyricsState,
                            isPlaying = playback.isPlaying,
                            positionMs = playback.positionMs + lyricsOffsetMs,
                            offsetMs = lyricsOffsetMs,
                            onChangeOffset = { delta ->
                                lyricsOffsetMs = (lyricsOffsetMs + delta).coerceIn(-2_000L, 2_000L)
                            },
                            onOpenManualSearch = { showManualLyricsDialog = true },
                            onSeek = { viewModel.playbackController.seekTo((it - lyricsOffsetMs).coerceAtLeast(0L)) },
                            onBackToPlayer = { activePanel = NowPlayingPanel.PLAYER }
                        )
                    }

                    NowPlayingPanel.QUEUE -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)
                            ) {
                                item(key = "q_now_hdr") {
                                    Text(
                                        "NOW PLAYING",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                    )
                                }
                                item(key = "q_now_item") {
                                    TrackRow(
                                        track = track,
                                        isPlaying = true,
                                        isActivelyPlaying = playback.isPlaying,
                                        onClick = { activePanel = NowPlayingPanel.PLAYER }
                                    )
                                }
                                item(key = "q_up_hdr") {
                                    Text(
                                        "UP NEXT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
                                    )
                                }
                                itemsIndexed(playback.queue, key = { idx, t -> "q_${t.id}_$idx" }) { idx, item ->
                                    if (idx != playback.currentIndex) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aeriArrive(seq = idx, riseDp = 12.dp, groupKey = "queue_${track.id}"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TrackRow(
                                                track = item,
                                                isPlaying = false,
                                                onClick = { viewModel.playbackController.playQueueIndex(idx) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(onClick = { viewModel.playbackController.removeFromQueue(idx) }) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Remove from queue", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                            BackToPlayerButton(onClick = { activePanel = NowPlayingPanel.PLAYER })
                        }
                    }

                    NowPlayingPanel.RELATED -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Box(modifier = Modifier.weight(1f)) {
                                RelatedPanelContent(
                                    state = relatedState,
                                    currentTrackId = track.id,
                                    isActivelyPlaying = playback.isPlaying,
                                    onPlayTrack = { t, list, idx -> viewModel.playbackController.playTrack(t, list, idx) },
                                    onOpenAlbum = { id -> onDismiss(); onOpenAlbum(id) },
                                    onOpenPlaylist = { id -> onDismiss(); onOpenPlaylist(id) },
                                    onOpenArtist = { id -> onDismiss(); onOpenArtist(id) }
                                )
                            }
                            BackToPlayerButton(onClick = { activePanel = NowPlayingPanel.PLAYER })
                        }
                    }
                }
                }
            }
        }
    }

    // ---- Dialogs ----
    if (showSpeedDialog) {
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            title = { Text("Playback Speed & Pitch") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Speed: %.2fx".format(playback.playbackSpeed), style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = playback.playbackSpeed,
                        onValueChange = { viewModel.playbackController.setPlaybackSpeed((it * 20f).roundToInt() / 20f) },
                        valueRange = 0.5f..2.0f
                    )
                    Text("Pitch: %.2fx".format(playback.playbackPitch), style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = playback.playbackPitch,
                        onValueChange = { viewModel.playbackController.setPlaybackPitch((it * 20f).roundToInt() / 20f) },
                        valueRange = 0.5f..2.0f
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.75f, 1.0f, 1.25f, 1.5f).forEach { preset ->
                            FilterChip(
                                selected = playback.playbackSpeed == preset && playback.playbackPitch == 1.0f,
                                onClick = {
                                    viewModel.playbackController.setPlaybackSpeed(preset)
                                    viewModel.playbackController.setPlaybackPitch(1.0f)
                                },
                                label = { Text("${preset}x") }
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSpeedDialog = false }) { Text("Done") } },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.playbackController.setPlaybackSpeed(1.0f)
                    viewModel.playbackController.setPlaybackPitch(1.0f)
                }) { Text("Reset") }
            }
        )
    }

    if (showSleepDialog) {
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            title = { Text("Neko Sleep Timer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15, 30, 45, 60).forEach { mins ->
                        TextButton(
                            onClick = { viewModel.playbackController.setSleepTimerMinutes(mins); showSleepDialog = false },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("$mins minutes") }
                    }
                    TextButton(
                        onClick = { viewModel.playbackController.setSleepAtEndOfTrack(); showSleepDialog = false },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("End of current track") }
                    TextButton(
                        onClick = { viewModel.playbackController.cancelSleepTimer(); showSleepDialog = false },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Turn off sleep timer") }
                }
            },
            confirmButton = { TextButton(onClick = { showSleepDialog = false }) { Text("Close") } }
        )
    }

    if (showAbLoopDialog) {
        AlertDialog(
            onDismissRequest = { showAbLoopDialog = false },
            title = { Text("A-B Section Loop") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val aLabel = playback.abLoop.startMs?.let { formatDurationMs(it) } ?: "Not set"
                    val bLabel = playback.abLoop.endMs?.let { formatDurationMs(it) } ?: "Not set"
                    Text("Point A: $aLabel   ·   Point B: $bLabel", style = NekoMonoStyle)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = playback.abLoop.startMs != null,
                            onClick = { viewModel.playbackController.setLoopPointA() },
                            label = { Text("Set A (${formatDurationMs(playback.positionMs)})") }
                        )
                        FilterChip(
                            selected = playback.abLoop.endMs != null,
                            onClick = { viewModel.playbackController.setLoopPointB() },
                            label = { Text("Set B") }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAbLoopDialog = false }) { Text("Done") } },
            dismissButton = {
                TextButton(onClick = { viewModel.playbackController.clearAbLoop(); showAbLoopDialog = false }) { Text("Clear loop") }
            }
        )
    }

    if (showCreditsDialog) {
        AlertDialog(
            onDismissRequest = { showCreditsDialog = false },
            title = { Text("Song Credits") },
            text = {
                when {
                    creditsLoading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    credits.isEmpty() -> Text("No credits listed for this track on YouTube Music.")
                    else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        credits.forEach { c ->
                            Column {
                                Text(c.role, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(c.names.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCreditsDialog = false }) { Text("Close") } }
        )
    }

    if (showFormatSheet && track != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val curStream = playback.currentStream
        val currentChoice = when {
            curStream == null -> null
            (curStream.isFlac || curStream.sourceClient.startsWith("monochrome")) && (curStream.bitDepth ?: 16) >= 24 ->
                AudioFormatChoice.HI_RES_FLAC
            curStream.isFlac || curStream.sourceClient.startsWith("monochrome") ->
                AudioFormatChoice.LOSSLESS_FLAC
            curStream.isOpus -> AudioFormatChoice.OPUS
            else -> AudioFormatChoice.AAC
        }

        ModalBottomSheet(
            onDismissRequest = { showFormatSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Audio Format & Source", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Switches seamlessly at ${formatDurationMs(playback.positionMs)} — never restarts from 0:00",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showFormatSheet = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close audio format switcher")
                    }
                }

                curStream?.let { s ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Active Stream", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = s.qualityLabel.uppercase(),
                                style = NekoMonoStyle,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                AudioFormatChoice.entries.forEach { choice ->
                    val selected = choice == currentChoice
                    val isFlacOption = choice == AudioFormatChoice.HI_RES_FLAC || choice == AudioFormatChoice.LOSSLESS_FLAC
                    Surface(
                        onClick = {
                            showFormatSheet = false
                            viewModel.playbackController.switchAudioFormat(choice)
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = if (selected) {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
                        } else {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(choice.label, style = MaterialTheme.typography.titleMedium)
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isFlacOption) {
                                            MaterialTheme.colorScheme.tertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        }
                                    ) {
                                        Text(
                                            text = choice.badge,
                                            style = NekoMonoStyle,
                                            color = if (isFlacOption) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = choice.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Active format",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }

                if (!MonochromeSessionHelper.hasActiveSession(context)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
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
                                    "Complete a quick 1-step check to stream native 16/24-bit FLAC.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                )
                            }
                            Button(
                                onClick = {
                                    showFormatSheet = false
                                    onOpenMonochromeVerify()
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text("Enable", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                Text(
                    text = "If a track is unavailable in FLAC, Nekoplay automatically continues playing in Opus or AAC while letting you switch formats freely.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showManualLyricsDialog && track != null) {
        var titleInput by remember(track.id) { mutableStateOf(track.title) }
        var artistInput by remember(track.id) { mutableStateOf(track.artistLine) }
        AlertDialog(
            onDismissRequest = { showManualLyricsDialog = false },
            title = { Text("Search Lyrics Manually") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Song title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = artistInput,
                        onValueChange = { artistInput = it },
                        label = { Text("Artist") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showManualLyricsDialog = false
                    viewModel.searchLyricsManual(track, titleInput, artistInput)
                }) { Text("Search") }
            },
            dismissButton = { TextButton(onClick = { showManualLyricsDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun NowPlayingToolPill(
    icon: ImageVector,
    label: String,
    tint: Color,
    active: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f),
        border = if (active) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun BackToPlayerButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .height(44.dp)
    ) {
        Text("Back to Player", style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun LyricsPanelContent(
    lyricsState: LyricsUiState,
    isPlaying: Boolean,
    positionMs: Long,
    offsetMs: Long,
    onChangeOffset: (Long) -> Unit,
    onOpenManualSearch: () -> Unit,
    onSeek: (Long) -> Unit,
    onBackToPlayer: () -> Unit
) {
    var selectedSourceIdx by remember(lyricsState.videoId) { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val motionEnabled = LocalAeriMotionEnabled.current

    Column(modifier = Modifier.fillMaxSize()) {
        // Redesigned Sync Pill & Search Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = { onChangeOffset(-200L) },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text("-0.2s", style = NekoMonoStyle, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
                Text("%+.1fs".format(offsetMs / 1000f), style = NekoMonoStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(
                    onClick = { onChangeOffset(200L) },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text("+0.2s", style = NekoMonoStyle, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
            FilledIconButton(
                onClick = onOpenManualSearch,
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = "Search lyrics", modifier = Modifier.size(18.dp))
            }
        }

        if (lyricsState.bundle != null && lyricsState.bundle.sources.size > 1) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(lyricsState.bundle.sources) { idx, src ->
                    NekoPillChip(
                        label = "${src.provider} (${src.syncKind})",
                        selected = idx == selectedSourceIdx,
                        onClick = { selectedSourceIdx = idx }
                    )
                }
            }
        }

        // Translucent Rounded Lyrics Card with full Aeri `karaoke.rs` physics.
        // Double-tapping anywhere on the lyrics card returns to the music banner and artwork.
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.62f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .pointerInput(onBackToPlayer) {
                    detectTapGestures(onDoubleTap = { onBackToPlayer() })
                }
        ) {
            when {
                lyricsState.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AeriMorphLoader(size = 38.dp, color = MaterialTheme.colorScheme.primary)
                }
                lyricsState.error != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(lyricsState.error, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                lyricsState.bundle == null || lyricsState.bundle.sources.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("No lyrics found — tap the search icon above.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> {
                    val sources = lyricsState.bundle.sources
                    val source = sources[selectedSourceIdx.coerceIn(0, sources.lastIndex)]
                    val displayLines = remember(source) { source.lines.filter { it.text.isNotBlank() } }
                    val hasRichWords = remember(displayLines) { displayLines.any { it.words.isNotEmpty() } }
                    // Aeri `karaoke.rs` timing lead: 150ms for rich word-sync, 115ms for line-sync
                    val leadMs = if (hasRichWords) AeriMotionMath.KARAOKE_RICHSYNC_OFFSET_MS else AeriMotionMath.KARAOKE_LINE_OFFSET_MS
                    val syncedPosMs = positionMs + leadMs
                    val activeLineIndex = remember(syncedPosMs, displayLines, source.isSynced) {
                        if (!source.isSynced) -1
                        else displayLines.indexOfLast { it.startMs.toLong() <= syncedPosMs }
                    }
                    // Detect intro instrumental break (>= 4s before first lyric)
                    val firstStartMs = displayLines.firstOrNull()?.startMs?.toLong() ?: 0L
                    val showIntroDots = source.isSynced && firstStartMs >= 4_000L && syncedPosMs < firstStartMs

                    LaunchedEffect(activeLineIndex) {
                        if (activeLineIndex >= 0 && !listState.isScrollInProgress) {
                            listState.animateScrollToItem((activeLineIndex - 2).coerceAtLeast(0))
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(20.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        if (showIntroDots) {
                            item(key = "karaoke_intro_dots") {
                                AeriInstrumentalBreakDots(
                                    progress = (syncedPosMs.toFloat() / firstStartMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                                    isPlaying = isPlaying,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        itemsIndexed(displayLines, key = { idx, l -> "lyr_${l.startMs}_$idx" }) { idx, line ->
                            val isActive = idx == activeLineIndex
                            val distance = if (source.isSynced && activeLineIndex >= 0) abs(idx - activeLineIndex) else 0
                            val (targetAlpha, targetBlurDp) = if (source.isSynced && activeLineIndex >= 0) {
                                AeriMotionMath.neighborDepthStyle(distance)
                            } else {
                                1f to 0f
                            }

                            // Aeri `karaoke.rs`: 0.95 -> 1.0 scale over 166ms when active, smooth neighbor fade/blur
                            val lineScale by animateFloatAsState(
                                targetValue = if (!source.isSynced || isActive) AeriMotionMath.KARAOKE_SCALE_ACTIVE else AeriMotionMath.KARAOKE_SCALE_REST,
                                animationSpec = tween(
                                    durationMillis = if (motionEnabled) AeriMotionMath.KARAOKE_SCALE_MS else 0,
                                    easing = { AeriMotionMath.EASE.at(it) }
                                ),
                                label = "karaokeLineScale"
                            )
                            val lineAlpha by animateFloatAsState(
                                targetValue = targetAlpha,
                                animationSpec = tween(
                                    durationMillis = if (motionEnabled) 280 else 0,
                                    easing = { AeriMotionMath.easeOut(it) }
                                ),
                                label = "karaokeLineAlpha"
                            )
                            val blurDp by animateDpAsState(
                                targetValue = if (motionEnabled) targetBlurDp.dp else 0.dp,
                                animationSpec = tween(durationMillis = if (motionEnabled) 260 else 0),
                                label = "karaokeLineBlur"
                            )

                            val primaryColor = MaterialTheme.colorScheme.primary
                            val pastColor = MaterialTheme.colorScheme.outline
                            val futureColor = MaterialTheme.colorScheme.onSurfaceVariant

                            val lineModifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = lineScale
                                    scaleY = lineScale
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                    alpha = lineAlpha
                                }
                                .then(
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.2.dp && !listState.isScrollInProgress) {
                                        Modifier.blur(blurDp)
                                    } else {
                                        Modifier
                                    }
                                )

                            Column {
                                if (isActive && line.words.isNotEmpty()) {
                                    AeriKaraokeWordLine(
                                        words = line.words,
                                        positionMs = positionMs,
                                        activeColor = primaryColor,
                                        dimColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                                        style = MaterialTheme.typography.headlineMedium,
                                        enabled = source.isSynced && line.startMs >= 0,
                                        onClick = { onSeek(line.startMs.toLong()) },
                                        onDoubleTap = onBackToPlayer,
                                        modifier = lineModifier
                                    )
                                } else {
                                    val canSeekLine = source.isSynced && line.startMs >= 0
                                    Text(
                                        text = line.text,
                                        style = if (isActive) {
                                            MaterialTheme.typography.headlineMedium
                                        } else {
                                            MaterialTheme.typography.titleLarge
                                        },
                                        color = when {
                                            isActive -> primaryColor
                                            source.isSynced && activeLineIndex >= 0 && idx < activeLineIndex -> pastColor
                                            else -> futureColor
                                        },
                                        modifier = lineModifier.pointerInput(canSeekLine, line.startMs, onBackToPlayer) {
                                            detectTapGestures(
                                                onTap = {
                                                    if (canSeekLine) {
                                                        onSeek(line.startMs.toLong())
                                                    }
                                                },
                                                onDoubleTap = { onBackToPlayer() }
                                            )
                                        }
                                    )
                                }

                                // Instrumental interlude breathing dots between verses when gap >= 6s
                                val nextLine = displayLines.getOrNull(idx + 1)
                                if (isActive && source.isSynced && nextLine != null) {
                                    val lineEndMs = if (line.durationMs > 0) line.startMs.toLong() + line.durationMs.toLong() else line.startMs.toLong() + 3_000L
                                    val gapMs = nextLine.startMs.toLong() - lineEndMs
                                    if (gapMs >= 5_000L && syncedPosMs > lineEndMs && syncedPosMs < nextLine.startMs.toLong()) {
                                        AeriInstrumentalBreakDots(
                                            progress = ((syncedPosMs - lineEndMs).toFloat() / gapMs.toFloat()).coerceIn(0f, 1f),
                                            isPlaying = isPlaying,
                                            color = primaryColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        BackToPlayerButton(onClick = onBackToPlayer)
    }
}

@Composable
private fun RelatedPanelContent(
    state: RelatedUiState,
    currentTrackId: String,
    isActivelyPlaying: Boolean,
    onPlayTrack: (Track, List<Track>, Int) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit
) {
    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AeriMorphLoader(size = 38.dp, color = MaterialTheme.colorScheme.primary)
        }
        state.error != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(state.error, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.shelves.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("No related recommendations found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)
            ) {
                itemsIndexed(state.shelves, key = { i, s -> "rel_${s.title}_$i" }) { shelfIdx, shelf ->
                    Column(
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .aeriArrive(seq = shelfIdx, riseDp = 14.dp, groupKey = "rel_$currentTrackId")
                    ) {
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
                                    itemsIndexed(c.cards) { cIdx, card ->
                                        MediaCard(
                                            card = card,
                                            modifier = Modifier.aeriArrive(seq = cIdx, riseDp = 12.dp, groupKey = "rel_c_${shelf.title}"),
                                            onClick = {
                                                when (val t = card.target) {
                                                    is CardTarget.Song -> onPlayTrack(t.track, listOf(t.track), 0)
                                                    is CardTarget.Album -> onOpenAlbum(t.id)
                                                    is CardTarget.Playlist -> onOpenPlaylist(t.id)
                                                    is CardTarget.Artist -> onOpenArtist(t.id)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                            is ShelfContent.Songs -> {
                                c.tracks.forEachIndexed { idx, t ->
                                    TrackRow(
                                        track = t,
                                        isPlaying = t.id == currentTrackId,
                                        isActivelyPlaying = isActivelyPlaying,
                                        onClick = { onPlayTrack(t, c.tracks, idx) },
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
