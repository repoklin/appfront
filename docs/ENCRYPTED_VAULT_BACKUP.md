# Encrypted vault backup format

The client-side backup codec emits a UTF-8 JSON envelope intended to be saved locally with
the `.kripta` extension. The envelope is not a plaintext export: all vault records are
serialized in memory and encrypted before the JSON document is returned.

## Envelope

Version 1 contains:

- `format`: `kripta-encrypted-vault-backup`
- `formatVersion`: `1`
- `firebaseUid`: account binding
- `backupId`: a random 128-bit identifier
- `algorithm`: `AES-256-GCM`
- `schemaVersion`: the vault payload schema version
- `keyFingerprint`: the UID-bound SHA-256 fingerprint of the random vault key
- `nonce`: standard Base64 encoded 96-bit GCM nonce
- `ciphertext`: standard Base64 encoded encrypted payload, including the GCM tag

Entry fields such as titles, usernames, passwords, recovery phrases, payment data and notes
are all inside the encrypted payload. They are not copied into envelope metadata.

## Encryption and binding

The codec uses the existing randomly generated 256-bit vault key. AES-GCM associated data
binds the ciphertext to the Firebase UID, current schema version and backup ID. The restore
path checks the format version, algorithm, schema, UID and key fingerprint before
authenticating/decrypting the ciphertext. Tampered ciphertext fails the GCM authentication
check and is never returned as records.

The backup codec does not contact the backend. The backend never receives the backup
contents, a plaintext recovery key or a backup wrapping secret.

## Recovery policy

A backup can be restored only while the same vault key remains available. The supported
recovery path is to recover that key from an already trusted device using the device-pairing
flow, then restore the encrypted backup for the same Firebase account.

There is no server-side escrow or password-based recovery key. If all trusted devices and
the vault key are permanently lost, the existing ciphertext cannot be decrypted. The app
must never generate a replacement key and imply that it restores the old records.

## Local file workflow

The frontend presents a dedicated **Encrypted vault backup** action. It uses the platform
document saver on Android, iOS and JVM desktop, and a browser download on JavaScript and
Wasm. Restore uses the native document picker/browser file picker and accepts only `.kripta`
files up to 50 MB.

Before export, the client fetches every bounded page from the authenticated backend until
the server returns no continuation cursor. It validates that the Firebase account and the
in-memory vault-key instance remain unchanged throughout the operation, de-duplicates
entries by stable ID, then encrypts the complete snapshot locally. The file is not uploaded
to srvback or Firestore.

Restore authenticates and decrypts the file before showing a preview. The preview counts
new records and records that already exist. Import preserves original stable entry IDs,
skips IDs already present, and collapses repeated IDs inside the backup. It never overwrites
an existing entry. Restoring the same file a second time is therefore idempotent. Partial
server writes are reported with their saved count; users are warned not to replay a partial
batch without reviewing the result.

## Recovery policy

A backup can be restored only while the same vault key remains available. The supported
recovery path is to recover that key from an already trusted device using the device-pairing
flow, then restore the encrypted backup for the same Firebase account.

There is no server-side escrow or password-based recovery key. If all trusted devices and
the vault key are permanently lost, the existing ciphertext cannot be decrypted. The app
must never generate a replacement key and imply that it restores the old records.

CSV remains a separate plaintext format and requires an explicit warning/confirmation
before copying sensitive records.

## Integration status

The versioned codec and common crypto tests were merged in appfront PR #14. The local
document workflow, full-page snapshot, restore preview and idempotent duplicate policy are
implemented in the current backup UI PR. Real-device document picker/saver smoke tests and
the end-to-end production Firebase/App Check setup remain deployment validation gates.
