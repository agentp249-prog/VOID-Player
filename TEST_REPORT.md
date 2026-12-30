# 6.0.2 Home navigation

Signed upgrade from 6.0.1 passed on the Android 17 Ink emulator. The earlier release reopened Settings. In 6.0.2, Settings → Library → Home and returning via Search both displayed the main Home screen. Verified visually after an ADB timeout interrupted the automated run. All 48 JVM tests passed. See evidence/v6/Library602.png and Home602.png.

# 6.0.1 Library regression

48 JVM tests passed. The signed update installed over 6.0.0 on the Ink emulator. On the previous version a song change during playback returned the scrolled list to the header. On 6.0.1, while playing synthetic silent WAV files, selected track 014, then rapidly selected 011, 013 and 009. MediaSession reported playback of 014 and finally 009. All ten visible song titles retained their vertical positions in the before, after and rapid screenshots under evidence/v6. No physical device playback or latency benchmark was run.

# V6.0.0 evaluation

## Build and local checks

Gradle assembleRelease -PlocalUpgrade=true testDebugUnitTest completed, including release vital lint. All 44 debug JVM tests passed with zero failures, skips or errors. The six new checks cover account-specific IDs, upload range parsing, seeking headers, byte hashing, preference for matched local tracks and ordered list merging. They do not contact Google. APK signature v2 passed. SHA-256 of the signing certificate is b110e0a8c7d49ec79ec2a4daaa9e2105c6c5b572e04371bbba03377d31c1c1dd. Android OAuth certificate, package, Firebase application ID and web client matched the configuration.

Local Firebase emulator suite passed 11 Firestore access and schema checks. A demo email registration, verification, sign-in, sign-out, reset and deletion run passed with a JS client. This did not use production Firebase or the Android login form.

## Signed APK on two Android 17 virtual devices

- FirstV6, newly created Play-enabled AVD with package absent. Installed the release. Welcome displayed Google, email and guest. Google reported no account on the emulator. Email opened the form. Guest entered the guide. Reached step 12 with no tracks, finished, force-stopped and reopened directly on Home. Guest Cloud showed the sign-in gate. The emulator showed a System UI timeout during heavy first boot. Choosing Wait recovered it.
- Ink, existing V5.2.0 installation. Android accepted install -r and reported 6.0.0. Existing library, recent items, session, playback speed, theme and cached synchronized lyrics remained visible. Settings replay, Next, Back and Skip worked. No repeat welcome appeared. Switched to Light and back in Studio.
- In airplane mode with Wi-Fi disabled, played the existing local track, expanded the player and pulled open synced lyrics. Tapped a timed line and observed the seek and emphasis. Returned home and backgrounded the app. MediaSession still reported PLAYING. After horizontal dismissal, state was NONE at zero, with no active player notification or Undo message observed. Selecting another track restored the mini-player. Network settings restored. This is offline reuse evidence, not a request-count trace.
- See [screenshots](evidence/v6) and [measurements](PERFORMANCE_V6.md). The physical phone was excluded from installation and tests.

## Outstanding

No authorized Google account was available. Provider login, guest migration to a real account, consent, identity changes, live uploads, pause and resume, network failure recovery, cloud seeking, downloads, deletions and cross-device merge remain unverified. Follow [the setup and acceptance plan](DRIVE_SETUP.md). Battery, large-library stress, physical audio routes, widgets, full accessibility and device-specific codec coverage were not assessed in this pass. Earlier reports do not establish V6 coverage.



