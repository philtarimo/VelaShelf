# VelaShelf

A calm, minimal home screen for Android TV and Google TV: your apps, what you're watching, and
nothing shouting for attention.

## Install on a TV

1. On the TV, allow your downloader or file manager app to install apps (Settings › Apps ›
   Security & restrictions › Unknown sources, or *Install unknown apps*, depending on the TV).
2. Open the [latest release](../../releases/latest) on the TV (the *Downloader* app works well) and
   download the APK for the TV's processor:

   | File | For |
   |---|---|
   | `VelaShelf-…-arm64-v8a.apk` | TVs running 64-bit Android, including newer ones that run *only* 64-bit apps |
   | `VelaShelf-…-armeabi-v7a.apk` | TVs running 32-bit Android: most budget sticks and older boxes |
   | `VelaShelf-…-x86_64.apk` / `…-x86.apk` | Intel-based boxes and the Android emulator |

   **If unsure,** try `arm64-v8a` first. If Android says the app isn't compatible, use
   `armeabi-v7a` instead; one of the two works on every ARM TV.

3. Open VelaShelf. Setup walks through your name, favorite apps, weather, making VelaShelf the home
   screen, and Device Access (which needs USB or network debugging on, in Developer options).

After that, VelaShelf updates itself: **Settings › System › Software Update** checks once a day and
picks the right file for the TV.

## Build

Open the project in Android Studio, or:

```
./gradlew :app:assembleDebug
```

Optional settings go in `local.properties` (never committed):

| Key | What it does |
|---|---|
| `tmdbProxy.url`, `tmdbProxy.appKey` | The TMDB proxy in `server/tmdb-proxy`; the TMDB features ("Popular on …", title search, New Episode tags) need it |
| `update.repo` | The GitHub repository Software Update reads (`owner/name`); blank turns it off |
| `release.storeFile`, `release.storePassword`, `release.keyAlias`, `release.keyPassword` | The release signing key |

Builds make one APK per processor type, in `app/build/outputs/apk/<type>/`.

Debug and release builds are signed with different keys, so neither installs over the other: on a
test TV, stay with one kind of build. Switching means uninstalling first, which clears that TV's
setup (save it in Settings › Save & Restore, then restore it afterwards).

## Releasing

Releases are built, signed and published by GitHub Actions (`.github/workflows/release.yml`):

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts` and commit.
2. Tag and push, with a line or two for viewers; Software Update shows it on the TV as plain text:
   `git tag -a v1.4 -m "Faster start-up and a simpler weather page" && git push origin main v1.4`
   (A tag without a message gets up to 20 commit titles since the last release instead.)

The workflow runs the unit tests, builds the release APKs, signs them and attaches them to a new
GitHub release, which every TV then offers as an update. It refuses a tag that doesn't match
`versionName`.

### The signing key

Android only installs an update that is signed with the same key as the VelaShelf already on the TV.
**If the key is lost, no TV can be updated again**; each would have to uninstall VelaShelf (losing its
setup unless saved first in Save & Restore) and install it fresh.

- Keep the `.jks` file and its password backed up somewhere safe, outside this repository.
- GitHub needs it as repository secrets (Settings › Secrets and variables › Actions):
  `VELASHELF_KEYSTORE_BASE64` (the `.jks`, base64-encoded), `VELASHELF_STORE_PASSWORD`,
  `VELASHELF_KEY_ALIAS`, `VELASHELF_KEY_PASSWORD`, plus optionally `TMDB_PROXY_URL` and
  `TMDB_PROXY_APP_KEY`.
- Software Update needs the repository (or the one named in `update.repo`) to be public, so TVs can
  read its releases without a password.
