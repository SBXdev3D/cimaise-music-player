# Cimaise

Local music player for Android phones. Read `docs/PLAN.md` before starting: it holds the scope, design rules and milestones. Work through the milestones in order, and tick items off there when they are done.

## Commands

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug   # run before each pull request
./gradlew installDebug                                # on a connected phone or emulator
```

## Layout

- `data`: MediaStore reading, listening history (Room), settings. `Loudness` measures the files without ReplayGain tags, and `SoundPrints` how each track sounds, in `MeasuringJob` while the phone charges. `Likeness` compares the prints: changing what `SoundPrinter` finds needs a new file name in `SoundPrints`. Grouping and statistics are pure functions with unit tests in `app/src/test`.
- `playback`: `PlaybackService` owns the player. `Playlist` edits its queue in the order it is heard, and saves it. `PlayerConnection` is the only way the screens reach it. `PlayRecorder` writes the listening history. `MoodKeeper` adds tracks that sound close when the playlist ends. `Volume` adds small steps between those of the phone, and `VolumePlayer` gives them to Android's volume buttons.
- `ui`: theme, navigation, screens, shared pieces in `Components.kt`. `Exhibition` is shown by the app and, through `ExhibitionDream`, as Android's screen saver: it must draw nothing while it rests, so that the phone stays cool.

## Rules

- Match the mock-ups in `docs/mockups/`. No pill shapes, shadows or coloured section backgrounds.
- Every visible text goes in `strings.xml`, with its translation in each `values-*` folder. Lint fails if one is missing.
- Do not add the internet permission.
- `PlaybackService` rebuilds file addresses from track ids, because other apps can connect to the session. Keep it that way.
- The database holds the user's listening history: any schema change needs a migration, never a destructive reset. Commit the files in `app/schemas`.
- The app version is `cimaise.version` in `gradle.properties`. GitHub checks each pull request, and publishes a release after each merge to `main`. `.github/next-version.sh` raises the last number by itself, so only change `cimaise.version` to start a new series, such as a milestone.
- Library versions live in `gradle/libs.versions.toml`.
