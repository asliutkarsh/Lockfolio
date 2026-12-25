# Contributing

Bug reports, ideas and code are all welcome, and so is anybody who looks for mistakes in the encryption. Report those
[privately](SECURITY.md).

## Change the code

You need Android Studio, or JDK 21 and the Android SDK (platform 37.2).

```
./gradlew test                          # everything that needs no phone
./gradlew :app:lintDebug
./gradlew :app:installDebug             # build and install on a connected phone
./gradlew :app:connectedDebugAndroidTest    # SQLCipher, Argon2 and the Keystore, on a phone or an emulator
```

The debug version is an app of its own, "Paperkeep debug", and so it leaves your real vault alone. Do not put real documents
into it: a debugger can get at everything, and the last command deletes the app from the phone when it is done.

The tests of the screens leave a picture of each one in `app/build/screens`. They use the papers of an invented family. Please
never put real documents into a test, a picture or an issue.

`core` has everything that does not need Android. A new type of item belongs there, and the app shows whatever a template says.

`tools/smoke_test.py` uses a finished APK the way its owner would. It finds out whether the build has left out something
that is needed after all. It needs `adb`, and a phone or an emulator that does not have the app yet:

```
python3 tools/smoke_test.py app/build/outputs/apk/release/app-release.apk
```

### What must stay true

- **The app cannot go online.** `allowedPermissions` in [`app/build.gradle.kts`](app/build.gradle.kts) is the whole list of what
  it may ask for. If the build fails there after an update, find out which library it was, and remove the permission in the
  manifest.
- **Encryption comes from libraries or from Android**, and never from us.
- **Nothing secret gets out of the vault by accident**: not into a log, a saved state, a temporary file or a notification.
- **Every version opens the vaults and backups of all earlier ones.** A change of the database needs a migration and a test for
  it. [The backup format](docs/backup-format.md) says when its version has to change, and `tools/open_backup.py` has to
  learn the new one too.

### Branches

- `main` always works and can be released at any time. Changes get there through a pull request, never directly.
- Branch off `main`, and name the branch after what it does: `feature/widget`, `fix/empty-list`, `docs/backup`.
- Keep a pull request to one subject. It is squashed into one commit, so its title becomes the history: write it as an
  instruction, such as "Show an empty list as empty".
- If users will notice the change, add a line under **Unreleased** in [`CHANGELOG.md`](CHANGELOG.md).

[`.github/rulesets`](.github/rulesets) has these rules as files, for **Settings > Rules > Rulesets > Import a ruleset**.

### Versions

Versions are `major.minor.patch`:

- **patch** fixes something,
- **minor** adds something,
- **major** changes something that people rely on, and the changelog says what they have to do.

## Make a release

1. In a pull request, raise `appVersion` in `app/build.gradle.kts` and give the changes in `CHANGELOG.md` a heading with
   the version and date. Merge it.
2. Under **Actions > Release**, press **Run workflow** on `main`. Pushing the tag `v1.2.3` does the same.

The workflow runs the tests, builds and signs the APK, checks that the signature is the one phones already know, tries that
very file on an emulator, and publishes it under **Releases** with the text from the changelog.

### Before the first one

`applicationId` in `app/build.gradle.kts` can never change after a release: phones would take it for another app, and the vault
would stay behind in the old one. So settle on the name first. Apart from there, it is in `app/src/main/res/values/strings.xml`,
in the names of the backup files, and in these documents.

Then make the signing key, once, and answer what it asks:

```
keytool -genkeypair -keystore paperkeep-release.p12 -storetype PKCS12 -alias paperkeep -keyalg RSA -keysize 4096 -validity 10000
```

Android only installs an update that is signed with the same key as the version before it. So never put the key into this
repository, and never lose it: without it, everyone would have to uninstall the app to get the next version, and their
vault would go with it. Keep a copy somewhere safe.

The workflow reads it from two repository secrets, under **Settings > Secrets and variables > Actions**:

| Secret | What it is |
|---|---|
| `SIGNING_KEY_BASE64` | The key file, as text: `base64 -w0 paperkeep-release.p12` |
| `SIGNING_PASSWORD` | Its password |

It also compares the certificate with its SHA-256 fingerprint in `.github/signing-certificate.sha256`, which this makes:

```
keytool -exportcert -keystore paperkeep-release.p12 -alias paperkeep | sha256sum | cut -d ' ' -f 1 > .github/signing-certificate.sha256
```

To sign on your own computer instead, create `keystore.properties` in the project folder. Git ignores it.

```
storeFile=/path/to/paperkeep-release.p12
storePassword=…
keyAlias=paperkeep
keyPassword=…
```

Then run `./gradlew :app:assembleRelease`. The APK is in `app/build/outputs/apk/release`.

If you publish your own version of Paperkeep, sign it with your own key, change `applicationId`, and put the fingerprint of
your certificate into that file.

## Licence

What you contribute is published under the [Apache License 2.0](LICENSE), like the rest of the project.
