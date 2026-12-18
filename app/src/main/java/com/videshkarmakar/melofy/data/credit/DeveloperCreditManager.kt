package com.videshkarmakar.melofy.data.credit

import android.content.Context
import com.videshkarmakar.melofy.data.update.AppUpdateManager
import com.videshkarmakar.melofy.data.update.AppUpdateUiState
import com.videshkarmakar.melofy.playback.MusicPlayer
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random
import javax.inject.Inject
import javax.inject.Singleton

/** Random first-show delay after launch: never immediate, never predictable. */
internal const val CREDIT_MIN_DELAY_MS = 40_000L
internal const val CREDIT_MAX_DELAY_MS = 120_000L

/** At most one popup per day, however often the app is opened. */
internal const val CREDIT_COOLDOWN_MS = 24L * 60L * 60L * 1000L

/** The app must sit idle this long before the popup may appear. */
internal const val CREDIT_IDLE_GRACE_MS = 15_000L
internal const val CREDIT_POLL_MS = 5_000L

internal fun nextCreditDelayMs(random: Random = Random): Long =
    random.nextLong(CREDIT_MIN_DELAY_MS, CREDIT_MAX_DELAY_MS)

/** True when [lastShownMs] is at least [CREDIT_COOLDOWN_MS] in the past (or never shown). */
internal fun creditCooldownPassed(lastShownMs: Long, nowMs: Long): Boolean =
    lastShownMs <= 0L || nowMs - lastShownMs >= CREDIT_COOLDOWN_MS

/**
 * Owns the occasional Developer Credit popup: after a random delay on launch
 * it appears once, only while the app is foregrounded, not streaming, and no
 * update dialog is active — then it stays away for a day. The user dismisses
 * it with Close; there is deliberately no setting for it, so it cannot
 * become nagware through a toggle nobody finds.
 */
@Singleton
class DeveloperCreditManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val applicationScope: CoroutineScope,
    private val updateManager: AppUpdateManager,
    // Lazy: constructing the player engine just to ask "is anything playing"
    // at launch would spin up the whole playback stack for users who never
    // play. By the time the timer fires the playback UI exists anyway.
    private val musicPlayer: Lazy<MusicPlayer>,
) {
    private val _visible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    @Volatile
    private var foreground = false

    @Volatile
    private var dismissedThisSession = false

    private var scheduleJob: Job? = null

    private val preferences
        get() = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** The host reports foreground/background; the popup never shows in background. */
    fun onForegroundChanged(value: Boolean) {
        foreground = value
    }

    /** Schedules the single random-time appearance for this app session. */
    fun scheduleOnLaunch() {
        if (scheduleJob?.isActive == true || _visible.value || dismissedThisSession) return
        scheduleJob = applicationScope.launch {
            try {
                if (!creditCooldownPassed(preferences.getLong(KEY_LAST_SHOWN_MS, 0L), System.currentTimeMillis())) {
                    return@launch
                }
                delay(nextCreditDelayMs(Random))
                var idleSinceMs: Long? = null
                while (true) {
                    if (!isEligible()) {
                        idleSinceMs = null
                        delay(CREDIT_POLL_MS)
                        continue
                    }
                    val since = idleSinceMs ?: System.currentTimeMillis().also { idleSinceMs = it }
                    if (System.currentTimeMillis() - since >= CREDIT_IDLE_GRACE_MS) break
                    delay(CREDIT_POLL_MS)
                }
                // Synchronous commit: if the process dies right after, the
                // popup must not reappear on the next launch today.
                preferences.edit().putLong(KEY_LAST_SHOWN_MS, System.currentTimeMillis()).commit()
                _visible.value = true
            } catch (error: CancellationException) {
                throw error
            }
        }
    }

    /** Close button / outside tap / back. Never shows again this session. */
    fun dismiss() {
        dismissedThisSession = true
        _visible.value = false
    }

    /**
     * Foregrounded, not streaming or buffering, and no update state that
     * owns the screen. Paused playback is fine — the user is browsing, and
     * the popup is dismissible in one tap.
     */
    private fun isEligible(): Boolean {
        if (!foreground || dismissedThisSession) return false
        when (updateManager.state.value) {
            is AppUpdateUiState.Idle,
            is AppUpdateUiState.Checking,
            is AppUpdateUiState.UpToDate,
            -> Unit
            else -> return false
        }
        val playback = musicPlayer.get().state.value
        return !playback.isPlaying && !playback.isBuffering
    }

    private companion object {
        const val PREFS_NAME = "developer_credit_popup"
        const val KEY_LAST_SHOWN_MS = "last_shown_ms"
    }
}
