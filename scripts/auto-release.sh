#!/usr/bin/env bash
# MELOFY auto-release (Linux/macOS twin of auto-release.ps1):
# commit -> synced version -> build + badging verify -> push branch+tag ->
# wait for the CI-published GitHub Release. Never reuses a tag, never
# hand-uploads a Release. Usage:
#   scripts/auto-release.sh -m "Fix updater loop" [--skip-build] [--dry-run]
set -euo pipefail

REPO="videshkarmakar-hue/MELOFY"
MESSAGE=""
SKIP_BUILD=0
DRY_RUN=0
TIMEOUT_MIN=25

while [ $# -gt 0 ]; do
  case "$1" in
    -m|--message) MESSAGE="$2"; shift 2 ;;
    --skip-build) SKIP_BUILD=1; shift ;;
    --dry-run) DRY_RUN=1; shift ;;
    --timeout) TIMEOUT_MIN="$2"; shift 2 ;;
    *) echo "unknown arg: $1" >&2; exit 2 ;;
  esac
done

step() { printf '==> %s\n' "$*"; }

# 1. Clean tree, or commit it (version derives from HEAD's commit count).
if [ -n "$(git status --porcelain)" ]; then
  if [ -z "$MESSAGE" ] && [ "$DRY_RUN" -eq 0 ]; then
    echo "Working tree is dirty. Commit first or pass -m \"...\" (uncommitted build reuses the previous version)." >&2
    exit 1
  fi
  if [ "$DRY_RUN" -eq 1 ]; then
    echo "[dry-run] would git add . and commit ${MESSAGE:+\"$MESSAGE\"}"
  else
    step "Committing change"
    git add .
    git commit -m "$MESSAGE"
  fi
fi

BRANCH="$(git branch --show-current)"
[ -n "$BRANCH" ] || { echo "Detached HEAD: check out a branch first (releases publish from main)." >&2; exit 1; }

# 2. The one version source.
OUT="$(./gradlew -q :app:printVersion | awk 'NF==2' | tail -n1)"
VERSION="$(printf '%s' "$OUT" | awk '{print $1}')"
CODE="$(printf '%s' "$OUT" | awk '{print $2}')"
[ -n "$VERSION" ] && [ -n "$CODE" ] || { echo "Could not read version from :app:printVersion" >&2; exit 1; }
TAG="v${VERSION}"
step "Synced version: ${VERSION} (code ${CODE}) at $(git rev-parse --short HEAD) -> tag ${TAG} on ${BRANCH}"

# 3. Never reuse a tag.
if [ -n "$(git tag -l "$TAG")" ] || [ -n "$(git ls-remote origin "refs/tags/${TAG}")" ]; then
  if [ "$DRY_RUN" -eq 1 ]; then
    echo "[dry-run] tag ${TAG} already exists; a real run would abort here." >&2
  else
    echo "Tag ${TAG} already exists. Automation never reuses tags; make a new commit for a new version." >&2
    exit 1
  fi
fi

# 4. Build and prove APK == tag before publishing anything.
if [ "$SKIP_BUILD" -eq 0 ] && [ "$DRY_RUN" -eq 0 ]; then
  step "Building debug APK"
  ./gradlew --no-daemon :app:assembleDebug
  APK="app/build/outputs/apk/debug/app-debug.apk"
  AAPT="$(find "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n1)/aapt"
  [ -x "$AAPT" ] || { echo "aapt not found under build-tools" >&2; exit 1; }
  "$AAPT" dump badging "$APK" | head -n1
  "$AAPT" dump badging "$APK" | grep -F "versionCode='${CODE}' versionName='${VERSION}'" \
    || { echo "APK/tag mismatch, refusing to publish." >&2; exit 1; }
  sha256sum "$APK" || shasum -a 256 "$APK"
elif [ "$DRY_RUN" -eq 1 ]; then
  echo "[dry-run] would build :app:assembleDebug and verify badging == ${TAG}"
fi

if [ "$DRY_RUN" -eq 1 ]; then
  echo "[dry-run] would push ${BRANCH}, tag ${TAG}, push tag, then wait for the CI-published Release."
  exit 0
fi

# 5. Push branch + synced tag (CI re-derives the same version and publishes).
step "Pushing ${BRANCH} and ${TAG}"
git push origin "$BRANCH"
git tag -l "$TAG" | grep -qx "$TAG" || git tag "$TAG"
if ! git push origin "$TAG"; then
  REMOTE="$(git ls-remote origin "refs/tags/${TAG}" | awk '{print $1}')"
  [ "$REMOTE" = "$(git rev-parse HEAD)" ] || { echo "Remote ${TAG} != HEAD; refusing to continue." >&2; exit 1; }
  echo "Tag ${TAG} already on remote at HEAD (published by CI); continuing."
fi

# 6. Wait for the properly synced Release with its APK.
step "Waiting up to ${TIMEOUT_MIN} min for GitHub Release ${TAG} (CI is building it)"
DEADLINE=$(( $(date +%s) + TIMEOUT_MIN * 60 ))
while [ "$(date +%s)" -lt "$DEADLINE" ]; do
  BODY="$(curl -sf -H 'Accept: application/vnd.github+json' -H 'User-Agent: MELOFY-auto-release' \
    "https://api.github.com/repos/${REPO}/releases/tags/${TAG}" || true)"
  if printf '%s' "$BODY" | grep -q '"html_url"'; then
    printf '%s' "$BODY" | grep -q 'MELOFY-debug-' && {
      printf 'Release published: %s\n' "$(printf '%s' "$BODY" | grep -o '"html_url": "[^"]*"' | head -n1 | cut -d'"' -f4)"
      exit 0
    }
  fi
  echo "  ...not yet, CI still building"
  sleep 30
done
echo "Timed out waiting for Release ${TAG}. Check the Actions run for this commit; do not hand-upload a Release." >&2
exit 1
