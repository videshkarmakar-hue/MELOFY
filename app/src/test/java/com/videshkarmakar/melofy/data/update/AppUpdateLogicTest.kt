package com.videshkarmakar.melofy.data.update

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AppUpdateLogicTest {

    // -- Version comparison -------------------------------------------------

    @Test
    fun `newer patch wins`() {
        assertThat(compareVersions("2.0.1", "2.0.0.0")).isGreaterThan(0)
        assertThat(compareVersions("2.0.0.0", "2.0.1")).isLessThan(0)
    }

    @Test
    fun `auto workflow run-number patch outranks zero-filled current version`() {
        assertThat(compareVersions("2.0.87", "2.0.0.0")).isGreaterThan(0)
    }

    @Test
    fun `old 1 x tags never outrank the 2 x app`() {
        assertThat(compareVersions("1.0.9", "2.0.0.0")).isLessThan(0)
    }

    @Test
    fun `missing components compare as zero and v prefix is ignored`() {
        assertThat(compareVersions("v2.0.0", "2.0.0.0")).isEqualTo(0)
        assertThat(compareVersions("2.0", "2.0.0.0")).isEqualTo(0)
    }

    @Test
    fun `minor bump outranks any patch`() {
        assertThat(compareVersions("2.1.0", "2.0.87")).isGreaterThan(0)
    }

    // -- Release + asset selection ------------------------------------------

    private fun asset(name: String) = ReleaseAsset(
        name = name,
        downloadUrl = "https://example.invalid/$name",
        sizeBytes = 10L,
    )

    @Test
    fun `universal beats debug wear tv vivo and uncompressed`() {
        val picked = selectApkAsset(
            listOf(
                asset("MELOFY-wear-v2.0.1.apk"),
                asset("MELOFY-debug-2.0.1.apk"),
                asset("MELOFY-v2.0.1-vivo-origin.apk"),
                asset("MELOFY-v2.0.1-universal-uncompressed.apk"),
                asset("MELOFY-v2.0.1-universal.apk"),
                asset("MELOFY-tv-v2.0.1.apk"),
            ),
            isVivoOriginBuild = false,
            sdkInt = 34,
        )
        assertThat(picked?.name).isEqualTo("MELOFY-v2.0.1-universal.apk")
    }

    @Test
    fun `debug-only auto release is selected`() {
        val picked = selectApkAsset(
            listOf(asset("MELOFY-debug-2.0.5.apk")),
            isVivoOriginBuild = false,
            sdkInt = 34,
        )
        assertThat(picked?.name).isEqualTo("MELOFY-debug-2.0.5.apk")
    }

    @Test
    fun `wear and tv only releases have no direct phone apk`() {
        val picked = selectApkAsset(
            listOf(asset("MELOFY-wear-v2.0.1.apk"), asset("MELOFY-tv-v2.0.1.apk")),
            isVivoOriginBuild = false,
            sdkInt = 34,
        )
        assertThat(picked).isNull()
    }

    @Test
    fun `vivo build only accepts the vivo-origin apk`() {
        val assets = listOf(
            asset("MELOFY-v2.0.1-universal.apk"),
            asset("MELOFY-v2.0.1-vivo-origin.apk"),
        )
        assertThat(selectApkAsset(assets, isVivoOriginBuild = true, sdkInt = 34)?.name)
            .isEqualTo("MELOFY-v2.0.1-vivo-origin.apk")
        assertThat(selectApkAsset(assets.take(1), isVivoOriginBuild = true, sdkInt = 34))
            .isNull()
    }

    @Test
    fun `android7 apk is legacy-only`() {
        val assets = listOf(
            asset("MELOFY-v2.0.1-android7.apk"),
            asset("MELOFY-v2.0.1-universal.apk"),
        )
        assertThat(selectApkAsset(assets, isVivoOriginBuild = false, sdkInt = 34)?.name)
            .isEqualTo("MELOFY-v2.0.1-universal.apk")
        assertThat(selectApkAsset(assets, isVivoOriginBuild = false, sdkInt = 26)?.name)
            .isEqualTo("MELOFY-v2.0.1-android7.apk")
    }

    @Test
    fun `newest non-draft newer release wins`() {
        val releases = parseReleases(
            """
            [
              {
                "tag_name": "v2.0.9",
                "name": "Draft build",
                "body": "notes",
                "published_at": "2026-12-17T10:00:00Z",
                "draft": true,
                "prerelease": false,
                "html_url": "https://github.com/x/y/releases/tag/v2.0.9",
                "assets": []
              },
              {
                "tag_name": "v2.0.5",
                "name": "MELOFY v2.0.5",
                "body": "notes",
                "published_at": "2026-12-16T10:00:00Z",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/x/y/releases/tag/v2.0.5",
                "assets": [
                  {
                    "name": "MELOFY-debug-2.0.5.apk",
                    "browser_download_url": "https://example.invalid/MELOFY-debug-2.0.5.apk",
                    "size": 123,
                    "digest": "sha256:abc"
                  }
                ]
              },
              {
                "tag_name": "v1.9.0",
                "name": "Old",
                "body": "",
                "published_at": "2026-12-15T10:00:00Z",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/x/y/releases/tag/v1.9.0",
                "assets": []
              }
            ]
            """.trimIndent(),
        )

        val update = selectNewestUpdate(releases, currentVersion = "2.0.0.0") { release ->
            selectApkAsset(release.assets, isVivoOriginBuild = false, sdkInt = 34)
        }

        assertThat(update?.versionName).isEqualTo("2.0.5")
        assertThat(update?.apkAsset?.name).isEqualTo("MELOFY-debug-2.0.5.apk")
        assertThat(update?.apkAsset?.sizeBytes).isEqualTo(123L)
        assertThat(update?.apkAsset?.digest).isEqualTo("sha256:abc")
    }

    @Test
    fun `newer release without a suitable apk still reports as available`() {
        val releases = listOf(
            GithubRelease(
                tagName = "v2.1.0",
                name = "MELOFY v2.1.0",
                body = "",
                publishedAt = "2026-12-17T10:00:00Z",
                isDraft = false,
                isPrerelease = false,
                htmlUrl = "https://github.com/x/y/releases/tag/v2.1.0",
                assets = listOf(asset("MELOFY-wear-v2.1.0.apk")),
            ),
        )

        val update = selectNewestUpdate(releases, currentVersion = "2.0.0.0") { release ->
            selectApkAsset(release.assets, isVivoOriginBuild = false, sdkInt = 34)
        }

        assertThat(update?.versionName).isEqualTo("2.1.0")
        assertThat(update?.hasDirectApk).isFalse()
    }

    @Test
    fun `nothing newer means up to date`() {
        val releases = listOf(
            GithubRelease(
                tagName = "v2.0.0",
                name = "Same",
                body = "",
                publishedAt = "2026-12-17T10:00:00Z",
                isDraft = false,
                isPrerelease = false,
                htmlUrl = "",
                assets = listOf(asset("MELOFY-debug-2.0.0.apk")),
            ),
        )

        val update = selectNewestUpdate(releases, currentVersion = "2.0.0.0") { release ->
            selectApkAsset(release.assets, isVivoOriginBuild = false, sdkInt = 34)
        }

        assertThat(update).isNull()
    }
}
