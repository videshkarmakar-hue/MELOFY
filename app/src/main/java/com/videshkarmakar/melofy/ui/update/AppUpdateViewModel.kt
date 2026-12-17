package com.videshkarmakar.melofy.ui.update

import android.content.Context
import androidx.lifecycle.ViewModel
import com.videshkarmakar.melofy.data.update.AppUpdateManager
import com.videshkarmakar.melofy.data.update.AvailableUpdate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import com.videshkarmakar.melofy.data.update.AppUpdateUiState
import javax.inject.Inject

/**
 * Thin bridge from the shared [AppUpdateManager] singleton to Compose.
 * Every screen gets its own ViewModel instance, but they all observe and
 * drive the same manager state, so the forced host and Settings can never
 * disagree about an update.
 */
@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    private val manager: AppUpdateManager,
) : ViewModel() {

    val state: StateFlow<AppUpdateUiState> = manager.state
    val currentVersionName: String get() = manager.currentVersionName

    fun checkOnLaunch() = manager.checkOnLaunch()

    fun onAppUpdateClicked(context: Context) = manager.onAppUpdateClicked(context)

    fun startUpdate(context: Context, update: AvailableUpdate) =
        manager.startUpdate(context, update)

    fun retry(context: Context) = manager.retry(context)

    fun dismissMessage() = manager.dismissMessage()

    fun openInstallPermissionSettings(context: Context) =
        manager.openInstallPermissionSettings(context)
}
