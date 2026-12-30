<div align="center">

# VØID Player

**An offline music player for Android 10 and up.**

Play the music on your phone, build a queue and follow timed lyrics. No account required.

[Get started](#get-started) · [Features](#features) · [Build](#build-from-source) · [Privacy](PRIVACY.md) · [MIT license](LICENSE)

<img src="evidence/v6/Home602.png" width="23%" alt="Home with shortcuts, listening history and the mini-player"> <img src="evidence/v6/OfflinePlayer.png" width="23%" alt="Now Playing with a moonlit landscape and playback controls"> <img src="evidence/v6/Seek.png" width="23%" alt="Synchronized lyrics with the current line highlighted"> <img src="evidence/v6/Studio.png" width="23%" alt="Studio theme, typography and glass controls">

*Home · Now Playing · Synced lyrics · VØID Studio*

</div>

## What's new

**6.0.3 is in development.** The current source adds an in-app privacy policy, explains what happens to Drive files when an account is deleted, and gives more specific guidance for some Drive access errors.

**6.0.2** is the latest version tested on the Android emulator. Returning from Library or Search now opens Home even if you left Settings open. The 6.0.1 update keeps your place in the song list when you switch tracks and reuses the queue when the order matches.

[Changelog](CHANGELOG.md) · [Test results](TEST_REPORT.md) · [Performance measurements](PERFORMANCE_V6.md) · [Known limitations](KNOWN_LIMITATIONS.md)

## Get started

1. Open VØID and choose **Continue as Guest**. On account-enabled builds you can also sign in with Google or email.
2. Allow audio access or choose a folder under **Settings → Storage & downloads**.
3. Tap a song. Use the mini-player to like, pause or skip it. Tap the artwork to expand the player.
4. Pull up the handle at the bottom of Now Playing to open lyrics. Tap a timed line to jump to that part of the song.

**Closing Now Playing keeps the music going.** Swiping the mini-player sideways stops playback and clears the queue. To revisit the interactive walkthrough, open **Settings → Replay tutorial**.

## Features

| | What you can do |
| --- | --- |
| **Library** | Search your tracks and browse by album, artist, folder or favourite. |
| **Playlists and queue** | Build smart playlists, import or export M3U playlists, drag to reorder and swipe to remove tracks. |
| **Playback** | Listen in the background, switch between classic and waveform seeking, or set a sleep timer for the end of a track. |
| **Lyrics** | Import LRC files, adjust timing and read permitted saved lyrics offline. Word highlighting requires word timestamps. Plain lyrics stay untimed. |
| **Sound Lab** | Choose an EQ preset or adjust individual bands, stereo balance and playback speed. |
| **VØID Studio** | Change accent colours, typography, glass transparency and motion. Switch between light and dark themes. |
| **VØID Rewind** | Explore listening time, top songs and artists. Pause recording or clear listening history in Privacy settings. |

## Optional accounts and Drive

Local playback works without Firebase, Google Drive or an internet connection. Online lyrics lookup uses [LRCLIB](https://lrclib.net/) and sends track information or search text. Only save lyrics you have permission to retain.

> [!IMPORTANT]
> **VØID Cloud is experimental.** Live Google sign-in, Drive transfers and cross-device playback still need verification with authorized accounts. Keep an independent copy of your music.

The account build uses Firebase Authentication. Firestore stores a manual settings snapshot. Drive requires a separate permission for files the app manages. The Drive integration includes resumable uploads, streaming, offline copies and portable snapshots for matching playlists, likes and listening history. Automatic backup of future library additions is off by default.

Local settings and listening history remain on the same Android profile after sign-out. Deleting a VØID account leaves Drive files in place. To remove them, use **VØID Cloud → Privacy → Delete managed cloud data** before deleting the account. Clearing app data or uninstalling may erase saved lyrics and downloads.

[Firebase setup](FIREBASE.md) · [Drive and OAuth setup](DRIVE_SETUP.md) · [Privacy and deletion](PRIVACY.md)

## Build from source

Use **JDK 21**, **Android SDK Platform 37** and **Build Tools 36.0.0**. Set `ANDROID_HOME` or configure `sdk.dir` in an untracked `local.properties`. The first build needs internet access to download dependencies.

```sh
git clone https://github.com/agentp249-prog/VOID-Player.git
cd VOID-Player
```

**Windows PowerShell**

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest
```

**macOS or Linux**

```sh
chmod +x gradlew
./gradlew assembleDebug testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

| Build | Configuration |
| --- | --- |
| Guest | Leave out `app/google-services.json`. This is the default for a clean checkout. |
| Account-enabled | Add your own Firebase Android configuration at `app/google-services.json` and register your signing certificate. |

Keep client configuration, signing keys and passwords out of Git. Android updates require a compatible signing identity. Back up local data before changing installations.

### Project layout

- [Shared app code](app/src/main/java/com/voidplayer/music) — Kotlin, Jetpack Compose, Media3, Room, DataStore and WorkManager.
- [Account integration](app/src/cloud/java/com/voidplayer/music) and [guest implementation](app/src/guest/java/com/voidplayer/music).
- [Unit tests](app/src/test/java/com/voidplayer/music) and [Firebase emulator checks](checks).
- [Build instructions](BUILD_INSTRUCTIONS.md) and [Firestore rules](firestore.rules).

## Contributing

[Report a bug](https://github.com/agentp249-prog/VOID-Player/issues) with the app version, Android version, device model and steps to reproduce it. For playback issues, include the file format and whether the track was local or streamed. Remove personal details, credentials and private file paths from screenshots and logs.

## License

VØID Player is available under the [MIT License](LICENSE). Fonts, icons and dependencies retain their own terms. See [asset licenses](ASSET_LICENSES.md) and [third-party notices](THIRD_PARTY_LICENSES.md).

