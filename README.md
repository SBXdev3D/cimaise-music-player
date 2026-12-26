# Cimaise

A fast, beautiful local music player for Android.

| Home | Albums | Player |
| --- | --- | --- |
| ![Home](docs/mockups/home.png) | ![Albums](docs/mockups/albums.png) | ![Player](docs/mockups/player.png) |

*Mock-ups.*

A *cimaise* is the rail that pictures hang from in a gallery. Here, the album covers are the pictures.

## What works today

- **Home:** favourite albums and bands, and listening time for the week; one tap shuffles everything, and "Rediscover" brings back albums left alone for three months
- **Albums:** every album on the phone, sorted by date added, title or band; small, medium or large covers or a compact list, by a button or by pinching
- **Bands:** every band, with its albums by year or title
- **Browse:** by genre, composer, year or folder. Years that Android does not see, such as those in ID3v2.4 tags, are read from the files
- **Player:** full screen, with a seek bar, shuffle, repeat and a sleep timer; tap the cover to see it alone, swipe down to close the player
- **Lyrics:** in the player, from the file or an LRC file with the same name beside it. When they have timings, they follow the music, and a tap on a line goes there
- **Search:** albums, bands and tracks as you type, without minding accents, capitals or punctuation
- **Playlist:** the tracks being played, kept when the app closes or the phone restarts; jump to one, drag to reorder, swipe to remove, or clear it. A long press on a track or an album adds it
- **Settings:** theme, hide short recordings, choose folders, scan again, and the version with its build date
- **Saved playlists:** keep the current playlist under a name, or add to one with a long press on an album or a track; import and export M3U files
- **Playlists that fill themselves:** most played, recently added and never played, among the saved playlists
- **Audiobooks and long recordings:** the place in each is kept, with "Resume" on the album page and buttons to go 15 seconds back or 30 seconds forward, also in the notification. This is for the `Audiobooks` and `Podcasts` folders, those genres, and anything of half an hour or more
- **Favourite tracks:** marked with a heart in the player or by a long press, and kept as a playlist
- **Sound:** equaliser, the same volume for all tracks (with ReplayGain tags), crossfade between tracks, and playback speed from 0.75× to 2×
- **Widget:** cover, title, Play and Next on the home screen
- **Files:** play a file opened from another app, share a track, see its format and size, or delete it from the phone
- **In the car and by voice:** albums, bands and saved playlists in Android Auto, and "Play … on Cimaise" with the phone's assistant
- **Backup:** listening history, saved playlists, the place in long recordings and settings saved to a file, and restored from it, also on another phone. Tracks are recognised by title, artist and album; if you copy your music there later, restore the backup again. It can also be saved by itself every week, in a folder of your choice
- **Your listening:** time, top albums, bands and tracks for any month or year, from "This week" on Home, and a review of the year
- **Playback:** in the background, with notification, lock screen, headphone and Bluetooth controls

No account, no ads. The app does not ask for internet access: see the [privacy policy](docs/PRIVACY.md).

In English, Arabic, Dutch, French, German, Hindi, Indonesian, Italian, Japanese, Korean, Polish, Portuguese (Brazil), Russian, Spanish, Turkish, and Simplified and Traditional Chinese. On Android 13 and later, the language can be chosen for the app alone in the phone's settings.

## Plan

The roadmap, design rules and mock-ups are in [docs/PLAN.md](docs/PLAN.md). All its milestones are done; what may come later is listed there.

## Build

You need a recent Android Studio, or JDK 17+ and the Android SDK.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/
./gradlew testDebugUnitTest
```

Nothing runs by itself on GitHub: run the tests, lint and build on your computer before each merge. GitHub Actions can also run them, when started by hand under **Actions > Build > Run workflow**. Each run keeps a debug APK for 14 days, under **Actions > Build > Artifacts**.

Runs on Android 8.0 (API 26) and later.

### Speed

`app/src/release/generated` holds a [Baseline Profile](https://developer.android.com/topic/performance/baselineprofiles/overview): the code that Android compiles when the app is installed, so that it starts and scrolls well from the first day. Record it again after a large change, with an Android 13 or later emulator or phone that has music on it:

```sh
./gradlew :app:generateReleaseBaselineProfile              # records the profile
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest  # measures starting and scrolling
```

An emulator only tells whether a change helps or not. For real numbers, use a phone.

## Releases

Every merge to `main` gets a [release](../../releases) with its APK. It does not come by itself: run the **Build** workflow by hand on `main`, or build the APK on your computer with the version that `git tag | .github/next-version.sh` prints, and publish it as `v` and that version. The last number goes up by itself. To start a new series, such as 0.3.0, change `cimaise.version` in `gradle.properties`.

Releases need a signing key. Until there is one, they hold a debug build, which can't be installed over another version: the old one must be removed first, and its listening history goes with it. Save a backup in the settings before, and restore it after. To set the key up, once:

1. Create it, and keep the file and its password somewhere safe. Android only accepts updates signed with the same key.

   ```sh
   keytool -genkeypair -keystore cimaise.jks -alias cimaise -keyalg RSA -keysize 4096 -validity 10000
   base64 -w0 cimaise.jks    # on a Mac: base64 -i cimaise.jks
   ```

2. On GitHub, under **Settings > Secrets and variables > Actions**, add `CIMAISE_KEYSTORE_BASE64` (the output of the last command), `CIMAISE_KEYSTORE_PASSWORD` and `CIMAISE_KEY_ALIAS` (`cimaise`).

## How it is organised

Kotlin, Jetpack Compose, Media3, Room and Coil, in one module:

| Package | Role |
| --- | --- |
| `data` | Reads the phone's music, stores listening history and settings |
| `playback` | Background player, and the recorder behind the statistics |
| `ui` | Theme, navigation and screens |

- The library comes from Android's MediaStore each time the app opens, so there is no second index to keep in sync.
- A track counts as played after 30 seconds, or half of it if it is shorter than a minute. Only time spent listening is counted, not pauses.
- Design: white space, fine lines, small corners, and colour only from the covers.

## Credits

[Hanken Grotesk](https://github.com/marcologous/hanken-grotesk), under the [SIL Open Font License](licenses/HankenGrotesk-OFL.txt).
