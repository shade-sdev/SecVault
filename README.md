# SecVault

A Windows desktop password and credit card vault built with Kotlin and Compose for Desktop, plus a small .NET updater.

## Repository layout

| Folder | What it is |
| --- | --- |
| `SecVault/` | The desktop app (Kotlin, Compose for Desktop, Exposed + SQLite, Koin, Voyager). |
| `SecVaultUpdater/` | Avalonia (.NET 9) updater that downloads and installs new releases. |
| `update.json` | Version info for updaters older than 0.6.1; newer ones read it from the latest release. |
| `.github/workflows/build.yml` | Builds and tests on Windows; releases automatically when the version is bumped. |

App code (`SecVault/src/main/kotlin`) follows MVVM:

- `core/` — config, security, Google Drive backup, Excel import/export
- `repository/` — Exposed tables, entities and repositories
- `viewmodel/` — screen models
- `ui/` — Compose screens, components and theme
- `di/AppModule.kt` — Koin modules

Database migrations live in `SecVault/src/main/resources/db/migration` and run with Flyway at startup.

## Security model

- **Sign-in** uses your Windows account (`LogonUser`): `user`, `DOMAIN\user` or `user@domain`. Use the account
  password; Windows Hello PINs can't be verified this way. Nothing is remembered between launches.
- **Vault encryption**: every stored field of passwords, credit cards and notes is encrypted with AES-256-GCM
  (names, usernames, emails, websites, categories, card numbers, CVCs, PINs, expiry dates, card notes, note titles and
  bodies). The key is derived from your master password with PBKDF2-HMAC-SHA256 (600,000 iterations) and a random
  per-user salt, and a stored key check verifies the master password. Older vaults are upgraded automatically the
  first time the master password is entered.
- **Auto-lock**: the key is wiped from memory after 10 minutes without keyboard or mouse input, or with the lock
  button. Copied values are cleared from the clipboard after 30 seconds.
- **Backups** go to Google Drive through a service account using only the `drive.file` scope. The backup folder holds a
  single file, `SecVault_Backup.xlsx`, password-protected (AES-256) with your master password and shared only with
  the email you confirm in Settings. Each backup rewrites that file to match the vault (deleted entries drop out);
  if nothing changed, nothing is uploaded. Earlier states stay in the file's Drive version history.
  Settings → *Delete old backups* removes folders and dated copies left by older versions (it uses full Drive access
  for that one call only).
- **Updates**: the updater only installs a release if `update.json` is signed with the release key, the download is
  HTTPS, and the zip matches the signed SHA-256.

## Features

- **Logins, credit cards and notes**, every field encrypted; favorites, search, sort, trash with restore.
- **Two-factor codes (TOTP)**: store a login's setup key or `otpauth://` link and SecVault shows the live 6–8 digit
  code with a countdown (RFC 6238; SHA-1/256/512).
- **Auto-Type**: press **Ctrl+Alt+A** in any app or browser and SecVault types the matching login (matched by window
  title against the login's website or name). Several matches open a picker. Each login can have its own sequence,
  e.g. `{USERNAME}{TAB}{PASSWORD}{ENTER}` (default), `{USERNAME}{ENTER}{DELAY 1000}{PASSWORD}{ENTER}`, or include
  `{TOTP}`. The keyboard button on a login types it into the window you were using before SecVault.
- **Password health**: weak, reused and old passwords, plus an optional Have I Been Pwned breach check that sends
  only the first 5 characters of each password's SHA-1 hash.
- **Password generator**, master password change, encrypted Google Drive backup, Excel import/export.

## Keyboard shortcuts

| Keys | Action |
| --- | --- |
| Ctrl+F | Search the current list |
| ↑ / ↓ (in search) | Move through the list |
| Esc (in search) | Clear the search |
| Ctrl+N | New password, card or note |
| Ctrl+S | Save the open form |
| Esc (in a form) | Back (asks first if there are unsaved changes) |
| Ctrl+L | Lock the vault |
| F11 | Full screen on/off |
| Ctrl+Alt+A (anywhere) | Auto-Type the matching login into the focused app or website |
| Enter | Submit sign-in and unlock forms |

## Building

Requirements: JDK 17+, and the .NET 9 SDK for the updater.

```bash
cd SecVault
./gradlew run                 # run in development (uses application-dev.yaml)
./gradlew releaseAppImage     # packaged app in build/compose/binaries/main/app/SecVault
```

Build the updater first if you want it included in the packaged app:

```bash
cd SecVaultUpdater/SecVaultUpdater
dotnet publish -c Release
```

Logging defaults to `INFO`. Pass `-DLOG_LEVEL=DEBUG` for debug logs, which include every SQL statement.

## Testing

```bash
cd SecVault
./gradlew test
```

Tests use throwaway SQLite databases and a separate home folder (`build/test-home`).

## Releasing

Bump `applicationVersion` in `SecVault/gradle.properties` and push to `master`. That's all. When CI sees a version
with no release yet, it runs the tests, builds `SecVault.zip`, signs `update.json`, then creates the tag and a GitHub
release with both files. The updater reads `update.json` from the latest release, so installed copies start updating
as soon as the release is published. CI never pushes to `master`. Pushes that don't change the version only build
and test.

`update.json` in the repository is only read by updaters older than 0.6.1. It points them at 0.6.1, which brings
the new updater, and doesn't need changing again.

If the `WINDOWS_CERT_PFX_BASE64` and `WINDOWS_CERT_PASSWORD` secrets are set, the executables are also
Authenticode-signed.

**One-time setup:** CI signs `update.json` with the key in the `UPDATE_SIGNING_KEY` repository secret:

```powershell
Get-Content "$env:USERPROFILE\.secvault-release\update-signing-key.pem" -Raw | gh secret set UPDATE_SIGNING_KEY
```

Anyone with this key can push an update to every install, so keep it only in that secret and an offline backup.
Losing it means shipping a new updater with a new public key. If the secret is missing, a release run fails before
publishing anything. `scripts/sign-update.ps1` is still there for re-signing `update.json` by hand.

Versions before 0.6.0 opened `secvault.db` from the working directory. On first start, 0.6.0 copies it next to
`SecVault.exe` if there's no database there yet, and leaves the original as a backup.

The release ships the updater as `SecVaultUpdater.new.exe` (an installed updater can't overwrite its own running
`.exe`); SecVault moves it over `SecVaultUpdater.exe` the next time it starts.
