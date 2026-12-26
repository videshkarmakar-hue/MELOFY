package com.videshkarmakar.melofy.ui.onboarding

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.videshkarmakar.melofy.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Launch splash: the clean minimalist single-row stage from the reference —
 * logo disc + pulsing ring + bold MELOFY wordmark side by side on a dark
 * surface with a faint warm glow. The logo and wordmark run ONE damped
 * zoom-settle over 4.4 s (0.35→1.18→0.88→1.12→0.94→1.05→1.0 logo,
 * 0.45→1.14→0.90→1.10→0.95→1.04→1.0 wordmark) while the ring breathes
 * behind them; then the launch gate exits with a zoom-out fade into the app.
 * Shown on every cold start; opens after the ~4.4 s settle once the gate
 * target is ready — no tap needed.
 *
 * Palette is the reference splash artwork itself (fixed brand art, like the
 * system splash color), so it reads identical in light and dark mode.
 */
@Composable
fun GreetingScreen(
    onFinished: () -> Unit,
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

    // One-shot damped settle (reference keyframes, 4.4 s). Alpha rides the
    // first leg: 0 → 1 by 18%; scale settles with decaying overshoot.
    val logoScale = remember { Animatable(if (reduceMotion) 1f else 0.35f) }
    val logoAlpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val textScale = remember { Animatable(if (reduceMotion) 1f else 0.45f) }
    val textAlpha = remember { Animatable(if (reduceMotion) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (reduceMotion) {
            delay(REDUCED_SPLASH_MS)
            onFinished()
            return@LaunchedEffect
        }
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = ZOOM_SETTLE_MS
                    (0.35f at 0).using(SplashEasing)
                    (1.18f at 792).using(SplashEasing) // 18%
                    (0.88f at 1_584).using(SplashEasing) // 36%
                    (1.12f at 2_376).using(SplashEasing) // 54%
                    (0.94f at 3_168).using(SplashEasing) // 72%
                    (1.05f at 3_872).using(SplashEasing) // 88%
                    1f at ZOOM_SETTLE_MS
                },
            )
        }
        launch { logoAlpha.animateTo(1f, tween(792, easing = SplashEasing)) }
        launch {
            textScale.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = ZOOM_SETTLE_MS
                    (0.45f at 0).using(SplashEasing)
                    (1.14f at 880).using(SplashEasing) // 20%
                    (0.90f at 1_672).using(SplashEasing) // 38%
                    (1.10f at 2_464).using(SplashEasing) // 56%
                    (0.95f at 3_256).using(SplashEasing) // 74%
                    (1.04f at 3_960).using(SplashEasing) // 90%
                    1f at ZOOM_SETTLE_MS
                },
            )
        }
        launch { textAlpha.animateTo(1f, tween(880, easing = SplashEasing)) }
        delay(ZOOM_SETTLE_MS.toLong())
        onFinished()
    }

    // Ring breathes on its own 2.2 s cycle for the whole hold.
    val infinite = rememberInfiniteTransition(label = "splashRing")
    val ringScale by infinite.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            tween(2_200, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
            RepeatMode.Reverse,
        ),
        label = "ringPulse",
    )
    val ringAlpha by infinite.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.5f,
        animationSpec = infiniteRepeatable(
            tween(2_200, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
            RepeatMode.Reverse,
        ),
        label = "ringFade",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SplashBackground)
            .drawSplashGlow(),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(horizontal = 32.dp),
        ) {
            // Logo disc inside its breathing ring.
            Box(
                Modifier.size(80.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            val s = if (reduceMotion) 1f else ringScale
                            scaleX = s
                            scaleY = s
                            alpha = if (reduceMotion) 0.3f else ringAlpha
                        }
                        .clip(CircleShape)
                        .border(1.dp, SplashRingBorder.copy(alpha = 0.5f), CircleShape),
                )
                Box(
                    Modifier
                        .size(64.dp)
                        .graphicsLayer {
                            scaleX = logoScale.value
                            scaleY = logoScale.value
                            alpha = logoAlpha.value
                        }
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.splash_logo),
                        contentDescription = stringResource(R.string.app_name),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 28.sp,
                    lineHeight = 32.sp,
                    letterSpacing = (-0.8).sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = SplashOnSurface,
                maxLines = 1,
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = textScale.value
                        scaleY = textScale.value
                        alpha = textAlpha.value
                    }
                    .semantics { heading() },
            )
        }
    }
}

private const val ZOOM_SETTLE_MS = 4_400
private const val REDUCED_SPLASH_MS = 600L

private val SplashEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f) // reference ios-spring-enter

/** Faint warm glow behind the emblem (reference: dark-red container at 20%). */
private fun Modifier.drawSplashGlow(): Modifier = drawBehind {
    // Warm glow behind the emblem: big, soft, fixed (reference blur-3xl wash).
    val radius = size.minDimension * 0.42f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                SplashGlow.copy(alpha = 0.20f),
                SplashGlow.copy(alpha = 0.07f),
                Color.Transparent,
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
    // Anchor kept so the gradient stays centered on resize.
    drawCircle(Color.Transparent, radius = 1f, center = Offset(center.x, center.y))
}

// Reference splash artwork palette (fixed brand art, like the system splash).
private val SplashBackground = Color(0xFF111416)
private val SplashOnSurface = Color(0xFFE2E2E6)
private val SplashRingBorder = Color(0xFF41474E)
private val SplashGlow = Color(0xFF93000A)
