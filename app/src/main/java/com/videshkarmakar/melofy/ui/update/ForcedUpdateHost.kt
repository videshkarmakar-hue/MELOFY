package com.videshkarmakar.melofy.ui.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.videshkarmakar.melofy.R
import com.videshkarmakar.melofy.data.update.AppUpdateInstaller
import com.videshkarmakar.melofy.data.update.AppUpdateUiState
import com.videshkarmakar.melofy.data.update.cleanReleaseNotes

/**
 * Global, non-dismissible update prompt.
 *
 * Mounted once at the navigation root so it covers every screen. When a
 * newer release with a direct APK exists, the dialog cannot be closed,
 * backed out of, or tapped away — the only way forward is the in-app
 * download + install. Failures and releases without a direct APK show a
 * dismissible explanation instead (blocking forever there would strand
 * the user with no way to update), and GitHub is never opened.
 */
@Composable
fun ForcedUpdateHost(enabled: Boolean = true) {
    val viewModel: AppUpdateViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Re-read install permission whenever the app returns to foreground
    // (e.g. after granting it in system Settings).
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val canRequestInstalls = remember(resumeTick) {
        AppUpdateInstaller.canRequestInstalls(context)
    }

    LaunchedEffect(Unit) { viewModel.checkOnLaunch() }

    if (!enabled) return

    val blockingProperties = DialogProperties(
        dismissOnBackPress = false,
        dismissOnClickOutside = false,
    )
    val shape = RoundedCornerShape(24.dp)

    when (val current = state) {
        is AppUpdateUiState.Available -> {
            val update = current.update
            if (update.hasDirectApk) {
                AlertDialog(
                    onDismissRequest = {},
                    properties = blockingProperties,
                    shape = shape,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    title = { Text(stringResource(R.string.app_update_available_title)) },
                    text = {
                        Column {
                            Text(
                                stringResource(
                                    R.string.app_update_available_body,
                                    viewModel.currentVersionName,
                                    update.versionName,
                                ),
                            )
                            val notes = cleanReleaseNotes(update.release.body)
                            if (notes.isNotBlank()) {
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.app_update_required_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    },
                    confirmButton = {
                        Button(onClick = { viewModel.startUpdate(context, update) }) {
                            Text(stringResource(R.string.app_update_now))
                        }
                    },
                )
            } else {
                AlertDialog(
                    onDismissRequest = { viewModel.dismissMessage() },
                    shape = shape,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    title = { Text(stringResource(R.string.app_update_no_direct_apk_title)) },
                    text = {
                        Text(
                            stringResource(
                                R.string.app_update_no_direct_apk_body,
                                update.versionName,
                            ),
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { viewModel.dismissMessage() }) {
                            Text(stringResource(R.string.app_update_ok))
                        }
                    },
                )
            }
        }
        is AppUpdateUiState.Downloading -> {
            val percent = (current.fraction * 100).toInt()
            AlertDialog(
                onDismissRequest = {},
                properties = blockingProperties,
                shape = shape,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = { Text(stringResource(R.string.app_update_downloading_title)) },
                text = {
                    Column {
                        Text(stringResource(R.string.app_update_downloading_body, percent))
                        Spacer(Modifier.height(16.dp))
                        LinearProgressIndicator(
                            progress = { current.fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(
                                R.string.app_update_new_version,
                                current.update.versionName,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {},
            )
        }
        is AppUpdateUiState.Installing -> {
            AlertDialog(
                onDismissRequest = {},
                properties = blockingProperties,
                shape = shape,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = { Text(stringResource(R.string.app_update_installing_title)) },
                text = {
                    Column {
                        Text(stringResource(R.string.app_update_installing_body))
                        Spacer(Modifier.height(16.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {},
            )
        }
        is AppUpdateUiState.PermissionRequired -> {
            AlertDialog(
                onDismissRequest = {},
                properties = blockingProperties,
                shape = shape,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = { Text(stringResource(R.string.app_update_permission_title)) },
                text = { Text(stringResource(R.string.app_update_permission_body)) },
                confirmButton = {
                    Button(
                        onClick = {
                            if (canRequestInstalls) {
                                viewModel.startUpdate(context, current.update)
                            } else {
                                viewModel.openInstallPermissionSettings(context)
                            }
                        },
                    ) {
                        Text(
                            stringResource(
                                if (canRequestInstalls) R.string.app_update_now
                                else R.string.app_update_allow_installs,
                            ),
                        )
                    }
                },
            )
        }
        is AppUpdateUiState.Failed -> {
            AlertDialog(
                onDismissRequest = { viewModel.dismissMessage() },
                shape = shape,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = { Text(stringResource(R.string.app_update_error_title)) },
                text = { Text(current.message) },
                confirmButton = {
                    Button(onClick = {
                        if (current.retryable) viewModel.retry(context)
                        else viewModel.dismissMessage()
                    }) {
                        Text(
                            stringResource(
                                if (current.retryable) R.string.app_update_retry
                                else R.string.app_update_close,
                            ),
                        )
                    }
                },
                dismissButton = {
                    if (current.retryable) {
                        TextButton(onClick = { viewModel.dismissMessage() }) {
                            Text(stringResource(R.string.app_update_close))
                        }
                    }
                },
            )
        }
        else -> Unit
    }
}
