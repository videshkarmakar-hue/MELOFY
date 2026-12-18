package com.videshkarmakar.melofy.ui.credit

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.videshkarmakar.melofy.R
import com.videshkarmakar.melofy.diagnostics.AppLog
import com.videshkarmakar.melofy.ui.common.ExpressiveMotion
import com.videshkarmakar.melofy.ui.common.expressivePressScale
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Mounted once at the navigation root (below the forced update host). The
 * dialog itself is timed by [com.videshkarmakar.melofy.data.credit.DeveloperCreditManager]:
 * once per session, at a random moment, never while streaming, never more
 * than once a day — and always one tap away from gone.
 */
@Composable
fun DeveloperCreditHost(enabled: Boolean = true) {
    val viewModel: DeveloperCreditViewModel = hiltViewModel()
    val visible by viewModel.visible.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        viewModel.onForegroundChanged(
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
        )
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME ->
                    viewModel.onForegroundChanged(true)
                Lifecycle.Event.ON_STOP -> viewModel.onForegroundChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) { viewModel.scheduleOnLaunch() }

    if (!enabled || !visible) return
    DeveloperCreditDialog(onDismiss = viewModel::dismiss)
}

@Composable
private fun DeveloperCreditDialog(onDismiss: () -> Unit) {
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
    val scale = remember { Animatable(if (reduceMotion) 1f else 0.92f) }
    val alpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduceMotion) return@LaunchedEffect
        coroutineScope {
            launch { alpha.animateTo(1f, ExpressiveMotion.effectsDefault()) }
            scale.animateTo(1f, ExpressiveMotion.spatialDefault())
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 24.dp,
            modifier = Modifier
                .widthIn(max = 340.dp)
                .fillMaxWidth(0.88f)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    this.alpha = alpha.value
                },
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 28.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                // Bundled portrait: pixel-identical to the hosted portrait
                // URL, so the popup never waits on the network to appear.
                Image(
                    painter = painterResource(R.drawable.developer_portrait),
                    contentDescription = stringResource(R.string.credits_portrait_description),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(168.dp)
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(20.dp)),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.credits_title).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.credits_name),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.credits_role),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.credit_popup_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "- " + stringResource(R.string.credits_name).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    text = stringResource(R.string.credit_popup_connect),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    creditLinks.forEachIndexed { index, link ->
                        CreditSocialSlot(
                            link = link,
                            index = index,
                            reduceMotion = reduceMotion,
                            onClick = { openCreditLink(context, link.url) },
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = onDismiss,
                    shape = CircleShape,
                    modifier = Modifier
                        .width(132.dp)
                        .height(48.dp),
                ) {
                    Text(stringResource(R.string.credit_popup_close))
                }
            }
        }
    }
}

private class CreditLink(
    val labelRes: Int,
    val url: String,
    /** Brand disc gradient (content color, not a theme role). */
    val colors: List<Color>,
    val iconRes: Int? = null,
    val vector: ImageVector? = null,
)

private val creditLinks = listOf(
    CreditLink(
        labelRes = R.string.credit_link_website,
        url = "https://videshkarmakarlive.vercel.app/",
        colors = listOf(Color(0xFF3E8BFF), Color(0xFF175CD3)),
        vector = Icons.Filled.Language,
    ),
    CreditLink(
        labelRes = R.string.credit_link_spotify,
        url = "https://open.spotify.com/artist/2eJEzi0mzJB60zVJf0OjWP",
        colors = listOf(Color(0xFF22D95E), Color(0xFF129A43)),
        iconRes = R.drawable.ic_spotify,
    ),
    CreditLink(
        labelRes = R.string.credit_link_instagram,
        url = "https://www.instagram.com/code.red_videsh/",
        colors = listOf(Color(0xFFFEDA75), Color(0xFFFF7A59), Color(0xFFD62976), Color(0xFF4F5BD5)),
        iconRes = R.drawable.ic_credit_instagram,
    ),
    CreditLink(
        labelRes = R.string.credit_link_youtube,
        url = "https://www.youtube.com/@videshkarmakar2000",
        colors = listOf(Color(0xFFFF4D4D), Color(0xFFCC0000)),
        iconRes = R.drawable.ic_credit_youtube,
    ),
    CreditLink(
        labelRes = R.string.credit_link_facebook,
        url = "https://www.facebook.com/gfx.videsh",
        colors = listOf(Color(0xFF2D8CFF), Color(0xFF166FE5)),
        iconRes = R.drawable.ic_credit_facebook,
    ),
)

/**
 * One glossy brand disc: gradient body, top light + bottom shade for the 3D
 * read, spring press squish, and a staggered spring entrance.
 */
@Composable
private fun CreditSocialSlot(
    link: CreditLink,
    index: Int,
    reduceMotion: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val enterScale = remember { Animatable(if (reduceMotion) 1f else 0.55f) }
    val enterAlpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduceMotion) return@LaunchedEffect
        delay(index * 70L)
        coroutineScope {
            launch { enterAlpha.animateTo(1f, ExpressiveMotion.effectsDefault()) }
            enterScale.animateTo(1f, ExpressiveMotion.spatialDefault())
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = enterScale.value
                scaleY = enterScale.value
                alpha = enterAlpha.value
            }
            .expressivePressScale(interactionSource, targetScale = 0.88f)
            .shadow(8.dp, CircleShape, clip = false)
            .clip(CircleShape)
            .background(Brush.linearGradient(link.colors))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false),
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        // 3D lighting: light from the top, shade at the bottom.
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.35f), Color.Transparent),
                    ),
                )
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.16f)),
                    ),
                ),
        )
        val description = stringResource(link.labelRes)
        if (link.vector != null) {
            Icon(
                imageVector = link.vector,
                contentDescription = description,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
        } else {
            Icon(
                painter = painterResource(link.iconRes ?: R.drawable.ic_spotify),
                contentDescription = description,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

private fun openCreditLink(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { AppLog.w("DevCredit", "Social link failed: $url", it) }
}
