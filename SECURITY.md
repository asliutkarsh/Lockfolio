# Security

Please report a security problem privately, under
[Security > Report a vulnerability](https://github.com/asliutkarsh/Lockfolio/security/advisories/new), and not in an
issue. Only the latest release gets fixes.

Nobody independent has audited Lockfolio so far. If you would like to look into it, this page is where to start.

## What it protects against

- **A lost or stolen phone**, even if somebody copies its storage.
- **Somebody who holds your unlocked phone.** The vault has a lock of its own.
- **Other apps and cloud backups** that would read your documents.

A way around any of these is a security problem, and so is a file that makes the app crash again and again, or a build
that could go online.

## What it cannot protect against

- **Malware with root access, or a malicious accessibility service**, while the vault is open.
- **Somebody who knows your master password**, or whose fingerprint your phone knew when you switched that on.
- **A forgotten master password.** There is no way back in, on purpose.
- **What happens outside of it.** A copy that you share or export is not encrypted. Your keyboard sees what you type. The
  scanner belongs to Google Play services, which are not open source and can go online, although Google says that it
  works on the phone only. What you copy is in the clipboard for 30 seconds, where the app that is open can read it.

## How it works

### Keys

1. A random 256-bit **vault key** is made on the phone. It never leaves it, and is never stored as it is.
2. **Argon2id** turns the master password and a random salt into a second key, which encrypts the vault key with
   AES-256-GCM. It starts at 64 MiB of memory and 3 passes, and is then adjusted until it takes about half a second on that
   phone. It never goes below 19 MiB and 2 passes, the least that OWASP recommends.
3. If you use your **fingerprint**, a key in the Android Keystore encrypts a second copy of the vault key. Android only lets
   the app use that key right after it has recognised you (Class 3 biometrics), and destroys it when somebody adds a
   fingerprint to the phone. Then the master password is needed again, as it is every 14 days.
4. Locking closes the database and overwrites the key in memory. That happens when you leave the app, when the screen goes
   off, or after some time without a touch. The scanner, the pickers for photos and files, the phone app and the settings of
   Android do not count as leaving if you open them from the app, for 10 minutes at most. Text that was on the screen can
   stay in the memory of the app until you open it again or Android ends it, and a little longer, because Kotlin has no way
   to overwrite it.

### Data

| What | Where | How |
|---|---|---|
| Fields, notes, tags, unfinished forms | A Room database | SQLCipher, opened with the vault key |
| Scans | One file each | Tink Streaming AEAD (AES256_GCM_HKDF_1MB), each with a random key that is in the database |
| Backups | Wherever you save them | The same, with a key from Argon2id. [The format](docs/backup-format.md) is published |

Outside the vault, and so readable for whoever gets at the storage of the app, are only: your settings, the day on which
you last typed the password, how often it was wrong, when the last backup was, how many scans there are and how large, and
for reminders a list of random ids with dates. If you let notifications say which document it is, its title is there as
well, encrypted with a key of the phone.

The scanner puts what it has just made into the app's own folder, unencrypted. From there it goes into the vault, and is
deleted. If the app is ended in between, that happens the next time you open it.

### The rest

- The app cannot go online. It does not have the permission, and every build fails if a library brings it along.
- Android leaves the app out of its backups, and out of the transfer to a new phone.
- After five wrong passwords there is a wait of 30 seconds, which doubles every time, up to an hour. Restarting the phone
  does not shorten it. Nothing is ever deleted because of wrong passwords.
- Screenshots, screen recordings and the list of recent apps show nothing. From Android 14 on, an app that uses the
  accessibility interface for something else than accessibility does not see what is on the screen either.
- Backups, exports and changing the password take the master password again, even when the vault is open.

## Where to look

| What | Where |
|---|---|
| Keys and password | [`core/.../vault`](core/src/main/kotlin/dev/lockfolio/core/vault), [`Vault.kt`](app/src/main/kotlin/dev/lockfolio/app/vault/Vault.kt) |
| Fingerprint | [`FingerprintKey.kt`](app/src/main/kotlin/dev/lockfolio/app/vault/FingerprintKey.kt) |
| Locking | [`AutoLock.kt`](app/src/main/kotlin/dev/lockfolio/app/vault/AutoLock.kt) |
| Backups | [`Backup.kt`](core/src/main/kotlin/dev/lockfolio/core/backup/Backup.kt), [`open_backup.py`](tools/open_backup.py) |
| Sharing | [`ShareProvider.kt`](app/src/main/kotlin/dev/lockfolio/app/share/ShareProvider.kt) |
| Permissions | [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml), [`build.gradle.kts`](app/build.gradle.kts) |

## Checking a download

Every release is built by [a workflow in this repository](.github/workflows/release.yml). To check that an APK came from
there:

```
gh attestation verify lockfolio-0.1.0.apk --repo asliutkarsh/Lockfolio
```
