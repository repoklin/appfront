# Legacy plaintext vault migration

## Why this file migration exists

The previous client/server implementation did not encrypt vault secrets. The old client serialized fields such as usernames, passwords, seed phrases, account numbers and notes as JSON text in the field named `encryptedPayload`, and sent the literal marker `iv = "v1-kmp"`. That value was not an AES IV and the payload was not ciphertext.

The old backend stored those rows in the PostgreSQL `vault_entries` table, associated with its old authenticated `User` record. The later backend replacement removed the JPA/PostgreSQL model and uses Firestore for new encrypted records. The current Firestore API does not query or migrate the old PostgreSQL table automatically.

Therefore, migration requires a JSON export from the old API/database. Do not point the current app at an old API and assume it can decrypt these rows; it must use the explicit legacy parser described below.

## Exporting from a still-running legacy server

If the previous Spring Boot server and its PostgreSQL database are still available, obtain a legacy JWT using the old Firebase sign-in exchange and export the authenticated user's old vault response. Run these commands in a trusted terminal and do not paste the token into chat or commit it:

```sh
export OLD_SERVER='https://old-server.example'
export FIREBASE_ID_TOKEN='YOUR_CURRENT_FIREBASE_ID_TOKEN'

LEGACY_JWT="$(curl -fsS -X POST "$OLD_SERVER/api/auth/firebase" \
  -H 'Content-Type: application/json' \
  --data "$(jq -n --arg idToken "$FIREBASE_ID_TOKEN" '{idToken:$idToken}')" \
  | jq -er '.token')"

curl -fsS "$OLD_SERVER/api/vault" \
  -H "Authorization: Bearer $LEGACY_JWT" \
  -o legacy-vault-export.json

unset LEGACY_JWT FIREBASE_ID_TOKEN
```

The old `/api/auth/firebase` response returned the server-issued legacy JWT in `token`; it was not the current Firebase ID token. The old `/api/vault` endpoint returned only rows belonging to that legacy authenticated user.

If the old server/database has already been removed, the current Firestore service cannot recover those SQL rows. Restore the old PostgreSQL backup into an isolated copy of the old backend or have the database owner produce the same JSON response/export first. Do not invent an export by changing the `iv` marker.

## Recognized legacy record schema

The importer accepts only a JSON array of objects containing:

- `id`: old PostgreSQL UUID (`8-4-4-4-12`) or an existing 32-hex ID.
- `kind`: one of `CREDENTIAL`, `CRYPTO`, `PAYMENT`, `IDENTITY`, or `NOTE`.
- `title`: non-empty title up to 160 characters.
- `encryptedPayload`: a JSON string with the old detail fields.
- `iv`: exactly `v1-kmp`, the old non-cryptographic marker.
- `favorite`: optional Boolean.

The importer parses the `encryptedPayload` JSON fields: `subtitle`, `username`, `secret`, `seedPhrase`, `network`, `otpSecret`, `holder`, `bankOrIssuer`, `accountOrCardNumber`, `securityCode`, `expiry`, `docNumber`, `url`, and `note`.

Unknown `iv` values, malformed JSON, invalid IDs, unsupported kinds, malformed scalar values and files above the size/record limit fail closed. The importer does not try to decrypt unknown payloads or treat unknown formats as the old plaintext schema.

## How the current app migrates it

1. Sign in to the intended new Google/Firebase account and unlock that account's current vault key.
2. Open **Backup criptografado** and select **Migrate legacy JSON export**.
3. Review the parsed count and existing IDs. The legacy file does not contain a Firebase UID, so the app requires an explicit confirmation that this export belongs to the same person/account currently signed in.
4. The importer converts the legacy fields in memory on the device. It preserves the old UUID as a normalized 32-hex entry ID, skips IDs already in Firestore and never overwrites an existing record.
5. Each new entry goes through the normal AES-256-GCM write path. The API receives only the encrypted envelope, key fingerprint and generic outer metadata; the JSON file and plaintext `encryptedPayload` are never uploaded.
6. If the server reports a partial failure, reopen the same export to retry. IDs already written are skipped, so the migration can resume without creating duplicates.

The source JSON is plaintext until migration finishes. Keep it private, do not upload it to cloud drives or issue trackers, and remove temporary copies after verifying the new vault. The importer only reports a successful migration after the backend confirms the corresponding encrypted writes.

## Security boundary and recovery

The legacy importer does not recover the old database password, old JWT or a lost vault key. It only converts a recognized JSON export. The new backup format is separate: `.kripta` backups use AES-256-GCM with the current random vault key and require a trusted device to recover that key.

Native device biometric prompts, production Firebase/App Check registration and real-device smoke tests remain deployment validation gates.