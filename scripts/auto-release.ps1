<#
.SYNOPSIS
  MELOFY auto-release: turns a built change into a properly synced GitHub
  Release, end to end, with no manual tagging or uploading.

.DESCRIPTION
  1. Commits the working tree when -Message is given (the version derives
     from HEAD's commit count, so an uncommitted change would reuse the
     previous version).
  2. Reads the single source of truth via :app:printVersion
     (versionName 2.0.<commit count>, versionCode 100+<commit count>).
  3. Builds the debug APK and verifies its badging equals that version —
     a tag/APK mismatch (the v2.0.0.1 accident) aborts here, not on phones.
  4. Pushes the branch and the synced tag v<versionName>, then waits until
     CI (melofy-release.yml) publishes the matching GitHub Release and
     prints its URL. Refuses to reuse an existing tag, ever.

.EXAMPLE
  .\scripts\auto-release.ps1 -Message "Fix updater loop"
  .\scripts\auto-release.ps1 -DryRun
#>
param(
    [string]$Message,
    [switch]$SkipBuild,
    [switch]$DryRun,
    [int]$TimeoutMinutes = 25
)

$ErrorActionPreference = 'Stop'
$Repo = 'videshkarmakar-hue/MELOFY'
$Gradle = if ($env:OS -eq 'Windows_NT') { '.\gradlew.bat' } else { './gradlew' }

function Step([string]$Text) { Write-Host "==> $Text" }
function CheckExit([string]$What) {
    if ($LASTEXITCODE -ne 0) { throw "$What failed with exit code $LASTEXITCODE" }
}

# 1. Clean tree, or commit it (version comes from HEAD, not the dirty tree).
$dirty = git status --porcelain
if ($dirty) {
    if (-not $Message -and -not $DryRun) {
        throw "Working tree is dirty. Commit first or pass -Message `"...\`" (an uncommitted build reuses the previous version)."
    }
    if ($DryRun) {
        $what = if ($Message) { "commit `"$Message`"" } else { 'commit' }
        Write-Host "[dry-run] git add . and $what (skipped)"
    } else {
        Step "Committing change"
        git add .
        git commit -m $Message
        CheckExit "git commit"
    }
}

$branch = (git branch --show-current).Trim()
if (-not $branch) { throw "Detached HEAD: check out a branch first (releases publish from main)." }

# 2. The one version source.
$raw = & $Gradle -q :app:printVersion
$line = ($raw -split "`n" | Where-Object { $_ -match '^\d+\.\d+\.\d+\s+\d+$' } | Select-Object -Last 1).Trim()
if (-not $line) { throw "Could not read version from :app:printVersion. Output: $raw" }
$version, $code = $line -split '\s+'
$tag = "v$version"
$commit = (git rev-parse --short HEAD).Trim()
Step "Synced version: $version (code $code) at $commit -> tag $tag on $branch"

# 3. Never reuse a tag.
$existing = (git tag -l $tag) -or (git ls-remote origin "refs/tags/$tag")
if ($existing) {
    if ($DryRun) { Write-Warning "[dry-run] tag $tag already exists; a real run would abort here." }
    else { throw "Tag $tag already exists. Automation never reuses tags; make a new commit for a new version." }
}

# 4. Build and prove APK == tag before anything leaves this machine.
if (-not $SkipBuild -and -not $DryRun) {
    Step "Building debug APK"
    & $Gradle --no-daemon :app:assembleDebug
    CheckExit "assembleDebug"
    $apk = 'app\build\outputs\apk\debug\app-debug.apk'
    $sdk = $env:ANDROID_HOME
    if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    $aapt = Get-ChildItem (Join-Path $sdk 'build-tools') -Directory |
        Sort-Object { [version]$_.Name } -Descending |
        Select-Object -First 1 |
        ForEach-Object { Join-Path $_.FullName 'aapt.exe' }
    $badging = (& $aapt dump badging $apk | Select-Object -First 1)
    if ($badging -notmatch "versionCode='$code' versionName='$version'") {
        throw "APK/tag mismatch, refusing to publish: $badging (expected versionCode='$code' versionName='$version')"
    }
    Write-Host "Verified APK: $badging"
    Write-Host "SHA-256: $((Get-FileHash $apk -Algorithm SHA256).Hash)"
}
elseif ($DryRun) {
    Write-Host "[dry-run] would build :app:assembleDebug and verify badging == $tag"
}

if ($DryRun) {
    Write-Host "[dry-run] would push $branch, tag $tag, push tag, then wait for the CI-published Release."
    return
}

# 5. Push branch + synced tag. CI re-derives the same version from the same
#    commit and publishes; if it somehow created the tag first, an identical
#    target is fine — anything else aborts.
Step "Pushing $branch and $tag"
git push origin $branch
CheckExit "git push branch"
if (-not (git tag -l $tag)) {
    git tag $tag
    CheckExit "git tag"
}
git push origin $tag
if ($LASTEXITCODE -ne 0) {
    $remote = (git ls-remote origin "refs/tags/$tag") -split '\s+' | Select-Object -First 1
    if ($remote -ne (git rev-parse HEAD).Trim()) { throw "Tag push rejected and remote $tag != HEAD; refusing to continue." }
    Write-Host "Tag $tag already on remote at HEAD (published by CI); continuing."
}

# 6. Wait for the properly synced Release to appear with its APK.
Step "Waiting up to $TimeoutMinutes min for GitHub Release $tag (CI is building it)"
$deadline = (Get-Date).AddMinutes($TimeoutMinutes)
$headers = @{ Accept = 'application/vnd.github+json'; 'User-Agent' = 'MELOFY-auto-release' }
while ((Get-Date) -lt $deadline) {
    try {
        $rel = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/tags/$tag" -Headers $headers
        if ($rel.assets.Count -gt 0) {
            Write-Host "Release published: $($rel.html_url)"
            $rel.assets | ForEach-Object { Write-Host "  $($_.name)  $($_.size) bytes" }
            return
        }
    } catch { }
    Write-Host "  ...not yet, CI still building"
    Start-Sleep -Seconds 30
}
throw "Timed out waiting for Release $tag. Check the Actions run for commit $commit; do not hand-upload a Release as a shortcut."
