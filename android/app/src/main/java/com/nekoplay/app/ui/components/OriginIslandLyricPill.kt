package com.nekoplay.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekoplay.app.service.LiveLyricSnapshot

/**
 * Lightweight, animated in-app Origin Island lyric pill shown cleanly while playing
 * a track with timed lyrics. Tapping opens Now Playing directly to Lyrics.
 */
@Composable
fun OriginIslandLyricPill(
    snapshot: LiveLyricSnapshot?,
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val motionEnabled = LocalAeriMotionEnabled.current
    val lyricText = snapshot?.currentLine?.takeIf { it.isNotBlank() && snapshot.isPlaying }
    val showPill = visible && lyricText != null

    AnimatedVisibility(
        visible = showPill,
        enter = fadeIn(tween(if (motionEnabled) 200 else 0)) +
            slideInVertically(tween(if (motionEnabled) 220 else 0)) { -it / 2 },
        exit = fadeOut(tween(if (motionEnabled) 150 else 0)) +
            slideOutVertically(tween(if (motionEnabled) 160 else 0)) { -it / 2 },
        modifier = modifier
            .statusBarsPadding()
            .padding(horizontal = 28.dp, vertical = 2.dp)
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = "Live lyric",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                AnimatedContent(
                    targetState = lyricText.orEmpty(),
                    transitionSpec = {
                        if (motionEnabled) {
                            (fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 })
                                .togetherWith(fadeOut(tween(130)) + slideOutVertically(tween(150)) { -it / 2 })
                        } else {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        }
                    },
                    label = "originIslandLyricSwap",
                    modifier = Modifier.weight(1f, fill = false)
                ) { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
