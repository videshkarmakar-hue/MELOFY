package com.videshkarmakar.melofy.ui.onboarding

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.videshkarmakar.melofy.R
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * First-launch splash: the clean orbital emblem from the reference animation,
 * ported natively so every frame is drawn by Compose instead of a WebView.
 * The sparkle blooms, both rings pop in staggered, and the music badges orbit
 * slowly (counter-rotating so they stay upright) while the wordmark and the
 * Get Started pill fade up. Shown once, after the system splash; continuing
 * persists the greeting flag in the launch gate.
 *
 * The palette is the reference splash artwork itself — like the system splash
 * color it is fixed brand art, so it reads identical in light and dark mode.
 */
@Composable
fun GreetingScreen(
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    // Intro choreography (reference: star .75s, ring1 .8s @150ms, ring2 .9s
    // @280ms, copy .4s @100ms, CTA .45s). Springs keep the landings smooth.
    val starScale = remember { Animatable(if (reduceMotion) 1f else 0.65f) }
    val starRotation = remember { Animatable(if (reduceMotion) 0f else -18f) }
    val starAlpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val ring1 = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val ring2 = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val copy = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val cta = remember { Animatable(if (reduceMotion) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (reduceMotion) return@LaunchedEffect
        launch { starAlpha.animateTo(1f, tween(500)) }
        launch {
            starScale.animateTo(
                1f,
                spring(dampingRatio = 0.68f, stiffness = 380f),
            )
        }
        launch { starRotation.animateTo(0f, tween(750, easing = SplashEasing)) }
        launch { ring1.animateTo(1f, tween(800, delayMillis = 150, easing = SplashEasing)) }
        launch { ring2.animateTo(1f, tween(900, delayMillis = 280, easing = SplashEasing)) }
        launch { copy.animateTo(1f, tween(400, delayMillis = 100, easing = SplashEasing)) }
        launch { cta.animateTo(1f, tween(450, delayMillis = 280, easing = SplashEasing)) }
    }

    // Continuous motion: aura breathing + two slow orbits in opposite senses.
    val infinite = rememberInfiniteTransition(label = "splashMotion")
    val auraScale by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            tween(3600, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)),
            RepeatMode.Reverse,
        ),
        label = "auraPulse",
    )
    val innerOrbitAnimated by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(34_000, easing = LinearEasing)),
        label = "innerOrbit",
    )
    val outerOrbitAnimated by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(48_000, easing = LinearEasing)),
        label = "outerOrbit",
    )
    val innerOrbit = if (reduceMotion) 0f else innerOrbitAnimated
    val outerOrbit = if (reduceMotion) 0f else -outerOrbitAnimated

    val density = LocalDensity.current
    val copyShiftPx = with(density) { (1f - copy.value) * 14.dp.toPx() }
    val ctaShiftPx = with(density) { (1f - cta.value) * 10.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SplashBackground)
            .drawSplashAura(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                SplashEmblem(
                    auraScale = if (reduceMotion) 1f else auraScale,
                    starScale = starScale.value,
                    starRotation = starRotation.value,
                    starAlpha = starAlpha.value,
                    ring1Progress = ring1.value,
                    ring2Progress = ring2.value,
                    innerOrbit = innerOrbit,
                    outerOrbit = outerOrbit,
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier.widthIn(max = 600.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.graphicsLayer {
                        alpha = copy.value
                        translationY = copyShiftPx
                    },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = SplashOnSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.labelLarge,
                            color = SplashOnSurfaceVariant,
                            letterSpacing = 0.1.sp,
                        )
                    }
                    Text(
                        text = buildAnnotatedString {
                            append(stringResource(R.string.greeting_headline_first))
                            append("\n")
                            withStyle(SpanStyle(color = SplashPrimary)) {
                                append(stringResource(R.string.greeting_headline_second))
                            }
                        },
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 28.sp,
                            lineHeight = 34.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = SplashOnSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() },
                    )
                }

                Button(
                    onClick = onContinue,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SplashInk,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .graphicsLayer {
                            alpha = cta.value
                            translationY = ctaShiftPx
                        },
                ) {
                    Text(
                        text = stringResource(R.string.greeting_continue),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

private val SplashEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f) // reference surface-enter curve

private fun Modifier.drawSplashAura(): Modifier = drawBehind {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(SplashBlueWash, Color.Transparent),
            center = Offset(size.width * 0.22f, size.height * 0.18f),
            radius = size.minDimension * 0.55f,
        ),
        radius = size.minDimension * 0.55f,
        center = Offset(size.width * 0.22f, size.height * 0.18f),
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(SplashCoralWash, Color.Transparent),
            center = Offset(size.width * 0.80f, size.height * 0.24f),
            radius = size.minDimension * 0.5f,
        ),
        radius = size.minDimension * 0.5f,
        center = Offset(size.width * 0.80f, size.height * 0.24f),
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(SplashGoldWash, Color.Transparent),
            center = Offset(size.width * 0.52f, size.height * 0.42f),
            radius = size.minDimension * 0.55f,
        ),
        radius = size.minDimension * 0.55f,
        center = Offset(size.width * 0.52f, size.height * 0.42f),
    )
}

/** One orbiting ring: border/fill, intro pop, and badges riding its rim. */
@Composable
private fun OrbitRing(
    ringSize: Dp,
    fill: Color,
    border: Color,
    progress: Float,
    orbitAngle: Float,
    badges: List<SplashBadge>,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val radiusPx = with(density) { (ringSize / 2).toPx() }
    Box(
        modifier = modifier
            .size(ringSize)
            .background(fill, CircleShape)
            .border(1.dp, border, CircleShape)
            .graphicsLayer {
                val scale = 0.7f + 0.3f * progress
                scaleX = scale
                scaleY = scale
                alpha = progress
            },
        contentAlignment = Alignment.Center,
    ) {
        badges.forEach { badge ->
            val angle = Math.toRadians((badge.angle + orbitAngle).toDouble())
            val dx = (sin(angle) * radiusPx).roundToInt()
            val dy = (-cos(angle) * radiusPx).roundToInt()
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset(dx, dy) }
                    .graphicsLayer { rotationZ = -orbitAngle },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.White,
                    border = BorderStroke(1.dp, SplashOutline.copy(alpha = 0.6f)),
                    shadowElevation = 2.dp,
                    modifier = Modifier.size(badge.badgeSize),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = badge.icon,
                            contentDescription = null,
                            tint = badge.tint,
                            modifier = Modifier.size(badge.iconSize),
                        )
                    }
                }
            }
        }
    }
}

private data class SplashBadge(
    /** Degrees clockwise from the top of the ring, before orbiting. */
    val angle: Float,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tint: Color,
    val badgeSize: Dp,
    val iconSize: Dp,
)

/** The full orbital emblem: breathing glow, two counter-orbits, sparkle core. */
@Composable
private fun SplashEmblem(
    auraScale: Float,
    starScale: Float,
    starRotation: Float,
    starAlpha: Float,
    ring1Progress: Float,
    ring2Progress: Float,
    innerOrbit: Float,
    outerOrbit: Float,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier.clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        // Outer ring scales to the window (reference 336) but never taller than
        // the space above the wordmark; badges may bleed past it like the video.
        val outerSize = minOf(maxWidth, 336.dp, maxHeight)
        val innerSize = outerSize * (224f / 336f)

        Box(
            modifier = Modifier
                .size(outerSize)
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) {
            // Ambient center glow, breathing behind the core.
            Box(
                modifier = Modifier
                    .size(176.dp)
                    .clip(CircleShape)
                    .graphicsLayer {
                        scaleX = auraScale
                        scaleY = auraScale
                    }
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                SplashCoralGlow,
                                SplashBlueGlow,
                                Color.Transparent,
                            ),
                        ),
                    ),
            )

            // Outer ring first so the inner ring draws over it.
            OrbitRing(
                ringSize = outerSize,
                fill = Color.Transparent,
                border = Color.White.copy(alpha = 0.8f * ring2Progress),
                progress = ring2Progress,
                orbitAngle = outerOrbit,
                badges = listOf(
                    SplashBadge(-45f, Icons.Rounded.Album, SplashPrimaryContainer, 48.dp, 24.dp),
                    SplashBadge(43f, Icons.Rounded.LibraryMusic, SplashCoral, 48.dp, 24.dp),
                    SplashBadge(-135f, Icons.Rounded.GraphicEq, SplashTertiary, 48.dp, 24.dp),
                    SplashBadge(135f, Icons.Rounded.Favorite, SplashSecondary, 48.dp, 24.dp),
                ),
            )

            OrbitRing(
                ringSize = innerSize,
                fill = Color.White.copy(alpha = 0.2f),
                border = Color.White.copy(alpha = 0.9f * ring1Progress),
                progress = ring1Progress,
                orbitAngle = innerOrbit,
                badges = listOf(
                    SplashBadge(0f, Icons.Rounded.Headphones, SplashPrimary, 44.dp, 22.dp),
                    SplashBadge(180f, Icons.Rounded.Equalizer, SplashSecondary, 44.dp, 22.dp),
                ),
            )

            // Center sparkle core.
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, Color.White),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .size(96.dp)
                    .graphicsLayer {
                        scaleX = starScale
                        scaleY = starScale
                        rotationZ = starRotation
                        alpha = starAlpha
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    SparkleStar(Modifier.size(44.dp))
                }
            }
        }
    }
}

/** The four-point sparkle, drawn with the reference diagonal gradient. */
@Composable
private fun SparkleStar(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        fun x(v: Float) = v / 48f * w
        fun y(v: Float) = v / 48f * h
        val path = Path().apply {
            moveTo(x(24f), y(4f))
            cubicTo(x(25.9f), y(15.2f), x(32.8f), y(22.1f), x(44f), y(24f))
            cubicTo(x(32.8f), y(25.9f), x(25.9f), y(32.8f), x(24f), y(44f))
            cubicTo(x(22.1f), y(32.8f), x(15.2f), y(25.9f), x(4f), y(24f))
            cubicTo(x(15.2f), y(22.1f), x(22.1f), y(15.2f), x(24f), y(4f))
            close()
        }
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                colors = listOf(SplashPrimary, SplashCoral, SplashSecondary),
                start = Offset(x(6f), y(6f)),
                end = Offset(x(42f), y(42f)),
            ),
        )
    }
}

// Reference splash artwork palette (fixed brand art, like the system splash).
private val SplashBackground = Color(0xFFFBF8FC)
private val SplashOnSurface = Color(0xFF1B1B1E)
private val SplashOnSurfaceVariant = Color(0xFF42474E)
private val SplashPrimary = Color(0xFF09436B)
private val SplashPrimaryContainer = Color(0xFF2B5B84)
private val SplashSecondary = Color(0xFFA6392C)
private val SplashCoral = Color(0xFFFF7C69)
private val SplashTertiary = Color(0xFFB07D2B)
private val SplashInk = Color(0xFF18181B)
private val SplashOutline = Color(0xFFC2C7CF)
private val SplashBlueWash = Color(0xFF9ECBFA).copy(alpha = 0.34f)
private val SplashCoralWash = Color(0xFFFFB4A8).copy(alpha = 0.30f)
private val SplashGoldWash = Color(0xFFF0BE6F).copy(alpha = 0.16f)
private val SplashCoralGlow = Color(0xFFFF7C69).copy(alpha = 0.36f)
private val SplashBlueGlow = Color(0xFF9ECBFA).copy(alpha = 0.28f)
