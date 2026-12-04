# SecVault security design

This document describes what SecVault protects, how, and where its limits are. It is written for users who want
to understand the design and for an independent reviewer. **SecVault has not had an independent security audit
yet.** The sections below are meant to make one quick to start.

## Reporting a vulnerability

Please report security problems privately through GitHub's *Report a vulnerability* button on this repository
(Security → Advisories), not in a public issue.

## Assets and threat model

Protected: the contents of the vault (logins, cards, notes, custom fields, attachments, passkeys, SSH keys, history)
and the master password.

| Threat | In scope? | How it is handled |
| --- | --- | --- |
| Someone copies the vault file (stolen disk, backup, cloud sync) | Yes | Every secret field is encrypted with a key derived from the master password (and key file / YubiKey). |
| Offline guessing of the master password | Yes | Argon2id, memory-hard, per-user random salt. |
| Someone uses the unlocked PC while you're away | Partly | Auto-lock after idle time, on OS session lock (Windows), and on demand; clipboard is cleared after 30 s. |
| Malware running as your user, keyloggers, memory scrapers | **No** | No password manager can defend against code running in your session. |
| Tampered updates | Yes (Windows) | The updater verifies a signed `update.json` and the SHA-256 of the release zip. |

## Cryptography

| Purpose | Algorithm | Notes |
| --- | --- | --- |
| Key derivation | Argon2id (BouncyCastle), 64 MiB, 3 passes, 4 lanes, 32-byte random salt per user | Same defaults as KeePassXC. Older PBKDF2 vaults are re-keyed to Argon2id on first unlock. |
| Field and attachment encryption | AES-256-GCM, random 96-bit IV per value | Each value is stored as IV followed by ciphertext and tag. |
| Master password check | A stored key-check value encrypted with the derived key | A wrong password fails GCM authentication; the password itself is never stored. |
| Key file (optional) | SHA-256(file) used as Argon2id's secret input | Any file works. |
| YubiKey (optional) | HMAC-SHA1 challenge-response (slot 1 or 2) | A random 32-byte challenge is stored per vault. The 20-byte response is mixed into Argon2id's secret input: SHA-256(SHA-256(key file) ‖ response), or SHA-256(response) without a key file. |
| Google Drive backup | Excel (OOXML) agile encryption, AES-256, password = master password | Uploaded with the `drive.file` scope only. |
| KDBX export | KDBX 4, Argon2id (64 MiB, 4 iterations, 2 lanes), AES-256 | Uses the export password and key file you choose. |
| Update signing | Signature over `update.json`, verified by the updater | See README, *Releasing*. |

Changing the master password, key file or YubiKey re-encrypts every field and attachment under the new key, in one
database transaction.

## What is and isn't encrypted in the database

Encrypted: all user-entered content, including entry names, usernames, emails, passwords, websites, categories,
notes, TOTP secrets, custom fields (which include passkey private keys), groups, tags, entry icons, SSH agent
settings, history, card fields, note titles and bodies, attachment names and contents.

Not encrypted: the account username and email, row identifiers, timestamps, favorite/deleted flags, attachment
sizes, KDF parameters and salts, and the YubiKey slot and challenge. Someone with the file can see how many entries
exist and when they changed, but not what they are.

## Sign-in

Before unlocking, SecVault checks your operating system account password: `LogonUser` on Windows, PAM on macOS
(`chkpasswd` service) and Linux. This is an access gate, not part of the encryption: the vault key depends only on
the master password, key file and YubiKey. On macOS and Linux only the account SecVault runs as can be checked.

## Features with their own trust boundaries

- **SSH agent**: when an SSH key attachment is added to the system agent (Windows OpenSSH agent named pipe or
  `SSH_AUTH_SOCK`), the agent holds the decrypted private key until it is removed. SecVault removes keys it added
  when the vault locks or the app exits (if *remove on lock* is set), and can set a lifetime and require
  confirmation. Encrypted OpenSSH keys are decrypted in SecVault with bcrypt-pbkdf (implemented in
  `core/ssh/BcryptPbkdf.kt`, tested against the reference vector).
- **YubiKey**: challenge-response goes through Yubico's `ykman` command line. The response passes through that
  process's output.
- **Passkeys**: stored in KeePassXC's attributes (`KPEX_PASSKEY_*`), with the private key as a protected field.
  Signing in to websites needs a browser extension, which isn't available yet.
- **Auto-Type** (Windows): types into the focused window after matching its title. A window whose title imitates a
  site could receive a login; check the picker when it appears.
- **Have I Been Pwned check** (optional): sends only the first 5 hex characters of each password's SHA-1 hash.

## Known limitations

- The JVM can't reliably wipe memory. Decrypted values are held as Kotlin `String`s while displayed and may stay in
  the heap until garbage collected. The derived key is cleared when the vault locks.
- Entry metadata (counts, timestamps, sizes) isn't hidden; see above.
- macOS and Linux builds don't detect the OS screen lock, so the vault locks only on idle time or manually there.
  Auto-Type is Windows-only.
- In-app updates are Windows-only. macOS and Linux packages aren't code-signed or notarised yet.

## For an auditor

Suggested starting points:

- `SecVault/src/main/kotlin/core/security/MasterPasswordManager.kt`: KDF, AES-GCM, key check, secret input.
- `core/security/AuthenticationManager.kt` and `EncryptionMigrationService.kt`: unlock, re-keying, format upgrades.
- `core/AppState.kt`: key lifetime, lock listeners, auto-lock.
- `core/ssh/`: OpenSSH key parsing, bcrypt-pbkdf, agent protocol.
- `core/service/KdbxService.kt`, `ExcelExportService.kt`, `ExcelImportService.kt`, `CsvInterop.kt`: import/export.
- `SecVaultUpdater/`: update download, signature and hash checks.
- Tests: `SecVault/src/test/kotlin` (run `./gradlew test`).
