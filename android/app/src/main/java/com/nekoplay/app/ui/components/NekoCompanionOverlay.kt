package com.nekoplay.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * 3D Interactive Anime Neko Companion floating overlay.
 *
 * Features:
 * - Authentic anime cat-girl vector avatar with headphones, blush, bangs, cat smile,
 *   natural blinking, gaze-tracking pupils, and happy `^ ^` petted expression.
 * - True 3D perspective tilt (`cameraDistance`, `rotationX`, `rotationY`) on drag and pet,
 *   plus subtle rhythmic head-sway when music is actively playing (zero GPU frames when paused).
 * - Freely draggable anywhere within viewport bounds, with a top-left minimize/expand (`×`/`+`) badge.
 * - Context-aware speech bubbles tailored to the current screen and active track.
 */
@Composable
fun NekoCompanionOverlay(
    currentRoute: String?,
    isPlaying: Boolean,
    currentTrackTitle: String?,
    nowPlayingExpanded: Boolean,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var minimized by remember { mutableStateOf(false) }
    var petted by remember { mutableStateOf(false) }
    var blinking by remember { mutableStateOf(false) }
    var lineIndex by remember { mutableIntStateOf(0) }
    var activeBubbleText by remember { mutableStateOf<String?>(null) }

    // Draggable offset relative to bottom-end docking anchor (in pixels).
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    // 3D tilt & eye gaze targets (-1f..1f).
    var targetTiltX by remember { mutableFloatStateOf(0f) }
    var targetTiltY by remember { mutableFloatStateOf(0f) }
    var petCounter by remember { mutableIntStateOf(0) }

    val lines = remember(currentRoute, nowPlayingExpanded, currentTrackTitle) {
        when {
            nowPlayingExpanded && !currentTrackTitle.isNullOrBlank() -> listOf(
                "Vibing~ ♪",
                "Love this song! ♥",
                "Nyaa~ ♪"
            )
            currentRoute == "explore" -> listOf("Top charts! ♪", "New drops!", "Nyaa~ ♥")
            currentRoute?.startsWith("mood/") == true -> listOf("Night Drive ♪", "City pop!", "Nyaa~ ♥")
            currentRoute == "search" -> listOf("Paste a link~ ♪", "Find a jam!", "Nyaa~ ♥")
            currentRoute?.startsWith("album/") == true || currentRoute?.startsWith("playlist/") == true ->
                listOf("Love this LP! ♪", "Great tracks~", "Nyaa~ ♥")
            currentRoute?.startsWith("artist/") == true -> listOf("Big fan! ♥", "Top tracks~ ♪", "Nyaa!")
            currentRoute == "library" -> listOf("Your faves! ♥", "Cozy library~", "Nyaa~ ♪")
            currentRoute == "settings" -> listOf("Theme time! ✨", "Tweak the EQ~ ♪", "Nyaa~ ♥")
            else -> listOf("Nyaa~ ♪", "Cozy beats!", "Sakura vibes~", "Pet me! ♥")
        }
    }

    // Reset petted state & bubble cleanly after 1.7s.
    LaunchedEffect(petCounter) {
        if (petCounter > 0) {
            petted = true
            delay(1_700L)
            petted = false
            activeBubbleText = null
            targetTiltX = 0f
            targetTiltY = 0f
        }
    }

    // Natural periodic blink only while expanded and not petted.
    LaunchedEffect(minimized) {
        if (minimized) return@LaunchedEffect
        while (true) {
            delay(4_200L)
            if (!petted) {
                blinking = true
                delay(130L)
                blinking = false
            }
        }
    }

    // Gentle musical head-sway ONLY when music is playing and companion is expanded (zero idle GPU work).
    val musicSwayZ: Float
    val musicBobY: Float
    if (isPlaying && !minimized) {
        val infinite = rememberInfiniteTransition(label = "nekoMusicSway")
        val sway by infinite.animateFloat(
            initialValue = -4.5f,
            targetValue = 4.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "swayZ"
        )
        val bob by infinite.animateFloat(
            initialValue = -2.5f,
            targetValue = 2.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 550, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bobY"
        )
        musicSwayZ = sway
        musicBobY = bob
    } else {
        musicSwayZ = 0f
        musicBobY = 0f
    }

    val rotY by animateFloatAsState(
        targetValue = if (petted) 15f else (targetTiltX * 22f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "nekoRotY"
    )
    val rotX by animateFloatAsState(
        targetValue = if (petted) -8f else (-targetTiltY * 22f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "nekoRotX"
    )
    val scale by animateFloatAsState(
        targetValue = if (petted) 1.13f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "nekoScale"
    )
    val orbSize by animateDpAsState(
        targetValue = if (minimized) 42.dp else 64.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "nekoSize"
    )
    val gazeX by animateFloatAsState(
        targetValue = targetTiltX,
        animationSpec = tween(durationMillis = 140),
        label = "gazeX"
    )
    val gazeY by animateFloatAsState(
        targetValue = targetTiltY,
        animationSpec = tween(durationMillis = 140),
        label = "gazeY"
    )

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val surfaceHighest = MaterialTheme.colorScheme.surfaceContainerHighest
    val surfaceContainer = MaterialTheme.colorScheme.surfaceContainer
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxLeftPx = with(density) { -(maxWidth - 88.dp).toPx().coerceAtLeast(0f) }
        val maxUpPx = with(density) { -(maxHeight - 260.dp).toPx().coerceAtLeast(0f) }
        val maxDownPx = with(density) { 44.dp.toPx() }
        val baseBottomPadding = if (nowPlayingExpanded) 112.dp else 152.dp

        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = baseBottomPadding)
                .offset { IntOffset(offsetX.roundToInt(), (offsetY + musicBobY).roundToInt()) }
        ) {
            // Context-aware speech bubble
            AnimatedVisibility(
                visible = activeBubbleText != null && !minimized,
                enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.85f),
                exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.85f)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = surfaceHighest,
                    border = BorderStroke(1.dp, primary.copy(alpha = 0.55f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Text(
                        text = activeBubbleText.orEmpty(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Box(contentAlignment = Alignment.Center) {
                // Soft glowing ambient aura
                if (!minimized) {
                    Box(
                        modifier = Modifier
                            .size(orbSize)
                            .clip(CircleShape)
                            .background(primary.copy(alpha = if (isPlaying) 0.24f else 0.14f))
                            .blur(12.dp)
                    )
                }

                // 3D perspective interactive orb
                Surface(
                    shape = CircleShape,
                    color = surfaceHigh.copy(alpha = 0.94f),
                    border = BorderStroke(1.2.dp, primary.copy(alpha = 0.48f)),
                    modifier = Modifier
                        .size(orbSize)
                        .graphicsLayer {
                            cameraDistance = 12f * this.density
                            rotationY = rotY
                            rotationX = rotX
                            rotationZ = if (petted) 0f else musicSwayZ
                            scaleX = scale
                            scaleY = scale
                        }
                        .shadow(10.dp, CircleShape, ambientColor = primary.copy(alpha = 0.35f))
                        .pointerInput(maxLeftPx, maxUpPx, maxDownPx) {
                            detectDragGestures(
                                onDragEnd = {
                                    targetTiltX = 0f
                                    targetTiltY = 0f
                                },
                                onDragCancel = {
                                    targetTiltX = 0f
                                    targetTiltY = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    offsetX = (offsetX + dragAmount.x).coerceIn(maxLeftPx, 8f)
                                    offsetY = (offsetY + dragAmount.y).coerceIn(maxUpPx, maxDownPx)
                                    targetTiltX = (dragAmount.x / 18f).coerceIn(-1f, 1f)
                                    targetTiltY = (dragAmount.y / 18f).coerceIn(-1f, 1f)
                                }
                            )
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (minimized) {
                                minimized = false
                            } else {
                                activeBubbleText = lines[lineIndex % lines.size]
                                lineIndex += 1
                                petCounter += 1
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimeNekoGirlAvatar(
                            primary = primary,
                            secondary = secondary,
                            hairFill = surfaceHigh,
                            happyEyes = petted,
                            blinking = blinking,
                            gazeX = gazeX,
                            gazeY = gazeY,
                            modifier = Modifier.size(if (minimized) 34.dp else 56.dp)
                        )
                    }
                }

                // Floating music note on pet
                androidx.compose.animation.AnimatedVisibility(
                    visible = petted && !minimized,
                    enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.5f),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-6).dp)
                ) {
                    Text(
                        text = "♪",
                        color = primary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Minimize / Expand badge button (top-left)
                Surface(
                    shape = CircleShape,
                    color = surfaceContainer,
                    border = BorderStroke(1.dp, outlineVariant),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = (-3).dp, y = (-3).dp)
                        .size(21.dp)
                        .clickable {
                            minimized = !minimized
                            if (minimized) {
                                activeBubbleText = null
                                petted = false
                            }
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (minimized) "+" else "×",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Vector illustration of the Anime Neko Companion wearing headphones, ported faithfully
 * from the 64×64 SVG design tokens and reactive to gaze, blinking, and petted expressions.
 */
@Composable
private fun AnimeNekoGirlAvatar(
    primary: Color,
    secondary: Color,
    hairFill: Color,
    happyEyes: Boolean,
    blinking: Boolean,
    gazeX: Float,
    gazeY: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 64f
        val sy = size.height / 64f
        fun x(v: Float) = v * sx
        fun y(v: Float) = v * sy

        // 1. Hair & Cat Ears outer silhouette
        val hairPath = Path().apply {
            moveTo(x(14f), y(25f))
            lineTo(x(16f), y(9f))
            lineTo(x(26f), y(17f))
            cubicTo(x(28f), y(16.3f), x(30f), y(16f), x(32f), y(16f))
            cubicTo(x(34f), y(16f), x(36f), y(16.3f), x(38f), y(17f))
            lineTo(x(48f), y(9f))
            lineTo(x(50f), y(25f))
            cubicTo(x(53f), y(29f), x(54f), y(35f), x(53f), y(41f))
            cubicTo(x(51f), y(48f), x(44f), y(52f), x(32f), y(52f))
            cubicTo(x(20f), y(52f), x(13f), y(48f), x(11f), y(41f))
            cubicTo(x(10f), y(35f), x(11f), y(29f), x(14f), y(25f))
            close()
        }
        drawPath(hairPath, color = hairFill)
        drawPath(
            hairPath,
            color = primary,
            style = Stroke(width = 2f * sx, join = StrokeJoin.Round)
        )

        // 2. Inner Cat Ears
        val leftEar = Path().apply {
            moveTo(x(17.5f), y(21f))
            lineTo(x(18.5f), y(13.5f))
            lineTo(x(24f), y(18f))
            close()
        }
        val rightEar = Path().apply {
            moveTo(x(46.5f), y(21f))
            lineTo(x(45.5f), y(13.5f))
            lineTo(x(40f), y(18f))
            close()
        }
        drawPath(leftEar, color = primary.copy(alpha = 0.72f))
        drawPath(rightEar, color = primary.copy(alpha = 0.72f))

        // 3. Soft Anime Face oval
        drawOval(
            color = Color(0xFFFFE8EE),
            topLeft = Offset(x(17f), y(21f)),
            size = Size(x(30f), y(26f))
        )

        // 4. Stylized Anime Bangs
        val bangsPath = Path().apply {
            moveTo(x(17f), y(30f))
            cubicTo(x(19f), y(22f), x(25f), y(19f), x(32f), y(19f))
            cubicTo(x(39f), y(19f), x(45f), y(22f), x(47f), y(30f))
            cubicTo(x(44f), y(26f), x(40f), y(25f), x(36f), y(28f))
            cubicTo(x(34f), y(25f), x(30f), y(25f), x(28f), y(28f))
            cubicTo(x(24f), y(25f), x(20f), y(26f), x(17f), y(30f))
            close()
        }
        drawPath(bangsPath, color = Color(0xFF3E2845))

        // 5. Cheek Blushes
        drawOval(
            color = primary.copy(alpha = 0.45f),
            topLeft = Offset(x(19.2f), y(35.1f)),
            size = Size(x(5.6f), y(2.8f))
        )
        drawOval(
            color = primary.copy(alpha = 0.45f),
            topLeft = Offset(x(39.2f), y(35.1f)),
            size = Size(x(5.6f), y(2.8f))
        )

        // 6. Eyes (Happy ^ ^, Blinking -, or Open with dynamic gaze pupils)
        val eyeColor = Color(0xFF2C1259)
        when {
            happyEyes -> {
                val leftHappy = Path().apply {
                    moveTo(x(22.5f), y(33.5f))
                    quadraticTo(x(25.5f), y(29.5f), x(28.5f), y(33.5f))
                }
                val rightHappy = Path().apply {
                    moveTo(x(35.5f), y(33.5f))
                    quadraticTo(x(38.5f), y(29.5f), x(41.5f), y(33.5f))
                }
                drawPath(leftHappy, color = eyeColor, style = Stroke(width = 2.1f * sx, cap = StrokeCap.Round))
                drawPath(rightHappy, color = eyeColor, style = Stroke(width = 2.1f * sx, cap = StrokeCap.Round))
            }
            blinking -> {
                drawLine(
                    color = eyeColor,
                    start = Offset(x(22.6f), y(33.2f)),
                    end = Offset(x(28.4f), y(33.2f)),
                    strokeWidth = 2f * sx,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = eyeColor,
                    start = Offset(x(35.6f), y(33.2f)),
                    end = Offset(x(41.4f), y(33.2f)),
                    strokeWidth = 2f * sx,
                    cap = StrokeCap.Round
                )
            }
            else -> {
                val dx = gazeX * 1.25f
                val dy = gazeY * 1.25f
                drawCircle(color = eyeColor, radius = 3.0f * sx, center = Offset(x(25.5f), y(33f)))
                drawCircle(color = eyeColor, radius = 3.0f * sx, center = Offset(x(38.5f), y(33f)))
                // Specular highlights shifting with gaze
                drawCircle(
                    color = Color.White,
                    radius = 1.15f * sx,
                    center = Offset(x(26.3f + dx), y(32.1f + dy))
                )
                drawCircle(
                    color = Color.White,
                    radius = 1.15f * sx,
                    center = Offset(x(39.3f + dx), y(32.1f + dy))
                )
            }
        }

        // 7. Cute Cat Smile (:3)
        val smilePath = Path().apply {
            moveTo(x(28.5f), y(38f))
            cubicTo(x(29.5f), y(39.6f), x(31f), y(39.6f), x(32f), y(38f))
            cubicTo(x(33f), y(39.6f), x(34.5f), y(39.6f), x(35.5f), y(38f))
        }
        drawPath(
            smilePath,
            color = Color(0xFFD9467A),
            style = Stroke(width = 1.8f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // 8. Mini Over-Ear Headphones
        val headband = Path().apply {
            moveTo(x(15f), y(33f))
            cubicTo(x(15f), y(21f), x(49f), y(21f), x(49f), y(33f))
        }
        drawPath(
            headband,
            color = secondary,
            style = Stroke(width = 2.4f * sx, cap = StrokeCap.Round)
        )
        drawRoundRect(
            color = primary,
            topLeft = Offset(x(12.5f), y(30f)),
            size = Size(x(4.5f), y(8f)),
            cornerRadius = CornerRadius(2.2f * sx, 2.2f * sy)
        )
        drawRoundRect(
            color = primary,
            topLeft = Offset(x(47f), y(30f)),
            size = Size(x(4.5f), y(8f)),
            cornerRadius = CornerRadius(2.2f * sx, 2.2f * sy)
        )
    }
}
