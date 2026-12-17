# GalleryX 5.1 Royal

A native Android gallery app (Kotlin + Jetpack Compose + Material 3, Android 8+).

## Get the APK
1. Upload this folder to your public or private GitHub repository (keep `.github`; do **not** commit signing keys).
2. **Actions > Build APK > Run workflow**.
3. When green, download **GalleryX-apk**, unzip and install the APK. If Actions signing secrets are not configured, CI uses a temporary key; those test APKs are not update-compatible with later builds.

## How to use
- **Hidden folder:** on the Photos tab, hold the "GalleryX" title for 2 seconds, unlock, tap **Add files**.
- **Select many:** long-press a photo and drag. Drag to the screen edge to scroll.
- **Delete without pop-ups (Android 12+):** Tools > Settings > Delete without pop-ups.

## Make it your default gallery
Open a photo from your Files app, choose **GalleryX**, then **Always**. Menu names vary by phone, and some manufacturers lock certain actions (such as the camera's preview thumbnail) to their own gallery.

## Privacy
- Every share is cleaned first (on by default): EXIF, GPS, XMP, comments, data appended to images, MP4/MOV metadata and non-audio/video tracks. If a file can't be cleaned, it is not shared.
- **Save clean copy** writes a cleaned copy to your gallery.
- Encrypted Vault, Private album, optional app lock, screenshot blocking.
- Non-debuggable build, backups and device transfer of app data disabled.

## What this cannot do
- Originals in shared storage keep their metadata, and other apps you gave photo access can read them. Use the Vault, or make a clean copy and delete the original.
- Anything visible or audible in the media itself (faces, number plates, street signs, voices) is not removed.
- With the sharing switch turned off, originals are shared as they are.

## Important
- **Restore Vault items before uninstalling or clearing app data.**
- `keystore/debug.keystore` is a personal-build key. Keep the repo private; make your own key before Play Store.


## Public repository and signing

- No keystore or signing password belongs in Git.
- GitHub Actions creates a temporary CI-only signing key when no release key secrets are configured. Those APKs are for first-run testing and are not guaranteed to update one another.
- For stable release updates, configure these repository Actions secrets:
  - `GALLERYX_SIGNING_KEYSTORE_BASE64` — base64-encoded JKS/PKCS12 keystore
  - `GALLERYX_SIGNING_STORE_PASSWORD`
  - `GALLERYX_SIGNING_KEY_ALIAS`
  - `GALLERYX_SIGNING_KEY_PASSWORD`
- Keep the original production signing key backed up securely. Losing it prevents updates to apps signed with it.
- The `keystore/` directory is ignored by Git.
