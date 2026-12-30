# VØID PLAYER 3.0.0 · Test report

## Release gate

Gradle assembleRelease -PlocalUpgrade=true testDebugUnitTest lintRelease completed successfully. 24 host tests passed, 0 failed, 0 skipped (InkTest 14, Profile 1, VerseTest 9). New cases exercise timestamps and backward seeks, duplicates, enhanced word cues, multilingual text and UTF-16, SYLT, ranking, ambiguity, file digests and filename inference. Release lint recorded 0 errors and 34 warnings covering dependencies, Kotlin helpers, SDK checks, pre-Android 12 backup rules, overdraw and storage space checks.

The release APK is 38,075,388 bytes, package com.voidplayer.music, version code 4, minimum API 29, target API 37. Android apksigner verified APK Signature Scheme v2 on both V2 and V3. Signer SHA-256 is b110e0a8c7d49ec79ec2a4daaa9e2105c6c5b572e04371bbba03377d31c1c1dd. The release is non-debuggable with the local evaluation certificate. See VOID_PLAYER_V3.apk.sha256 for the file digest.

## Android acceptance run

An API 37 emulator held V2, a one-track Field playlist and three test tones. A 151-second spoken-word MP3 used public-domain text and matching metadata for LRCLIB 6545461. No artist recording was used. The initial emulator System UI displayed a wait prompt during startup and recovered. Tests proceeded in the native app. Screenshots are in the source archive under evidence.

| Step | Observation |
| --- | --- |
| Install V3 candidate code 3 over V2 | Android accepted install -r. Library, existing queue and history were visible. |
| Enable storage and automatic lookup, play the test file online | Automatic 100% match, LRCLIB 6545461. The manager showed files/lyrics/synced and files/lyrics/plain with different SHA-256 names, 497 and 332 bytes, 829 bytes total. Counter 3 across the test library. |
| Tap a line | Highlight jumped to the selected line. Android media session reported PLAYING on the matching track at 26,930 ms. |
| Force-stop, disable Wi-Fi and cellular, enable airplane mode, cold launch | Android reported no active default network. Playback reopened synchronized text, tap-to-seek worked and counter stayed at 3. |
| Reboot emulator offline | Reselected the track from Library. Highlight followed playback. Storage still 829 bytes, counter 3. |
| Install final code 4 over code 3 while offline | In-place update succeeded. Field playlist and Bass Boost preset were visible. Both synced and plain versions displayed, 829 bytes and counter 3. |
| Rapid previous/next changes offline | Tone2 displayed No connection without the prior lyrics. Next restored synchronized text for the matching file. |
| Restore internet, search and select | Eight structured candidates appeared. Selecting the 100% candidate loaded the selected synchronized version. Two additional calls brought count to 5. Usage remained 829 bytes. |
| Change speed in Audio Lab | Reader displayed ×1.51 and advanced to the next line. Android media session reported 1.51 at 34,743 ms. |
| Force-stop and reopen online | Replayed the selected song while connected. Count remained 5. Explicit refresh then raised it to 6. |
| Force-stop final APK, disable Wi-Fi and data, enable airplane mode and reboot | No active network. Reader displayed the saved synchronized version at ×1.51. Storage remained 829 bytes. Count stayed at 6. |

The counter is incremented immediately before provider call dispatch. It is application instrumentation, not a packet capture. Files were checked via the manager's paths and disk byte count and successful hash-verified reads after process death. The phone reboot was virtual. No physical handset was attached.

## Coverage limits

No end-to-end test of a large network batch, WorkManager recovery, deletion, backup/restore, file moves, manually edited conflicts, low disk, provider rate limits, instrumental response or all scripts and visual themes. The synthetic catalog test does not measure device frame rates. No sample-accurate latency or full V2 regression certification is claimed.
