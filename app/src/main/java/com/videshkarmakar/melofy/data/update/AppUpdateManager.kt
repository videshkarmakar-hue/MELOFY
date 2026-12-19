package com.videshkarmakar.melofy.data.update

import android.content.Context
import com.videshkarmakar.melofy.R
import com.videshkarmakar.melofy.diagnostics.AppLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** UI state for the in-app updater, shared by the forced host and Settings. */
sealed interface AppUpdateUiState {
    data object Idle : AppUpdateUiState
    data object Checking : AppUpdateUiState
    data class UpToDate(val versionName: String) : AppUpdateUiState

    /** Newer release found. [AvailableUpdate.apkAsset] null means no direct APK. */
    data class Available(val update: AvailableUpdate) : AppUpdateUiState
    data class Downloading(val update: AvailableUpdate, val fraction: Float) : AppUpdateUiState
    data class Installing(val update: AvailableUpdate) : AppUpdateUiState

    /** Update downloaded (or ready) but install permission is missing. */
    data class PermissionRequired(val update: AvailableUpdate) : AppUpdateUiState

    /** Dismissible failure; [update] is the retry target when one exists. */
    data class Failed(
        val message: String,
        val update: AvailableUpdate?,
        val retryable: Boolean = true,
    ) : AppUpdateUiState
}

/**
 * Single owner of update checks, downloads and installs.
 *
 * Checks run automatically when the app opens ([checkOnLaunch], throttled)
 * and periodically in the background (see [AppUpdateWorker], which primes
 * the persisted cache so the next launch can prompt instantly, even
 * offline). A ready update with a direct APK is a forced, non-dismissible
 * prompt in the UI host; releases without a suitable APK only ever show
 * an explanation — the GitHub page is never opened.
 */
@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: AppUpdateRepository,
    private val applicationScope: CoroutineScope,
) {
    private val _state = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    val currentVersionName: String get() = repository.currentVersionName

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    @Volatile
    private var pendingUpdate: AvailableUpdate? = null

    private val preferences
        get() = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Launch-time check: show any cached newer release immediately, then
     * re-check GitHub when the throttle has expired. Auto failures are
     * silent — a launch must never be blocked by a network error dialog.
     */
    fun checkOnLaunch() {
        val current = _state.value
        if (current is AppUpdateUiState.Downloading ||
            current is AppUpdateUiState.Installing ||
            current is AppUpdateUiState.PermissionRequired ||
            current is AppUpdateUiState.Available
        ) return
        if (checkJob?.isActive == true) return
        checkJob = applicationScope.launch {
            val cached = loadCachedUpdate()
            if (cached != null && _state.value !is AppUpdateUiState.Checking) {
                pendingUpdate = cached
                _state.value = AppUpdateUiState.Available(cached)
            }
            val lastCheck = preferences.getLong(KEY_LAST_CHECK_MS, 0L)
            if (System.currentTimeMillis() - lastCheck < AUTO_CHECK_INTERVAL_MS) return@launch
            runNetworkCheck(manual = false)
        }
    }

    /** Manual check from Settings: bypasses the throttle and reports errors. */
    fun checkNow() {
        if (checkJob?.isActive == true) return
        checkJob = applicationScope.launch { runNetworkCheck(manual = true) }
    }

    /** Background refresh used by [AppUpdateWorker]; updates cache + state. */
    suspend fun refreshCacheFromNetwork(): Boolean {
        if (downloadJob?.isActive == true) return true
        val previous = _state.value
        return try {
            when (val outcome = repository.checkForUpdate()) {
                is UpdateCheckOutcome.UpToDate -> {
                    clearCachedUpdate(markChecked = true)
                    if (previous !is AppUpdateUiState.Downloading) {
                        _state.value = AppUpdateUiState.UpToDate(currentVersionName)
                    }
                    true
                }
                is UpdateCheckOutcome.Available -> {
                    if (isBlocked(outcome.update)) {
                        clearCachedUpdate(markChecked = true)
                        pendingUpdate = null
                        if (previous !is AppUpdateUiState.Downloading &&
                            previous !is AppUpdateUiState.Installing &&
                            previous !is AppUpdateUiState.PermissionRequired
                        ) {
                            _state.value = AppUpdateUiState.UpToDate(currentVersionName)
                        }
                    } else {
                        saveCachedUpdate(outcome.update)
                        pendingUpdate = outcome.update
                        if (previous !is AppUpdateUiState.Available &&
                            previous !is AppUpdateUiState.Downloading &&
                            previous !is AppUpdateUiState.PermissionRequired
                        ) {
                            _state.value = AppUpdateUiState.Available(outcome.update)
                        }
                    }
                    true
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AppLog.w(TAG, "Background update check failed", error)
            false
        }
    }

    /**
     * Settings "App Update" tap: start the in-app update when one is ready,
     * otherwise check now. A release without a direct APK keeps showing its
     * explanation dialog from state — tapping never opens GitHub.
     */
    fun onAppUpdateClicked(clickContext: Context) {
        when (val current = _state.value) {
            is AppUpdateUiState.Checking,
            is AppUpdateUiState.Downloading,
            is AppUpdateUiState.Installing,
            -> Unit
            is AppUpdateUiState.Available -> {
                if (current.update.hasDirectApk) startUpdate(clickContext, current.update)
            }
            is AppUpdateUiState.PermissionRequired -> {
                if (AppUpdateInstaller.canRequestInstalls(clickContext)) {
                    startUpdate(clickContext, current.update)
                } else {
                    AppUpdateInstaller.openInstallPermissionSettings(clickContext)
                }
            }
            is AppUpdateUiState.Failed -> retry(clickContext)
            else -> checkNow()
        }
    }

    /** Downloads (when needed) and installs [update] without leaving the app. */
    fun startUpdate(clickContext: Context, update: AvailableUpdate) {
        val asset = update.apkAsset ?: run {
            _state.value = AppUpdateUiState.Available(update)
            return
        }
        pendingUpdate = update
        if (!AppUpdateInstaller.canRequestInstalls(clickContext)) {
            _state.value = AppUpdateUiState.PermissionRequired(update)
            return
        }
        if (downloadJob?.isActive == true) return
        val appContext = clickContext.applicationContext
        downloadJob = applicationScope.launch {
            try {
                val file = repository.existingVerifiedApk(update) ?: run {
                    _state.value = AppUpdateUiState.Downloading(update, 0f)
                    repository.downloadApk(asset) { fraction ->
                        _state.value = AppUpdateUiState.Downloading(update, fraction)
                    }
                }
                _state.value = AppUpdateUiState.Installing(update)
                AppUpdateInstaller.install(appContext, file)
                if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
                    // The VIEW-intent path returns immediately behind the
                    // system installer; the next check re-offers the update
                    // if the user cancelled there.
                    _state.value = AppUpdateUiState.Available(update)
                }
            } catch (error: CancellationException) {
                _state.value = AppUpdateUiState.Available(update)
                throw error
            } catch (error: UpdateSigningMismatchException) {
                AppLog.w(TAG, "Update rejected: signer differs from installed app", error)
                blockUpdate(update)
                clearCachedUpdate(markChecked = true)
                pendingUpdate = null
                _state.value = AppUpdateUiState.Failed(
                    message = appContext.getString(R.string.app_update_error_signature),
                    update = null,
                    retryable = false,
                )
            } catch (error: Exception) {
                AppLog.w(TAG, "Update download/install failed", error)
                _state.value = AppUpdateUiState.Failed(
                    message = appContext.getString(R.string.app_update_error_download),
                    update = update,
                )
            }
        }
    }

    /** Retry button on the failure dialog. */
    fun retry(clickContext: Context) {
        val failed = _state.value as? AppUpdateUiState.Failed ?: return
        val update = failed.update
        if (update != null && update.hasDirectApk) {
            startUpdate(clickContext, update)
        } else {
            checkNow()
        }
    }

    /** Dismisses informational states (no-APK message, failures). */
    fun dismissMessage() {
        val current = _state.value
        if (current is AppUpdateUiState.Failed ||
            (current is AppUpdateUiState.Available && !current.update.hasDirectApk)
        ) {
            _state.value = AppUpdateUiState.Idle
        }
    }

    /** Called by the install receiver on success; cache is cleared. */
    fun onInstallSucceeded() {
        // The system kills this process right after install: remember the
        // installed tag synchronously so a release whose asset has no digest
        // is not offered again from the stale cache.
        val installed = pendingUpdate
        if (installed != null) {
            preferences.edit()
                .putString(KEY_INSTALLED_TAG, installed.release.tagName)
                .commit()
        }
        clearCachedUpdate(markChecked = true)
        pendingUpdate = null
        _state.value = AppUpdateUiState.Idle
    }

    /** Called by the install receiver on failure; retry stays possible. */
    fun onInstallFailed(systemMessage: String?) {
        AppLog.w(TAG, "Install failed: $systemMessage")
        if (isSignatureMismatchMessage(systemMessage)) {
            val update = pendingUpdate
            blockUpdate(update)
            update?.let { repository.downloadedApkFor(it)?.delete() }
            clearCachedUpdate(markChecked = true)
            pendingUpdate = null
            _state.value = AppUpdateUiState.Failed(
                message = context.getString(R.string.app_update_error_signature),
                update = null,
                retryable = false,
            )
            return
        }
        _state.value = AppUpdateUiState.Failed(
            message = systemMessage?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.app_update_error_install),
            update = pendingUpdate,
        )
    }

    /** Opens the system install-permission screen for [update]. */
    fun openInstallPermissionSettings(clickContext: Context) {
        AppUpdateInstaller.openInstallPermissionSettings(clickContext)
    }

    private suspend fun runNetworkCheck(manual: Boolean) {
        val previous = _state.value
        _state.value = AppUpdateUiState.Checking
        try {
            when (val outcome = repository.checkForUpdate()) {
                is UpdateCheckOutcome.UpToDate -> {
                    clearCachedUpdate(markChecked = true)
                    pendingUpdate = null
                    _state.value = AppUpdateUiState.UpToDate(currentVersionName)
                }
                is UpdateCheckOutcome.Available -> {
                    if (isBlocked(outcome.update)) {
                        clearCachedUpdate(markChecked = true)
                        pendingUpdate = null
                        _state.value = AppUpdateUiState.UpToDate(currentVersionName)
                    } else {
                        saveCachedUpdate(outcome.update)
                        pendingUpdate = outcome.update
                        _state.value = AppUpdateUiState.Available(outcome.update)
                    }
                }
            }
        } catch (error: CancellationException) {
            _state.value = if (previous is AppUpdateUiState.Checking) AppUpdateUiState.Idle else previous
            throw error
        } catch (error: Exception) {
            AppLog.w(TAG, "Update check failed", error)
            _state.value = if (manual) {
                AppUpdateUiState.Failed(
                    message = context.getString(R.string.app_update_error_check),
                    update = pendingUpdate ?: loadCachedUpdate(),
                )
            } else if (previous is AppUpdateUiState.Checking) {
                AppUpdateUiState.Idle
            } else {
                previous
            }
        }
    }

    private fun saveCachedUpdate(update: AvailableUpdate) {
        val release = update.release
        val asset = update.apkAsset
        preferences.edit()
            .putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis())
            .putString(KEY_TAG, release.tagName)
            .putString(KEY_NAME, release.name)
            .putString(KEY_BODY, release.body)
            .putString(KEY_PUBLISHED_AT, release.publishedAt)
            .putString(KEY_HTML_URL, release.htmlUrl)
            .putBoolean(KEY_PRERELEASE, release.isPrerelease)
            .putString(KEY_APK_NAME, asset?.name.orEmpty())
            .putString(KEY_APK_URL, asset?.downloadUrl.orEmpty())
            .putLong(KEY_APK_SIZE, asset?.sizeBytes ?: 0L)
            .putString(KEY_APK_DIGEST, asset?.digest.orEmpty())
            .apply()
    }

    private suspend fun loadCachedUpdate(): AvailableUpdate? {
        val prefs = preferences
        val tag = prefs.getString(KEY_TAG, null)?.takeIf { it.isNotBlank() } ?: return null
        if (tag == prefs.getString(KEY_INSTALLED_TAG, null)) return null
        val version = tag.removePrefix("v").removePrefix("V")
        if (compareVersions(version, currentVersionName) <= 0) return null
        val apkUrl = prefs.getString(KEY_APK_URL, "").orEmpty()
        val release = GithubRelease(
            tagName = tag,
            name = prefs.getString(KEY_NAME, "").orEmpty(),
            body = prefs.getString(KEY_BODY, "").orEmpty(),
            publishedAt = prefs.getString(KEY_PUBLISHED_AT, "").orEmpty(),
            isDraft = false,
            isPrerelease = prefs.getBoolean(KEY_PRERELEASE, false),
            htmlUrl = prefs.getString(KEY_HTML_URL, "").orEmpty(),
            assets = if (apkUrl.isBlank()) {
                emptyList()
            } else {
                listOf(
                    ReleaseAsset(
                        name = prefs.getString(KEY_APK_NAME, "").orEmpty(),
                        downloadUrl = apkUrl,
                        sizeBytes = prefs.getLong(KEY_APK_SIZE, 0L),
                        digest = prefs.getString(KEY_APK_DIGEST, null)?.takeIf { it.isNotBlank() },
                    ),
                )
            },
        )
        val asset = release.assets.firstOrNull()
        val cached = AvailableUpdate(release, asset)
        if (isBlocked(cached)) return null
        // Cached releases predate a fix build too: ignore any whose APK is
        // the installed APK (older releases stored the same debug binary).
        return if (repository.isUpdateInstalled(cached)) null else cached
    }

    private fun blockUpdate(update: AvailableUpdate?) {
        val tag = update?.release?.tagName?.takeIf { it.isNotBlank() } ?: return
        preferences.edit().putString(KEY_BLOCKED_TAG, tag).apply()
        AppLog.w(TAG, "Skipping update $tag: signing key differs from installed app")
    }

    private fun isBlocked(update: AvailableUpdate): Boolean =
        isBlockedUpdate(update, preferences.getString(KEY_BLOCKED_TAG, null))

    private fun clearCachedUpdate(markChecked: Boolean) {
        val edit = preferences.edit()
            .remove(KEY_TAG).remove(KEY_NAME).remove(KEY_BODY)
            .remove(KEY_PUBLISHED_AT).remove(KEY_HTML_URL).remove(KEY_PRERELEASE)
            .remove(KEY_APK_NAME).remove(KEY_APK_URL).remove(KEY_APK_SIZE).remove(KEY_APK_DIGEST)
        if (markChecked) edit.putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis())
        edit.apply()
    }

    private companion object {
        const val TAG = "AppUpdate"
        const val PREFS_NAME = "app_update_cache"
        const val AUTO_CHECK_INTERVAL_MS = 5 * 60 * 1000L

        const val KEY_LAST_CHECK_MS = "last_check_ms"
        const val KEY_TAG = "tag"
        const val KEY_NAME = "name"
        const val KEY_BODY = "body"
        const val KEY_PUBLISHED_AT = "published_at"
        const val KEY_HTML_URL = "html_url"
        const val KEY_PRERELEASE = "prerelease"
        const val KEY_APK_NAME = "apk_name"
        const val KEY_APK_URL = "apk_url"
        const val KEY_APK_SIZE = "apk_size"
        const val KEY_APK_DIGEST = "apk_digest"
        const val KEY_INSTALLED_TAG = "installed_tag"
        const val KEY_BLOCKED_TAG = "blocked_tag"
    }
}
