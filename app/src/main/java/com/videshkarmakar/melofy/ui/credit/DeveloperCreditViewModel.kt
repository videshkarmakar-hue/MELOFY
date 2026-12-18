package com.videshkarmakar.melofy.ui.credit

import androidx.lifecycle.ViewModel
import com.videshkarmakar.melofy.data.credit.DeveloperCreditManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** Thin bridge from the shared [DeveloperCreditManager] singleton to Compose. */
@HiltViewModel
class DeveloperCreditViewModel @Inject constructor(
    private val manager: DeveloperCreditManager,
) : ViewModel() {

    val visible: StateFlow<Boolean> = manager.visible

    fun scheduleOnLaunch() = manager.scheduleOnLaunch()

    fun onForegroundChanged(value: Boolean) = manager.onForegroundChanged(value)

    fun dismiss() = manager.dismiss()
}
