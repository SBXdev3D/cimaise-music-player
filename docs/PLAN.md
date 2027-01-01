# Cimaise: development plan

A local music player for Android phones that is fast, calm and beautiful. The covers are the pictures; the app is the gallery wall.

Mock-ups: open [`mockups/index.html`](mockups/index.html) in a browser for every screen, or see the images below.

| Home | Albums | Album | Player |
| --- | --- | --- | --- |
| ![Home](mockups/home.png) | ![Albums](mockups/albums.png) | ![Album](mockups/album.png) | ![Player](mockups/player.png) |

| Bands | Playlist | Settings | Player, dark |
| --- | --- | --- | --- |
| ![Bands](mockups/bands.png) | ![Playlist](mockups/playlist.png) | ![Settings](mockups/settings.png) | ![Player, dark](mockups/player-dark.png) |

## Scope

- Phones only, foldable ones included, Android 8.0 (API 26) and later
- Music stored on the phone only: no streaming, no account, no internet permission
- "Playlist" means the tracks being played now. Saved playlists come with milestone 9.

## Design rules

- White ground, black ink, fine 1 px lines. Colour comes from the covers only.
- No pill shapes, no stacked bands of background colour, no shadows. Corners: 2 dp on covers, 8 dp on buttons.
- One typeface, Hanken Grotesk, in three weights. The playing track is shown by weight, not colour.
- 24 dp side margins. Touch targets of at least 48 dp.
- Dark theme uses the same layout with `#14171A` ground and `#F2F4F5` ink.

| Role | Light | Dark |
| --- | --- | --- |
| Ground | `#FFFFFF` | `#14171A` |
| Ink | `#14171A` | `#F2F4F5` |
| Secondary text | `#5B6168` | `#A4ABB2` |
| Lines | `#E6E8EA` | `#2A2F34` |

## Already in the repo

Version 0.1.0 is a working base, not the finished app:

- Library from MediaStore: albums, bands, album page, sort
- Background playback with a media session, mini player, playlist (jump, remove, clear)
- Listening history in Room, and the Home statistics built on it
- Settings: theme, hide short recordings, scan again
- Unit tests for the grouping and statistics code, and a GitHub Actions build

Where the code and the mock-ups differ, the mock-ups are the target.

## Milestones

Each one ends with the build green and the app checked on a real phone.

### 1. Full-screen player

- [x] Tapping the mini player opens the player; swipe down, Back or the arrow closes it
- [x] Seek bar with elapsed and total time, previous, next, shuffle, repeat (off, all, one)
- [x] Cover moves from the mini player to the player as it opens
- [x] Button to the playlist

*Done when* seeking is smooth, and the position is correct after leaving and reopening the app.

### 2. Playlist

- [x] Drag to reorder; swipe to remove, with undo
- [x] "Play next" and "Add to playlist" from a long press on a track or album
- [x] Number of tracks and time left
- [x] Playlist and position restored after the app is closed or the phone restarts, including from a headphone button

*Done when* closing the app in mid-track and reopening it loses nothing.

### 3. Search

- [x] One search across albums, bands and tracks, from Home, Albums and Bands
- [x] Ignores accents and capitals ("beyonce" finds "Beyoncé")
- [x] Results as you type

### 4. Library control

- [x] Choose which folders to include
- [x] A drawn placeholder when a cover is missing
- [x] Fast scrolling by letter in long lists
- [x] Refresh when files change while the app is open

*Done when* files with missing tags, compilations and multi-disc albums all display correctly.

### 5. Speed

- [x] Test with 10,000 tracks on an emulator
- [ ] Test with 10,000 tracks on a low-end phone
- [x] Baseline Profile
- [x] Covers decoded at the size shown

*Targets on a low-end phone:* first screen in under 1 second from cold, scrolling with no visible stutter.

### 6. Release

- [x] French and Simplified Chinese translations, and fourteen more languages
- [ ] Translations read by people who speak the language
- [x] Large text checked on every screen
- [x] Every button has a name for screen readers
- [ ] TalkBack tried on a phone
- [x] Store texts (`fastlane/metadata`) and [privacy policy](PRIVACY.md)
- [x] Final icon
- [ ] Store screenshots
- [ ] Signing key (kept out of the repo)
- [ ] Name checked in the INPI and EUIPO trademark databases
- [ ] Closed test on Google Play

### 7. Covers your way

- [x] Cover size on Albums: small, medium or large (3, 2 or 1 in a row), by a button beside the sort or by pinching. Small shows the covers alone, like a gallery wall. The choice is kept, and used on a band's page too
- [x] Compact list: small cover, title, band and year. It is one more step of the same button, and of the pinch
- [x] The cover alone, full screen, from the player: tap the cover, then tap again or use Back

### 8. Backup and restore

- [x] Listening history and settings saved to a file, and read back. Restoring adds listens and never removes any; it replaces the settings
- [x] The file from a test build can be read by the signed version

*Done when* the listening history survives a move from the test build to the signed version.

### 9. Everyday listening

- [x] Saved playlists, with import and export as M3U files. Included in the backup. Tracks are kept with their names, so that they are found again on another phone
- [x] Favourite tracks, marked with a heart
- [x] Sleep timer, with "stop at the end of the track"
- [x] Home screen widget
- [x] "Shuffle everything" on Home

### 10. Finding music

- [x] Browse by genre, year and folder. Years missing from Android's index are read from the files, once each
- [x] "Rediscover": albums not played for three months, on Home
- [x] Sort a band's albums by year or title

### 11. Sound

- [x] Same volume from track to track (ReplayGain)
- [x] Equaliser
- [x] Crossfade, off by default
- [x] Playback speed, for audiobooks and long recordings

### 12. Your history

- [x] Wider statistics: month and year, top tracks
- [x] A yearly review

### 13. Files and safety

- [x] Automatic backup, every week, in a folder of your choice. The last four are kept
- [x] Play a file opened from another app, such as a file manager
- [x] Share a track, or delete it after Android's own confirmation, from a long press
- [x] Details of a track: format, bitrate, size and folder

### 14. In the car and by voice

- [x] Android Auto: albums, bands and playlists on the car's screen
- [x] "Play … on Cimaise" with the phone's assistant

### 15. Lyrics

- [x] Lyrics from the file or an `.lrc` file beside it, in the player
- [x] Lines that follow the music when they have timings

### 16. Large collections

- [x] Playlists that fill themselves: most played, recently added, never played
- [x] Audiobooks and long recordings: the position in each is kept, with buttons to go 15 seconds back and 30 seconds forward
- [x] Browse by composer

### 17. Foldable phones

- [x] Open, two pages: the library on the left, the player on the right. An album, a band or the settings take the right page, above the mini player
- [x] The playlist and the lyrics on the left page, with the player still beside them
- [x] Half open on a table: the cover and lyrics on the upper half, the buttons on the lower one. Also on flip phones
- [x] The open page and its place in the list are kept when the phone is opened or closed

Mock-ups for foldable phones, also in [`mockups/index.html`](mockups/index.html):

| Home and player | Album opened | Playlist and player |
| --- | --- | --- |
| ![Home and player](mockups/fold-home.png) | ![Album opened](mockups/fold-album.png) | ![Playlist and player](mockups/fold-playlist.png) |

| Lyrics, dark | Half open | Flip phone, half open |
| --- | --- | --- |
| ![Lyrics, dark](mockups/fold-lyrics.png) | ![Half open](mockups/fold-half.png) | ![Flip phone, half open](mockups/flip-half.png) |

### 18. Precise volume

- [x] Smaller steps for the volume buttons while Cimaise is on the screen: 2, 4 or 8 times more levels than the phone has
- [x] A slider that appears with them, to set an exact level
- [x] The same steps in the background and with the screen off, as an option
- [x] Tried on a real phone, also with Bluetooth headphones
- [x] The same volume for files without ReplayGain tags, measured while the phone charges

*Done when* a song can be set exactly right without unlocking the phone.

### 19. Exhibition mode

- [x] The current cover hung like a framed picture, in a white mount, with a museum label: band, title, album and year. The rail above it fills as the track plays
- [x] When the track's cover changes, the pictures slide along the rail
- [x] A large clock with the date, which can be hidden
- [x] A touch shows previous, pause and next; Back leaves
- [x] When nothing plays, a wall of covers from the collection, which glides slowly. Touch one to see its label and play it
- [x] Starts by hand, or by itself as Android's screen saver while the phone charges
- [x] Follows the theme, works upright and on its side, and moves by a few pixels so that no screen is marked
- [ ] Left on its charger for a night, on a real phone

Mock-ups, also in [`mockups/index.html`](mockups/index.html):

| Playing | Dark theme, after a touch |
| --- | --- |
| ![Playing](mockups/show-playing.png) | ![Dark theme, after a touch](mockups/show-touch.png) |

| Next track | Nothing playing |
| --- | --- |
| ![Next track](mockups/show-next.png) | ![Nothing playing](mockups/show-wall.png) |

| A picture touched | Upright |
| --- | --- |
| ![A picture touched](mockups/show-picked.png) | ![Upright](mockups/show-upright.png) |

| Upright, dark theme | Settings |
| --- | --- |
| ![Upright, dark theme](mockups/show-upright-dark.png) | ![Settings](mockups/show-settings.png) |

*Done when* a phone left on its charger overnight still shows it, without getting warm.

### 20. More like this

Tried first on real music, before any screen is built. If the matches are poor, it stops there.

On 1,139 tracks of 8 genres, the ten closest by other bands share the genre three times more often than by chance, and another track of the same band is among the ten closest 43 % of the time, against 1.5 %. A listener still has to judge.

- [x] Tempo, energy and tone measured from the files, on the phone, while it charges
- [x] "More like this" on a track: a playlist of tracks that sound close to it
- [ ] Keep playing in the same mood when the playlist ends, off by default

*Done when* the matches for twenty known tracks sound right to a listener.

### 21. Your rules, your past

- [ ] Playlists with your own rules: genre, year, band, listens, last played, date added
- [ ] Listening brought in from a Last.fm or Spotify export file, for the tracks on the phone. Importing twice adds nothing twice

### Later

- Timing lyrics by hand, by tapping at each line
- Albums in one file with a CUE sheet, and unaltered sound to a USB converter
- Tag editing
- Tablets, which would widen the scope beyond phones

## Technical choices

| Choice | Reason |
| --- | --- |
| Kotlin, Jetpack Compose | Android's current standard for interfaces |
| Material 3, restyled | Accessibility and behaviour for free; our own look |
| Media3 | Playback, lock screen, Bluetooth and notification in one library |
| MediaStore, no second index | Android already indexes the files, so nothing can get out of sync. Revisit only if milestone 5 shows it is too slow. |
| Room | Listening history |
| Coil | Loads and caches covers |
| Apache License 2.0 | Anyone may reuse the code, and contributors grant their patents |
| One module, no dependency injection library | The app is small. `CimaiseApp` holds the shared objects. |

## Still to decide

- **Package name:** `io.github.sbxdev3d.cimaise` for now. It can't change after the first Google Play release.
- **Pronunciation and store title:** "Cimaise: Music Player" is suggested, since the word is little known.
