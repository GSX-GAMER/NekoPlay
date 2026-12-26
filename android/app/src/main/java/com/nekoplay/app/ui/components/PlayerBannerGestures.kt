package com.nekoplay.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.min

enum class BannerTapZone {
    LEFT,
    CENTER,
    RIGHT
}

enum class BannerDoubleTapAction(val seekDeltaMs: Long) {
    SEEK_BACK_5S(-5_000L),
    TOGGLE_PLAY_PAUSE(0L),
    SEEK_FORWARD_5S(5_000L)
}

data class BannerGestureFeedback(
    val zone: BannerTapZone,
    val label: String,
    val isPlayingAfterToggle: Boolean = false,
    val seq: Long = 0L
)

/**
 * Pure, unit-testable geometry & gesture-zone math for the Now Playing music banner.
 */
object PlayerBannerMath {
    const val DOUBLE_TAP_SEEK_MS: Long = 5_000L
    const val LEFT_ZONE_RATIO: Float = 0.33f
    const val RIGHT_ZONE_RATIO: Float = 0.67f
    const val MIN_BANNER_DP: Float = 232f
    const val MAX_BANNER_DP: Float = 344f

    /**
     * Computes a modestly larger, responsive square artwork banner size in dp that scales
     * cleanly from compact screens (360x640 -> ~243dp) to standard phones (390x844 -> ~321dp,
     * 411x914 -> ~344dp) without crowding transport controls or clipping on short displays.
     */
    fun computeBannerSizeDp(screenWidthDp: Float, screenHeightDp: Float): Float {
        if (screenWidthDp <= 0f || screenHeightDp <= 0f) return 316f
        val widthBound = screenWidthDp - 52f
        val heightBound = screenHeightDp * 0.38f
        return min(widthBound, heightBound).coerceIn(MIN_BANNER_DP, MAX_BANNER_DP)
    }

    /**
     * Classifies a horizontal double-tap position inside the banner into LEFT / CENTER / RIGHT thirds.
     */
    fun classifyDoubleTapZone(tapX: Float, widthPx: Float): BannerTapZone {
        if (widthPx <= 0f) return BannerTapZone.CENTER
        val ratio = (tapX / widthPx).coerceIn(0f, 1f)
        return when {
            ratio < LEFT_ZONE_RATIO -> BannerTapZone.LEFT
            ratio > RIGHT_ZONE_RATIO -> BannerTapZone.RIGHT
            else -> BannerTapZone.CENTER
        }
    }

    fun actionForZone(zone: BannerTapZone): BannerDoubleTapAction = when (zone) {
        BannerTapZone.LEFT -> BannerDoubleTapAction.SEEK_BACK_5S
        BannerTapZone.CENTER -> BannerDoubleTapAction.TOGGLE_PLAY_PAUSE
        BannerTapZone.RIGHT -> BannerDoubleTapAction.SEEK_FORWARD_5S
    }
}

/**
 * Lightweight, non-blocking overlay shown briefly on the player banner when a double-tap
 * gesture seeks -5s / +5s or toggles play/pause.
 */
@Composable
fun BannerGestureFeedbackOverlay(
    feedback: BannerGestureFeedback?,
    modifier: Modifier = Modifier
) {
    val alignment = when (feedback?.zone) {
        BannerTapZone.LEFT -> Alignment.CenterStart
        BannerTapZone.RIGHT -> Alignment.CenterEnd
        else -> Alignment.Center
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        contentAlignment = alignment
    ) {
        AnimatedVisibility(
            visible = feedback != null,
            enter = fadeIn(tween(110)) + scaleIn(tween(140), initialScale = 0.82f),
            exit = fadeOut(tween(200)) + scaleOut(tween(180), targetScale = 0.9f)
        ) {
            feedback?.let { fb ->
                val icon = when (fb.zone) {
                    BannerTapZone.LEFT -> Icons.Rounded.Replay5
                    BannerTapZone.RIGHT -> Icons.Rounded.Forward5
                    BannerTapZone.CENTER -> if (fb.isPlayingAfterToggle) Icons.Rounded.PlayArrow else Icons.Rounded.Pause
                }
                Column(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = fb.label,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = fb.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }
    }
}
