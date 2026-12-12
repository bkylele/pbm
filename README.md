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

Not included yet, on purpose: sorting, filtering, search and playlists (see TODO).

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

To publish a release, open the repository's **Actions** tab, pick **Release**,
click **Run workflow** and enter a version such as `v0.2.0` (or push that tag).
`.github/workflows/release.yml` tests and builds the app and creates a GitHub
release with the APK, using `docs/releases/<version>.md` as release notes if
present.

### Release signing (one-time setup)

Releases carry an optimized APK signed with your own key once the key is in the
repository's secrets; until then they carry the debug-signed APK.

1. Create a keystore (`keytool` comes with the JDK; it asks for a password, which
   is used for both the keystore and the key):
   `keytool -genkeypair -v -keystore pbm-release.jks -alias pbm -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=PBM"`
   `-dname` sets the name in the key's certificate and skips keytool's
   questions (name, organization, city…). Android doesn't check these, but
   anyone can read them from a published APK, so keep them non-personal.
2. Base64-encode it: `base64 -w0 pbm-release.jks` (Linux), `base64 -i pbm-release.jks`
   (macOS) or, in PowerShell,
   `[Convert]::ToBase64String([IO.File]::ReadAllBytes("pbm-release.jks"))`.
3. On GitHub, open **Settings → Secrets and variables → Actions → New repository
   secret** and add `RELEASE_KEYSTORE_BASE64` (the base64 text),
   `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` (`pbm`) and
   `RELEASE_KEY_PASSWORD` (the same password).
4. Back up `pbm-release.jks` and the password somewhere safe outside GitHub:
   secrets can't be read back, and every update must be signed with this key.

To sign a release build locally, set the same values as environment variables
(`RELEASE_KEYSTORE_FILE` is the path to the `.jks` file) and run
`./gradlew assembleRelease`.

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

## TODO

Independent tasks: each can be picked up on its own. "Start here" names the
code to change.

### From device testing (v0.1.0)

Reported on a phone with a 2000+ song library; not started yet.

- [ ] **Scrolling the song list lags badly with 2000+ songs.**
  Measure on a release (minified) build first: debug builds of Compose apps
  are much slower than what users get. Start here: `LibraryScreen`'s
  `TrackList` and `TrackRow`.
- [ ] **Album art loads slowly at this scale.**
  Start here: `Artwork` (decodes embedded art off the main thread, no cache)
  and where it is used (`MiniPlayer`, `NowPlayingScreen`, `TrackRow`).
- [ ] **Now Playing sits too low.** The controls are too close to the bottom
  edge, and there is a noticeable gap between the "Now playing" label and the
  top of the artwork. Start here: the portrait layout in `NowPlayingScreen`
  (artwork box and spacing around `NowPlayingDetails`).
- [ ] **Decide what closing the app from recents should do while playing.**
  Today playback continues in the background (Media3's default; it can be
  stopped from the notification). Start here: `PlaybackService` (override
  `onTaskRemoved` to stop instead).

### Library

- [ ] **Sorting** (title, artist, album, duration…).
  Start here: `LibraryViewModel` decides the order of `LibraryUiState.tracks`;
  the sort control goes in `LibraryHeader`.
- [ ] **Filtering / search.**
  Start here: filter `LibraryUiState.tracks` in `LibraryViewModel`; the search
  field or filter chips go in `LibraryHeader` or the top bar of `LibraryScreen`.
- [ ] **Playlists.**
  Start here: a playlist store in `data/` (like `QueueStore`), a `TrackSource`
  per playlist, and a new route in `Routes` plus a `composable` in `MusicApp`.
- [ ] **Album and artist screens.**
  Start here: group the library's tracks by `Track.album` / `Track.artist`;
  new routes in `Routes` plus `composable`s in `MusicApp`.
- [ ] **More than one music folder.**
  Start here: store several tree uris in `LibraryPreferences`, merge several
  `FolderTrackSource`s into one `TrackSource`, and cache per folder in
  `TrackCache`.
- [ ] **Device-wide (MediaStore) or network library.**
  Start here: implement `TrackSource` and pass it as `LibraryViewModel`'s
  `sourceFor` (see `LibraryViewModel.Factory`).
- [ ] **More song info** (year, track number, genre).
  Start here: add a field with a default value to `Track`, read it in
  `FolderTrackSource.readTags`, and store it in `JsonFiles`.
- [ ] **More file types.**
  Start here: `FolderTrackSource.isAudioFile` (and `AudioFileRuleTest`).

### Look and feel

- [ ] **Album art in the song list** (a placeholder today).
  Start here: `TrackRow`'s leading `Artwork`; give `Track` an artwork
  reference and replace the decoding inside `Artwork` with an image loader.
- [ ] **Per-song menu** (play next, details…).
  Start here: `TrackRow(trailingContent = …, onLongClick = …)`.
- [ ] **More buttons on Now Playing** (queue, like, sleep timer…).
  Start here: `NowPlayingScreen`'s `topBarActions` slot,
  `TrackInfo(trailing = …)` and `PlayerControlsRow`.
- [ ] **Theme** (colors, typography, shapes).
  Start here: `PbmTheme`.

### Playback

- [ ] **New player commands** (edit the queue, play next, playback speed).
  Start here: add the command to `PlayerActions`, implement it in
  `PlayerViewModel`, and expose any new state in `PlayerUiState`.
- [ ] **Remember more playback state** (speed, sleep timer…).
  Start here: `QueueStore`, which `PlaybackService` saves and restores.
- [ ] **Resume from headset/Bluetooth buttons after the app was closed.**
  Today the play button does nothing once the player service has stopped
  (app swiped away while paused); opening the app restores the queue.
  Start here: declare `androidx.media3.session.MediaButtonReceiver` in the
  manifest and implement `MediaSession.Callback.onPlaybackResumption` from
  `QueueStore`. Media3 requires playback to actually start once the receiver
  launches the service, or Android stops the app, so test with an unplayable
  saved queue on a device.
- [ ] **Custom notification buttons and session commands.**
  Start here: `PlaybackService` (`setMediaNotificationProvider`,
  `MediaSession.Callback`).
- [ ] **Limit which apps can control playback.** Any app can connect to the
  exported `PlaybackService` today (Media3's default).
  Start here: `MediaSession.Callback.onConnect` in `PlaybackService`; keep the
  system media controls and Bluetooth working.

### Release

- [ ] **Add the release signing key to the repository secrets** (see "Release
  signing" above). Until then releases carry a debug-signed APK, and CI makes a
  new debug key each run, so a newer build can't install over an older one.
- [ ] **Finish testing on a real device.** Most of the manual checklist below
  passed with v0.1.0. Still untested: unplugging headphones while playing
  (item 7) and adding a song, then Rescan (item 9).
- [ ] **Target Android 17 (`targetSdk` 37)** after checking its behavior
  changes on a device; this clears the one remaining lint warning.
  Start here: `app/build.gradle.kts`.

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
