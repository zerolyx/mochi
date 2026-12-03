# Security Model & Policy

## Local-First Architecture

Mochi is designed as a strictly offline, local-first personal finance application:

- **Zero Network Permissions**: `AndroidManifest.xml` declares no `INTERNET` permission. Ledger data cannot leave your device over the network from within the app.
- **No Cloud Backup Bypass**: `android:allowBackup="false"` is enforced in the manifest to prevent unencrypted OS cloud backup extraction.

## Storage & Encryption Boundaries

- **Primary Database (`mochi_local.db`)**: Stored in Android's private app sandbox, protected at rest by Android File-Based Encryption (FBE) when your device lock screen is enabled.
- **Automatic Local Backups**: Periodic local backups created by `LocalBackupWorker` inside `filesDir/backups/` are encrypted by default with AES-GCM using a device-bound key protected by `AndroidKeyStore`. Because this key is bound to the current device installation, use **manual password-encrypted export** when migrating to another device or reinstalling the app.
- **Manual & External Backups**: Manual backups support user-supplied passphrases derived via `PBKDF2WithHmacSHA256` (120,000 iterations) + `AES/GCM/NoPadding`. Exporting without a passphrase produces plaintext JSON and displays an explicit warning.
- **App Lock PIN**: Stored as a per-PIN salted `PBKDF2WithHmacSHA256` digest (120,000 iterations). Minimum PIN length is 6 digits for new setups, with persistent exponential backoff lockout on repeated failed attempts.

## Reporting a Vulnerability

Please open a private security advisory on the repository host rather than disclosing exploits in public issues. Include reproduction steps, affected versions, and potential impact.
