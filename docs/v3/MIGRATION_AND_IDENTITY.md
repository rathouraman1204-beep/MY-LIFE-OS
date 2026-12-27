# Package identity, signing, and Dexie migration

## Current identities

| App | Package | Storage |
| --- | --- | --- |
| Current LIFE OS | `life.os.mobile` or `life.os.mobile.preview` | Private WebView IndexedDB for `life_os_db` and `life_os_db_v2`, plus SharedPreferences |
| LIFE OS V3 | `life.os.mobile.v3` | Room database `life_os_v3.db` |

Android isolates app storage by package name. Signing both apps with the same key does not let one package read the other package’s files.

## Can V3 migrate Dexie in place?

No, not with the current package identity.

An in-place upgrade would require all of the following:

1. V3 installed as the same package as the current app.
2. The same signing key as the installed current app.
3. A versionCode higher than the installed current app.
4. A migration step that reads the existing WebView IndexedDB before any UI assumes Room is complete.
5. Approval before that package change, because it replaces the current app instead of installing beside it.

Changing only the signing key, or only the package name, does not create access to the old Dexie files.

## Safe strategy that does not change package identity

1. Keep the current LIFE OS app installed.
2. Export a JSON backup from that app.
3. Import the backup in V3.
4. Review the audit: counts, missing ids, duplicate ids, broken links, unsupported keys.
5. Restart V3 and compare the same records again.

Import upserts by id. It does not delete local rows missing from the backup.

## Consequences of changing package identity later

- V3 would replace the current app on the phone.
- The current hybrid UI would no longer be installed beside V3.
- A failed migration could make the only installed app open without the old records.
- The signing key must match the installed app, or Android will refuse the update.
- This change is not made in the current source.

## Data the JSON backup does not contain

Active timer, sync outbox, localStorage session and place keys, and V2 SharedPreferences. Those need either an approved in-place migration or a separate export. They are not treated as migrated.
