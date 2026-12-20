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

## Current integration status

The codec and its common tests are implemented in appfront PR #14. The codec has no
filesystem API of its own: the presentation/platform layer is responsible for saving the
returned UTF-8 envelope locally and selecting/pasting a backup for restore. The end-user
file export/import flow and safe duplicate/merge preview remain tracked in appfront Issue
#10. CSV remains a separate plaintext format and must be explicitly confirmed before use.
