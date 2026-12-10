# SecVault

A desktop password vault for Windows, macOS and Linux, built with Kotlin and Compose for Desktop, plus a small .NET
updater for Windows. See [SECURITY.md](SECURITY.md) for the security design and threat model.

## Repository layout

| Folder | What it is |
| --- | --- |
| `SecVault/` | The desktop app (Kotlin, Compose for Desktop, Exposed + SQLite, Koin, Voyager). |
| `SecVaultUpdater/` | Avalonia (.NET 9) updater that downloads and installs new releases. |
| `update.json` | Version info for updaters older than 0.6.1; newer ones read it from the latest release. |
| `.github/workflows/build.yml` | Builds and tests on Windows, macOS and Linux; releases automatically when the version is bumped. |

App code (`SecVault/src/main/kotlin`) follows MVVM:

- `core/` — config, security, Google Drive backup, Excel import/export
- `repository/` — Exposed tables, entities and repositories
- `viewmodel/` — screen models
- `ui/` — Compose screens, components and theme
- `di/AppModule.kt` — Koin modules

Database migrations live in `SecVault/src/main/resources/db/migration` and run with Flyway at startup.

## Security model

- **Sign-in** uses your operating system account. On Windows (`LogonUser`): `user`, `DOMAIN\user` or
  `user@domain`, with the account password (Windows Hello PINs can't be verified this way). On macOS and Linux
  (PAM): the account you're signed in with. Nothing is remembered between launches. The username is filled in (the
  vault's account, or the account you're signed in with). An account with no OS password signs in with the password
  left empty; only the signed-in account can, and once a password is set it's asked for again.
- **Vault encryption**: every stored field of passwords, credit cards and notes is encrypted with AES-256-GCM
  (names, usernames, emails, websites, categories, card numbers, CVCs, PINs, expiry dates, card notes, note titles and
  bodies, plus login notes, expiry dates, custom fields and history). The key is derived from your master password
  with Argon2id (64 MiB, 3 passes, 4 lanes, as in KeePassXC) and a random per-user salt, and a stored key check
  verifies the master password. Older vaults (PBKDF2 or earlier formats) are upgraded automatically the first time
  the master password is entered.
- **Key file** (optional): a second factor. Unlocking then needs both the master password and the file, which is mixed
  into Argon2id as its secret input. Any file works; Settings can create a random one. Keep a backup of it.
- **YubiKey** (optional): HMAC-SHA1 challenge-response, as in KeePassXC. The response is mixed into Argon2id's secret
  input, so the vault can't be opened without the key. Needs [YubiKey Manager](https://www.yubico.com/support/download/yubikey-manager/)
  (`ykman`) and a slot programmed with `ykman otp chalresp --generate --touch 2`. Program a second YubiKey with the
  same secret as a backup.
- **Auto-lock**: the key is wiped from memory after an idle time you choose (1 minute to 1 hour, or never), when
  Windows locks, sleeps or hibernates, or with the lock button. Open editors close when the vault locks. Copied values
  are cleared from the clipboard after 30 seconds.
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
  `{TOTP}`, `{NOTES}` or a custom field as `{S:Field name}`. The keyboard button on a login types it into the window
  you were using before SecVault.
- **Notes, expiry dates and custom fields** on logins. Custom fields can be hidden like passwords (security answers,
  PINs, account numbers).
- **History**: each edit keeps the previous version of the login (last 10). Restore any of them from the details pane.
- **Password health**: weak, reused, old and expired passwords, plus an optional Have I Been Pwned breach check that
  sends only the first 5 characters of each password's SHA-1 hash.
- **Import/export**: CSV from KeePassXC, Bitwarden, Chrome, Edge or Firefox; CSV export in KeePassXC's layout
  (unencrypted, so delete it after importing); Excel export protected with the master password.
- **Groups, tags and icons**: nested groups (`Work/Servers`) in the sidebar, tags as filter chips, and an icon per
  login. They round-trip through KeePassXC files.
- **Attachments**: files up to 25 MB on a login, encrypted like every other field.
- **SSH agent**: attach an OpenSSH private key to a login and SecVault adds it to the system SSH agent when the vault
  unlocks and removes it when it locks (KeePassXC's KeeAgent behaviour). Ed25519, RSA and ECDSA keys, plain or
  passphrase-protected. On Windows, enable and start the *OpenSSH Authentication Agent* service
  (`Get-Service ssh-agent | Set-Service -StartupType Automatic; Start-Service ssh-agent` as administrator); on macOS
  and Linux the agent from `SSH_AUTH_SOCK` is used.
- **Passkeys**: stored in KeePassXC's format, so they move between the two through KDBX files, and shown in the
  details pane. Signing in to websites with them needs the browser extension, which isn't available yet.
- **KeePass files**: import and export KDBX 4 databases (password, key file or both), compatible with KeePassXC.
- **Multiple vaults**: create or open other vault files from the vault menu on the sign-in screen or in Settings;
  each has its own account and master password.
- **Password and passphrase generator**: random passwords, or 4–12 word passphrases from the EFF long word list
  with an entropy estimate.
- Master password, key file and YubiKey changes, encrypted Google Drive backup.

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
./gradlew releaseAppImage     # Windows: packaged app in build/compose/binaries/main/app/SecVault
./gradlew packageInstaller    # Windows: installer in build/installer (shortcuts start the updater)
./gradlew packageDmg          # macOS: DMG in build/compose/binaries/main/dmg
./gradlew packageDeb          # Linux: DEB in build/compose/binaries/main/deb
```

Packaged macOS and Linux apps keep their database in `~/Library/Application Support/SecVault` or
`~/.local/share/SecVault`, because the installed app's folder isn't writable. Auto-Type and locking with the OS
screen lock are Windows-only, and in-app updates are Windows-only: macOS and Linux users install new versions
from the release page.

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
with no release yet, it runs the tests, builds `SecVault.zip` and the installer `SecVault-Setup.exe`, signs
`update.json`, then creates the tag and a GitHub release with those files. New users run `SecVault-Setup.exe`
(jpackage, built by `packageInstaller`): a per-user install in `%LOCALAPPDATA%\SecVault`, no admin rights, so the
vault database next to `SecVault.exe` and the updater can write there. Its desktop and Start menu shortcuts start
`SecVaultUpdater.exe`, which installs any newer release from `SecVault.zip` and then starts SecVault (jpackage can
only make shortcuts to the app itself, so `packageInstaller` adds them through a `main.wxs` built from the JDK's own
template). The sign-in screen also offers new releases when SecVault was started directly. The updater reads `update.json` from the latest release, so installed copies start updating
as soon as the release is published. CI never pushes to `master`. Pushes that don't change the version only build
and test.

`update.json` in the repository is only read by updaters older than 0.6.1. After each release, the
`publish-update-json` job commits the release's signed `update.json` there ("Update update.json for 1.2.3 [skip ci]"),
so it's never edited by hand. Pull before your next change.

**One-time setup for that push.** `master` only accepts pull requests; CI pushes with a deploy key that the ruleset
lets through:

1. Create a key pair: `ssh-keygen -t ed25519 -C "secvault-ci" -f secvault-ci`, and press Enter twice when asked for
   a passphrase (CI can't use a key that has one).
2. *Settings → Deploy keys → Add deploy key*: paste `secvault-ci.pub`, tick **Allow write access**.
3. *Settings → Secrets and variables → Actions → New repository secret*: name `DEPLOY_KEY`, value the contents of
   `secvault-ci` (the private key). Then delete both files.
4. *Settings → Rules → Rulesets →* the ruleset on `master` *→ Bypass list → Add bypass → Deploy keys*, set to
   **Always allow**, and save.

Only deploy keys with write access can bypass, so keep this the only one.

**Code signing (optional).** Updates don't depend on it: the updater checks the ECDSA signature on `update.json` and
the zip's SHA-256. Authenticode only changes what Windows shows on download and first run: unsigned, SmartScreen says
"Windows protected your PC" (More info → Run anyway). CI signs `SecVault.exe`, the updater and `SecVault-Setup.exe`
in one of two ways (SignPath wins if both are set up; with neither, releases are unsigned):

- **SignPath Foundation** (free for open-source projects; release builds only). Apply at signpath.org with this
  repository. Once accepted, in the SignPath project: add `.signpath/artifact-configuration.xml` as the artifact
  configuration, and link a signing policy to the GitHub trusted build system. Then in GitHub (*Settings → Secrets
  and variables → Actions*):
  - secret `SIGNPATH_API_TOKEN`: an API token of a SignPath user allowed to submit to the policy;
  - variable `SIGNPATH_ORGANIZATION_ID`;
  - optional variables `SIGNPATH_PROJECT_SLUG` (default `SecVault`), `SIGNPATH_SIGNING_POLICY_SLUG` (default
    `release-signing`) and `SIGNPATH_ARTIFACT_CONFIGURATION_SLUG` (default `initial`) if your slugs differ.

  If the policy needs manual approval, approve the request in SignPath while the release run waits (up to an hour).
- **Your own certificate** (bought from a CA, as a `.pfx`): set the `WINDOWS_CERT_PFX_BASE64` (the `.pfx` as
  base64) and `WINDOWS_CERT_PASSWORD` secrets. A self-signed certificate doesn't help on other people's PCs.

The files inside the installer are packed before signing, so only the installer itself and the files in
`SecVault.zip` carry signatures.

**One-time setup:** CI signs `update.json` with the key in the `UPDATE_SIGNING_KEY` repository secret:

```powershell
Get-Content "$env:USERPROFILE\.secvault-release\update-signing-key.pem" -Raw | gh secret set UPDATE_SIGNING_KEY
```

Anyone with this key can push an update to every install, so keep it only in that secret and an offline backup.
Losing it means shipping a new updater with a new public key. If the secret is missing, a release run fails before
publishing anything. `scripts/sign-update.ps1` is still there for re-signing `update.json` by hand.

Versions before 0.6.0 opened `secvault.db` from the working directory. On first start, 0.6.0 copies it next to
`SecVault.exe` if there's no database there yet, and leaves the original as a backup.

The packaged app carries the updater in `app/resources/SecVaultUpdater.exe` (an installed updater can't overwrite its
own running `.exe`, and the installer needs it too). On start, SecVault copies it next to `SecVault.exe` when that
copy is missing or different, and writes `app.json`, which the updater reads the installed version from. Releases up
to 0.7.5 shipped it as `SecVaultUpdater.new.exe`, which is still moved into place if present.

## Credits

The passphrase generator uses the [EFF long word list](https://www.eff.org/dice) by the Electronic Frontier
Foundation, licensed under [CC BY 3.0 US](https://creativecommons.org/licenses/by/3.0/us/). KDBX support uses
[kotpass](https://github.com/keemobile/kotpass) (MIT) and macOS/Linux sign-in uses
[libpam4j](https://github.com/kohsuke/libpam4j) (MIT).

## License

MIT. See [LICENSE](LICENSE).
