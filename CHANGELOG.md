# Changelog

## 5.1.2
- App colors changed to platinum silver on black, matching the icon (light theme uses steel grey).

## 5.1.1
- New all-black app icon: aperture gallery mark with the GalleryX wordmark.

## 5.1.0
- Renamed to GalleryX. New matte black and gold icon.
- New saves go to Pictures/GalleryX and Movies/GalleryX.

## 5.0.0
- Hidden folder backup and restore: one password-protected, encrypted .ayb file. Verified after writing; a damaged file or wrong password imports nothing.
- Hidden folder PIN (with lockout after repeated wrong tries) and an optional decoy PIN that opens a separate folder.
- Privacy Radar (Tools): finds scanned photos that show Aadhaar, PAN or bank card numbers, on device.
- Fixed: trash, restore and delete of very large selections were sent to Android as one request. They now go in batches of 500.

## 4.0.0
- Delete without system pop-ups on Android 12+ (optional Media management permission); Trash renamed Recycle Bin.
- Long-press and drag to select any number of photos and videos, with edge auto-scroll.
- Hidden folder: no visible entry anywhere. Hold the "AY+ Gallery" title for 2 seconds, unlock, then Add files. Encrypted.
- Network-related permissions stripped from the manifest; Settings shows a live check; CI fails if one appears.

## 3.0.1
- New AY+ Gallery launcher icon (adaptive + themed).

## 3.0.0 Royal
- Metadata removal on every share, plus "Save clean copy". Trimmed videos are scrubbed before saving.
- App lock, screenshot blocking, non-debuggable release build, backups/device transfer disabled.
- OCR text is erased when a photo is hidden, trashed or deleted.
- Royal theme and new crown icon (with themed-icon layer).
- CI fails if the APK requests the INTERNET permission.

## 2.0.0
- Added: encrypted Vault, text-in-photo search, duplicate finder, video trim, custom albums, photos to PDF, compress to KB, share without location, storage insights, pinch grid.
- Fixed: favorites/hidden lost when MediaStore ids change (with migration from 1.0); no trash on Android 8-10; Android 10 delete of other apps' files; Private stayed unlocked after leaving the app; video kept playing in background; PIN-only phones could not unlock on Android 8-10; PNG transparency lost on edit; "Open with" item re-opened on activity recreation; no way to add more photos under Android 14 partial access.
- Added Gradle wrapper and a stable debug signing key.

## 1.0.0 (checkpoint 1)
- Initial version.
