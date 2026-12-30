# Build VØID PLAYER 6.0.3

Use JDK 21, Android SDK Platform 37 and Android Build Tools 36.0.0. Set ANDROID_HOME or provide sdk.dir in an untracked local.properties. Open the directory containing settings.gradle.kts in Android Studio. The Gradle 9.6 wrapper downloads dependencies from the configured Maven repositories on the first build. The application itself works offline.

## Local upgrade build

From PowerShell in the project directory run

```powershell
.\gradlew.bat assembleRelease -PlocalUpgrade=true testDebugUnitTest lintRelease
$apk = "app/build/outputs/apk/release/app-release.apk"
& "$env:ANDROID_HOME\build-tools\36.0.0\apksigner.bat" verify --verbose --print-certs $apk
& "$env:ANDROID_HOME\build-tools\36.0.0\aapt.exe" dump badging $apk
Get-FileHash $apk -Algorithm SHA256
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r $apk
```

On macOS or Linux set the wrapper executable and use ./gradlew with the same arguments. The Android Gradle plugin registers host tests for the debug variant. Those tests exercise shared Kotlin code. Lint targets release. Version code 14, package com.voidplayer.music, min SDK 29 and target SDK 37.

## Signing and data

The localUpgrade flag signs the non-debuggable release variant with the local Android debug signing configuration so it can update V1 through V5.2.0 built here. This certificate is for evaluation only. Signing credentials are excluded from the project. A different computer's Android debug certificate is normally different. To upgrade, Android requires the same signing identity. Keep the installed app if the installer reports a certificate mismatch. Removing the app erases local data. Export a backup before changing installations. For distribution, omit the flag and sign the unsigned release with your own protected production key.

Room migration 1 → 2 adds lyrics and task tables. Existing DataStore, music and playlist records are reused. See README.md for network and retention settings.

For the optional account build see [Firebase setup](FIREBASE.md) and [Drive setup](DRIVE_SETUP.md). The guest build excludes the cloud SDK. Use the same signing key for an in-place upgrade.
