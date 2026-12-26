package com.nekoplay.app.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nekoplay.app.domain.LyricWord
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Global toggle mirroring Aeri's `theme::anim_off()`.
 * Automatically wired in `NekoplayTheme` to `AppSettings.expressiveMotion`.
 */
val LocalAeriMotionEnabled = compositionLocalOf { true }

/**
 * Pure-Kotlin port of every animation math primitive from upstream Windows Aeri (`ytm-rs`):
 * - `src/theme.rs`: `SPEED`, `ease_out`, `ease_in_out`, `ease_back`
 * - `src/ui/arrive.rs`: `FADE`, `STEP`, `MAX_SEQ`, `ease_out_quint`, `smoothstep`, `progress`
 * - `src/ui/cover_fade.rs`: `FADE_SECS`, `LOAD_WAIT_SECS`, `MAX_LAYERS`
 * - `src/ui/widgets.rs`: `equalizer` dual-sine waves, `loader` morphing lobes, `shimmer_band`
 * - `src/ui/karaoke.rs`: CSS `CubicBezier` solver, `RICHSYNC_OFFSET`, `LINE_OFFSET`,
 *   word sweep gradient, glow decay, letter-wave lift, `soften_neighbors` depth ladder
 * - `src/ui/bar_swipe.rs`: vertical swipe gesture threshold & steepness check
 * - `src/ui/nowplaying.rs`: `panel_motion` visibility cross-timing
 */
object AeriMotionMath {
    const val SPEED: Float = 0.65f

    // ui/arrive.rs constants (at Aeri default SPEED = 0.65 -> ~559 ms fade, ~45 ms stagger)
    const val ARRIVE_FADE_SEC: Float = 0.86f
    const val ARRIVE_STEP_SEC: Float = 0.07f
    const val ARRIVE_MAX_SEQ: Int = 14
    const val ARRIVE_FADE_MS: Int = 559
    const val ARRIVE_STEP_MS: Long = 45L

    // ui/cover_fade.rs & ui/widgets.rs::paint_remote constants
    const val COVER_FADE_MS: Int = 500
    const val COVER_LOAD_WAIT_MS: Long = 800L
    const val COVER_MAX_LAYERS: Int = 4
    const val IMAGE_FADE_MS: Int = 220

    // ui/karaoke.rs constants
    const val KARAOKE_RICHSYNC_OFFSET_MS: Long = 150L
    const val KARAOKE_LINE_OFFSET_MS: Long = 115L
    const val KARAOKE_SWIPE_LEAD: Float = 0.1f
    const val KARAOKE_SWIPE_DURATION: Float = 1.6f
    const val KARAOKE_GLOW_RATIO: Float = 1.2f
    const val KARAOKE_GLOW_MIN_SEC: Float = 1.2f
    const val KARAOKE_SCALE_REST: Float = 0.95f
    const val KARAOKE_SCALE_ACTIVE: Float = 1.0f
    const val KARAOKE_SCALE_MS: Int = 166
    const val KARAOKE_FADE_OUT_MS: Int = 500
    const val KARAOKE_LETTER_WAVE_CREST: Float = 0.4f

    // ui/bar_swipe.rs constants
    const val BAR_SWIPE_MIN_DISTANCE_DP: Float = 40f
    const val BAR_SWIPE_STEEP_RATIO: Float = 1.5f
    const val BAR_SWIPE_MAX_DURATION_MS: Long = 1000L

    // ui/widgets.rs::equalizer dual-sine waves & resting heights
    private val EQ_WAVES = arrayOf(
        floatArrayOf(4.1f, 2.3f, 0.0f),
        floatArrayOf(3.3f, 5.2f, 1.9f),
        floatArrayOf(4.7f, 2.9f, 3.7f)
    )
    private val EQ_REST = floatArrayOf(0.35f, 0.60f, 0.45f)

    // ui/widgets.rs::loader lobe counts
    private val LOADER_SHAPES = floatArrayOf(3f, 5f, 8f, 12f)

    /** Exact CSS `cubic-bezier(x1, y1, x2, y2)` solver ported from `src/ui/karaoke.rs`. */
    data class CubicBezier(val x1: Float, val y1: Float, val x2: Float, val y2: Float) {
        private fun curve(t: Float, a: Float, b: Float): Float {
            val u = 1f - t
            return 3f * u * u * t * a + 3f * u * t * t * b + t * t * t
        }

        private fun slope(t: Float, a: Float, b: Float): Float {
            val u = 1f - t
            return 3f * u * u * a + 6f * u * t * (b - a) + 3f * t * t * (1f - b)
        }

        fun at(x: Float): Float {
            if (x <= 0f) return 0f
            if (x >= 1f) return 1f
            var t = x
            for (i in 0 until 8) {
                val e = curve(t, x1, x2) - x
                if (abs(e) < 1e-6f) return curve(t, y1, y2)
                val d = slope(t, x1, x2)
                if (abs(d) < 1e-6f) break
                t = (t - e / d).coerceIn(0f, 1f)
            }
            var lo = 0f
            var hi = 1f
            t = x
            for (i in 0 until 40) {
                val v = curve(t, x1, x2)
                if (abs(v - x) < 1e-6f) break
                if (v < x) lo = t else hi = t
                t = (lo + hi) * 0.5f
            }
            return curve(t, y1, y2)
        }
    }

    val EASE = CubicBezier(0.25f, 0.1f, 0.25f, 1.0f)
    val EASE_IN = CubicBezier(0.42f, 0.0f, 1.0f, 1.0f)
    val EASE_OUT = CubicBezier(0.0f, 0.0f, 0.58f, 1.0f)
    val EASE_IN_OUT = CubicBezier(0.42f, 0.0f, 0.58f, 1.0f)
    val DECO_EASE = CubicBezier(0.25f, 1.0f, 0.5f, 1.0f)
    val SCROLL_EASE = CubicBezier(0.86f, 0.0f, 0.2f, 1.0f)

    /** `src/theme.rs::ease_out` (cubic ease-out). */
    fun easeOut(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        val u = 1f - c
        return 1f - u * u * u
    }

    /** `src/theme.rs::ease_in_out` (cubic ease-in-out). */
    fun easeInOut(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return if (c < 0.5f) {
            4f * c * c * c
        } else {
            1f - (-2f * c + 2f).pow(3) / 2f
        }
    }

    /** `src/ui/arrive.rs::ease_out_quint`. */
    fun easeOutQuint(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return 1f - (1f - c).pow(5)
    }

    /** `src/theme.rs::ease_back` (`C = 1.70158`). */
    fun easeOutBack(t: Float): Float {
        val c = 1.70158f
        val u = t.coerceIn(0f, 1f) - 1f
        return 1f + (c + 1f) * u * u * u + c * u * u
    }

    /** `src/ui/arrive.rs::smoothstep`. */
    fun smoothstep(a: Float, b: Float, x: Float): Float {
        if (b == a) return if (x < a) 0f else 1f
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * `src/ui/arrive.rs`: given elapsed time since group appeared and item index `seq`,
     * returns `(alpha, riseFraction)` where `riseFraction = 1 - easeOutQuint(p)` (1 -> 0).
     */
    fun arriveStep(elapsedMs: Long, seq: Int): Pair<Float, Float> {
        val delayMs = seq.coerceAtMost(ARRIVE_MAX_SEQ) * ARRIVE_STEP_MS
        val p = ((elapsedMs - delayMs).toFloat() / ARRIVE_FADE_MS.toFloat()).coerceIn(0f, 1f)
        val alpha = smoothstep(0f, 0.85f, p)
        val riseFraction = 1f - easeOutQuint(p)
        return alpha to riseFraction
    }

    /** `src/ui/widgets.rs::equalizer`: 3 normalized bar heights (0..1) at `timeSec`. */
    fun equalizerBarAmplitudes(timeSec: Float, activeFactor: Float): FloatArray {
        val on = activeFactor.coerceIn(0f, 1f)
        return FloatArray(3) { i ->
            val a = EQ_WAVES[i][0]
            val b = EQ_WAVES[i][1]
            val off = EQ_WAVES[i][2]
            val wave = (0.5f + 0.3f * sin(timeSec * a + off) + 0.2f * sin(timeSec * b + off * 1.7f))
                .coerceIn(0f, 1f)
            val rest = EQ_REST[i]
            rest + (0.3f + 0.7f * wave - rest) * on
        }
    }

    /** `src/ui/widgets.rs::loader`: morphing lobe radius factor (around 0.82 ± 0.14). */
    fun morphLoaderRadiusFactor(angleRad: Float, timeSec: Float): Float {
        val phase = (timeSec * 0.8f).coerceAtLeast(0f)
        val idx = phase.toInt()
        val a = LOADER_SHAPES[idx % LOADER_SHAPES.size]
        val b = LOADER_SHAPES[(idx + 1) % LOADER_SHAPES.size]
        val k = easeInOut(phase - idx.toFloat())
        val waveA = cos(angleRad * a + timeSec) * 0.14f
        val waveB = cos(angleRad * b + timeSec) * 0.14f
        return 0.82f + waveA * (1f - k) + waveB * k
    }

    /** `src/ui/widgets.rs::shimmer_band`: sweeping light band phase (-0.3..1.3). */
    fun shimmerPhase(timeSec: Float): Float {
        val mod = ((timeSec * 0.8f) % 1.6f + 1.6f) % 1.6f
        return mod - 0.3f
    }

    /** `src/ui/karaoke.rs::word_look`: horizontal sweep progress (0..1) for a rich-sync word. */
    fun wordSweepProgress(elapsedMs: Long, durationMs: Long): Float {
        if (elapsedMs < 0L) return 0f
        val d = max(durationMs, 1L).toFloat()
        val sd = d * KARAOKE_SWIPE_DURATION
        return ((elapsedMs.toFloat() + d * KARAOKE_SWIPE_LEAD) / sd).coerceIn(0f, 1f)
    }

    /** `src/ui/karaoke.rs::glow_radius`: 1 -> 0 decaying glow factor over `max(1.2x, 1.2s)`. */
    fun wordGlowFactor(elapsedMs: Long, durationMs: Long): Float {
        if (elapsedMs < 0L) return 0f
        val glowDurSec = max((durationMs.coerceAtLeast(0L) / 1000f) * KARAOKE_GLOW_RATIO, KARAOKE_GLOW_MIN_SEC)
        val eSec = elapsedMs / 1000f
        if (eSec >= glowDurSec) return 0f
        return (1f - EASE.at(eSec / glowDurSec)).coerceIn(0f, 1f)
    }

    /** `src/ui/karaoke.rs::soften_neighbors`: depth-of-field `(alpha, blurDp)` by line distance. */
    fun neighborDepthStyle(distance: Int): Pair<Float, Float> = when (abs(distance)) {
        0 -> 1.0f to 0f
        1 -> 0.82f to 0.9f
        2 -> 0.58f to 1.7f
        3 -> 0.40f to 2.4f
        else -> 0.26f to 3.0f
    }

    /**
     * `src/ui/bar_swipe.rs`: returns `-1` for swipe up (open Now Playing),
     * `+1` for swipe down (close Now Playing), `0` otherwise.
     */
    fun detectBarVerticalSwipe(dxDp: Float, dyDp: Float, elapsedMs: Long): Int {
        if (elapsedMs > BAR_SWIPE_MAX_DURATION_MS) return 0
        val absY = abs(dyDp)
        val absX = abs(dxDp)
        if (absY < BAR_SWIPE_MIN_DISTANCE_DP) return 0
        if (absY < BAR_SWIPE_STEEP_RATIO * absX) return 0
        return if (dyDp < 0f) -1 else 1
    }

    /**
     * `src/ui/nowplaying.rs::panel_motion`: exiting view fades out over the first 45%,
     * entering view fades in over the last 70%, both cubic ease-out.
     */
    fun panelMotionVisibility(p: Float, openingPanel: Boolean): Pair<Float, Float> {
        val c = p.coerceIn(0f, 1f)
        return if (openingPanel) {
            val panelVis = easeOut((c - 0.3f) / 0.7f)
            val artVis = 1f - easeOut(c / 0.45f)
            panelVis to artVis
        } else {
            val q = 1f - c
            val panelVis = 1f - easeOut(q / 0.45f)
            val artVis = easeOut((q - 0.3f) / 0.7f)
            panelVis to artVis
        }
    }
}

/**
 * Port of Aeri's `src/ui/arrive.rs` cascade arrival modifier.
 * Items glide up from `riseDp` below (`ease-out-quint`) while fading in slightly behind movement
 * (`smoothstep(0, 0.85)`), staggered by 45 ms per item (capped at item 14).
 * Uses pure GPU `graphicsLayer` so layout bounds and tap targets remain fixed immediately.
 */
fun Modifier.aeriArrive(
    seq: Int,
    riseDp: Dp = 14.dp,
    groupKey: Any = Unit
): Modifier = composed {
    val enabled = LocalAeriMotionEnabled.current
    if (!enabled) return@composed this

    val progress = remember(groupKey, seq) { Animatable(0f) }
    val risePx = with(LocalDensity.current) { riseDp.toPx() }

    LaunchedEffect(groupKey, seq) {
        if (progress.value < 1f) {
            val delayMs = seq.coerceIn(0, AeriMotionMath.ARRIVE_MAX_SEQ) * AeriMotionMath.ARRIVE_STEP_MS
            if (delayMs > 0L) delay(delayMs)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = AeriMotionMath.ARRIVE_FADE_MS,
                    easing = LinearEasing
                )
            )
        }
    }

    this.graphicsLayer {
        val p = progress.value
        if (p < 1f) {
            alpha = AeriMotionMath.smoothstep(0f, 0.85f, p)
            translationY = risePx * (1f - AeriMotionMath.easeOutQuint(p))
        }
    }
}

/**
 * Port of Aeri's tactile press scale (`press_cards` / `press_rows` in `src/ui/widgets.rs`).
 */
fun Modifier.aeriPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.965f
): Modifier = composed {
    val enabled = LocalAeriMotionEnabled.current
    if (!enabled) return@composed this
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 700f),
        label = "aeriPressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Port of Aeri's `src/ui/widgets.rs::equalizer` — 3 organic dual-sine bars that dance smoothly
 * while playing and settle gracefully to resting heights when paused (0 GPU frames when paused).
 */
@Composable
fun AeriEqualizerBars(
    isPlaying: Boolean,
    color: Color = MaterialTheme.colorScheme.primary,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val motionEnabled = LocalAeriMotionEnabled.current
    val activeFactor by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = if (motionEnabled) 350 else 0),
        label = "aeriEqActive"
    )

    var timeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying, activeFactor > 0.01f, motionEnabled) {
        if (!motionEnabled || (!isPlaying && activeFactor <= 0.01f)) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    timeSec += dt
                }
                lastNanos = frameNanos
            }
        }
    }

    Canvas(modifier = modifier.size(size)) {
        val barW = (this.size.width * 0.22f).coerceAtLeast(2.dp.toPx())
        val gap = barW * 0.75f
        val totalW = barW * 3f + gap * 2f
        val startX = (this.size.width - totalW) * 0.5f
        val amps = AeriMotionMath.equalizerBarAmplitudes(timeSec, if (motionEnabled) activeFactor else 0f)
        for (i in 0 until 3) {
            val h = (this.size.height * amps[i]).coerceAtLeast(barW)
            val x = startX + i * (barW + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, this.size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f)
            )
        }
    }
}

/**
 * Port of Aeri's `src/ui/widgets.rs::loader` — organic 64-vertex morphing lobe blob
 * smoothly transitioning through 3 -> 5 -> 8 -> 12 lobes as it rotates.
 */
@Composable
fun AeriMorphLoader(
    size: Dp = 36.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val motionEnabled = LocalAeriMotionEnabled.current
    var timeSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(motionEnabled) {
        if (!motionEnabled) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    timeSec += dt
                }
                lastNanos = frameNanos
            }
        }
    }

    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width * 0.5f
        val cy = this.size.height * 0.5f
        val r = min(this.size.width, this.size.height) * 0.46f
        val steps = 64
        val path = Path()
        for (i in 0 until steps) {
            val ang = (i.toFloat() / steps.toFloat()) * (2f * PI.toFloat())
            val rr = r * AeriMotionMath.morphLoaderRadiusFactor(ang, timeSec)
            val px = cx + cos(ang + timeSec * 0.5f) * rr
            val py = cy + sin(ang + timeSec * 0.5f) * rr
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        drawPath(path = path, color = color.copy(alpha = 0.22f))
        drawPath(path = path, color = color, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))
    }
}

/**
 * Port of Aeri's `src/ui/widgets.rs::shimmer_band` — smooth light band sweeping across a block
 * while feeds or artwork download.
 */
@Composable
fun AeriShimmerBox(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(14.dp)
) {
    val motionEnabled = LocalAeriMotionEnabled.current
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)

    val phase = if (motionEnabled) {
        val transition = rememberInfiniteTransition(label = "aeri_shimmer")
        transition.animateFloat(
            initialValue = -0.3f,
            targetValue = 1.3f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmer_phase"
        ).value
    } else {
        0.5f
    }

    Canvas(
        modifier = modifier
            .clip(shape)
            .background(base)
    ) {
        val bandHalfW = max(size.width * 0.35f, 80.dp.toPx())
        val centerX = -bandHalfW + (size.width + bandHalfW * 2f) * ((phase + 0.3f) / 1.6f)
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, highlight, Color.Transparent),
                startX = centerX - bandHalfW,
                endX = centerX + bandHalfW
            )
        )
    }
}

/**
 * Port of Aeri's `src/ui/widgets.rs::skeleton` for Home / Explore shelf feeds.
 */
@Composable
fun AeriHomeSkeleton(
    shelfCount: Int = 3,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Mood chips shimmer row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            userScrollEnabled = false
        ) {
            items(6) {
                AeriShimmerBox(
                    modifier = Modifier.width(78.dp).height(34.dp),
                    shape = RoundedCornerShape(999.dp)
                )
            }
        }
        repeat(shelfCount) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AeriShimmerBox(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .width(176.dp)
                        .height(22.dp),
                    shape = RoundedCornerShape(8.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    userScrollEnabled = false
                ) {
                    items(4) {
                        Column(
                            modifier = Modifier.width(152.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AeriShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f),
                                shape = RoundedCornerShape(16.dp)
                            )
                            AeriShimmerBox(
                                modifier = Modifier.fillMaxWidth(0.82f).height(13.dp),
                                shape = RoundedCornerShape(6.dp)
                            )
                            AeriShimmerBox(
                                modifier = Modifier.fillMaxWidth(0.55f).height(11.dp),
                                shape = RoundedCornerShape(6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Port of Aeri's `src/ui/widgets.rs::skeleton_rows` for Track lists / Collection / Library loading.
 */
@Composable
fun AeriTrackListSkeleton(
    rows: Int = 7,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(rows) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AeriShimmerBox(modifier = Modifier.size(48.dp), shape = RoundedCornerShape(14.dp))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AeriShimmerBox(modifier = Modifier.fillMaxWidth(0.68f).height(13.dp), shape = RoundedCornerShape(6.dp))
                    AeriShimmerBox(modifier = Modifier.fillMaxWidth(0.42f).height(10.dp), shape = RoundedCornerShape(5.dp))
                }
            }
        }
    }
}

private data class CoverFadeLayer(
    val id: Long,
    val url: String?,
    val loaded: Boolean = false
)

/**
 * Port of Aeri's `src/ui/cover_fade.rs`:
 * Dissolves the playing song's artwork cleanly into the next one over 500 ms (`easeInOut`),
 * keeping up to `MAX_LAYERS = 4` stacked so rapid skipping never jumps or exposes a blank slot.
 */
@Composable
fun AeriCoverFadeArtwork(
    url: String?,
    contentDescription: String?,
    size: Dp,
    round: Boolean = false,
    cornerRadius: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    val motionEnabled = LocalAeriMotionEnabled.current
    val shape = if (round) CircleShape else RoundedCornerShape(cornerRadius)
    val layers = remember { mutableStateListOf<CoverFadeLayer>() }
    var nextId by remember { mutableLongStateOf(1L) }

    LaunchedEffect(url, motionEnabled) {
        val last = layers.lastOrNull()
        if (last == null || !motionEnabled) {
            layers.clear()
            layers.add(CoverFadeLayer(id = nextId++, url = url, loaded = true))
        } else if (last.url != url) {
            layers.add(CoverFadeLayer(id = nextId++, url = url, loaded = false))
            while (layers.size > AeriMotionMath.COVER_MAX_LAYERS) {
                layers.removeAt(0)
            }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f),
            modifier = Modifier.size(size * 0.36f)
        )

        layers.forEachIndexed { idx, layer ->
            val isBottom = idx == 0
            val layerAlpha = remember(layer.id) { Animatable(if (isBottom || !motionEnabled) 1f else 0f) }

            LaunchedEffect(layer.id, layer.loaded, isBottom, motionEnabled) {
                if (isBottom || !motionEnabled) {
                    layerAlpha.snapTo(1f)
                    return@LaunchedEffect
                }
                if (!layer.loaded) {
                    // Fallback wait matching `cover_fade.rs::LOAD_WAIT_SECS` (0.8s)
                    delay(AeriMotionMath.COVER_LOAD_WAIT_MS)
                }
                layerAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = AeriMotionMath.COVER_FADE_MS,
                        easing = { AeriMotionMath.easeInOut(it) }
                    )
                )
                // Settle: drop layers completely hidden underneath this opaque layer
                val currentIdx = layers.indexOfFirst { it.id == layer.id }
                if (currentIdx > 0) {
                    repeat(currentIdx) { layers.removeAt(0) }
                }
            }

            if (!layer.url.isNullOrBlank()) {
                val context = LocalContext.current
                val request = remember(layer.url) {
                    ImageRequest.Builder(context)
                        .data(layer.url)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = if (idx == layers.lastIndex) contentDescription else null,
                    contentScale = ContentScale.Crop,
                    onSuccess = {
                        val pos = layers.indexOfFirst { it.id == layer.id }
                        if (pos >= 0 && !layers[pos].loaded) {
                            layers[pos] = layers[pos].copy(loaded = true)
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = layerAlpha.value }
                )
            }
        }
    }
}

/**
 * Port of Aeri's `src/ui/shell.rs` spinning vinyl peek (`disc_secs` & `disc_slide_secs`):
 * Slides out smoothly from behind the MiniPlayer artwork when playing and spins gently;
 * tucks neatly back in when paused with zero idle frames.
 */
@Composable
fun AeriSpinningVinylPeek(
    isPlaying: Boolean,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val motionEnabled = LocalAeriMotionEnabled.current
    val slideOut by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (motionEnabled) 420 else 0,
            easing = { AeriMotionMath.easeInOut(it) }
        ),
        label = "vinylSlideOut"
    )
    var angleRad by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying, motionEnabled) {
        if (!isPlaying || !motionEnabled) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    // 1 revolution per 8 seconds (gentle classic vinyl speed)
                    angleRad = (angleRad + dt * (2f * PI.toFloat() / 8f)) % (2f * PI.toFloat())
                }
                lastNanos = frameNanos
            }
        }
    }

    if (slideOut <= 0.01f) return

    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                translationX = (size.toPx() * 0.34f) * slideOut
                alpha = slideOut
            }
    ) {
        val c = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
        val r = this.size.minDimension * 0.45f
        drawCircle(color = Color(0xFF141218), radius = r, center = c)
        drawCircle(
            color = Color.White.copy(alpha = 0.22f),
            radius = r,
            center = c,
            style = Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.10f),
            radius = r * 0.72f,
            center = c,
            style = Stroke(width = 0.8.dp.toPx())
        )
        drawCircle(color = accentColor, radius = r * 0.32f, center = c)
        drawCircle(color = Color(0xFF141218), radius = r * 0.10f, center = c)
        val dotOffset = Offset(
            c.x + cos(angleRad) * r * 0.62f,
            c.y + sin(angleRad) * r * 0.62f
        )
        drawCircle(color = Color.White.copy(alpha = 0.55f), radius = 1.5.dp.toPx(), center = dotOffset)
    }
}

/**
 * AGSL RuntimeShader (Android 13+ / API 33+) porting Aeri's Kawarp 2-octave simplex noise
 * domain warp + vignette + dithering (`src/shader.rs`).
 */
private const val AERI_KAWARP_AGSL = """
uniform float2 u_resolution;
uniform float u_time;
uniform half4 u_c1;
uniform half4 u_c2;
uniform half4 u_c3;
uniform half4 u_bg;

float3 mod289(float3 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
float2 mod289(float2 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
float3 permute(float3 x) { return mod289(((x * 34.0) + 1.0) * x); }

float snoise(float2 v) {
    const float4 C = float4(0.211324865405187, 0.366025403784439, -0.577350269189626, 0.024390243902439);
    float2 i = floor(v + dot(v, C.yy));
    float2 x0 = v - i + dot(i, C.xx);
    float2 i1 = (x0.x > x0.y) ? float2(1.0, 0.0) : float2(0.0, 1.0);
    float4 x12 = x0.xyxy + C.xxzz;
    x12.xy -= i1;
    i = mod289(i);
    float3 p = permute(permute(i.y + float3(0.0, i1.y, 1.0)) + i.x + float3(0.0, i1.x, 1.0));
    float3 m = max(0.5 - float3(dot(x0, x0), dot(x12.xy, x12.xy), dot(x12.zw, x12.zw)), 0.0);
    m = m * m;
    m = m * m;
    float3 x = 2.0 * fract(p * C.www) - 1.0;
    float3 h = abs(x) - 0.5;
    float3 ox = floor(x + 0.5);
    float3 a0 = x - ox;
    m *= 1.79284291400159 - 0.85373472095314 * (a0 * a0 + h * h);
    float3 g;
    g.x = a0.x * x0.x + h.x * x0.y;
    g.yz = a0.yz * x12.xz + h.yz * x12.yw;
    return 130.0 * dot(m, g);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(u_resolution, float2(1.0));
    float t = u_time * 0.05;
    float centerWeight = 1.0 - smoothstep(0.0, 0.78, length(uv - 0.5));
    float n1 = snoise(uv * 1.15 + float2(t, t * 0.7));
    float n2 = snoise(uv * 1.15 + float2(-t * 0.8, t * 0.5) + float2(50.0, 50.0));
    float n3 = snoise(uv * 2.1 + float2(t * 1.2, -t) + float2(100.0, 0.0));
    float2 w = uv + float2(n1 * 0.65 + n3 * 0.35, n2 * 0.65 - n3 * 0.35) * centerWeight * 0.16;

    float w1 = smoothstep(0.0, 1.0, 1.0 - length(w - float2(0.28, 0.24)) * 1.15);
    float w2 = smoothstep(0.0, 1.0, 1.0 - length(w - float2(0.76, 0.46)) * 1.10);
    float w3 = smoothstep(0.0, 1.0, 1.0 - length(w - float2(0.45, 0.82)) * 1.15);

    half3 col = u_bg.rgb;
    col = mix(col, u_c1.rgb, half(w1 * 0.34));
    col = mix(col, u_c2.rgb, half(w2 * 0.28));
    col = mix(col, u_c3.rgb, half(w3 * 0.22));

    float2 c = uv - 0.5;
    float vignette = 1.0 - dot(c, c) * 0.30;
    col *= half(vignette);
    return half4(col, 1.0);
}
"""

/**
 * Port of Aeri's Kawarp animated album-art background (`src/shader.rs` + `src/ui/nowplaying.rs::backdrop`):
 * - Crossfades blurred album cover zoomed & gently drifting behind a readable scrim.
 * - On Android 13+ (API 33+), runs Aeri's 2-octave simplex noise AGSL shader for fluid organic aurora motion.
 * - Freezes cleanly when paused so idle GPU usage stays 0%.
 */
@Composable
fun AeriKawarpBackdrop(
    artworkUrl: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val motionEnabled = LocalAeriMotionEnabled.current
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val background = MaterialTheme.colorScheme.background

    var timeSec by remember { mutableFloatStateOf(1.2f) }
    LaunchedEffect(isPlaying, motionEnabled) {
        if (!isPlaying || !motionEnabled) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    timeSec += dt
                }
                lastNanos = frameNanos
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Layer 1: AGSL Kawarp simplex noise gradient (API 33+) or smooth radial orbs fallback
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val shader = remember {
                runCatching { RuntimeShader(AERI_KAWARP_AGSL) }.getOrNull()
            }
            if (shader != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    shader.setFloatUniform("u_resolution", size.width, size.height)
                    shader.setFloatUniform("u_time", timeSec)
                    shader.setFloatUniform("u_c1", primary.red, primary.green, primary.blue, 1f)
                    shader.setFloatUniform("u_c2", secondary.red, secondary.green, secondary.blue, 1f)
                    shader.setFloatUniform("u_c3", tertiary.red, tertiary.green, tertiary.blue, 1f)
                    shader.setFloatUniform("u_bg", background.red, background.green, background.blue, 1f)
                    drawRect(brush = ShaderBrush(shader))
                }
            } else {
                NekoAmbientBackdrop(isPlaying = isPlaying && motionEnabled)
            }
        } else {
            NekoAmbientBackdrop(isPlaying = isPlaying && motionEnabled)
        }

        // Layer 2: Crossfading blurred album art drifting gently (matching `nowplaying.rs::backdrop`)
        if (!artworkUrl.isNullOrBlank()) {
            val driftX = sin(timeSec * 0.28f) * 18f
            val driftY = cos(timeSec * 0.22f) * 14f
            val gentleScale = 1.38f + sin(timeSec * 0.35f) * 0.05f
            val gentleRot = sin(timeSec * 0.14f) * 4.5f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = 0.28f
                        scaleX = gentleScale
                        scaleY = gentleScale
                        translationX = driftX
                        translationY = driftY
                        rotationZ = gentleRot
                    }
                    .then(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.blur(46.dp)
                        } else {
                            Modifier
                        }
                    )
            ) {
                AeriCoverFadeArtwork(
                    url = artworkUrl,
                    contentDescription = null,
                    size = 640.dp,
                    cornerRadius = 0.dp,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Layer 3: Readable vertical scrim matching Aeri `nowplaying.rs::backdrop` (0.18 -> 0.56)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            background.copy(alpha = 0.22f),
                            background.copy(alpha = 0.38f),
                            background.copy(alpha = 0.72f)
                        )
                    )
                )
        )
    }
}

/**
 * Port of Aeri's `src/ui/nowplaying.rs::visualizer` — 24 subtle accent spectrum bars along the
 * bottom edge of Now Playing, smoothly active while playing and flat when paused.
 */
@Composable
fun AeriSpectrumVisualizer(
    isPlaying: Boolean,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val motionEnabled = LocalAeriMotionEnabled.current
    val active by animateFloatAsState(
        targetValue = if (isPlaying && motionEnabled) 1f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "aeriSpecActive"
    )
    var timeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying, active > 0.01f, motionEnabled) {
        if (!motionEnabled || (!isPlaying && active <= 0.01f)) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    timeSec += dt
                }
                lastNanos = frameNanos
            }
        }
    }

    if (active <= 0.01f) return

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
    ) {
        val barCount = 24
        val gap = 4.dp.toPx()
        val w = ((size.width - gap * (barCount + 1)) / barCount).coerceAtLeast(2.dp.toPx())
        val maxH = size.height * 0.92f
        val barColor = color.copy(alpha = 0.22f * active)
        for (i in 0 until barCount) {
            val norm = i.toFloat() / (barCount - 1).toFloat()
            val arch = sin(norm * PI.toFloat()).coerceIn(0.25f, 1f)
            val v = (0.45f +
                0.30f * sin(timeSec * (2.6f + (i % 5) * 0.55f) + i * 0.65f) +
                0.25f * cos(timeSec * (4.1f + (i % 3) * 0.8f) - i * 0.42f)
                ).coerceIn(0.08f, 1f) * arch * active
            val h = (v * maxH).coerceAtLeast(2.dp.toPx())
            val x = gap + i * (w + gap)
            val radius = min(w, 6.dp.toPx()) * 0.5f
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(radius, radius)
            )
        }
    }
}

/**
 * Port of Aeri's `src/ui/karaoke.rs` instrumental breathing dots (`• • •`) shown during long
 * instrumental interludes before the first lyric or between verses.
 */
@Composable
fun AeriInstrumentalBreakDots(
    progress: Float,
    isPlaying: Boolean,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val motionEnabled = LocalAeriMotionEnabled.current
    val p = progress.coerceIn(0f, 1f)
    val breathe = if (isPlaying && motionEnabled) {
        val transition = rememberInfiniteTransition(label = "aeri_inst_dots")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI.toFloat()),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "inst_phase"
        ).value
    } else {
        0f
    }

    Row(
        modifier = modifier.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until 3) {
            val thresholdStart = i / 3f
            val thresholdEnd = (i + 1) / 3f
            val fill = ((p - thresholdStart) / (thresholdEnd - thresholdStart)).coerceIn(0f, 1f)
            val pulse = if (isPlaying && motionEnabled) {
                0.88f + 0.22f * sin(breathe - i * 0.85f)
            } else {
                1f
            }
            val dotAlpha = 0.28f + 0.72f * fill
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .graphicsLayer {
                        scaleX = pulse * (0.9f + 0.22f * fill)
                        scaleY = pulse * (0.9f + 0.22f * fill)
                        alpha = dotAlpha
                    }
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

/**
 * Port of Aeri's `src/ui/karaoke.rs` word-level rich-sync lyric renderer:
 * - Applies `RICHSYNC_OFFSET` (150 ms) lead and `SWIPE_DURATION` (1.6x) progressive sweep.
 * - Soft glow on active words decaying over `max(1.2x, 1.2s)` with `EASE`.
 * - Subtle color interpolation from dim to active color as each word sweeps across.
 */
@Composable
fun AeriKaraokeWordLine(
    words: List<LyricWord>,
    positionMs: Long,
    activeColor: Color,
    dimColor: Color,
    style: TextStyle,
    enabled: Boolean,
    onClick: () -> Unit,
    onDoubleTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val leadPosMs = positionMs + AeriMotionMath.KARAOKE_RICHSYNC_OFFSET_MS
    val annotated = buildAnnotatedString {
        words.forEachIndexed { wIdx, word ->
            val start = word.startMs.toLong()
            val nextStart = words.getOrNull(wIdx + 1)?.startMs?.toLong() ?: (start + 450L)
            val durMs = max(word.durationMs.toLong(), max(nextStart - start, 180L))
            val elapsed = leadPosMs - start
            val sweep = AeriMotionMath.wordSweepProgress(elapsed, durMs)
            val glow = AeriMotionMath.wordGlowFactor(elapsed, durMs)
            val wordColor = lerpColor(dimColor, activeColor, AeriMotionMath.EASE.at(sweep))
            withStyle(
                SpanStyle(
                    color = wordColor,
                    fontWeight = if (sweep > 0.15f) FontWeight.Bold else FontWeight.SemiBold,
                    shadow = if (glow > 0.05f) {
                        Shadow(
                            color = activeColor.copy(alpha = 0.55f * glow),
                            offset = Offset.Zero,
                            blurRadius = 14f * glow
                        )
                    } else null
                )
            ) {
                append(word.text)
                if (wIdx != words.lastIndex && !word.text.endsWith(" ")) append(" ")
            }
        }
    }

    val tapModifier = if (onDoubleTap != null) {
        Modifier.pointerInput(enabled, onClick, onDoubleTap) {
            detectTapGestures(
                onTap = { if (enabled) onClick() },
                onDoubleTap = { onDoubleTap() }
            )
        }
    } else {
        Modifier.clickable(enabled = enabled, onClick = onClick)
    }

    Text(
        text = annotated,
        style = style,
        modifier = modifier
            .fillMaxWidth()
            .then(tapModifier)
    )
}

private fun lerpColor(start: Color, end: Color, fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + (end.red - start.red) * f,
        green = start.green + (end.green - start.green) * f,
        blue = start.blue + (end.blue - start.blue) * f,
        alpha = start.alpha + (end.alpha - start.alpha) * f
    )
}
