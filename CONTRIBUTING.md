# Contributing

Thanks for helping. This is a small project with one maintainer ([@durmazoguzhan](https://github.com/durmazoguzhan)), so small, focused changes get reviewed fastest.

## Before you start

- For a bug, open an issue with the bug report form first, unless the fix is a few lines.
- For a new feature, open a feature request and wait for a reply before writing a lot of code.
- Security problems go through private reporting, never a public issue. See [SECURITY.md](SECURITY.md).
- Attach the bug report file from the app's REPORT A BUG panel as it is: it is encrypted for the maintainer. Do not attach plain game screenshots that show other players' names. Crop or blur them.

## Build

You need JDK 17 and the Android SDK with platform 34. The Gradle wrapper downloads Gradle 8.7.

```sh
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Test

The reading and calculation code in `app/src/main/java/com/factsofplay/dungeonrush/engine` does not depend on Android, so its unit tests run on your computer without a phone:

```sh
./gradlew testDebugUnitTest
```

Run them before you open a pull request, and add a test when you fix a parsing or calculation bug.

Many engine tests read game screenshots from `app/src/test/resources/img`. The screenshots show other players and are not in the repository, so the tests that need them are skipped; every other test runs. The OCR text of the screenshots is in the repository (`app/src/test/resources/ocr`), with placeholder names in place of other players' names (`ocr/players.properties`).

## Code style

- Code is in English: identifiers, comments, log lines and commit messages.
- Text shown to users goes through the app's translation table (`tools/texts/strings_*.py`, generated into `engine/Strings.java` by `gen_strings.py`). Edit the Python sources, not `Strings.java`.
- Keep the app offline: do not add network calls, analytics or ads.
- Game data in this repository is what a player can see or work out by playing. Do not add the game's files or art (fonts, sprites, sounds), test fixtures with other players' names, or anything else you do not have the right to publish under GPL-3.0-or-later.

## Pull requests

- One change per pull request. Split refactors from behaviour changes.
- Describe what changed and how you checked it (unit tests, a run on a phone and its Android version).
- Conventional commit messages (`fix: ...`, `feat: ...`) are welcome but not required.
- By sending a pull request you agree that your contribution is licensed under GPL-3.0-or-later, the project's license.

## Releases (maintainer)

- `versionName` and `versionCode` in `app/build.gradle` are plain literals, for example `versionName '1.0.0'` and `versionCode 244`. F-Droid reads them from that file, so never compute them in Gradle code.
- Every release raises `versionCode` by at least 1.
- The git tag is `v` plus `versionName`: `versionName '1.0.0'` is tagged `v1.0.0`.
- Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` (500 characters at most), and the `tr-TR` one too.
- Release APKs are signed with the project's release key and attached to the GitHub release.
