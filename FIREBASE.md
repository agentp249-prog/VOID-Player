# Optional account build

The default local build excludes Firebase libraries and works without sign-in. The account-enabled build adds Google and email authentication and an explicit upload/restore feature. See the official [Android setup](https://firebase.google.com/docs/android/setup), [Google sign-in](https://firebase.google.com/docs/auth/android/google-signin), [account operations](https://firebase.google.com/docs/auth/android/manage-users) and [Firestore rules](https://firebase.google.com/docs/firestore/security/rules-conditions).

1. Register com.voidplayer.music in your Firebase project. Add SHA-1 and SHA-256 fingerprints of the certificate used to install the app. Enable Google and email/password providers in Authentication and configure verification and reset emails.
2. Create a Firestore database. Review firestore.rules. The file covers only the VØID snapshot document. Merge with any existing rules before deploying to a shared project. In a dedicated project deploy the reviewed rules with firebase deploy --only firestore:rules --project YOUR_PROJECT.
3. Download the updated Android client configuration to app/google-services.json. It must contain the web OAuth client (type 3) for Google. The Gradle build reads the client values directly. Never include a service account or OAuth secret. Keep the client file out of source control.
4. Build with gradlew.bat assembleDebug. The file selects the cloud source set. Without a config, -Pfirebase=true exercises compilation only. For distribution use a protected release signing key. Do not upload keys.
5. Test in a staging project. Register, open the verification email, check verification, sign out and back in. Test Google on a compatible device. Upload test settings under Backup, restore it, then verify isolation using a second account. Delete the disposable account and check that its snapshot is gone. Recent sign-in can be required. Deletion removes the cloud snapshot before deleting the Firebase user, so a partial failure may require signing in again.

Sync is manual, one private snapshot per user. Upload replaces it. Restore merges matching keys and retains local-only keys. V6 Firestore uploads and restores only selected settings. Older local-ID lists are ignored. Private music and history snapshots are separate in [Drive](DRIVE_SETUP.md). Local profile and library belong to the device and persist across sign-out.

## Local demo checks

Install Node, Java 21 and the dependencies using npm install --prefix checks. From the project root run

    checks/node_modules/.bin/firebase emulators:exec --only firestore --project demo-void "node checks/check.cjs"
    checks/node_modules/.bin/firebase emulators:exec --only auth --project demo-void "node checks/auth.cjs"

Use firebase.cmd on Windows. Demo checks exercise the services independently of Android UI.
