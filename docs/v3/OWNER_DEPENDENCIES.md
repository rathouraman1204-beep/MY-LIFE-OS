# Dependencies that need the owner

These items cannot be completed from this build environment.

## Cloud

The staging URL and public anon key are built into V3. Provide the owner email and password on the Cloud screen. The session is stored in the Android Keystore.

Owner login, live create/update/delete, and reinstall restore still need the authorised account password. That password is not in this build environment.

## Device testing

Provide a phone with USB debugging, or approve an environment with nested virtualization so an emulator can run.

Needed checks: install, first launch, permissions, navigation, notifications, widgets, light and dark mode, persistence, and restart.

## Release signing

Provide, outside Git:

- Release keystore file
- Keystore password
- Key alias
- Key password

The release build reads:

- `LIFEOS_RELEASE_STORE_FILE`
- `LIFEOS_RELEASE_STORE_PASSWORD`
- `LIFEOS_RELEASE_KEY_ALIAS`
- `LIFEOS_RELEASE_KEY_PASSWORD`

If those are absent, the release APK stays unsigned.

## Package identity

Approve or reject changing `life.os.mobile.v3` to the current app package. Do not approve this until a migration rehearsal exists. The current source keeps the side-by-side package.
