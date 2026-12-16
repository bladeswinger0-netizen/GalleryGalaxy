# Known Issues

- Not yet built with the Android SDK or run on a device (see DEVELOPMENT_STATUS.md).
- Favorites, Private and custom albums identify a file by name + size; renaming a file outside the app detaches it.
- Private is a hide, not encryption. Use the Vault for encryption.
- Vault encryption key is bound to this install. No recovery after uninstall or clearing app data.
- Vault videos are decrypted to a temporary file in app-private cache while they play, then wiped.
- Large photos opened from the Vault are decrypted in memory.
- A forgotten hidden-folder PIN or backup password cannot be recovered.
- The decoy PIN changes which folder opens. It is not designed to withstand forensic examination of the phone.
- Privacy Radar relies on OCR: blurry or partly covered numbers can be missed. It only sees photos that have been scanned.
- Videos restored from a backup play normally but have no thumbnail.
- Without the Media management permission, Android shows one confirmation per 500 items.
- Handwriting recognition in text search is unreliable.
- Similar-photo detection is a perceptual hash: review its suggestions before deleting.
