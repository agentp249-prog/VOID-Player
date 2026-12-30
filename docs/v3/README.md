# VØID PLAYER 4.0 · Your music, offline

A native local music player for Android 10 and up. Open the project root in Android Studio. The standard build works without a Firebase project or account.

[Build](BUILD_INSTRUCTIONS.md) · [Privacy](PRIVACY.md) · [Optional accounts](FIREBASE.md) · [Tests](TEST_REPORT.md) · [Limitations](KNOWN_LIMITATIONS.md) · [MIT](LICENSE)

## Quick start

1. Select a music folder or grant audio permission. Continue as a guest. Home has quick access to likes, recent listens and history-based mixes. Search handles artists, albums and songs. Your Library includes playlists and filters.
2. Tap the profile circle for local profile, listening history, statistics, lyrics downloads and backup. Use the sliders icon for settings. In Playback choose a waveform or classic progress bar and optional haptics. Appearance controls theme, artwork, reduced motion and performance mode.
3. Tap the mini-player. Swipe up on the artwork for full-screen lyrics or use Lyrics. Tap a timed line to seek. Manual scrolling suspends automatic following. Album Immersion uses a subdued cover background. Enhanced LRC supplies word cues. Plain text has no synthetic timing.
4. In Lyrics settings, authorize metadata lookup and retention separately. Use the storage manager to inspect or import saved lyrics. See [lyrics architecture](LYRICS_ENGINE_DOCUMENTATION.md). The provider request header defaults to the GitHub URL.

## Upgrade

Install over the matching V3 evaluation build. Do not uninstall if you need to retain private app data. Room schema 2 and existing preferences are reused. New profiles default to purple. Explicit theme selections remain in place.

Original project code and documentation use the MIT license. [Third-party notices](THIRD_PARTY_LICENSES.md) and [assets](ASSET_LICENSES.md) have separate terms. Historical reports under docs/v3 and screenshots under evidence refer to V3.
