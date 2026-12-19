package com.videshkarmakar.melofy.data.update

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Pure GitHub-release update logic for MELOFY's in-app updater.
 *
 * Everything in this file is Android-free so the version comparison, the
 * release pick and the APK-asset pick can be unit-tested on the JVM. The
 * network/download/install machinery lives in the repository/manager.
 */

/** One downloadable file attached to a GitHub release. */
data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    /** Size in bytes as reported by GitHub, or 0 when unknown. */
    val sizeBytes: Long = 0L,
    /** `sha256:<hex>` digest when GitHub reports one, else null. */
    val digest: String? = null,
)

/** A published GitHub release, trimmed to what the updater needs. */
data class GithubRelease(
    val tagName: String,
    val name: String,
    val body: String,
    val publishedAt: String,
    val isDraft: Boolean,
    val isPrerelease: Boolean,
    val htmlUrl: String,
    val assets: List<ReleaseAsset>,
) {
    /** Tag without the leading `v`, e.g. `v2.0.87` -> `2.0.87`. */
    val versionName: String get() = tagName.removePrefix("v").removePrefix("V")
}

/** A newer release plus the APK the installed variant should download, if any. */
data class AvailableUpdate(
    val release: GithubRelease,
    /** Null when the release carries no APK this variant may install. */
    val apkAsset: ReleaseAsset?,
) {
    val versionName: String get() = release.versionName
    val hasDirectApk: Boolean get() = apkAsset != null
}

private fun JsonObject.string(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun JsonObject.boolean(key: String): Boolean =
    if (this[key] == JsonNull || this[key] == null) false
    else (this[key] as? JsonPrimitive)?.booleanOrNull ?: false

private fun JsonObject.long(key: String): Long =
    (this[key] as? JsonPrimitive)?.longOrNull ?: 0L

/** Parses the GitHub `GET /repos/{owner}/{repo}/releases` array response. */
internal fun parseReleases(json: String): List<GithubRelease> {
    val root = kotlinx.serialization.json.Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
    return root.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val assets = (obj["assets"] as? JsonArray).orEmpty().mapNotNull { assetElement ->
            val asset = assetElement as? JsonObject ?: return@mapNotNull null
            val name = asset.string("name")
            val url = asset.string("browser_download_url")
            if (name.isBlank() || url.isBlank()) return@mapNotNull null
            ReleaseAsset(
                name = name,
                downloadUrl = url,
                sizeBytes = asset.long("size"),
                digest = asset.string("digest").takeIf { it.isNotBlank() },
            )
        }
        GithubRelease(
            tagName = obj.string("tag_name"),
            name = obj.string("name"),
            body = obj.string("body"),
            publishedAt = obj.string("published_at"),
            isDraft = obj.boolean("draft"),
            isPrerelease = obj.boolean("prerelease"),
            htmlUrl = obj.string("html_url"),
            assets = assets,
        )
    }.filter { it.tagName.isNotBlank() }
}

/** Bare lowercase hex of a GitHub `sha256:<hex>` asset digest, or null. */
internal fun normalizeSha256(digest: String?): String? =
    digest?.trim()
        ?.removePrefix("sha256:")
        ?.removePrefix("SHA256:")
        ?.lowercase()
        ?.takeIf { it.isNotBlank() }

/**
 * True when [update]'s APK is byte-identical to the installed APK, so
 * installing it cannot change the app's version. A release can be tagged
 * newer while attaching an already-built APK (v2.0.0.1 shipped the 2.0.0.0
 * debug build); without this check the updater offers that same download on
 * every launch forever.
 */
internal fun isAlreadyInstalled(update: AvailableUpdate, installedApkDigest: String?): Boolean {
    val installed = normalizeSha256(installedApkDigest) ?: return false
    val asset = normalizeSha256(update.apkAsset?.digest) ?: return false
    return installed == asset
}

/** True when PackageInstaller rejected an update because its signing key differs. */
internal fun isSignatureMismatchMessage(message: String?): Boolean {
    val text = message?.trim().orEmpty()
    if (text.isEmpty()) return false
    return text.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE", ignoreCase = true) ||
        text.contains("INSTALL_FAILED_SHARED_USER_INCOMPATIBLE", ignoreCase = true) ||
        text.contains("signature", ignoreCase = true) &&
        (text.contains("do not match", ignoreCase = true) ||
            text.contains("mismatch", ignoreCase = true))
}

/** True when [update]'s release was already skipped for an incompatible signature. */
internal fun isBlockedUpdate(update: AvailableUpdate, blockedTag: String?): Boolean =
    !blockedTag.isNullOrBlank() && update.release.tagName == blockedTag

/**
 * Release body without GitHub URLs or markdown emphasis: the update prompt
 * never sends users to GitHub, so the changelog must not advertise it.
 */
internal fun cleanReleaseNotes(body: String, maxChars: Int = 600): String =
    body.lineSequence()
        .map { it.trim() }
        .filterNot { it.contains("github.com", ignoreCase = true) }
        .map { it.replace("**", "").replace("__", "").replace("`", "").trim() }
        .joinToString("\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
        .take(maxChars)

/**
 * Splits a version into numeric components: `v2.0.87` -> [2, 0, 87],
 * `2.0.0.0` -> [2, 0, 0, 0]. Non-numeric suffixes (`-beta1`) contribute
 * their leading number so comparisons stay total and deterministic.
 */
internal fun versionComponents(version: String): List<Int> =
    version.trim()
        .removePrefix("v").removePrefix("V")
        .split('.', '-', '_', '+', ' ')
        .filter { it.isNotBlank() }
        .map { segment -> segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

/** Negative when [a] is older than [b], positive when newer, 0 when equal. */
internal fun compareVersions(a: String, b: String): Int {
    val left = versionComponents(a)
    val right = versionComponents(b)
    for (i in 0 until maxOf(left.size, right.size)) {
        val x = left.getOrElse(i) { 0 }
        val y = right.getOrElse(i) { 0 }
        if (x != y) return x.compareTo(y)
    }
    return 0
}

/**
 * Picks the newest non-draft release strictly newer than [currentVersion].
 *
 * The list endpoint is used instead of `/releases/latest` because the
 * automatic per-push workflow publishes prereleases, which `/latest`
 * ignores by design.
 */
internal fun selectNewestUpdate(
    releases: List<GithubRelease>,
    currentVersion: String,
    apkFor: (GithubRelease) -> ReleaseAsset?,
): AvailableUpdate? =
    releases
        .asSequence()
        .filter { !it.isDraft }
        .filter { compareVersions(it.versionName, currentVersion) > 0 }
        .maxWithOrNull { a, b ->
            val byVersion = compareVersions(a.versionName, b.versionName)
            if (byVersion != 0) byVersion else a.publishedAt.compareTo(b.publishedAt)
        }
        ?.let { release -> AvailableUpdate(release, apkFor(release)) }

/**
 * Chooses the APK asset matching the installed variant.
 *
 * A release may carry up to seven APKs (universal, uncompressed, android7,
 * tv, wear, wear-vivo-origin, vivo-origin). Installing the wrong variant
 * would either fail or side-load a different app, so anything that does
 * not match this variant yields null — the caller then shows the in-app
 * "no direct download" message instead of guessing.
 */
internal fun selectApkAsset(
    assets: List<ReleaseAsset>,
    isVivoOriginBuild: Boolean,
    sdkInt: Int,
): ReleaseAsset? {
    val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
    if (apks.isEmpty()) return null
    fun name(asset: ReleaseAsset) = asset.name.lowercase()
    fun isWear(asset: ReleaseAsset) = name(asset).contains("wear")
    fun isTv(asset: ReleaseAsset) =
        // "MELOFY-tv-v..." — word-boundary-ish check without regex cost.
        name(asset).contains("-tv-") || name(asset).contains("-tv.") || name(asset).endsWith("tv.apk")
    fun isVivo(asset: ReleaseAsset) = name(asset).contains("vivo-origin")
    fun isAndroid7(asset: ReleaseAsset) = name(asset).contains("android7")
    fun isUncompressed(asset: ReleaseAsset) =
        name(asset).contains("uncompressed") || name(asset).contains("rawrelease")

    if (isVivoOriginBuild) {
        // The vivo build is a separate applicationId; only its own APK may
        // ever update it.
        return apks.firstOrNull { isVivo(it) && !isWear(it) }
    }

    val phoneApks = apks.filter { !isWear(it) && !isTv(it) && !isVivo(it) }
    if (sdkInt < 29) {
        // Legacy Android 7-9 installs only exist as the android7 variant.
        phoneApks.firstOrNull { isAndroid7(it) }?.let { return it }
    }
    val modern = phoneApks.filter { !isAndroid7(it) }
    return modern.firstOrNull { name(it).contains("universal") && !isUncompressed(it) }
        ?: modern.firstOrNull { name(it).contains("debug") && !isUncompressed(it) }
        ?: modern.firstOrNull { !isUncompressed(it) }
        ?: modern.firstOrNull()
}
