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
  The last scan is cached, so the list appears instantly on launch while the
  folder is rescanned in the background; first scans show their progress.
- Play/pause, next, previous (restarts the song if more than a few seconds in),
  seek bar, shuffle play, shuffle toggle, repeat (off / all / one).
- Background playback with the system media notification, lock-screen,
  headset and Bluetooth controls (Media3 `MediaSessionService`).
- Pauses when headphones are unplugged; skips files that fail to play.
- Remembers the queue, position, shuffle (including the shuffled order) and
  repeat, and restores them (paused) when the app is opened again, even after
  Android killed it.
- Portrait and landscape layouts for the Now Playing screen.

In the library header, **Shuffle** plays everything shuffled and **Play** plays
everything in order; tapping a song keeps the current shuffle setting.

Not included on purpose: sorting, filtering, search and playlists.

## Screenshots

Rendered by `ScreenRenderTest` (placeholder artwork where a file has none):

| Library | No folder yet | Now playing (dark) |
|---|---|---|
| <img src="docs/screenshots/library.png" width="240"> | <img src="docs/screenshots/library_empty.png" width="240"> | <img src="docs/screenshots/now_playing.png" width="240"> |

<img src="docs/screenshots/now_playing_landscape.png" width="520">

## Build and run

Requirements: JDK 17+ and the Android SDK with platform `android-37.2`
(Android Studio installs it on sync).

```sh
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # install on a connected device
./gradlew testDebugUnitTest      # JVM + Robolectric tests (first run downloads
                                 # Robolectric's Android runtime, a few hundred MB)
./gradlew lintDebug
```

`minSdk` 26 (Android 8.0), `targetSdk` 36, `compileSdk` 37.2 (required by the
current AndroidX libraries).

GitHub Actions (`.github/workflows/android.yml`) runs the tests, lint and the
debug build on every push and pull request, and keeps the reports, screenshots
and APK as artifacts.

## Architecture

```
data/        where songs come from
  Track                  app-wide song model
  TrackSource            interface: suspend fun loadTracks(onProgress): List<Track>
  FolderTrackSource      SAF folder scan + tag reading (MediaMetadataRetriever)
  TrackCache             last scan, for an instant library on launch
  LibraryPreferences     persisted library settings (the chosen folder)
  JsonFiles              JSON + atomic file helpers shared by the caches

playback/    the player
  PlaybackService        MediaSessionService that owns the ExoPlayer; saves and
                         restores the queue, skips unplayable files
  QueueStore             the saved queue and position
  CurrentFirstShuffleOrder  shuffle order that starts at the chosen song
  MediaItems             Track <-> Media3 MediaItem mapping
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
| MediaStore or network library   | implement `TrackSource`, pass it as `LibraryViewModel`'s `sourceFor` |
| More song info (year, track no.)| add a defaulted field to `Track`, fill it in `FolderTrackSource.readTags` |
| Album art in the list           | `TrackRow` leading `Artwork`; swap decoding for an image loader inside `Artwork` |
| New player command (queue, speed)| add to `PlayerActions`, implement in `PlayerViewModel`, expose state in `PlayerUiState` |
| Buttons on Now Playing          | `topBarActions` slot, `TrackInfo(trailing = …)`, `PlayerControlsRow` |
| Per-song menu                   | `TrackRow(trailingContent = …, onLongClick = …)` |
| Notification / session tweaks   | `PlaybackService` (`setMediaNotificationProvider`, `MediaSession.Callback`) |
| Supported file types            | `FolderTrackSource.isAudioFile` |
| More remembered playback state  | `QueueStore` (saved/restored by `PlaybackService`) |
| Colors, typography, shapes      | `PbmTheme` |

## Tests

- `CurrentFirstShuffleOrderTest`, `AudioFileRuleTest`, `TimeFormatTest`: plain
  JVM unit tests.
- `TrackCacheTest`, `QueueStoreTest`: Robolectric tests for the saved library
  and queue (round trips, corrupt files, out-of-range values).
- `ShuffleWithExoPlayerTest`, `PlaybackServiceTest`: run a real ExoPlayer and
  the real `PlaybackService` under Robolectric (nothing is played) to check the
  shuffle order, and that the queue is saved and restored.
- `PlayerViewModelTest`: the view model driving the real service through a real
  `MediaController` (commands queued before connecting, Play vs. Shuffle, state
  mirrored back to the UI).
- `FolderTrackSourceTest`: the real folder scan against an in-memory document
  provider (subfolders, hidden files, playlists, tags and fallbacks, unreadable
  folders, progress).
- `PathOrderTest`: folder-by-folder song order.
- `LibraryViewModelTest`: the library's scan states (first scan with progress,
  cached list while refreshing, rescans, lost access, empty scans) with a fake
  `TrackSource`.
- `AppFlowTest`: the whole app (real activity, view models and playback service)
  with a folder served by an in-memory document provider: the folder is scanned,
  tapping a song shows the mini player, which opens Now Playing and collapses back.
- `ScreenRenderTest`: renders the library, mini player and now playing screens
  with Robolectric, checks the controls are wired, and writes screenshots to
  `app/build/screenshots/` so UI changes can be eyeballed without a device.

## Known limitations

- A headset/Bluetooth play button does nothing once the player service has
  stopped (app swiped away while paused); opening the app restores the queue.
  To add it: declare `androidx.media3.session.MediaButtonReceiver` in the
  manifest and implement `MediaSession.Callback.onPlaybackResumption` from
  `QueueStore`. Media3 requires playback to actually start once the receiver
  launches the service (otherwise Android stops the app), so test it with
  unplayable saved queues on a device before shipping.
- Only one music folder at a time; no sorting, filtering or playlists (by design).
- The library list shows a placeholder instead of per-song album art.

## Manual test checklist (on a device)

1. First launch shows "Choose your music folder"; picking a folder lists its songs.
2. Kill and reopen the app: the folder and list come back without asking again.
3. Tap a song: it plays, the row is highlighted, the mini player appears.
4. Shuffle: plays a random song; every song plays once before the queue ends.
5. Now playing: seek, previous/next, shuffle and repeat toggles behave as labeled.
6. Leave the app: playback continues; notification and lock-screen controls work.
7. Unplug headphones while playing: playback pauses.
8. Pause, swipe the app away from recents, reopen: the same song is shown at
   the same position, paused; Play continues from there.
9. Add a song to the folder, tap Rescan: it appears without the list blanking.
10. Rotate on Now Playing: the landscape layout shows artwork beside controls.
