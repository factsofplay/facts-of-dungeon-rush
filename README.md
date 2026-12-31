<p align="right"><a href="README.tr.md">Türkçe</a></p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/brand/logo-on-dark.svg">
    <img src="docs/brand/logo.svg" alt="Facts of Dungeon Rush logo" width="200">
  </picture>
</p>

# Facts of Dungeon Rush

An unofficial Android helper for the mobile game Dungeon Rush. It reads the game screen on your phone and tells you which item to pick.

[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-blue.svg)](LICENSE)
[![Latest release](https://img.shields.io/github/v/release/factsofplay/facts-of-dungeon-rush)](https://github.com/factsofplay/facts-of-dungeon-rush/releases/latest)
<!-- F-Droid badge: enable once the app is published there.
[![F-Droid](https://img.shields.io/f-droid/v/com.factsofplay.dungeonrush)](https://f-droid.org/packages/com.factsofplay.dungeonrush/)
-->

> Facts of Dungeon Rush is not affiliated with, endorsed by or sponsored by Lava Labs, the publisher of Dungeon Rush. "Dungeon Rush" is the publisher's name and trademark.

<table>
  <tr>
    <td><img src="docs/images/pick-one-overlay.png" alt="Advice on the Pick One screen" width="200"></td>
    <td><img src="docs/images/pvp-win-chance.png" alt="Win chance on an opponent's profile" width="200"></td>
    <td><img src="docs/images/rune-layout.png" alt="Rune layout on the Enchantment screen" width="200"></td>
    <td><img src="docs/images/main-screen.png" alt="The app's main screen" width="200"></td>
  </tr>
</table>

## What it does

- **Pick One.** Compares the two cards, writes the verdict above them and puts a star on the Choose button it advises. Before it advises the new item, it measures both items twice: against opponents chosen for the gear you wear, and against opponents chosen for your gear with the new item on. The average decides. Differences under 1.5 points show as a tie.
- **Looks ahead.** Weighs what the next Pick One screens are likely to bring, using the Auto Loot settings it reads from the game's Auto Loot popup.
- **Auto Loot filter.** When the Auto Loot popup is open, it says whether the rarities you keep are right for your current gear, or which one to tick or untick and what that brings.
- **PvP win chance.** When you open an opponent's profile, it estimates their build and simulates 2,000 fights. The "Choose an Opponent" list and clan war cards then show the win chance of each opponent you have looked at. The star marks the best use of a challenge ticket; when every chance is under 5%, the app says to open boxes first and how long unused tickets last.
- **Runes, cloaks, mastery.** Suggests a rune layout on the Enchantment screen, compares a cloak with the one you wear on the Cloaks screen, and marks the mastery worth upgrading next.
- **Shows what it read about you.** One tab holds your forge level, highest item level, the rarities you keep, your stat totals, masteries and spare runes, with the time of each reading.
- **Keeps your gear in sync.** Updates the stored equipment from the Equipped card, item screens and the Companion popup, and tells you when your profile shows different gear.
- **Learns as you play.** The app ships no game art or font data. It learns the game's digits, and the weapon and pet icons of your opponents, from your own screens. See [Learning on the phone](#learning-on-the-phone).
- **Optional auto-pick** (off by default, see below).
- **10 languages** for the app's own text. The game itself must be set to English.

### Auto-pick

Auto-pick is off until you turn it on in the app, and it also needs Android's accessibility service for the app. When both are on, the app:

- taps the Choose button it advises, 350 ms after a clean read, and only if the same Pick One screen is still showing with the game in front. On a tie it keeps the equipped item;
- taps Confirm once if the game shows its rarity warning within 5 seconds of that tap. It never confirms after your own taps.

It waits while the app knows that its record of your gear lacks a stat line: your profile shows more of a stat than the stored items add up to, or a stored item has fewer lines than its rarity always has. The advice stays on the screen and you choose. The app says what is missing and which item to open; once that is read, or the stats on your profile match the stored gear, auto-pick goes on.

It does nothing else. The accessibility service cannot read other apps' windows (`canRetrieveWindowContent="false"`) and only sends single taps.

## Learning on the phone

Some readings need pictures of the game: the level and rune digits on item tiles, and the icons of an opponent's weapon and pets. The app does not ship these pictures. It cuts them from your own screens while you play and keeps them only on your phone.

- **Digits and "Lvl":** learned from lines the text reader is sure of, such as stat lists and item levels. A few profiles and item screens are usually enough.
- **Weapon icons:** learned when you open an opponent's weapon popup or when a Pick One card shows a weapon.
- **Pet icons:** learned when you tap an opponent's pet.

Until the digits are learned, the app uses the text reader's reading alone. Until an icon is learned, it shows that opponent's weapon kind or pets as unknown and does not guess them. The LOG tab shows how many digits and icons are learned.

## How it works

While you play, the app captures the screen about every 0.65 seconds. PP-OCR models running on onnxruntime turn the screen into text on the phone. Parsers recognise the game screen, the engine compares items or simulates fights, and the result is drawn on a transparent layer that does not take your touches.

```mermaid
flowchart LR
  A[Screen capture<br/>MediaProjection] --> B[On-device OCR<br/>PP-OCR + onnxruntime]
  B --> C[Screen parsers]
  C --> D[Engine<br/>compare, simulate]
  D --> E[Overlay<br/>verdict, star, win %]
  C -. your own screens .-> G[Learned digits<br/>and icons]
  G -.-> C
  D -. auto-pick on .-> F[One tap on Choose<br/>accessibility service]
```

## Install

- **GitHub Releases:** download the APK from the [latest release](https://github.com/factsofplay/facts-of-dungeon-rush/releases/latest) and install it. Release APKs are signed with the project's release key.
- **F-Droid:** coming later.

Requirements: Android 8.0 (API 26) or newer, a 64-bit ARM phone (arm64-v8a), and the game set to English.

First run: allow "display over other apps", press START, and pick the game in Android's screen-sharing dialog. Then open a few profiles, item popups and opponents' pets, so the app can learn the digits and icons it reads.

## Permissions

| Permission | Why the app needs it |
|---|---|
| `SYSTEM_ALERT_WINDOW` (display over other apps) | Draws the verdict, the star and the win chance over the game. Required. |
| Screen capture (MediaProjection consent) | Reads the game screen. Android asks each time you press START. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION` | Keeps screen reading running as a foreground service while you play. |
| `POST_NOTIFICATIONS` | Shows the "running" notification with its Stop button. |
| `PACKAGE_USAGE_STATS` (usage access, optional) | Tells whether the game is in front, so the advice hides when you leave the game. |
| Accessibility service (optional) | Only for auto-pick: taps the advised Choose button. |
| Package visibility for `com.lavalabs.dungeonrush` | Reads the installed game's version for the report. |
| `DUMP` (optional, only over adb) | Writes the CPU, GPU, skin and battery temperatures into the log, see [Temperatures in the log](#temperatures-in-the-log). Android never grants it on install. |

The APK asks for nothing else. The OCR library, onnxruntime, adds the internet permission and a telemetry starter by default; the app removes both in its manifest.

## Privacy

- The app has no account and no ads, and it does not have the internet permission, so Android lets it open no network connection. OCR, advice and fight simulation run on the phone.
- Your build, history and settings stay in the app's private storage. Android backup is turned off for the app.
- A **bug report** (LOG tab, REPORT A BUG panel; see [Reporting a bug](#reporting-a-bug)) leaves the phone only when you save it and attach it to an issue yourself. It holds:
  - the app and game versions, when the app was installed and last updated, the phone model, Android version, screen size and density, font scale and refresh rate;
  - your build, the app's settings you chose (focus, auto-pick), your Pick One history and fights, and the opponent profiles the app read (including their in-game names);
  - the last 7 days of the app's log, fewer when the file would be too large. The log names the apps that came in front while the app was running (it knows them only with usage access), and notes the battery and thermal state;
  - the OCR text of screens, black-and-white cut-outs of the areas the app read, and small screenshots of some frames, for example ones it could not read;
  - a [recording of the screen's colours](#the-screen-recording-in-a-report) from the last minutes the app was running;
  - Android's records of the app's recent crashes, your message and your photos.

  It is encrypted for the maintainer, so other players' names in it stay private.

## Reporting a bug

Open the LOG tab and use the REPORT A BUG panel under the log. Write what happened, add photos if they help (ADD), and press PREPARE REPORT. The app then:

1. builds one file with its full report, the last 7 days of its journal (log, OCR text, small screenshots, fights, opponent profiles, Pick One history, crash records), the screen recording described below, your message and your photos;
2. encrypts that file with the maintainer's public key, so only the maintainer's private key, kept on his computer, can open it;
3. asks where to save it as a .zip on your phone, then opens GitHub's new issue page in your browser with the app version, game version and phone model filled in.

On the GitHub page, tap the file area and pick the saved .zip. Opening an issue needs a GitHub account. Only the versions and the phone model are public; the rest stays encrypted. The app still has no internet permission: the browser opens the page, and you choose whether to post.

The file format is described in [docs/bug-report-format.md](docs/bug-report-format.md).

### The screen recording in a report

While it runs, the app records how it decided when to read the screen, so that a change to those rules can be tried on a real session. The files are `gate/<start epoch ms>.xz`, each covering a minute or less. The phone keeps the newest 12, until newer ones replace them. A report takes as many of the newest ones as fit in 10 MB (less with large photos), so often fewer than 12.

Each file holds the times, the screen size, the app version, which parts of the screen changed, where the app's own overlay was, what the app decided and why, and the average colour of 16×16 pixel blocks of the screen. This is a coarse mosaic, not a screenshot. Small text cannot be read from it, but large text, such as a window's title or a big number, can still be made out.

While the app knows that another app is in front, it keeps no picture of it. It knows that only with usage access; without it, or for the moment before it notices the switch, the other app's colours are recorded too. If you share only the game in Android's screen-sharing dialog, other apps are not captured at all.

### Temperatures in the log

Without extra permissions Android gives an app the battery's temperature and a thermal headroom (how near the phone is to throttling), not the CPU or GPU temperature. The app can write those too, from `dumpsys thermalservice`. That needs the `DUMP` permission, which you can grant once from a computer with adb (USB debugging on, no root needed). Android shows no dialog for it; the only prompt is the phone's "Allow USB debugging?" the first time it meets that computer. Without a computer, turn on Wireless debugging and run the same command in an adb app on the phone; this app cannot do it itself, because it has no internet permission. On a phone with a work profile, `--user 0` grants it in the personal profile:

```sh
adb shell pm grant --user 0 com.factsofplay.dungeonrush android.permission.DUMP
```

From the next START, the log's "Text reader" line, written about every 72 seconds, ends with the phone's temperature sensors by type, for example `temperatures: CPU 52.1 °C (highest of 8), GPU 48.0 °C, skin 38.2 °C, battery 36.5 °C`. Without the permission the log says `Temperatures: DUMP not granted` once, and the rest works as before. `adb shell pm revoke --user 0 com.factsofplay.dungeonrush android.permission.DUMP` takes the permission back. Uninstalling the app removes it too.

## Build from source

You need JDK 17 and the Android SDK with platform 37 (the Gradle wrapper fetches Gradle 9.9.4).

```sh
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest
```

## Contributing, security, license

- [CONTRIBUTING.md](CONTRIBUTING.md) explains how to build, test and send changes.
- Report security problems privately, as described in [SECURITY.md](SECURITY.md).
- Everyone taking part follows the [Code of Conduct](CODE_OF_CONDUCT.md).
- Licensed under GPL-3.0-or-later; see [LICENSE](LICENSE). Third-party components and their licenses are listed in [NOTICE](NOTICE).

## Disclaimer

This is a fan-made tool. Lava Labs does not make, support or endorse it. Advice comes from on-screen text and a model of the game, so it can be wrong, and a game update can break reading. Using third-party tools may conflict with the game's terms of service; you are responsible for how you use it.
