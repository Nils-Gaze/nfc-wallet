# Submitting Lattice Wallet to F-Droid

Lattice Wallet is built to meet the F-Droid inclusion policy: GPL-3.0-or-later, no Google Play
Services, no proprietary libraries, no trackers, no INTERNET permission, and every dependency comes
from Maven Central or Google's AndroidX repository.

## Steps

1. Make sure the release you want to publish is tagged (for example `v1.0.0`) and that
   `versionCode` / `versionName` in `app/build.gradle.kts` match the tag.
2. Fork <https://gitlab.com/fdroid/fdroiddata> on GitLab.
3. Copy `fdroid/io.github.temenossavant.lattice.yml` (kept in the exact format `fdroid rewritemeta` produces, so no comments) to `metadata/io.github.temenossavant.lattice.yml`
   in your fork.
4. Optional: check it locally with `fdroid lint io.github.temenossavant.lattice` and
   `fdroid build -v -l io.github.temenossavant.lattice`.
5. Open a merge request titled "New app: Lattice Wallet". The template asks you to confirm the
   inclusion criteria; all of them are met.

The store listing (title, descriptions, changelogs) is read from `fastlane/metadata/android/` in
this repository, so it doesn't need to be repeated in fdroiddata.

## Notes for reviewers

- `app/debug.keystore` is a deliberately public test key so CI debug builds update in place. It is
  never used for release builds. The F-Droid scanner doesn't flag it, so no `scandelete` is needed.
- F-Droid signs the APK with its own key. The GitHub release APK is signed with a different key,
  so users can't switch between the two without uninstalling. Export a backup first.
- Anti-features: none.
