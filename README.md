# Paperkeep

[![CI](https://github.com/asliutkarsh/Paperkeep/actions/workflows/ci.yml/badge.svg)](https://github.com/asliutkarsh/Paperkeep/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/asliutkarsh/Paperkeep)](https://github.com/asliutkarsh/Paperkeep/releases/latest)
[![Licence](https://img.shields.io/github/license/asliutkarsh/Paperkeep)](LICENSE)

An Android app that keeps your ID documents, bank cards, insurance papers and warranties in one encrypted place on your
phone, and reminds you before anything expires.

![The home screen, a passport, one of its scans, and the types to choose from](docs/app.png)

Many people keep photos of these in the gallery or in a chat app, to have them at hand at a hospital desk, a bank or an
airport. There, other apps can see them too. Paperkeep makes three promises instead:

1. **Nothing leaves your phone unless you send it.** The app does not ask for the internet permission, so Android itself
   stops it from going online. There is no account, no server, no advertising, and nobody counts what you do.
2. **Everything is encrypted**, with a key that only your password or your fingerprint can unlock.
3. **You can always get your data out**: as an encrypted backup in [a published format](docs/backup-format.md), or as
   ordinary files.

It is not a password manager. For logins, use one of those, such as [KeePassDX](https://www.keepassdx.com).

## What it does

- **Scan** with the camera. The edges are found and cropped, and several pages become one PDF. Photos and PDFs that you
  have already come in as well, and then the app reminds you that the original is still out there.
- **Find** things again with one search over titles, fields, tags and notes, or by type and person. Favourites are on the
  home screen.
- **Use** them: a tap copies a field for 30 seconds. Card and document numbers stay hidden until you tap them. A scan
  fills the screen when somebody at a counter wants to see it, and you can share one as a file.
- **Know in time** what expires, 30, 7 and 1 days before, or whenever you like. A notification says "1 document expires in
  7 days", and not which one, unless you want it to.
- **Lock by itself** when you leave the app or do nothing for a while. Screenshots and the list of recent apps show nothing.

| Type | What goes in | Reminds you |
|---|---|---|
| Identity document | Kind, number, name as printed, dates, authority | Before it expires |
| Payment card | Bank, number, network, name, expiry, helpline | Before it expires |
| Bank account | Bank, holder, account number, branch code | |
| Insurance policy | Insurer, number, kind, people, premium, helpline | Before the renewal |
| Vehicle | Registration, insurance, emission test | Before each date |
| Warranty or receipt | Product, serial number, seller, price, length | Before the warranty ends |
| Secure note | Anything | |
| Something else | Fields of your own | If one of them is a date |

All of them can have a person, tags, notes, scans, and more fields of your own.

## Install

Download the APK from the [latest release](https://github.com/asliutkarsh/Paperkeep/releases/latest) and open it on your phone.
It needs Android 8 or later. New versions install over the old one and keep your vault.

Paperkeep is not on Google Play, so Android asks a few questions the first time:

- **Allow from this source**: lets your browser or file manager install apps.
- **App scan recommended**: Play Protect has not seen this version yet. Choose **Scan app**, and install it after the scan.

[`SECURITY.md`](SECURITY.md) shows how to check that an APK really came from here.

## Before you rely on it

- **Nobody can reset the master password.** If you forget it, and your fingerprint does not work any more, the vault is
  lost. That is why the app asks for the password every 14 days, even if you use your fingerprint.
- **Make backups.** If the phone is lost, only a backup brings your documents back. A banner reminds you when the last one
  is more than 30 days old. A backup is one encrypted file, which you save wherever you like: on a USB stick, on a
  computer, or in a cloud drive.
- **It has not been audited.** The encryption comes from established libraries, and [`SECURITY.md`](SECURITY.md) says how
  they are put together, and what they cannot protect you from. Nobody independent has checked that so far.

To open a backup without the app, on any computer:

```
pip install argon2-cffi cryptography
python3 tools/open_backup.py paperkeep-2026-12-25.vault
```

## What it asks your phone for

| Permission | Why |
|---|---|
| Notifications | To remind you. It asks once there is something to remind you of |
| Fingerprint and face | To unlock. The app only learns whether Android has recognised you |
| Start with the phone, and keep it awake for a moment | To remind you on the right day, also after a restart |

Nothing else: no internet, no camera, no access to your files. A library could add a permission without anybody noticing,
so every build compares them with [a fixed list](app/build.gradle.kts), and fails if there is another one.

### The scanner

The scanner is a part of Google Play services, and not of this app. It works on the phone, but Play services are not open
source, and they can go online. So for that one step you trust Google. If you do not want that, or if your phone has no
Play services, take a photo with your camera app and bring it in with **Photos**.

## Build

You need Android Studio, or JDK 21 and the Android SDK (platform 37.2).

```
./gradlew :app:installDebug     # build and install on a connected phone
./gradlew test                  # all tests that need no phone
```

This makes "Paperkeep debug", an app of its own for trying things out. A debugger can get at everything in it, so keep your
real documents out of there. For those, make [a release with a key of your own](CONTRIBUTING.md#make-a-release).

[`CONTRIBUTING.md`](CONTRIBUTING.md) has the rest: the other tests, branches, releases and the signing key.

## How it works

One random key encrypts everything. Your password and your fingerprint are two ways to get at that key.

```mermaid
flowchart LR
    password[Master password] -- Argon2id --> vault[Vault key]
    fingerprint[Fingerprint] -- Android Keystore --> vault
    vault -- SQLCipher --> database[(Fields, and the keys of the scans)]
    database -- Tink --> scans[Scans]
```

- `core` is plain Kotlin with no Android in it: the types of items, dates and reminders, the encryption of keys and files,
  and the backup format.
- `app` is the Android side: the screens in Compose, Room on SQLCipher for the fields, the Android Keystore for the
  fingerprint, and WorkManager for the reminders.

## Licence

[Apache License 2.0](LICENSE). The libraries in it have their own, which you find in the app under **Settings > About**.
All of them are open source, except for the few that connect the app to the scanner of Google Play services. Icons by
[Material Symbols](https://github.com/google/material-design-icons), under the Apache License 2.0.
