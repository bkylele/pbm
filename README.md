# PBM — a minimal, extensible Android music player

A small local-music player for Android. Pick a folder, see its songs, play them.
Functionality comes first; the code is split so every part of the UI and the
player can be extended or replaced on its own.

Design references: Booming Music (Material You colors), Spotify (floating mini
player, now playing layout), YouTube Music (shuffle/play header), RiPlay.

## Features

- Choose a music folder with the system folder picker (scanned recursively,
  remembered across launches, no storage permission needed).
- Song list with title, artist, album and duration read from the file tags.
- Play/pause, next, previous (restarts the song if more than a few seconds in),
  seek bar, shuffle play, shuffle toggle, repeat (off / all / one).
- Background playback with the system media notification, lock-screen,
  headset and Bluetooth controls (Media3 `MediaSessionService`).
- Pauses when headphones are unplugged; skips files that fail to play.

Not included on purpose: sorting, filtering, search and playlists.

## Build and run

Requirements: JDK 17+ and the Android SDK with platform `android-37.2`
(Android Studio installs it on sync).

```sh
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # install on a connected device
./gradlew testDebugUnitTest      # JVM + Robolectric tests
./gradlew lintDebug
```

`minSdk` 26 (Android 8.0), `targetSdk` 36, `compileSdk` 37.2 (required by the
current AndroidX libraries).

## Architecture

```
data/        where songs come from
  Track                  app-wide song model
  TrackSource            interface: suspend fun loadTracks(): List<Track>
  FolderTrackSource      SAF folder scan + tag reading (MediaMetadataRetriever)
  LibraryPreferences     persisted library settings (the chosen folder)

playback/    the player
  PlaybackService        MediaSessionService that owns the ExoPlayer
  CurrentFirstShuffleOrder  shuffle order that starts at the chosen song
  PlayerUiState          snapshot of the player for the UI
  PlayerActions          every command the UI can send
  PlayerViewModel        MediaController bridge: state + PlayerActions

ui/
  MusicApp               root: navigation, mini player, folder picker wiring
  library/               LibraryViewModel, LibraryUiState, LibraryScreen, TrackRow
  player/                MiniPlayer, NowPlayingScreen, PlayerControls, SeekBar
  components/            Artwork, formatDuration
  theme/                 PbmTheme (dynamic color on Android 12+)
```

Data flows one way: view models expose a `StateFlow` of an immutable UI state;
screens are stateless composables that receive that state and report events
through callbacks or `PlayerActions`. The UI never touches Media3 directly; it
talks to `PlaybackService` through a `MediaController` inside `PlayerViewModel`.

## Extension points

| To add…                         | Start here |
|---------------------------------|-----------|
| Sorting / filtering             | `LibraryViewModel` derives `LibraryUiState.tracks`; controls go in `LibraryHeader` |
| Playlists, albums, other screens| new route in `Routes` + a `composable` in `MusicApp`; a new `TrackSource` |
| MediaStore or network library   | implement `TrackSource`, use it in `LibraryViewModel.scan` |
| More song info (year, track no.)| add a defaulted field to `Track`, fill it in `FolderTrackSource.readTags` |
| Album art in the list           | `TrackRow` leading `Artwork`; swap decoding for an image loader inside `Artwork` |
| New player command (queue, speed)| add to `PlayerActions`, implement in `PlayerViewModel`, expose state in `PlayerUiState` |
| Buttons on Now Playing          | `topBarActions` slot, `TrackInfo(trailing = …)`, `PlayerControlsRow` |
| Per-song menu                   | `TrackRow(trailingContent = …, onLongClick = …)` |
| Notification / session tweaks   | `PlaybackService` (`setMediaNotificationProvider`, `MediaSession.Callback`) |
| Supported file types            | `FolderTrackSource.isAudioFile` |
| Colors, typography, shapes      | `PbmTheme` |

## Tests

- `CurrentFirstShuffleOrderTest`, `AudioFileRuleTest`, `TimeFormatTest`: plain
  JVM unit tests.
- `ScreenRenderTest`: renders the library, mini player and now playing screens
  with Robolectric, checks the controls are wired, and writes screenshots to
  `app/build/screenshots/` so UI changes can be eyeballed without a device.

## Manual test checklist (on a device)

1. First launch shows "Choose your music folder"; picking a folder lists its songs.
2. Kill and reopen the app: the folder and list come back without asking again.
3. Tap a song: it plays, the row is highlighted, the mini player appears.
4. Shuffle: plays a random song; every song plays once before the queue ends.
5. Now playing: seek, previous/next, shuffle and repeat toggles behave as labeled.
6. Leave the app: playback continues; notification and lock-screen controls work.
7. Unplug headphones while playing: playback pauses.
