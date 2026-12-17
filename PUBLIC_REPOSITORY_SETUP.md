# Public repository bootstrap

This source package removes the embedded debug keystore and configures signing without committing credentials.

## First build
Push the source to GalleryGalaxy and run **Actions → Build APK → Run workflow**.
If signing secrets are absent, the workflow generates an ephemeral CI-only key so the APK can be installed for initial testing. Each run gets a different key, so do not expect these test APKs to update one another.

## Stable signing for releases
Generate and securely back up your own release keystore. Add the four `GALLERYX_SIGNING_*` repository Actions secrets documented in README.md. The workflow then signs builds with that protected key.

Never commit `.jks`, `.keystore`, passwords, or encoded keystore data. If the repository has ever exposed a key that will be used for production, treat it as compromised and generate a new production key before publishing.

## Important migration note
The previous archive included `keystore/debug.keystore` and used it for both debug and release builds. That key is intentionally removed. APKs signed with the new CI key will not update installations signed with the old key; uninstalling can erase the app's Vault data. Export/restore Vault data before changing signing identity or uninstalling.
