package com.videshkarmakar.melofy.ui.onboarding

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.videshkarmakar.melofy.R
import kotlinx.coroutines.delay

/**
 * Launch splash: the clean minimalist zoom stage from the reference
 * animation, ported natively. A breathing crimson halo sits behind a
 * frosted ring and the MELOFY logo disc; logo, ring and the bold MELOFY
 * wordmark all zoom in/out in sync (0.92↔1.08 logo, 0.95↔1.05 wordmark,
 * 3.2 s cycle). Shown on every cold start while the launch gate resolves;
 * opens after a ~4.5 s hold once the gate target is ready — no tap needed.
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

    LaunchedEffect(Unit) {
        delay(if (reduceMotion) REDUCED_SPLASH_MS else SPLASH_HOLD_MS)
        onFinished()
    }

    // One shared 3.2 s zoom cycle drives every layer in sync (reference).
    val infinite = rememberInfiniteTransition(label = "splashZoom")
    val logoScale by infinite.animateFloat(
        initialValue = 0.92f, targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(ZOOM_CYCLE_MS, easing = SplashEasing), RepeatMode.Reverse),
        label = "logoZoom",
    )
    val wordmarkScale by infinite.animateFloat(
        initialValue = 0.95f, targetValue = 1.05f,
        animationSpec = infiniteRepeatable(tween(ZOOM_CYCLE_MS, easing = SplashEasing), RepeatMode.Reverse),
        label = "wordmarkZoom",
    )
    val haloScale by infinite.animateFloat(
        initialValue = 0.88f, targetValue = 1.16f,
        animationSpec = infiniteRepeatable(tween(ZOOM_CYCLE_MS, easing = SplashEasing), RepeatMode.Reverse),
        label = "haloPulse",
    )
    val ringScale by infinite.animateFloat(
        initialValue = 0.94f, targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(ZOOM_CYCLE_MS, easing = SplashEasing), RepeatMode.Reverse),
        label = "ringExpand",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SplashBackground)
            .drawSplashHalo(
                scale = if (reduceMotion) 1f else haloScale,
                alpha = if (reduceMotion) 0.5f else 0.35f + 0.35f * (haloScale - 0.88f) / 0.28f,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(32.dp),
            modifier = Modifier.padding(horizontal = 40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                // Frosted ring breathing behind the logo disc.
                Box(
                    Modifier
                        .size(160.dp)
                        .graphicsLayer {
                            val s = if (reduceMotion) 1f else ringScale
                            scaleX = s
                            scaleY = s
                            alpha = if (reduceMotion) 0.3f else 0.45f - 0.27f * (s - 0.94f) / 0.24f
                        }
                        .clip(CircleShape)
                        .background(SplashContainerLow.copy(alpha = 0.3f))
                        .border(1.dp, SplashRingBorder, CircleShape),
                )
                // Logo disc: reference white disc + crimson glow shadow.
                Box(
                    Modifier
                        .size(112.dp)
                        .graphicsLayer {
                            val s = if (reduceMotion) 1f else logoScale
                            scaleX = s
                            scaleY = s
                            alpha = if (reduceMotion) 1f else 0.92f + 0.08f * (s - 0.92f) / 0.16f
                        }
                        .shadow(24.dp, CircleShape, spotColor = SplashCrimson)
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
                style = androidx.compose.material3.MaterialTheme.typography.displayLarge.copy(
                    fontSize = 36.sp,
                    lineHeight = 42.sp,
                    letterSpacing = 8.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = SplashOnSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .graphicsLayer {
                        val s = if (reduceMotion) 1f else wordmarkScale
                        scaleX = s
                        scaleY = s
                        alpha = if (reduceMotion) 1f else 0.85f + 0.15f * (s - 0.95f) / 0.10f
                    }
                    .semantics { heading() },
            )
        }
    }
}

private const val SPLASH_HOLD_MS = 4_500L
private const val REDUCED_SPLASH_MS = 600L
private const val ZOOM_CYCLE_MS = 3_200

private val SplashEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f) // reference ios-spring-enter

/** Soft crimson halo behind the stage; scale/alpha follow the zoom cycle. */
private fun Modifier.drawSplashHalo(scale: Float, alpha: Float): Modifier = drawBehind {
    val radius = size.minDimension * 0.42f * scale
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                SplashCrimson.copy(alpha = alpha * 0.55f),
                SplashCrimson.copy(alpha = alpha * 0.18f),
                Color.Transparent,
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

// Reference splash artwork palette (fixed brand art, like the system splash).
private val SplashBackground = Color(0xFF02060E)
private val SplashOnSurface = Color(0xFFFDFCFF)
private val SplashCrimson = Color(0xFFC50337)
private val SplashContainerLow = Color(0xFF161C25)
private val SplashRingBorder = Color(0xFFFDFCFF).copy(alpha = 0.15f)
