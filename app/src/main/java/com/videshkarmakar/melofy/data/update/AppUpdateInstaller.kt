package com.videshkarmakar.melofy.data.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.videshkarmakar.melofy.diagnostics.AppLog
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File

/** Entry point so the install-result receiver can reach the singleton manager. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppUpdateDependencies {
    fun appUpdateManager(): AppUpdateManager
}

/**
 * Installs a downloaded APK without leaving the app.
 *
 * Android never allows a plain app to install silently: [PackageInstaller]
 * still shows the system confirmation, but the download, verification and
 * install all happen in-app and no browser is involved. Pre-Android-10
 * builds (the legacy `minSdk=24` variant) fall back to the package-archive
 * VIEW intent through FileProvider.
 */
object AppUpdateInstaller {

    /** True when this app may request package installs on API 26+. */
    fun canRequestInstalls(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    /** Opens the system screen where the user grants install permission. */
    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    /**
     * Starts installation of [apkFile]. On the PackageInstaller path the
     * outcome arrives asynchronously in [AppUpdateInstallReceiver].
     */
    fun install(context: Context, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            installWithSession(context, apkFile)
        } else {
            installWithViewIntent(context, apkFile)
        }
    }

    private fun installWithSession(context: Context, apkFile: File) {
        val appContext = context.applicationContext
        val installer = appContext.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(appContext.packageName)
            setSize(apkFile.length())
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            apkFile.inputStream().use { input ->
                session.openWrite("melofy-update.apk", 0, apkFile.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val resultIntent = Intent(appContext, AppUpdateInstallReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                appContext,
                0,
                resultIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pendingIntent.intentSender)
        }
    }

    private fun installWithViewIntent(context: Context, apkFile: File) {
        val appContext = context.applicationContext
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.provider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(intent)
    }
}

/**
 * Receives PackageInstaller session results. `STATUS_PENDING_USER_ACTION`
 * carries the system confirmation activity, which is launched from here so
 * the user approves the install without ever leaving for a browser.
 */
class AppUpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val manager = runCatching {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                AppUpdateDependencies::class.java,
            ).appUpdateManager()
        }.getOrNull()
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmation = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirmation != null) {
                    confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirmation) }
                        .onFailure { AppLog.w("AppUpdate", "Confirmation activity failed", it) }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> manager?.onInstallSucceeded()
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                AppLog.w("AppUpdate", "Install failed status=$status message=$message")
                manager?.onInstallFailed(message?.takeIf { it.isNotBlank() })
            }
        }
    }
}
