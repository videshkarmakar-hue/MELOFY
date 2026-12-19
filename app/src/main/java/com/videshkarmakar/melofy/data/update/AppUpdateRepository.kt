package com.videshkarmakar.melofy.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.videshkarmakar.melofy.BuildConfig
import com.videshkarmakar.melofy.diagnostics.AppLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Raised when the downloaded APK is signed by a different key than the installed app. */
class UpdateSigningMismatchException(
    message: String = "Update APK is signed with a different key than the installed app",
) : IOException(message)

/** Outcome of checking GitHub for a newer release. */
sealed interface UpdateCheckOutcome {
    /** No release newer than the installed version exists. */
    data object UpToDate : UpdateCheckOutcome

    /** A newer release exists; [update].apkAsset is null without a direct APK. */
    data class Available(val update: AvailableUpdate) : UpdateCheckOutcome
}

/**
 * Talks to the GitHub releases API and downloads update APKs.
 *
 * The browser release page is never opened anywhere in the update flow:
 * [GithubRelease.htmlUrl] is parsed only so the model stays faithful to
 * the API, and no code path turns it into an Intent.
 */
@Singleton
class AppUpdateRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
) {
    private val downloadClient: OkHttpClient =
        okHttpClient.newBuilder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

    /** SHA-256 of the installed base APK; null when it cannot be read. */
    private val installedApkDigest: String? by lazy {
        runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            File(context.applicationInfo.sourceDir).inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.onFailure { AppLog.w(TAG, "Installed APK digest failed", it) }.getOrNull()
    }

    val currentVersionName: String get() = BuildConfig.VERSION_NAME

    @Suppress("DEPRECATION")
    val currentVersionCode: Long get() =
        context.packageManager.getPackageInfo(context.packageName, 0)
            .let { info ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
                else info.versionCode.toLong()
            }

    /**
     * Fetches the newest releases and returns the newest one newer than the
     * installed app. Throws [IOException] on network/HTTP failure so callers
     * can tell "no update" apart from "could not check".
     */
    suspend fun checkForUpdate(): UpdateCheckOutcome = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(RELEASES_API_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MELOFY-Android/${BuildConfig.VERSION_NAME}")
            .build()
        val body = okHttpClient.newCall(request).execute().use { response ->
            if (response.code == 404) {
                // No published releases yet — the same answer as an empty list.
                return@withContext UpdateCheckOutcome.UpToDate
            }
            if (!response.isSuccessful) {
                throw IOException("GitHub releases HTTP ${response.code}")
            }
            response.body?.string() ?: throw IOException("Empty GitHub response")
        }
        currentCoroutineContext().ensureActive()
        val releases = parseReleases(body)
        val update = selectNewestUpdate(releases, currentVersionName) { release ->
            selectApkAsset(
                assets = release.assets,
                isVivoOriginBuild = BuildConfig.VIVO_ORIGIN,
                sdkInt = Build.VERSION.SDK_INT,
            )
        }
        if (update == null || isUpdateInstalled(update)) UpdateCheckOutcome.UpToDate
        else UpdateCheckOutcome.Available(update)
    }

    /**
     * True when [update] is not newer than the installed app or its APK is
     * the installed APK itself. Hashing runs off the calling dispatcher
     * because the APK is large.
     */
    suspend fun isUpdateInstalled(update: AvailableUpdate): Boolean {
        if (compareVersions(update.versionName, currentVersionName) <= 0) return true
        val digest = update.apkAsset?.digest ?: return false
        val installed = withContext(Dispatchers.IO) { installedApkDigest } ?: return false
        return normalizeSha256(digest) == normalizeSha256(installed)
    }

    /** Directory holding downloaded update APKs (app-specific external storage). */
    fun updateDirectory(): File =
        (context.getExternalFilesDir("update") ?: File(context.cacheDir, "update"))
            .apply { mkdirs() }

    fun downloadedApkFor(update: AvailableUpdate): File? {
        val asset = update.apkAsset ?: return null
        val file = File(updateDirectory(), asset.name)
        return if (file.isFile && file.length() > 0) file else null
    }

    /**
     * Returns an already-downloaded APK only after re-checking its size,
     * digest, package name and signer. A previous failed attempt must never
     * be retried blindly.
     */
    suspend fun existingVerifiedApk(update: AvailableUpdate): File? = withContext(Dispatchers.IO) {
        val asset = update.apkAsset ?: return@withContext null
        val file = downloadedApkFor(update) ?: return@withContext null
        try {
            if (asset.sizeBytes > 0L && file.length() != asset.sizeBytes) {
                throw IOException("Cached APK size mismatch")
            }
            val expected = normalizeSha256(asset.digest)
            if (expected != null && sha256Of(file) != expected) {
                throw IOException("Cached APK digest mismatch")
            }
            verifyDownloadedPackage(file)
            file
        } catch (error: UpdateSigningMismatchException) {
            file.delete()
            throw error
        } catch (error: Exception) {
            AppLog.w(TAG, "Discarding cached update APK", error)
            file.delete()
            null
        }
    }

    /**
     * Downloads [asset] with progress in `[0, 1]`, verifies size/digest and
     * that the package inside really is a newer build of this app, then
     * returns the file ready to install. Throws [IOException] with a
     * user-presentable cause on any mismatch.
     */
    suspend fun downloadApk(
        asset: ReleaseAsset,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val directory = updateDirectory()
        val target = File(directory, asset.name)
        val partial = File(directory, "${asset.name}.part")
        if (partial.exists()) partial.delete()

        val request = Request.Builder()
            .url(asset.downloadUrl)
            .header("User-Agent", "MELOFY-Android/${BuildConfig.VERSION_NAME}")
            .build()
        val digest = MessageDigest.getInstance("SHA-256")
        var downloaded = 0L
        downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("APK download HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("Empty APK response")
            val total = body.contentLength().takeIf { it > 0 } ?: asset.sizeBytes
            body.byteStream().use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        if (total > 0) onProgress((downloaded.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        }
        currentCoroutineContext().ensureActive()

        if (asset.sizeBytes > 0 && downloaded != asset.sizeBytes) {
            partial.delete()
            throw IOException("APK size mismatch")
        }
        val expectedDigest = asset.digest
            ?.removePrefix("sha256:")
            ?.lowercase()
            ?.takeIf { it.isNotBlank() }
        if (expectedDigest != null) {
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != expectedDigest) {
                partial.delete()
                throw IOException("APK digest mismatch")
            }
        }
        if (!partial.renameTo(target)) {
            partial.copyTo(target, overwrite = true)
            partial.delete()
        }
        try {
            verifyDownloadedPackage(target)
        } catch (error: Exception) {
            target.delete()
            throw error
        }
        target
    }

    /**
     * A downloaded file is only installable when it is this app at a higher
     * versionCode. Refusing anything else stops a mis-tagged release (same
     * versionCode, wrong signer/variant) from looping the forced update
     * forever.
     */
    @Suppress("DEPRECATION")
    private fun verifyDownloadedPackage(file: File) {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw IOException("Downloaded file is not an APK")
        if (info.packageName != context.packageName) {
            throw IOException("Downloaded APK is for a different app")
        }
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
        if (versionCode <= currentVersionCode) {
            throw IOException("Downloaded APK is not newer than the installed app")
        }
        val downloadedSigners = signerDigests(info)
        val installedInfo = context.packageManager.getPackageInfo(context.packageName, flags)
        val installedSigners = signerDigests(installedInfo)
        if (downloadedSigners.isNotEmpty() &&
            installedSigners.isNotEmpty() &&
            downloadedSigners != installedSigners
        ) {
            throw UpdateSigningMismatchException()
        }
    }

    private fun signerDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return signatures.orEmpty().map { signature ->
            MessageDigest.getInstance("SHA-256")
                .digest(signature.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val TAG = "AppUpdate"
        const val GITHUB_REPO = "videshkarmakar-hue/MELOFY"
        const val RELEASES_API_URL = "https://api.github.com/repos/$GITHUB_REPO/releases?per_page=20"
    }
}
