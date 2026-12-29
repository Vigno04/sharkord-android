# Release Guide

These are the steps I follow when cutting a release for **Sharkord Android**, so every release looks the same, stays in line with [CONTRIBUTING.md](CONTRIBUTING.md), and plays nicely with F-Droid.

## Standard Release Flow

### 1. Make sure `develop` is clean and tests pass
Everything going into the release should already be merged into `develop` with no uncommitted changes sitting around.

```bash
git checkout develop
git pull origin develop
```

Run the unit tests:
```bash
# Windows (PowerShell)
.\gradlew.bat testDebugUnitTest
# macOS / Linux
./gradlew testDebugUnitTest
```

### 2. Bump the version
In `app/build.gradle.kts` (`defaultConfig`):
- Bump `versionCode` by `1`.
- Bump `versionName` using SemVer (`MAJOR.MINOR.PATCH`), without the leading `v` (so `0.3.4` → tag `v0.3.4`).

### 3. Write the Fastlane changelogs
Add `<versionCode>.txt` under `fastlane/metadata/android/<locale>/changelogs/` for every locale we support (matching `app/src/main/res/values-*`):
- `en-US` (English)
- `it-IT` (Italian)
- `cs-CZ` (Czech)
- `es-ES` (Spanish)
- `fr-FR` (French)
- `ja-JP` (Japanese)
- `ru-RU` (Russian)
- `tr-TR` (Turkish)
- `zh-CN` (Chinese)

Keep these short (3–5 bullets). F-Droid displays them straight on the app page. See [Writing Release Info](#writing-release-info) below.
Chengelogs can be translates using ai or traditional method since they are less important, try and keep normal translations checked by humans.

### 4. Make a dedicated release commit
Don't mix code fixes into the release commit. Stage only the version bump and changelog files:
```bash
git add app/build.gradle.kts fastlane/metadata/android/*/changelogs/<versionCode>.txt
git commit -m "Release vX.Y.Z"
```

### 5. Sync `main` and tag the release
`main` should always match the latest release (and `develop` should stay synced right after so anyone pulling gets the same thing):
```bash
git checkout main
git merge --ff-only develop
git tag vX.Y.Z
git checkout develop
```

Grab the commit SHA if F-Droid still needs a manual bump: `git rev-parse vX.Y.Z`.

### 6. Push and create the GitHub Release
```bash
git push origin develop
git push origin main
git push origin vX.Y.Z

gh release create vX.Y.Z \
  --title "vX.Y.Z" \
  --notes-file <release-notes-file>
```
This kicks off `.github/workflows/release.yml`, which builds, signs, and attaches:
- `sharkord-v8a.apk`
- `sharkord-v7a.apk`
- `sharkord-x86_64.apk`
- `sharkord-universal.apk`

Double-check the Actions run afterwards to make sure all 4 APKs landed on the release.

### 7. F-Droid
- **Once merged into F-Droid:** Nothing to do manually. `metadata/com.sharkord.android.yml` has `AutoUpdateMode: Version` and `UpdateCheckMode: Tags ^v[0-9.]+$`, so F-Droid picks up new `vX.Y.Z` tags automatically.
- **While MR [!45365](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/45365) is still open:** Update `metadata/com.sharkord.android.yml` on `vigno-group/fdroiddata` (`master`) with the new `versionName`, `versionCode`, `commit` (full SHA of `vX.Y.Z`), `CurrentVersion`, and `CurrentVersionCode`, then push to `master`.

  If my local `fdroiddata` folder is dirty or behind, use a temporary sparse clone instead:
  ```bash
  git clone --depth 1 --filter=blob:none --sparse https://gitlab.com/vigno-group/fdroiddata.git /tmp/fdroiddata
  git -C /tmp/fdroiddata sparse-checkout set --no-cone /metadata/com.sharkord.android.yml
  # edit, commit, push to origin master
  ```

---

## Writing Release Info

The goal is to make notes **easy to scan for users** rather than dumping raw git commits.

### Two levels of notes
- **Fastlane changelog (`<versionCode>.txt`)**: Short and punchy. Plain text bullets, no markdown headings, 3–5 lines max, focused on what a user will actually notice on their phone.
- **GitHub Release body**: Slightly richer. Group changes into sections, link PRs/issues, and credit contributors.

### GitHub Release template
Use only the sections that actually apply—skip empty ones:

```markdown
## What's New
- Short user-facing summary of new features (#PR) — thanks @user

## Improvements
- Performance, UX, or visual polish worth calling out (#PR)

## Fixes
- What was broken and what's fixed now (#PR) — thanks @user

## Breaking Changes / Notes
- Anything users need to know before updating (server version requirements, settings resets, etc.)

**Full Changelog**: https://github.com/Vigno04/sharkord-android/compare/vPREV...vX.Y.Z
```

### Quick rules of thumb
- **Write for users, not git:** Say *"Chat stays at the bottom when a long message or link preview loads"* instead of *"Refactor scrollToEnd and ChatEndLayout in ChatPanel.kt"*.
- **Lead with impact:** Put the biggest feature or bug fix first in each section.
- **Credit people:** Tag contributors on both the GitHub Release and Fastlane changelogs (e.g. `thanks @username`, translated naturally for each locale).
- **Keep Fastlane honest and brief:** No emojis walls, no marketing fluff, no internal refactors unless they affect users.
- **Always link the diff:** The `compare/vPREV...vX.Y.Z` line at the bottom lets curious devs see every commit.

---

## Prereleases (RC builds)
For test builds before a real release, trigger **Prerelease Build** (`.github/workflows/prerelease.yml`) with `workflow_dispatch` and a tag like `v0.3.5-rc1`. It won't match F-Droid's `^v[0-9.]+$` tag pattern.

---

## Notes From Past Releases
Looking back at `v0.2.4`–`v0.3.4`, the main lessons learned:

- **Mixed release commits:** `v0.2.7`–`v0.3.2` stuffed code fixes into the release commit; `v0.3.3`–`v0.3.4` kept it clean. Keep release commits strictly version + changelogs.
- **Skipped changelogs:** `v0.2.4`–`v0.2.6` (and `versionCode` 11–15) had no Fastlane files. Always add changelogs for all supported locales.
- **Already cleaned up:** Deleted the stray `develop` tag, removed the duplicate `release: [published, created, edited]` trigger from `.github/workflows/release.yml`, added `./gradlew testDebugUnitTest` to the release workflow, and added `.github/workflows/ci.yml` for PR and branch checks.
