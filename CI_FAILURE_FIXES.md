# CI repair notes — GalleryX 5.1.2

This source package repairs the CI bootstrap without adding signing material to the public repository.

- Uses `android-actions/setup-android@v4`, whose current package defaults no longer request Google's retired `tools` SDK package.
- Uses the checked-in Gradle 8.9 wrapper (`./gradlew`) rather than a runner-global `gradle` executable.
- Restores the executable bit on `gradlew` and also enforces it in CI, preventing `Permission denied` failures caused by ZIP permission loss.
- Keeps release signing external: a protected repository secret key can be configured for stable release updates; otherwise CI creates a per-run ephemeral test key.
- Verifies the APK package identity and rejects network permissions before publishing the artifact.

No keystore, password, or signing private key is included in this archive. An APK signed with the ephemeral fallback key is only a CI test artifact and is not update-compatible with a later build.
