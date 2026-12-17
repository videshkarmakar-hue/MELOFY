# DEPLOY.md — Shipping MELOFY

How a change reaches a user's phone. Read this before touching anything in
`.github/workflows/` or `app/build.gradle.kts`'s `versionCode`/`versionName`.

MELOFY has **no Play Store lane**. Deployment is GitHub Releases, and the app
updates itself from those releases. That makes the release metadata part of the
product: a tag the updater cannot parse, or an APK whose `versionCode` does not
increase, is a broken release even if the build succeeded.

---

## 1. The three lanes

| Lane | Trigger | Workflow | Produces | Signed with |
|---|---|---|---|---|
| **Auto debug** | any push to any branch | `melofy-release.yml` | `MELOFY-debug-<version>.apk`, published as a **prerelease** | debug key |
| **Signed release** | manual `workflow_dispatch` | `release.yml` | `MELOFY-v<tag>-universal.apk` + 6 variant APKs + `SHA256SUMS.txt` | release key |
| **Build only** | push to `main`/`master`/`feat/**` | `build.yml` | CI artifact `MELOFY-v<version>-APK`, no release | release key |

Also present, not part of shipping: `release-assets.yml` (artifact-only builds on
`codex/release-*`), `android-auto.yml`, `validate-localization.yml`, `sync.yml`
(auto-commits stray changes to `main`).

### Lane rules

- **A debug-signed install can only be updated by a debug-signed APK.** Android
  refuses an install whose signer differs. Users on the auto lane stay on the
  auto lane; users on `release.yml` stay there.
- **Never hand a `release.yml` APK to someone who installed an auto debug build**
  (or the reverse). They must uninstall first, which wipes app data.
- `versionCode` is derived **per lane** (`100 + run_number` auto,
  `1000 + run_number` release). It increases within a lane and is meaningless
  across lanes.

---

## 2. Prerequisites

- **JDK 17**, Android SDK with **compileSdk 37**, NDK/CMake 3.22.1 (native audio
  engine, 16 KB page alignment).
- Git with SHA-256 object support — this repository uses
  `--object-format=sha256`. `git rev-parse --show-object-format` must print
  `sha256`.
- Remote: `https://github.com/videshkarmakar-hue/MELOFY.git`, branch `main`.
  The updater reads releases from `videshkarmakar-hue/MELOFY` — changing the repo
  means changing `AppUpdateRepository.GITHUB_REPO`.

---

## 3. Secrets and variables

Repo → Settings → Secrets and variables → Actions.

| Name | Kind | Required for | Purpose |
|---|---|---|---|
| `SIGNING_KEY` | secret | signed releases | base64 of the release keystore |
| `KEY_STORE_PASSWORD` (or `RELEASE_STORE_PASSWORD`) | secret | signed releases | keystore password |
| `ALIAS` (or `RELEASE_KEY_ALIAS`) | secret | signed releases | key alias, default `release_key` |
| `KEY_PASSWORD` (or `RELEASE_KEY_PASSWORD`) | secret | signed releases | key password |
| `EXPECTED_CERT_SHA256` | secret | `release.yml` | pins the signer; publishing aborts on mismatch |
| `SENTRY_AUTH_TOKEN` | secret | optional | uploads R8 mapping / native symbols |
| `ADDON_CLIENT_SECRET` | secret | optional | native addon vault |
| `SENTRY_DSN` | env | optional | overrides the built-in DSN |
| `USE_BLACKSMITH` | variable | optional | `false` falls back to `ubuntu-latest` |

`app/build.gradle.kts` **refuses to build a release variant** when no signing key
is present rather than silently falling back to the debug key. That guard is
deliberate: a debug-signed release installs once, then every future update fails
with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` and the user must uninstall and lose
data. Do not weaken it.

### Local signing

```bash
cp .env.example .env      # then fill RELEASE_STORE_FILE / passwords
# or pass -PSIGNING_KEY / -PRELEASE_STORE_FILE / -PRELEASE_STORE_PASSWORD
```

Get the certificate digest that `EXPECTED_CERT_SHA256` must match:

```bash
keytool -list -v -keystore release.keystore -alias release_key | grep SHA256
```

---

## 4. Local builds

```bash
# Debug (no signing secrets needed)
./gradlew :app:assembleDebug -PtargetAbis=arm64-v8a

# Shrunk, signed release
./gradlew :app:assembleRelease

# Release without R8/resource shrinking (easier to inspect, much larger)
./gradlew :app:assembleRawRelease

# Legacy Android 7-9 (minSdk 24)
./gradlew :app:assembleRelease -PminSdk=24

# vivo OriginOS build: applicationId becomes com.tencent.qqmusic
./gradlew :app:assembleRelease -PvivoOrigin=true

# Android TV (adds src/tv sources + manifest)
./gradlew :app:assembleRelease -PandroidTv=true

# Wear companion
./gradlew :wear:assembleRelease
```

`-PtargetAbis=arm64-v8a` cuts native build time and APK size; omit it for a
universal APK. Verify what you built:

```bash
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
aapt dump badging app/build/outputs/apk/release/app-release.apk | head -1
```

---

## 5. Versioning — the part that breaks updates

`app/build.gradle.kts` holds the source of truth:

```kotlin
versionCode = 41
versionName = "2.0.0.0"
```

Both workflows **stamp the APK before building**, because a release whose APK
still says `2.0.0.0` would be re-offered forever to a user who already installed it:

- `melofy-release.yml` — `versionName` = `<major>.<minor>.<run_number>` taken from
  `build.gradle.kts` major/minor, `versionCode` = `100 + run_number`. Tags are
  `v<version>`.
- `release.yml` — `versionName` = the `tag_name` input with a leading `v` stripped,
  `versionCode` = `1000 + run_number`.

Rules:

1. **Bump `versionCode` whenever you publish**, or the updater rejects the APK
   (`Downloaded APK is not newer than the installed app`).
2. **Never publish a release older than the installed `versionName`.** Tags below
   `2.0.0.0` (the old `v1.0.x` scheme) are invisible to every current install.
3. **Enter `release.yml`'s tag without the `v`** (`2.0.12`, not `v2.0.12`), or the
   asset is named `MELOFY-vv2.0.12-universal.apk`.
4. Releases are compared component-wise, zero-padded: `2.0.12` > `2.0.0.0`,
   `2.1.0` > `2.0.99`.

---

## 6. How the in-app updater consumes a release

`data/update/` — read this before changing release assets.

**Check.** `GET /repos/videshkarmakar-hue/MELOFY/releases?per_page=20`. The list
endpoint, not `/releases/latest`, because the auto lane publishes **prereleases**
and `/latest` ignores them. Checks run:

- on app open, throttled to 5 minutes, showing any cached result instantly
  (works offline);
- every 6 hours via WorkManager (`app_update_check`, 15-minute initial delay);
- on demand from Settings → App Update.

**What counts as an update.** A release that is not a draft, has a `tag_name`, and
compares newer than `BuildConfig.VERSION_NAME`. Prereleases are eligible.

**Which APK is picked** (`selectApkAsset`). The asset name decides — nothing else:

| Installed build | Accepted asset |
|---|---|
| normal phone, API 29+ | `*universal*.apk`, else `*debug*.apk`, else any non-`uncompressed` APK |
| normal phone, API < 29 | `*android7*.apk` preferred, otherwise the API 29+ rules |
| `-PvivoOrigin=true` | `*vivo-origin*.apk` only |

`wear` and `tv` assets are always ignored. `uncompressed`/`rawRelease` is only used
as a last resort. A release with no acceptable asset still shows as available, but
the dialog says a direct download is not offered for it — **the app never opens
GitHub**.

**Download and install.** The APK is streamed to
`getExternalFilesDir("update")` with progress, then verified: byte size when
GitHub reports one, `sha256:` digest when GitHub reports one, package name equals
the installed package, and `versionCode` strictly greater. Only then does
`PackageInstaller` run. Android always shows its own confirmation — silent install
is not possible for a sideloaded app. The user needs **Install unknown apps** for
MELOFY; the dialog routes them there when it is missing.

**The prompt is forced.** A newer release with a usable APK shows a
non-dismissible dialog at the navigation root: no close button, no back, no
outside tap, only **Update now**. Failures and no-APK notices are dismissible by
necessity, and they reappear on the next launch.

---

## 7. Deploying a release

### Auto lane (every push)

Nothing to do. Push to `main`; `melofy-release.yml` builds a debug APK, tags
`v<major>.<minor>.<run_number>`, publishes a prerelease. Installs on the auto lane
see the update within one app open (or 6 hours in the background).

### Signed lane (what real users install)

1. Bump `versionCode` in `app/build.gradle.kts` if you are not relying on
   `run_number`, and confirm the major/minor you want.
2. Actions → **Publish Selected Release** → Run workflow:
   - `tag_name`: `2.0.12` (no `v`)
   - `release_name`: `MELOFY 2.0.12`
   - `release_notes`: changelog
3. The workflow builds 7 APKs, verifies every signature against
   `EXPECTED_CERT_SHA256`, writes `SHA256SUMS.txt`, and publishes the release.
4. Verify before telling anyone:

```bash
# Release exists and is not a draft, with assets
curl -s -H "Accept: application/vnd.github+json" \
  "https://api.github.com/repos/videshkarmakar-hue/MELOFY/releases?per_page=5" \
  | python -c "import json,sys; [print(r['tag_name'], r['draft'], r['prerelease'], [a['name'] for a in r['assets']]) for r in json.load(sys.stdin)]"

# Installed app version, then the update path
adb shell dumpsys package com.videshkarmakar.melofy | grep versionName
adb install -r app-debug.apk
```

5. On a device: open the app, confirm the forced dialog, run **Update now**,
   accept the system confirmation, relaunch, and confirm the dialog does **not**
   come back (that proves `versionCode` advanced and the cache was cleared).

---

## 8. Rollback and hotfix

- **Bad APK on a release?** Delete or edit the release so its APK is removed. The
  app then reports "no direct download" instead of installing it. Do not publish a
  *lower* `versionCode` as a fix — installs will reject it.
- **Bad build shipped with a higher `versionCode`?** The only recovery is a new
  release with an even higher `versionCode`.
- **Broken updater on already-installed devices** cannot be fixed remotely if the
  updater itself is what broke. Keep the update path small and tested.

---

## 9. Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| App says up to date, release exists | tag not newer than `versionName`, or release is a draft | publish with a higher version; un-draft |
| "Direct download unavailable" | release has no APK matching the installed variant (e.g. wear/tv only) | attach the universal APK |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | APK signed by a different key than the installed app | ship the APK from the same lane, or uninstall (data loss) |
| Prompt returns after updating | APK's `versionCode` did not increase | bump `versionCode`; the stamp step must run before `assemble` |
| `APK digest mismatch` | truncated/edited download | re-publish the asset; check the file on the CDN |
| Download stalls at 0% | no network, or GitHub rate limit (60 req/h unauthenticated) | retry later; the 6-hour worker self-heals |
| Release build fails: "No release signing key found" | secrets missing | add `SIGNING_KEY` + passwords, or build debug |

---

## 10. Not covered here

- Google Play / Play App Signing — MELOFY is not distributed there; adding it
  means a second signing identity and a second update path.
- Wear OS and Android TV have their own APKs and are **not** served by the phone
  updater.
- iOS, desktop, and server deployment do not exist in this repository.
