# Cimaise

A fast, beautiful local music player for Android.

A *cimaise* is the rail that pictures hang from in a gallery. Here, the album covers are the pictures.

## What works today

- **Home:** favourite albums and bands, and listening time for the week
- **Albums:** every album on the phone, sorted by date added, title or band
- **Bands:** every band, with its albums
- **Playlist:** the tracks being played; jump to one, remove one, or clear it
- **Settings:** theme, hiding short recordings, scanning again
- **Playback:** in the background, with notification, lock screen, headphone and Bluetooth controls

No account, no ads. The app does not ask for internet access.

## Next

- [ ] Full-screen player with seek and repeat
- [ ] Search
- [ ] Reorder the playlist, "play next", and resume after a restart
- [ ] Choose which folders to include
- [ ] Baseline Profile, and a test with 10,000 tracks on a low-end phone

Later: saved playlists, lyrics, volume levelling, equaliser, sleep timer, home screen widget, Android Auto.

## Build

You need a recent Android Studio, or JDK 17+ and the Android SDK.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/
./gradlew testDebugUnitTest
```

GitHub Actions runs the tests, lint and build on every push to `main`. Each run keeps a debug APK for 14 days, under **Actions > Build > Artifacts**.

Runs on Android 8.0 (API 26) and later.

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
