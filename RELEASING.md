# Release Guide

This guide defines the standard release process for **Sharkord Android** so every release is repeatable, consistent with [CONTRIBUTING.md](CONTRIBUTING.md) (Git Flow), and compatible with F-Droid.

## Standard Release Checklist

### 1. Pre-flight Checks
- Make sure all features/fixes for the release are already merged into `develop` (no uncommitted changes).
- Pull the latest `develop` (using explicit refspec until the stray `develop` tag is removed):
  ```bash
  git checkout develop
  git fetch origin refs/heads/develop:refs/remotes/origin/develop
  git merge --ff-only origin/develop
  ```
- Run unit tests locally:
  ```bash
  # Windows (PowerShell)
  .\gradlew.bat testDebugUnitTest
  # macOS / Linux
  ./gradlew testDebugUnitTest
  ```

### 2. Bump Version
Update `app/build.gradle.kts` (`defaultConfig`):
- Increment `versionCode` by `1`.
- Update `versionName` using SemVer (`MAJOR.MINOR.PATCH`), matching the tag without the leading `v` (e.g. `0.3.4` → tag `v0.3.4`).

### 3. Add Fastlane Changelogs
Create **both** locale files for the new `<versionCode>`:
- `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`
- `fastlane/metadata/android/tr-TR/changelogs/<versionCode>.txt`

Guidelines:
- 2–5 short bullet points describing user-visible changes.
- Credit external contributors with `(thanks @username)` / `(teşekkürler @username)`.
- Keep them concise (F-Droid/Play Store changelog limits apply).

### 4. Create a Dedicated Release Commit
Never bundle code changes with a release bump. Stage only the version bump and changelog files:
```bash
git add app/build.gradle.kts \
  fastlane/metadata/android/en-US/changelogs/<versionCode>.txt \
  fastlane/metadata/android/tr-TR/changelogs/<versionCode>.txt
git commit -m "Release vX.Y.Z"
```

### 5. Update `main` and Tag the Release
Per the Git Flow model in [CONTRIBUTING.md](CONTRIBUTING.md), `main` should always point to the latest production release:
```bash
git checkout main
git merge --ff-only develop
git tag vX.Y.Z
git checkout develop
```

Record the release commit SHA (`git rev-parse vX.Y.Z`) if you need to update F-Droid manually.

### 6. Push Branches, Tag, and Publish GitHub Release
```bash
git push origin refs/heads/develop:refs/heads/develop
git push origin refs/heads/main:refs/heads/main
git push origin refs/tags/vX.Y.Z:refs/tags/vX.Y.Z

gh release create vX.Y.Z \
  --title "vX.Y.Z" \
  --notes-file fastlane/metadata/android/en-US/changelogs/<versionCode>.txt
```
This triggers `.github/workflows/release.yml`, which builds, signs, and attaches:
- `sharkord-v8a.apk`
- `sharkord-v7a.apk`
- `sharkord-x86_64.apk`
- `sharkord-universal.apk`

> **Note:** Check the GitHub Actions run to confirm all 4 APKs are attached to the release.

### 7. F-Droid Update
- **Once merged into F-Droid:** No manual step is needed. `metadata/com.sharkord.android.yml` uses `AutoUpdateMode: Version` and `UpdateCheckMode: Tags ^v[0-9.]+$`, so F-Droid picks up new `vX.Y.Z` tags automatically.
- **While MR [!45365](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/45365) is still open:** Update `metadata/com.sharkord.android.yml` on `vigno-group/fdroiddata` (`master`) with the new `versionName`, `versionCode`, `commit` (full SHA of tag `vX.Y.Z`), `CurrentVersion`, and `CurrentVersionCode`, then push to `master`.

  If your local `fdroiddata` checkout is dirty or out of date, use a temporary sparse clone instead of touching it:
  ```bash
  git clone --depth 1 --filter=blob:none --sparse https://gitlab.com/vigno-group/fdroiddata.git /tmp/fdroiddata
  git -C /tmp/fdroiddata sparse-checkout set --no-cone /metadata/com.sharkord.android.yml
  # edit metadata/com.sharkord.android.yml, then commit and push to origin master
  ```

---

## Prereleases (RC Builds)
For testing before a stable release, run the **Prerelease Build** workflow (`.github/workflows/prerelease.yml`) via `workflow_dispatch` with a tag like `v0.3.5-rc1`. It won't match F-Droid's `^v[0-9.]+$` tag regex.

---

## Improvements Identified From Past Releases
Comparing `v0.2.4` through `v0.3.4` surfaced several inconsistencies and easy wins to standardize:

| Issue | What happened | Improvement |
| --- | --- | --- |
| **Stray `develop` tag** | `refs/tags/develop` exists (pointing at `3e4f06f`), making `git pull/push origin develop` ambiguous. | Delete it locally and remotely: `git tag -d develop && git push origin :refs/tags/develop`. |
| **Mixed release commits** | `v0.2.7`–`v0.3.2` bundled code fixes into the release commit; `v0.3.3`–`v0.3.4` separated them. | Always keep `Release vX.Y.Z` strictly limited to `app/build.gradle.kts` + changelogs. |
| **Skipped changelogs** | `v0.2.4`–`v0.2.6` (and `versionCode` 11–15) had no Fastlane changelog files. | Always add both `en-US` and `tr-TR` changelogs for every `<versionCode>`. |
| **`main` branch drift** | Releases were tagged on `develop` without always fast-forwarding `main` (e.g. `v0.3.4` left `main` on `v0.3.3`). | Fast-forward `main` to `develop` on every release. |
| **Duplicate CI runs** | `.github/workflows/release.yml` triggers on both `push: tags: ['v*']` and `release: [published, created, edited]`, so pushing a tag and creating a release fires the build twice. | Pick a single trigger (e.g. only `push: tags: ['v*']` or only `release: [published]`). |
| **No CI test gate** | Neither PRs nor `release.yml` run `./gradlew testDebugUnitTest` automatically. | Add a unit-test step to `release.yml` (and ideally a PR check workflow). |
