package com.nekoplay.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import com.nekoplay.app.ui.theme.NekoExpressiveMotion
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nekoplay.app.domain.CardItem
import com.nekoplay.app.domain.PlaybackState
import com.nekoplay.app.domain.Track
import com.nekoplay.app.ui.theme.NekoMonoStyle
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Refined outlined + translucent-fill Neko mascot emblem matching the redesigned Nekoplay SVG.
 */
@Composable
fun NekoEmblem(
    size: Dp = 32.dp,
    tint: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = w / 36f

        val head = Path().apply {
            moveTo(7f * s, 14f * s)
            lineTo(9f * s, 5f * s)
            lineTo(15f * s, 10.5f * s)
            cubicTo(16f * s, 10.2f * s, 17f * s, 10f * s, 18f * s, 10f * s)
            cubicTo(19f * s, 10f * s, 20f * s, 10.2f * s, 21f * s, 10.5f * s)
            lineTo(27f * s, 5f * s)
            lineTo(29f * s, 14f * s)
            cubicTo(30.2f * s, 15.8f * s, 31f * s, 18f * s, 31f * s, 20.5f * s)
            cubicTo(31f * s, 26.8f * s, 25.2f * s, 31f * s, 18f * s, 31f * s)
            cubicTo(10.8f * s, 31f * s, 5f * s, 26.8f * s, 5f * s, 20.5f * s)
            cubicTo(5f * s, 18f * s, 5.8f * s, 15.8f * s, 7f * s, 14f * s)
            close()
        }
        drawPath(head, color = tint.copy(alpha = 0.18f))
        drawPath(
            path = head,
            color = tint,
            style = Stroke(width = 2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Happy eyes
        drawCircle(color = tint, radius = 1.85f * s, center = Offset(13.5f * s, 19.5f * s))
        drawCircle(color = tint, radius = 1.85f * s, center = Offset(22.5f * s, 19.5f * s))

        // Cute "ω" cat smile
        val smile = Path().apply {
            moveTo(14.5f * s, 23.2f * s)
            cubicTo(15.3f * s, 24.4f * s, 16.8f * s, 24.4f * s, 18f * s, 23f * s)
            cubicTo(19.2f * s, 24.4f * s, 20.7f * s, 24.4f * s, 21.5f * s, 23.2f * s)
        }
        drawPath(
            path = smile,
            color = tint,
            style = Stroke(width = 1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

/**
 * Animated ambient 3-orb radial backdrop for Now Playing.
 * Automatically freezes when paused so zero GPU frames are wasted.
 */
@Composable
fun NekoAmbientBackdrop(
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val background = MaterialTheme.colorScheme.background

    val phase = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "neko_ambient")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 15_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ambient_phase"
        ).value
    } else {
        0.55f
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = background)
        val cx1 = size.width * (0.24f + 0.16f * cos(phase))
        val cy1 = size.height * (0.18f + 0.08f * sin(phase))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(cx1, cy1),
                radius = size.width * 0.85f
            ),
            radius = size.width * 0.85f,
            center = Offset(cx1, cy1)
        )
        val cx2 = size.width * (0.78f + 0.14f * sin(phase * 0.85f))
        val cy2 = size.height * (0.44f + 0.10f * cos(phase * 0.85f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondary.copy(alpha = 0.22f), Color.Transparent),
                center = Offset(cx2, cy2),
                radius = size.width * 0.80f
            ),
            radius = size.width * 0.80f,
            center = Offset(cx2, cy2)
        )
        val cx3 = size.width * (0.42f + 0.12f * cos(phase * 1.15f))
        val cy3 = size.height * (0.84f + 0.06f * sin(phase * 1.15f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(tertiary.copy(alpha = 0.16f), Color.Transparent),
                center = Offset(cx3, cy3),
                radius = size.width * 0.72f
            ),
            radius = size.width * 0.72f,
            center = Offset(cx3, cy3)
        )
    }
}

@Composable
fun ArtworkImage(
    url: String?,
    contentDescription: String?,
    size: Dp,
    round: Boolean = false,
    cornerRadius: Dp = 14.dp,
    modifier: Modifier = Modifier
) {
    val shape = if (round) CircleShape else RoundedCornerShape(cornerRadius)
    val motionEnabled = LocalAeriMotionEnabled.current
    var loaded by remember(url) { mutableStateOf(url.isNullOrBlank()) }
    val context = LocalContext.current

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        if (!loaded && !url.isNullOrBlank()) {
            // Aeri `paint_remote` shimmer while image downloads
            AeriShimmerBox(
                modifier = Modifier.fillMaxSize(),
                shape = if (round) RoundedCornerShape(999.dp) else RoundedCornerShape(cornerRadius)
            )
        }
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f),
            modifier = Modifier.size(size * 0.38f)
        )
        if (!url.isNullOrBlank()) {
            val request = remember(url, motionEnabled) {
                ImageRequest.Builder(context)
                    .data(url)
                    .crossfade(if (motionEnabled) AeriMotionMath.IMAGE_FADE_MS else 0)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                onError = { loaded = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Pill chip matching the redesigned Nekoplay filter chips (filled primary when selected,
 * `surfaceContainer` with `outlineVariant` border when unselected).
 */
@Composable
fun NekoPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

/**
 * Card-styled TrackRow matching the redesigned Nekoplay track items, featuring a sleek
 * Material 3 ModalBottomSheet for Track Options (Play Next, Add to Queue, Add to Playlist,
 * Download Offline, Remove from Playlist, Go to Album, Go to Artist).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackRow(
    track: Track,
    isPlaying: Boolean = false,
    isActivelyPlaying: Boolean = isPlaying,
    isDownloaded: Boolean = false,
    formatBadge: String? = null,
    rank: Int? = null,
    onClick: () -> Unit,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onOpenAlbum: ((String) -> Unit)? = null,
    onOpenArtist: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var sheetOpen by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    val containerColor = if (isPlaying) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val border = if (isPlaying) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    } else {
        null
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = border,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .aeriPressScale(interactionSource, pressedScale = 0.98f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (rank != null) {
                val rankColor = when (rank) {
                    1 -> MaterialTheme.colorScheme.primary
                    2 -> MaterialTheme.colorScheme.secondary
                    3 -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(
                    text = "$rank",
                    style = NekoMonoStyle,
                    color = rankColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(24.dp)
                )
                Spacer(Modifier.width(6.dp))
            }

            Box(contentAlignment = Alignment.Center) {
                ArtworkImage(url = track.thumbnailUrl, contentDescription = track.title, size = 48.dp)
                if (isPlaying) {
                    // Aeri `track_row` cover dark veil + live 3-bar equalizer overlay
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.46f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AeriEqualizerBars(
                            isPlaying = isActivelyPlaying,
                            color = Color.White,
                            size = 20.dp
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (track.explicit) {
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Text(
                                text = "E",
                                style = NekoMonoStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (isDownloaded) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = "Downloaded offline",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = listOfNotNull(
                            track.artistLine.takeIf { it.isNotBlank() },
                            track.durationSecs?.let { formatDurationSecs(it) }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!formatBadge.isNullOrBlank()) {
                        val isLossless = formatBadge.contains("FLAC", ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isLossless) {
                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        ) {
                            Text(
                                text = formatBadge.uppercase(),
                                style = NekoMonoStyle,
                                color = if (isLossless) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            val hasMenu = onPlayNext != null || onAddToQueue != null || onAddToPlaylist != null ||
                onRemoveFromPlaylist != null || onDownload != null ||
                (onOpenAlbum != null && track.albumId != null) ||
                (onOpenArtist != null && track.artists.firstOrNull()?.id != null)

            if (isPlaying && !hasMenu) {
                AeriEqualizerBars(
                    isPlaying = isActivelyPlaying,
                    color = MaterialTheme.colorScheme.primary,
                    size = 18.dp,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            } else if (hasMenu) {
                if (isPlaying) {
                    AeriEqualizerBars(
                        isPlaying = isActivelyPlaying,
                        color = MaterialTheme.colorScheme.primary,
                        size = 16.dp,
                        modifier = Modifier.padding(end = 2.dp)
                    )
                }
                IconButton(onClick = { sheetOpen = true }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Track options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (sheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sheetOpen = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArtworkImage(url = track.thumbnailUrl, contentDescription = track.title, size = 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artistLine, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { sheetOpen = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close menu")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Spacer(Modifier.height(6.dp))

                onPlayNext?.let {
                    SheetActionItem(Icons.AutoMirrored.Rounded.PlaylistPlay, "Play Next", MaterialTheme.colorScheme.primary) {
                        sheetOpen = false; it()
                    }
                }
                onAddToQueue?.let {
                    SheetActionItem(Icons.AutoMirrored.Rounded.QueueMusic, "Add to Queue", MaterialTheme.colorScheme.secondary) {
                        sheetOpen = false; it()
                    }
                }
                onAddToPlaylist?.let {
                    SheetActionItem(Icons.AutoMirrored.Rounded.PlaylistAdd, "Add to Playlist", MaterialTheme.colorScheme.primary) {
                        sheetOpen = false; it()
                    }
                }
                onDownload?.let {
                    SheetActionItem(
                        if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                        if (isDownloaded) "Saved Offline" else "Download Offline",
                        MaterialTheme.colorScheme.tertiary
                    ) {
                        sheetOpen = false; it()
                    }
                }
                onRemoveFromPlaylist?.let {
                    SheetActionItem(Icons.Rounded.Delete, "Remove from Playlist", MaterialTheme.colorScheme.error) {
                        sheetOpen = false; it()
                    }
                }
                track.albumId?.let { albumId ->
                    onOpenAlbum?.let { open ->
                        SheetActionItem(Icons.Rounded.Album, "Go to Album", MaterialTheme.colorScheme.onSurfaceVariant) {
                            sheetOpen = false; open(albumId)
                        }
                    }
                }
                track.artists.firstOrNull()?.id?.let { artistId ->
                    onOpenArtist?.let { open ->
                        SheetActionItem(Icons.Rounded.Person, "Go to Artist", MaterialTheme.colorScheme.onSurfaceVariant) {
                            sheetOpen = false; open(artistId)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetActionItem(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Redesigned MediaCard:
 * - For round artists: clean centered circular avatar (`80dp`) with subtle ring border + centered label.
 * - For albums / playlists / songs: `surfaceContainerLow` rounded `16dp` card with `10dp` padding & `14dp` artwork.
 */
@Composable
fun MediaCard(
    card: CardItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 156.dp,
    badge: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    if (card.round) {
        Column(
            modifier = modifier
                .width(100.dp)
                .aeriPressScale(interactionSource, pressedScale = 0.95f)
                .clip(RoundedCornerShape(16.dp))
                .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
                .padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), CircleShape)
                    .padding(2.dp)
            ) {
                ArtworkImage(
                    url = card.thumbnailUrl,
                    contentDescription = card.title,
                    size = 80.dp,
                    round = true
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier
            .width(width)
            .aeriPressScale(interactionSource, pressedScale = 0.96f)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            ArtworkImage(
                url = card.thumbnailUrl,
                contentDescription = card.title,
                size = width - 20.dp,
                round = false,
                cornerRadius = 14.dp,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f)
            )
            Spacer(Modifier.height(8.dp))
            if (!badge.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (card.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = card.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Redesigned Floating MiniPlayer matching the HTML spec:
 * Rounded `20dp` `surfaceContainerHigh` card with `outlineVariant` border, `44dp` artwork,
 * Previous, filled primary circular Play/Pause (`40dp`), Next, and crisp `2.5dp` primary progress bar.
 */
@Composable
fun MiniPlayerBar(
    playback: PlaybackState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playback.currentTrack ?: return
    val progress = if (playback.durationMs > 0L) {
        (playback.positionMs.toFloat() / playback.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val smoothProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = NekoExpressiveMotion.defaultSpatial(),
        label = "miniPlayerProgress"
    )
    val playCornerRadius by animateDpAsState(
        targetValue = if (playback.isPlaying) 13.dp else 20.dp,
        animationSpec = NekoExpressiveMotion.morphCornerSpec(),
        label = "miniPlayMorph"
    )
    val vinylExtraSpace by animateDpAsState(
        targetValue = if (playback.isPlaying) 18.dp else 10.dp,
        animationSpec = NekoExpressiveMotion.defaultSpatial(),
        label = "miniVinylSpace"
    )

    // Aeri `bar_swipe.rs` (swipe UP opens Now Playing) + horizontal swipe-to-skip with rubber-band spring!
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dragOffsetX = remember { Animatable(0f) }
    val dragOffsetY = remember { Animatable(0f) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .graphicsLayer {
                translationX = dragOffsetX.value
                translationY = dragOffsetY.value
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
                            dragOffsetX.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 500f))
                            dragOffsetY.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 500f))
                        }
                    },
                    onDragEnd = {
                        val elapsed = System.currentTimeMillis() - startMs
                        val dxDp = with(density) { totalX.toDp().value }
                        val dyDp = with(density) { totalY.toDp().value }
                        val verticalSwipe = AeriMotionMath.detectBarVerticalSwipe(dxDp, dyDp, elapsed)
                        if (verticalSwipe == -1) {
                            onExpand()
                        } else if (abs(dxDp) >= 64f && abs(dxDp) > abs(dyDp) * 1.4f) {
                            if (dxDp < 0f) onSkipNext() else onSkipPrevious()
                        }
                        scope.launch {
                            dragOffsetX.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 520f))
                            dragOffsetY.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 520f))
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        totalX += dragAmount.x
                        totalY += dragAmount.y
                        scope.launch {
                            if (abs(totalX) >= abs(totalY)) {
                                dragOffsetX.snapTo((totalX * 0.38f).coerceIn(-120f, 120f))
                                dragOffsetY.snapTo(0f)
                            } else if (totalY < 0f) {
                                dragOffsetY.snapTo((totalY * 0.35f).coerceIn(-48f, 0f))
                                dragOffsetX.snapTo(0f)
                            }
                        }
                    }
                )
            },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        shadowElevation = 10.dp
    ) {
        Column(modifier = Modifier.clickable(onClick = onExpand)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(contentAlignment = Alignment.CenterStart) {
                    // Aeri `shell.rs` vinyl disc peeking out from behind artwork while playing
                    AeriSpinningVinylPeek(
                        isPlaying = playback.isPlaying,
                        accentColor = MaterialTheme.colorScheme.primary,
                        size = 44.dp
                    )
                    // Aeri `cover_fade.rs` smooth 500ms dissolve on track change
                    AeriCoverFadeArtwork(
                        url = track.thumbnailUrl,
                        contentDescription = track.title,
                        size = 44.dp,
                        cornerRadius = 14.dp
                    )
                }
                Spacer(Modifier.width(vinylExtraSpace))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                    )
                    Text(
                        text = playback.errorMessage ?: track.artistLine,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (playback.errorMessage != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onSkipPrevious, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous track",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (playback.isBuffering) {
                    Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        AeriMorphLoader(size = 24.dp, color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    FilledIconButton(
                        onClick = onTogglePlayPause,
                        shape = RoundedCornerShape(playCornerRadius),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playback.isPlaying) "Pause" else "Play"
                        )
                    }
                }
                IconButton(onClick = onSkipNext, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next track",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            LinearProgressIndicator(
                progress = { smoothProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        }
    }
}

@Composable
fun LoadingView(message: String = "Purring up your music…", modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            NekoEmblem(size = 52.dp)
            // Aeri `widgets.rs::loader` organic morphing 3->5->8->12 lobe spinner
            AeriMorphLoader(size = 38.dp, color = MaterialTheme.colorScheme.primary)
            Text(text = message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ErrorView(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            NekoEmblem(size = 56.dp, tint = MaterialTheme.colorScheme.error)
            Text(
                text = "Neko hit a snag",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(onClick = onRetry, shape = CircleShape) {
                Text("Try again")
            }
        }
    }
}

@Composable
fun EmptyView(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NekoEmblem(size = 56.dp, tint = MaterialTheme.colorScheme.primary)
                Text(text = title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (actionLabel != null && onAction != null) {
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = onAction,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(actionLabel) }
                }
            }
        }
    }
}

fun formatDurationSecs(totalSecs: Int): String {
    val s = totalSecs.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val rem = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, rem) else "%d:%02d".format(m, rem)
}

fun formatDurationMs(ms: Long): String = formatDurationSecs((ms / 1000L).toInt())
