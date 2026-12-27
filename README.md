# PBM — a minimal, extensible Android music player

A small local-music player for Android. Pick a folder, browse its songs, albums
and artists, play them.
Functionality comes first; the code is split so every part of the UI and the
player can be extended or replaced on its own.

Design references: Booming Music (Material You colors), Spotify (floating mini
player, now playing layout), YouTube Music (shuffle/play header), RiPlay. Player
styles: Booming Music and Retro Music Player (themes, squiggly and waveform seek
bars, carousel), Vinylage (turntable), Apple's Cover Flow, SoundCloud (waveform)
and Material 3 Expressive (scalloped and morphing shapes). Ideas only, no code.

## Features

- Choose a music folder in **Settings → General**. PBM scans it recursively
  and remembers it across launches.
- **Songs, Albums, Artists and Favorites tabs**, organized from the file tags (the files
  themselves are never moved). Albums group by album and album artist (or, without
  an album artist tag, by album and folder, so compilations stay together).
  Artists are the ones the albums belong to; someone who only appears on other
  people's albums has no page. An album counts for the first artist its tag names:
  "X feat. Y" (also "ft.", "featuring"), "X; Y", "X w/ Y" and "X × Y" always count as X's;
  "X & Y" and "X, Y" do when X also has songs of their own, so band names like "Simon &
  Garfunkel" or "Earth, Wind & Fire" stay whole. Artists sort without a leading
  "The" or "A", ellipsis or double quote ("The Beatles" under B, "A Perfect
  Circle" under P, `"Weird Al" Yankovic` under W).
- **Album page**: cover, artist, year, length, and the album's songs numbered by
  track, split by disc. **Artist page**: their albums and all their songs.
  Long-press a song in the library or on either detail page to select songs
  for playback or queuing. Adding a song, album, artist, or selection to the
  queue shows a brief confirmation above the mini player.
- **Favorites.** The heart on Now Playing, on an album's page (every song of
  the album) or at the top while songs, albums or artists are selected adds them
  to the **Favorites** tab; a filled heart takes them off again. Hearting several
  songs at once says how many changed and offers **Undo**. The tab lists the song
  hearted last first and sorts like Songs too. A song keeps its heart when its file
  is moved or renamed.
- **Sorting** on every tab, remembered across launches, each reversible:
  songs by title, album, artist, date added or year; albums by name, artist,
  date added or year; artists by name, number of songs or number of albums.
  Titles and names sort without a leading "The" or "A", ellipsis or double
  quote ("The Wall" under W, "...Baby One More Time" under B, `"Heroes"` under H).
- **Search** by song, album, artist or album artist in any library tab. Case and accents
  don't matter ("beyonce" finds Beyoncé), and "yellow coldplay" finds the song Yellow by
  Coldplay. The button beside
  **Settings** opens the search field with the keyboard; the button or Back closes
  it, which clears the search and gives its room back to the lists. The query
  follows you between tabs. Tapping a song or using Shuffle starts playback from the song results;
  the Albums tab's Shuffle shuffles the album results.
- **Fast scrolling** in the library. For text sorts, tap or drag the alphabet to
  jump to a letter. `#` (titles starting with a digit or symbol) sits where its
  songs are: first in A to Z, last in Z to A. When
  sorted by date added, year, or artist counts, drag the
  scrollbar to preview the date, year, or count. Album and artist detail pages
  also have a proportional scrollbar. Its thumb can be grabbed and held whenever
  it is visible; next to it, taps, holds and swipes reach the songs.
- **A clean player**: Standard Now Playing shows only the heart, shuffle and repeat (no close arrow,
  play/pause or skip buttons) and the mini player no skip button; the gestures
  below do their jobs, and screen readers still get them as actions (the
  artwork offers each of its gestures, song rows and the mini player their swipes, and
  queue rows also remove). Each button
  can be turned back on in **Settings → Appearance**. With the artwork turned off there,
  play and skip buttons appear, as there is nothing left to tap or swipe.
- **Player gestures.** On the Now Playing artwork, tap to play/pause, double-tap to open the album,
  press and hold to open the artist, swipe left/right for the next/previous
  song; swipe Now Playing down to close it; on the mini player, swipe up to open
  the player, left/right to skip, or down to dismiss it and clear playback.
  The list is visible behind the floating card as it moves. Use **Settings →
  Gestures** to change gesture actions, including seeking 10 seconds forward
  or backward. Each gesture offers the actions that do something where it is made.
- **Motion**: Now Playing slides up and back down. Back reverses the opening
  slide and fade for detail and settings pages, including while a page is still
  opening. The predictive Back gesture follows the same animation. The artwork
  and title slide left or right with the skip; the background takes on the
  artwork's color and fades between songs (like Spotify / YouTube Music); the
  artwork shrinks slightly when paused and grows smoothly on resume; lists glide when re-sorted;
  buttons give under the finger; the seek bar glides; the fast-scroll bubble grows
  out of the edge and follows the finger. The artwork shows a pause badge until
  playback resumes, then briefly shows a play badge.
- **Player styles.** **Settings → Appearance → Player style** changes how Now
  Playing looks and moves. A live preview with your own covers sits on top:
  swipe it, tap it, or pick a skip animation to see it play. Everything
  follows the finger, can be interrupted, and stands still when the music is
  paused or Android's animations are turned off.
  - *Album cover*: rounded, square, circle, turntable (a spinning record with a
    tonearm that travels inwards with the song), record sleeve, CD, cassette
    (the tape moves from one reel to the other), wavy square, cookie,
    shapeshifter (one shape flowing into the next).
  - *Skip animation*: slide, card deck (the top card goes to the back), carousel,
    cover flow, jukebox (discs roll in on a wheel), record crate, flip, cube,
    vortex.
  - *Seek bar*: standard, squiggle, waveform (the song's own loudness; it flows
    from one song's shape into the next), slim, dots, liquid, guitar string.
  - *Background*: gradient, blurred cover, aurora (drifting lights in the
    cover's colors), plain.
- **Crash reports**: if the app crashes or freezes, the next launch offers to
  share a report (error, device details and recent log lines); also under ⋮ in
  the library. If it keeps crashing right after opening, it offers the report
  before starting the library and player, so the report can always be shared.
  Release builds keep readable names so the reports make sense.
- **Album art** everywhere, from the folder's `cover.jpg` (also `folder`,
  `front`, `album`, `albumart`; `.jpg`, `.png` or `.webp`; disc folders like
  `CD1` use the album folder's) or else the picture embedded in the file. Loaded
  in the background and cached (Coil). Small copies of embedded pictures are
  kept on disk, so lists show covers without opening each audio file again.
- The last scan is cached, so the library appears instantly on launch while the
  folder is rescanned in the background; first scans show their progress.
  Rescans only open files that are new or changed (by size and modified time),
  so an unchanged library is checked in seconds rather than re-read. Pull down on any tab to
  scan again.
- Play/pause, next, previous (restarts the song if more than a few seconds in),
  seek bar, shuffle play, shuffle toggle, repeat (off / all / one).
- **Settings → Playback** has three switches. **Clear queue on shuffle play** is
  on by default and forgets played songs and pending requests when starting a
  shuffled list. **Relative seeking** lets you drag from anywhere on the seek
  bar to move relative to the current playback position. **Keep playing after closing
  the app** is about recent apps (see below). Both are off by default.
- **Crossfade.** **Settings → Sound** lets the end of a song overlap with the start of
  the next one, for 1 to 12 seconds, like Spotify. Two songs that follow each other
  on an album are always played as they are, without a gap, also when shuffle
  happens to put them in order. No song gives away more than half of itself, and a
  skip or a repeated song doesn't crossfade.
- **Volume leveling** (Settings → Sound) makes songs, or whole albums, equally loud
  with the ReplayGain values that music programs store in MP3, FLAC, Ogg, Opus and
  M4A files. Files without them play unchanged, and nothing is turned up so far that
  it would distort.
- **Equalizer** (Settings → Sound) with ten bands and twelve presets, plus a link to
  the phone's own sound effects if it has any. Equalizer apps can find PBM too.
- **Lyrics.** Songs with lyrics get a button at the top right of Now Playing that shows
  them in place of the cover, with play and skip buttons for as long as they are there.
  They come from a `.lrc` file named like the song and beside it, else from the song's
  own tags (MP3, FLAC, Ogg, Opus and M4A). Lyrics with times follow the music: scroll to
  read ahead, tap a line to continue from there.
- **Android Auto.** Browse favorites, albums, artists and songs on the car's screen,
  search them, and shuffle the songs, the favorites, an album or an artist. Long lists are
  split by letter, or by number inside a long album or artist. Songs keep playing
  through the list they were picked from, like in the app; asking for an album or artist
  by name plays an album in order and an artist shuffled. **Voice:** "play Parachutes on
  PBM" works in the car and with the phone's assistant; PBM says so if it doesn't have it. Only cars and apps the phone
  trusts can see the library. Android Auto shows apps that aren't from the Play Store
  only after you allow them: in its settings, tap **Version** ten times, then the menu →
  **Developer settings** → **Unknown sources**.
- **Home-screen widget.** Cover, song and artist with previous, play and next. It can be
  any size from two cells to most of the screen, and changes its layout with it. From
  Android 12 on it takes the wallpaper's colors. The buttons also work when PBM isn't
  running: the music goes on where it stopped.
- Background playback with the system media notification, lock-screen,
  headset and Bluetooth controls (Media3 `MediaLibraryService`).
- **Backup.** **Settings → General → Save to file** keeps the settings, sort orders and
  favorites in one file, wherever you like; **Restore** brings them back on a new phone
  or after installing PBM again. Pick your music folder there too: favorites find
  their songs by title, artist, album and length. Restoring adds favorites and never
  removes any.
- **Queue jumps.** Tap an upcoming row to put the current song and every
  skipped row into **Played** in playback order. Skipped requests are consumed.
  Tap farther back in **Played** to replay the selected row and put every
  intervening row and the outgoing current song at the front of **Up next**
  as one-time requests. Older history and existing requests keep their order.
- **Back to now playing.** Scroll the current song out of the queue's view and a
  button pops up from the bottom that scrolls back to it. Its arrow points to
  where the song is, and it leaves as soon as the song is on screen.
- **Queue editing.** Drag handles to reorder rows or move them between
  **Played**, **Up next**, and **Then from**, including empty sections.
  **Current** stays pinned. Swipe left to move a row to the back of
  **Up next** or right to move it to the front. Swiping **Current** adds a
  copy. Both swipes can be changed in **Settings → Gestures**. Long-press to
  select rows across sections and remove them or move them to the back of
  **Up next** in display order; Back ends the selection. **Clear** forgets played songs and pending
  requests while the selected playlist continues.
- Pauses when headphones are unplugged; skips files that can't be read or
  decoded, up to 10 in a row (then it stops, instead of racing through a queue
  whose files are gone), without counting them as played.
- Swiping the app away from recent apps stops playback. To keep listening
  instead, turn on **Settings → Playback → Keep playing after closing the app**.
- Remembers the queue, where it is from, the position, shuffle (including the shuffled
  order) and repeat, and restores them (paused) when the app is opened again, even after
  Android killed it. A finished queue starts over from its first song when you press play,
  or goes on with songs you added after its end.
- **Tabletop Now Playing.** Half-open a supported foldable in landscape with
  the fold horizontal. The upper pane shows artwork on the left and the title,
  artist, and next song on the right. All controls are below the fold, including
  the seek bar, shuffle, repeat, 10-second seek buttons, and a dedicated queue
  button. The queue opens in the lower pane. Fully opening or closing the
  device, or rotating to portrait, restores the standard layout when the app
  is visible. The split follows [YouTube's Flex mode on Samsung foldables](https://www.samsung.com/us/support/answer/ANS10013198/).
- **Unfolded Now Playing.** On an unfolded phone held upright (or any window at
  least 600 dp wide in portrait, or with a vertical fold), the phone-sized
  player sits on the left and the queue on the right, like YouTube Music on
  foldables. The album art's color carries over the divider and fades into
  the queue. Drag the handle between them: it ticks past each stop and, when
  let go, snaps to the nearest one, player to queue 1:2, 1:1 or 2:1, or one
  side full screen (a quick flick moves one stop). With one side full screen the
  handle goes away, so the back gesture works along the whole edge, and a
  split-screen button in the top right corner brings the other side back where it
  was. **Up Next** also brings a hidden queue back. The divider remembers its place while the app
  runs, and folding the phone returns to the usual player.

On the Songs tab, tap the first song to start the list or use **Shuffle**.
Tapping a song keeps the current shuffle setting. The Albums tab has the same
**Shuffle** button: it plays the albums in a random order, each album's songs
in order, so it turns the player's song shuffle off (like **Clear queue on
shuffle play** for the Songs tab, it follows that setting too). The **Play** button on album
and artist pages starts playback from the first track in order.

"Date added" is when the app first saw a song; songs found by the very first
scan use the file's modification date.

## Screenshots

Rendered by the Robolectric screen and flow tests with made-up songs and
generated covers (placeholder artwork where a song has none).

| Songs | Albums (dark) | Artists (dark) |
|---|---|---|
| <img src="docs/screenshots/library.png" width="240"> | <img src="docs/screenshots/library_albums.png" width="240"> | <img src="docs/screenshots/library_artists.png" width="240"> |

| Album | Artist (dark) | Sort menu |
|---|---|---|
| <img src="docs/screenshots/album.png" width="240"> | <img src="docs/screenshots/artist.png" width="240"> | <img src="docs/screenshots/library_sort_menu.png" width="240"> |

| Alphabet scrolling | Date scrolling | No folder yet |
|---|---|---|
| <img src="docs/screenshots/library_fast_scroll.png" width="240"> | <img src="docs/screenshots/library_date_fast_scroll.png" width="240"> | <img src="docs/screenshots/library_empty.png" width="240"> |

| Search | Reverse alphabet | Mini player during a drag |
|---|---|---|
| <img src="docs/screenshots/library_search.png" width="240"> | <img src="docs/screenshots/library_reverse_alphabet.png" width="240"> | <img src="docs/screenshots/mini_player_drag.png" width="240"> |

| Favorites (dark) | Selected songs (dark) |
|---|---|
| <img src="docs/screenshots/library_favorites.png" width="240"> | <img src="docs/screenshots/library_selection.png" width="240"> |

| Now playing (dark) | Now playing paused (dark) | Playback settings |
|---|---|---|
| <img src="docs/screenshots/now_playing.png" width="240"> | <img src="docs/screenshots/now_playing_paused.png" width="240"> | <img src="docs/screenshots/settings_playback.png" width="240"> |

| Lyrics (dark) | Sound settings | Equalizer (dark) |
|---|---|---|
| <img src="docs/screenshots/now_playing_lyrics.png" width="240"> | <img src="docs/screenshots/settings_sound.png" width="240"> | <img src="docs/screenshots/settings_equalizer.png" width="240"> |

The widget in some of its sizes, [light](docs/screenshots/widget_light.png) and
[dark](docs/screenshots/widget_dark.png). [Backup](docs/screenshots/settings_general.png) in the
general settings.

[Player styles](docs/screenshots/player_styles.png): cover shapes, seek bars and
backgrounds. [Choosing one](docs/screenshots/player_style_settings.png), with the
live preview on top. [The card deck](docs/screenshots/player_style_card_deck.png),
frame by frame.

| Queue | Queue selection | Queue scrolled down |
| --- | --- | --- |
| <img src="docs/screenshots/queue.png" width="240"> | <img src="docs/screenshots/queue_selection.png" width="240"> | <img src="docs/screenshots/queue_scrolled.png" width="240"> |

| Now playing in landscape | Now playing in tabletop posture |
| --- | --- |
| <img src="docs/screenshots/now_playing_landscape.png" width="520"> | <img src="docs/screenshots/now_playing_tabletop.png" width="520"> |

[Tabletop queue screenshot](docs/screenshots/now_playing_tabletop_queue.png)

| Unfolded, 1:1 | Unfolded, 1:2 | Unfolded, 2:1 |
| --- | --- | --- |
| <img src="docs/screenshots/now_playing_split.png" width="240"> | <img src="docs/screenshots/now_playing_split_one_third.png" width="240"> | <img src="docs/screenshots/now_playing_split_two_thirds.png" width="240"> |

[Unfolded, player full screen](docs/screenshots/now_playing_split_player_only.png), [queue full
screen](docs/screenshots/now_playing_split_queue_only.png): the button at the top right brings both back.

## Build and run

Requirements: JDK 17+ and the Android SDK with platform `android-37.2`
(Android Studio installs it on sync).

With Nix, `nix develop` (or direnv, via `.envrc`) gives a shell with JDK 21
and exactly the SDK packages the build uses (`flake.nix`), including on NixOS.
There, don't keep a `local.properties` with another `sdk.dir`: it would
override the shell's `ANDROID_HOME`.

```sh
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # install on a connected device
./gradlew testDebugUnitTest      # JVM + Robolectric tests (first run downloads
                                 # Robolectric's Android runtime, a few hundred MB)
./gradlew lintDebug
```

`minSdk` 26 (Android 8.0), `targetSdk` 36, `compileSdk` 37.2 (required by the
current AndroidX libraries).

GitHub Actions (`.github/workflows/android.yml`) runs tests, lint, and both debug
and optimized release builds on every push and pull request. Download the
`app-debug` artifact for the debug APK or the `pbm-<date>-<commit>` artifact for
the optimized APK from the run's **Artifacts**. You can also start the same
workflow manually from the **Actions** tab. Builds from the default branch use
the release signing key when configured; builds from pull requests and other
branches use a temporary key and need the previous app uninstalled first.

To publish a release, open the repository's **Actions** tab, pick **Release**,
click **Run workflow** and enter a version such as `v0.2.0` (or push that tag).
`.github/workflows/release.yml` tests and builds the app and creates a GitHub
release with the APK, using `docs/releases/<version>.md` as release notes if
present.

The app's version comes from git, so nothing has to be edited for a release. A
release is named after its tag (`0.1.7`); any other build after the commit it was
made from (`0.1.7-3-g1a2b3c4` is three commits after `v0.1.7`, and
`git checkout v0.1.7-3-g1a2b3c4` gets its code). **Settings → General** and crash
reports show it. The version code follows from it (`0.1.7` is 107000, three
commits later is 107003), so later builds always install over earlier ones.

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

### In short

PBM is one app module in Kotlin and Jetpack Compose, with Media3 for playback. Everything
runs in one process: the screens, the playback service, the home-screen widget, and what
cars see.

```
 folder of music files                                       ExoPlayer ── CrossfadeSink ── phone
        │ FolderTrackSource                                      ▲
        ▼                                                        │ listeners: ManualQueue, QueueKeeper,
 LibraryViewModel ──StateFlow──► screens ◄──StateFlow── PlayerViewModel     SkipFailedTracks, …
        │                        (MusicApp)               │ MediaController        │
        │ SharedLibrary              │ callbacks,         ▼                        │
        ▼                            ▼ PlayerActions    PlaybackService ───────────┘
 cars, assistants, widget ─────────────────────────────► SessionCallback, SteadyPlayer
```

- **State flows one way.** A view model exposes a `StateFlow` of an immutable UI state;
  screens are stateless composables that show it and report events through callbacks or
  `PlayerActions`. Screens know nothing of Media3.
- **`PlaybackService` owns the player.** The app talks to it like any other app would, with a
  Media3 `MediaController` (inside `PlayerViewModel`), plus a few commands of its own for the
  queue (`QueueCommands`). Media3's playlist *is* the queue; PBM keeps no second one.
- **`PbmApplication` holds what the parts share**, each made when first used: favorites,
  settings, the library for cars and widget, play history, skipped songs, lyrics from the
  current file. There is no dependency injection framework: with one module and about a dozen
  shared objects, a class with `lazy` properties does the job.
- **Files, not a database.** Everything is small enough to be read whole (thousands of songs
  are a few MB of JSON), so it's kept in JSON files that are replaced in one step.
- **One of each.** Settings, favorites and the play history each have one owner with a
  `StateFlow` that everyone follows. Nobody keeps a copy to write back later: a change is a
  function of the current value (`settings.update { it.copy(…) }`).

### Where things are

```
PbmApplication           what the parts share (see above); starts the crash log, makes the
                         image loader
MainActivity             the app, or the crash report first if it keeps crashing at launch

data/                    where songs come from, and how they are organized
  Track                  one song, as the whole app knows it
  TrackSource            interface: suspend fun loadTracks(previous, onProgress)
  FolderTrackSource      SAF folder scan + tag reading (MediaMetadataRetriever); finds each
                         folder's cover image and lyrics files
  DateAdded              keeps each song's "date added" across rescans
  MusicLibrary           groups songs into Albums and Artists (pure Kotlin)
  ArtistRules            how artist tags are read (ArtistNames): featuring words, "&", ","
  SortPrefixes           words and symbols skipped when sorting ("The", quotes, …)
  LibrarySort            SortOrder, the sort keys, and the fast-scroll letter in each order
  SearchText             what a search matches
  Favorites              FavoriteSongs (immutable) and FavoritesStore (the app's one list)
  SharedLibrary          the library for cars and widget
  TrackCache             the last scan
  LibraryPreferences     music folder and sort orders
  JsonFiles              JsonFile, and songs to JSON and back
  ArtworkSource          where a picture comes from: an image file or a song's tags
  Lyrics                 reads lyrics with times (LRC) and without
  Waveform               a song's loudness at a few hundred moments, for the waveform seek bar

playback/                the player
  PlaybackService        puts the player together, and stops or keeps playing when closed
  SessionCallback        who may do what; starts lists; answers cars
  SteadyPlayer           the player as the system sees it: a seek or skip isn't a pause
  ManualQueue            edits the queue: requests, jumps, moves
  QueueCommands          what the app asks ManualQueue for
  QueueKeeper            saves and restores the queue (QueueStore: the files)
  PlaybackHistory        the songs that were played, in immutable snapshots
  CurrentFirstShuffleOrder  shuffle order that starts at the chosen song
  PlaybackFailures       SkipFailedTracks, and what it skipped until the user was told
  PlaybackPreloadCache   the first moments of the next three songs, for quick skips
  TagLyrics              the lyrics in the current song's file, which the player reads anyway
  PlayOrPause            what PBM's own play buttons do (app and widget)
  MediaItems             Track <-> Media3 MediaItem, and the occurrence ids
  PlayerViewModel        the app's side: MediaController -> PlayerUiState, PlayerActions
  PlayerUiState          snapshot of the player, and PlayerActions: every command of the UI
  QueueOrder             the queue's sections, without copying thousands of rows per skip
  sound/                 between ExoPlayer and the phone: SoundPlayback (where Media3 gets
                         them), CrossfadeSink (two outputs that can overlap) with SoundQueue,
                         CrossfadePlanner and CrossfadePlan (which songs, how long),
                         PatientAudioRenderer (a broken next song doesn't cut the current
                         one), SoundProcessor (volume leveling and equalizer), ReplayGain,
                         Equalizer, SoundSettings, SystemEffects (the phone's own)
  browse/                the library for cars and assistants: Browsing (keeps the current
                         tree), BrowseTree (folders, search, what a request plays),
                         ArtworkProvider (covers for the car)

ui/
  MusicApp               root: navigation (Routes), mini player, messages, what gestures open
  Transitions            how screens move between each other
  SongActions            what the song rows' swipes, selections and hearts do
  library/               LibraryViewModel -> LibraryUiState; LibraryScreen (top bar, search,
                         selection) with LibraryTabs (the four lists) and LibraryStatus
                         (loading, empty, error); AlbumScreen, ArtistScreen
                         (DetailScaffold); rows and cards, SortButton, LibraryLabels
  player/                NowPlayingScreen (PlayerSetup: how the user wants it) with its
                         layouts (portrait, wide, TabletopNowPlaying,
                         SplitNowPlaying), NowPlayingArtwork (the covers under the finger),
                         LyricsView, PlayerControls, SeekBar; QueueSheet with
                         QueueReturnButton; MiniPlayer; PlayerGestures (which gesture does
                         what, GesturePlace: what works where, drag helpers),
                         PlayerButtons, PlaybackFailureMessage
  player/style/          how Now Playing looks: PlayerStyle (the four choices),
                         SkipAnimation (cover poses), CoverLayer, StyledCover and
                         CoverOutlines (cover shapes), SeekTrack, PlayerBackdrop,
                         PlayClock (motion while music plays), RememberWaveform
  settings/              SettingsPreferences (the app's one SettingsState, saved),
                         GestureSettings (the table of gestures), the settings pages, the
                         player style page with its live preview; Backup, run by
                         BackupViewModel so that turning the phone doesn't interrupt it
  components/            shared pieces, see below
  diagnostics/           crash report dialog and menu, CrashReportsViewModel
  theme/                 PbmTheme (dynamic color on Android 12+)

widget/                  the home-screen widget: PlayerWidget (its buttons, which start the
                         player if need be), PlayerWidgets (draws it; res/layout/widget_*)
diagnostics/CrashLog     saves crash and freeze reports for sharing from the phone
```

### The data

| Type | What it is | Made by |
| --- | --- | --- |
| `Track` | One song: address, tags, length, cover image, file dates. `id` is its address, `key` a short name for it (cars, widget) | `FolderTrackSource`, or read back from a file |
| `Album`, `Artist`, `MusicLibrary` | The songs grouped; the library finds any of them by id | `LibraryViewModel.derive`, `SharedLibrary.current` |
| `LibraryUiState` | The library as the screens show it: sorted lists with their rails, favorites, scan progress, errors | `LibraryViewModel` |
| `SortOrder<K>`, `SongSortKey`, `AlbumSortKey`, `ArtistSortKey`, `FavoriteSortKey` | A sort key and a direction | `LibraryPreferences` |
| `Favorite`, `FavoriteSongs` | A hearted song with its tags; all of them in the order they were hearted | `FavoritesStore` |
| `PlayerUiState` | Snapshot of the player: song, modes, the queue's sections | `PlayerViewModel` |
| `QueueEntry`, `QueueSection` | A row of the queue (`entryId` names the occurrence, `trackId` the song), and which part it is in: Played, UpNext, Playlist | `QueueOrder`, `PlaybackHistory` |
| `HistoryVisit` | A song that was played, up to 1,024 of them | `PlaybackHistory` |
| `QueueStore.SavedQueue`, `QueueStore.Modes` | What is restored when the service starts | `QueueStore` |
| `PlayRequest` | What a car's pick or a spoken request plays: songs, where to start, shuffle or not, a name | `BrowseTree` |
| `SettingsState` | All settings; holds `PlayerGestures`, `SoundSettings`, and `AppearanceSettings` with the `PlayerStyle` and `PlayerButtons` | `SettingsPreferences` |
| `TrackActions` | What a song row can do: its swipes, and what a selection offers | `SongActions` |
| `CrossfadePlan` | Which two songs cross, and for how long | `CrossfadePlanner` |
| `CoverPose` | Where and how a cover is drawn at some distance from the page being shown | `SkipAnimation` |
| `Lyrics`, `Waveform`, `ReplayGain` | Read from one song's file | `parseLyrics`, `WaveformReader`, `ReplayGain.kt` |
| `ArtworkSource` | Where a picture comes from: an image file, or a song's tags. Any `Artwork` takes one | `Track.artwork`, `MediaItem.artworkSource()` |

### What is kept on the phone

| Where | What | Written by |
| --- | --- | --- |
| `files/library_cache.json` | The last scan, for an instant library on launch | `TrackCache` |
| `files/favorites.json` | Hearted songs | `FavoritesStore` |
| `files/queue.json`, `files/queue_history.json` | The playlist with its shuffled order; the played songs | `QueueStore` |
| `files/crash_reports/` | The 10 newest crash and freeze reports | `CrashLog` |
| preferences `library` | Music folder, sort orders | `LibraryPreferences` |
| preferences `playback` | Current song and position, shuffle, repeat, the queue's name | `QueueStore` |
| preferences `settings` | All settings, enums by their name | `SettingsPreferences` |
| `cache/artwork-thumbnails/` | Small copies of embedded pictures (100 MB) | Coil, `EmbeddedArtworkFetcher` |
| `cache/audio-preload/` | The start of the next songs (8 MB) | `PlaybackPreloadCache` |
| `cache/waveforms/` | Loudness of the last 400 songs shown | `WaveformReader` |

The JSON files have a version number; one that can't be read counts as missing. The user can also save a
backup (`Backup`): settings, sort orders and favorites in one file. Android's own backup is off,
because the permission to read the music folder can't move to another phone.

### The library

`FolderTrackSource` lists the folder on the IO dispatcher and matches the files to the
previous scan on Default; the view model dedupes and dates the songs on Default too, so a
launch rescan of thousands of songs keeps the main thread free. Only new and changed files
are opened for their tags.

`LibraryViewModel` keeps the scanned songs, the favorites and the sort orders as its input and
derives everything the screens show from them (`derive`): grouping and sorting run on a
background thread, and only again when their input changes. `ArtistNames` reads each distinct
artist tag once, when the library is built. Each sorted list in `LibraryUiState` travels with
its alphabet rail (`AlphabetSections`), made with the list on a background thread; search
results get theirs in the background. Albums belong to their album artist, and artist pages
list those; a guest performer without an album has no page.

A scan changes the library state with every file, so `MusicApp` never reads it directly: it
passes lambdas (`LibraryScreen(state = { … })`) or values derived from it, and the navigation
graph captures only states and remembered callbacks. Pass new library or player values the
same way, or every scan step recomposes the app and rebuilds the graph
(`MusicAppRecompositionTest`). List rows use `ListRow` instead of Material's clickable
`ListItem`, which sets up eight animations per row.

Finding the picture inside an audio file is slow on a phone (storage provider, then media
service), so `EmbeddedArtworkFetcher` keeps a 640 px copy in Coil's disk cache for requests up
to that size. The key holds the file's last-modified time from the scan, so an edited file
gets a new copy; sources without one (the player's queue) always read the file. Each copy ends
with a checksum, because files written just before a power loss can come back empty or
zero-filled.

Favorites are a list of their own rather than a mark on `Track`: songs come from scans, which
must be free to forget and find them again. Each `Favorite` keeps the song's tags besides its
address. After a scan, one whose file is gone is matched to a song with the same title, artist
and album and about the same length (`FavoriteSongs.relinkedTo`); without a match it stays,
unseen, in case the file comes back.

Cars and assistants see the same library through `SharedLibrary`: what the app shows or, when
only the player runs, the last scan. `BrowseTree` turns it into folders and answers what a pick
or a spoken request plays. Its ids are listed in its documentation; `SearchText` makes a search
find the same songs there as in the app.

### Playback and the queue

`PlaybackService.onCreate` puts the player together from small classes, most of them a
`Player.Listener` with one job. They follow the ExoPlayer itself; only the media session sees
it through `SteadyPlayer`. `SessionCallback` decides who may do what: PBM itself everything,
cars and trusted apps the library and playback, the system's media controls playback without
the queue, and any other app only what is playing.

The playlist holds two kinds of songs: those of the list the user started (the *context*), and
one-time *requests* added to the queue. `ManualQueue` keeps the requests right behind the
current song, in the natural as well as the shuffled order, and removes each once it has
played. Every song in the playlist has an occurrence id in its media item's extras
(`queueEntryId` or `contextEntryId`), so the same song can be there twice, and every edit of the
UI names a row by that id. Edits change the playlist in place, which keeps the current song's
buffer. Songs that were played become rows of `PlaybackHistory`, which can be edited too and is
what a tap on a played row replays: the rows after it are scheduled as requests, ahead of the
others. (If history and playlist agree and there are no requests, the row before the current
song is reached with Media3's own backward seek.) `QueueModelTest` checks all of this against
plain lists with random commands.

`QueueKeeper` saves the queue when it changes and the position often, and restores both when the
service starts, unless something else was started meanwhile.

Shuffle starts at the chosen song and plays every other one once (`CurrentFirstShuffleOrder`).
Turning it off goes on in list order from the current song.

Closing the app from recents calls `PlaybackService.onTaskRemoved`. Unless the user turned on
**Keep playing after closing the app**, it calls Media3's `pauseAllPlayersAndStopSelf()`;
otherwise Media3's default keeps playing.

After every seek and skip, ExoPlayer is "buffering" for a few milliseconds. Media3 passes that
on to the system, where apps that follow the media controls took it for a pause: with KDE
Connect, a PC showed "now playing" on every seek. The session therefore gets a `SteadyPlayer`
around the ExoPlayer. It keeps saying "playing" while a song is interrupted for less than a
second; a song that really has to load (from a cloud drive) still says so. Pauses, song changes
and new positions are passed on at once.

`PlayerViewModel.position` carries the playback position apart from `PlayerUiState`: refreshes
set both, and the half-second ticker, which runs only while the position is collected, sets
just the position. `MusicApp` passes it to Now Playing and the mini player as a lambda, read
only while drawing (`rememberSmoothPosition`, `rememberLivePosition`), so a tick recomposes
nothing. The seek bar's Material slider moves once a second (its value is what TalkBack
reads); its track and thumb are drawn at the smooth position.

### Sound

ExoPlayer plays one song at a time, and Media3 has no crossfade. PBM adds it at the
last step, where decoded sound is handed to the phone: `CrossfadeSink` is an
`AudioSink` around two of Media3's `DefaultAudioSink`s ("voices"). Near a song's end it
takes the rest of the sound at once and queues it, so ExoPlayer goes on to decode the
next song, whose sound waits in the other voice. When the crossfade is due, the second
voice starts, the volumes cross (their squares add up to 1, so the music stays equally
loud) and the second voice's position is reported, which makes ExoPlayer move on. For
the rest of the app the song has simply changed a little early: there is one player,
one queue and one history entry. Two other designs were weighed. A second ExoPlayer for
the old song's end would have to be kept in step with the first (focus, volume,
speed, errors, the media session) and could click at every handover. Mixing the two
songs into one output needs its own resampler, because an output has one sample rate.
What the design costs: ExoPlayer starts to decode the next song only 10 seconds before
the end, so for crossfades above 8 seconds the position runs up to 3 seconds ahead
during the song's last half minute (`CrossfadeSink.reported`), and up to 16 MB of sound
are held for a moment. `CrossfadePlanner` decides on the main thread; without a plan every
call passes straight through to one voice, exactly as without PBM's code.

ReplayGain needs no library scan: ExoPlayer reads a file's tags when it opens it and
hands them over with the sound, and the gain changes at the song's first sample. The
equalizer is PBM's own (`EqualizerFilter`), because Android's effects differ from phone
to phone and some can't be used at all. It lowers everything by the strongest boost, so
nothing is cut off. Both voices share one audio session, so an outside equalizer hears
both songs of a crossfade.

Because the next song is opened many seconds early, `PatientAudioRenderer` (Media3's
audio decoding with one addition) keeps a file that can't be decoded to itself until the
current song has been heard to its end. Known limit: if you change what plays next in the
last 30 seconds before a crossfade of 9 seconds or more, the current song may jump ahead
by up to 3 seconds.

### Now Playing

Player styles are drawn, not composed. A `SkipAnimation` is a function from one
number, a cover's distance from the page being shown, to its `CoverPose` (place,
turn, size, shade, depth). The finger, a spring or a fling moves that number, so
one description covers swipes, buttons, "previous" and a change of mind halfway,
and a spring takes over the finger's speed. Poses are applied while placing the
cover's layer (`Modifier.coverPlace`). Motion that goes with the music (records,
waves, lights) reads a `PlayClock` while drawing: it asks for frames only while
music plays, winds down like a turntable, and stands still when Android's
animator duration scale is 0 (also when that changes meanwhile) or a full-screen
queue covers the player. So neither recomposes anything. To add an option, add
an enum entry and its branch; the settings page lists the entries and draws
their thumbnails with the same code.

The waveform uses Android's `MediaExtractor` and `MediaCodec`: Media3's own
extractor for this lives in a separate library, and one more dependency isn't
worth it for a seek bar. It decodes 320 short moments, about a minute of audio
at most, instead of the whole song. The decoder is told times that run on
without gaps (`Moments`): Android's MP3 decoder counts samples from the first
time it is given and ignores the rest, so with the real times every sound would
land near the song's start. If a song can't be read, the bar stays a row of
dots, still seeks, and doesn't try again until the app restarts.

Over the moving backgrounds lies a veil of the surface color, just strong enough
for text to keep a contrast of 4.5:1 on that cover (`veilFor`).

Tabletop Now Playing uses the window bounds of the horizontal folding feature
reported as `HALF_OPENED` by Jetpack WindowManager in landscape. The hinge
bounds place both panes and keep the open queue below the fold.
[Android Developers' guide to foldable postures](https://developer.android.com/develop/adaptive-apps/guides/foldables/learn-about-foldables)

The unfolded layout is chosen in `MusicApp` from the window size and Jetpack
WindowManager's folds (`isSplitPlayerWindow`): at least 600 dp wide, and either
portrait or with a vertical fold. It doesn't depend on the current screen, so
the layout doesn't change while the player slides away. `PlayerSplitState`
holds the divider position as the player's share of the width and is kept in
`MusicApp` with `rememberSaveable`, so it survives closing the player, rotation
and folding. `splitSettleTarget` snaps a released divider to the nearest of
`SPLIT_STOPS` (0, 1/3, 1/2, 2/3, 1), or one stop along a fling. `SplitPanes`
never lays a pane's content out narrower than a third of the width: a pane
closing past that slides its content out of view instead of squeezing it, and
a hidden pane isn't composed.

### Reusable pieces

Look here before writing something new:

- `JsonFile` (data): a JSON file that is replaced in one step and survives a power loss. Two
  users of the same file don't get in each other's way.
- `SearchText` (data): what "matches" means, ignoring case and accents.
- `Track.toMediaItem()` / `MediaItem.toTrack()` (playback): the only way songs become media items.
- `Player.upcomingIndices()`, `Timeline.playOrder()` (playback): the queue in the order it plays,
  whatever shuffle and repeat are set to.
- `ListRow`, `TrackRow`, `AlbumCard`, `ArtistRow`: rows. `SwipeableTrackRow` adds the swipes, and
  offers them to screen readers.
- `FastScrollbar` with `rememberFastScrollTarget`, `AlphabetIndex`: for any list or grid.
- `IdSelection` / `rememberIdSelection()`: a multi-selection that survives rotation.
- `IndexedLibraryTab`: the frame of a library tab (pull to refresh, shuffle button, letters or
  scrollbar). `DetailScaffold`: that of the album and artist pages.
- `Artwork` for any picture, `PlayerArtwork` helpers for the player's big ones (loaded early, in
  one size), `rememberArtworkColor` for a cover's main color.
- `gestureAccessibilityActions`: the gestures of a place as screen-reader actions.
- `SnackbarHostState.showNow`: a message that replaces the one on screen instead of waiting.
- `DragOffset` / `rememberDragOffset()`: something that follows a finger and springs back.
- `Motion.kt`: the easings and durations everything moves with, `pressScale`, `rememberSmoothPosition`.
- `PlayClock`: time that runs while music plays, for drawing.

### References

- [Media3](https://developer.android.com/media/media3): ExoPlayer, `MediaLibraryService`,
  `MediaController`. Its documentation leaves much open; the source is the reference (Gradle
  downloads the `-sources.jar` files).
- [Android for Cars: media apps](https://developer.android.com/training/cars/media), the browsing
  and voice requests behind `BrowseTree`.
- [Foldable postures](https://developer.android.com/develop/adaptive-apps/guides/foldables/learn-about-foldables),
  for tabletop Now Playing and the split screen.
- [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files):
  how PBM reads a folder without a storage permission.
- [ReplayGain 2.0](https://wiki.hydrogenaudio.org/index.php?title=ReplayGain_2.0_specification) and the
  [Audio EQ Cookbook](https://www.w3.org/TR/audio-eq-cookbook/), for volume leveling and the equalizer.
- [LRC](https://en.wikipedia.org/wiki/LRC_(file_format)), the format of lyrics with times.

## Tests

`./gradlew testDebugUnitTest` runs everything on the computer: there are no tests that need a
phone. Robolectric stands in for Android, so the tests use the real `PlaybackService`,
ExoPlayer, Media3 controllers and Compose screens; only the sound output, the file decoders
and the picked folder are imitated. What that can't show is on the manual checklist below.

`ScreenRenderTest` writes pictures of the screens to `app/build/screenshots/`, and
`PlayerStyleRenderTest` and `SkipAnimationRenderTest` film strips of every player style, light
and dark and in every layout, to `app/build/screenshots/styles/`. Look at them after changing
how something looks.

### Helpers

| Helper | What it's for |
| --- | --- |
| `testing/FakeDocuments` | A folder as the system's file picker would return it, in memory; files can fail, vanish or have contents |
| `testing/SilentSong`: `silentSong`, `numberedSong` | Real, playable sound files; the numbered one shows which sample was played when |
| `testing/TaggedMp3`: `taggedMp3` | An MP3 with the tags you give it |
| `testing/PlaybackServiceBinding`: `startBindablePlaybackService` | The real playback service, reachable for a `MediaController` |
| `testing/Controllers`: `ownSession`, `connectNotificationController` | The running service's session as PBM or the notification gets it |
| `testing/WaitUntil`: `waitUntil`, `PLAYER_STEP` | Waits for other threads and the main looper; with `PLAYER_STEP`, the player's time passes too |
| `testing/FakeSpeaker`, `ClockSpeedSpeaker` | The phone's sound output: one records every sample, the other plays at a phone's speed |
| `testing/FakeDecoder`: `encodedSong` | The phone's decoders, for files that aren't plain samples |
| `testing/NativeBuffersRule` | Needed by every test that draws (`GraphicsMode.NATIVE`), or the test process can abort |
| `data/RealisticLibrary`: `realisticLibrary(n)`, `medianMs` | A large library with uneven albums and names, and a stopwatch |
| `ui/CompositionCounter`, `ui/player/RecompositionCounter` | Count what composes: every composable, or one screen's parts |
| `ui/player/style/StyleLab` | Draws player styles frame by frame |

### Library and files

- `FolderTrackSourceTest`: the real folder scan against an in-memory document provider:
  subfolders, hidden files, playlists, tags and fallbacks, unreadable folders, progress, cover
  images, disc folders, and rescans that skip unchanged files and retry unreadable ones.
  `AudioFileRuleTest`: what counts as an audio file. `LargeFolderScanTest`: a rescan of 3,000
  songs stays off the calling thread, and a folder's songs share one cover address.
- `LibraryViewModelTest`: the scan's states (first scan with progress, cached list while
  refreshing, lost access, empty scans) with a fake `TrackSource`, and sort orders that apply
  and are remembered, also during a scan. `LibraryBackgroundWorkTest`: sorting and checking
  stay off the main thread. `DateAddedTest`: songs keep their "date added".
- `MusicLibraryTest`, `LibrarySortTest`, `PathOrderTest`: grouping, disc and track order, and
  every sort key in both directions, unknown values last. `ArtistRulesTest`,
  `ArtistNamesTest`, `SortPrefixesTest`: featuring words, separators, names never split, words
  skipped when sorting.
- `JsonFileTest`, `TrackCacheTest`, `QueueStoreTest`: files that are damaged, cut short, from an
  older version, or read and written at the same moment.
- `FavoritesTest`: hearts survive restarts, moved files, missing memory cards and damaged
  entries; undo puts songs back where they were. `BackupTest`: every setting, sort order and
  favorite comes back, also when the songs moved; broken values change nothing they shouldn't.
- `LyricsTest`, `WaveformTest`: lyrics with times, offsets, repeated lines and older text
  encodings; loudness from samples of every format, and its cache (Robolectric can't decode
  audio, so real files are on the checklist).
- `ArtworkLoaderTest`, `ArtworkColorTest`: embedded pictures are read a few at a time and, after
  a restart, come from the small copies on disk; an edited file or a damaged copy is read again.
- `CrashLogTest`, `CrashReportsUiTest`, `CrashReportsViewModelTest`: crash and freeze reports,
  the newest kept, a share text far below Android's limit, and what counts as crashing at launch.

### Playback and the queue

- `QueueModelTest`: 8,000 random queue commands (add, remove, move, replay, skip, previous,
  shuffle, repeat, clear) on the real player keep all four parts of the queue equal to plain
  lists edited the same way. Add every new queue command here.
- `ManualQueueTest`, `PlaybackHistoryTest`: replay order after a jump in shuffle, one playlist
  edit however many songs move, the shuffle order left alone while shuffle is off, and the
  limit of the history.
- `PlayerViewModelTest`: the app's side, driving the real service through a real
  `MediaController`: commands before it is connected, play and shuffle, edits, jumps and
  duplicates in a queue of 3,200 songs, and the position's own flow.
- `PlaybackServiceTest`: saving and restoring the queue, and unreadable files, which are skipped
  at most 10 in a row and never recorded as played. `CloseFromRecentsTest`: closing the app
  stops playback unless the setting says otherwise. `TagLyricsTest`: lyrics from the tags of
  every file type.
- `CurrentFirstShuffleOrderTest`, `ShuffleWithExoPlayerTest`, `AlbumShuffleTest`: the order
  starts at the chosen song, plays each other one once, and keeps shuffled albums whole.
- `SystemMediaControlsTest`: what the notification and other apps are told. No queue copies on a
  song change, no pause when seeking or skipping, a real pause and a slow file reported as they
  are, and what the play button does at the queue's end. Songs last as long here as on a phone.
- `CarBrowsingTest`, `BrowseTreeTest`: a Media3 browser on the real service browses, plays,
  shuffles, searches and hears of new favorites; no list is longer than Android lets through and
  no song is missing; what spoken requests play; and what strangers don't get to see.
- `PlayerWidgetTest`, `WidgetRenderTest`: the widget with the real service, also when nothing
  runs; every layout while playing, paused and empty, on Android 11 and 16; and every size in
  light, dark and wallpaper colors without anything cut off.

### Sound

- `CrossfadePlaybackTest`: real files, a real ExoPlayer and `FakeSpeaker`. Every crossfade is as
  long as set and loses nothing; album pairs and crossfade "off" are gapless to the sample;
  pausing, seeking, skipping, queue changes, short songs, different sample rates, files that
  can't be decoded and an output that fails all work in the middle of one.
- `CrossfadePlanTest`: which songs continue an album. `ReplayGainTest`, `SoundProcessorTest`:
  gains from every file type, and what leveling and the equalizer do to the sound.

### Library screens

- `FavoritesTabTest`, `LibrarySearchTest`, `LibraryRescanTest`, `AlbumShuffleButtonTest`,
  `LibraryScrollToTopTest`: the tabs, the search, rescans and the shuffle button.
- `SelectionRestorationTest`, `DetailTrackSelectionTest`, `TrackRowGestureTest`: selections on all
  six lists (they survive rotation, folding and a trip to Now Playing) and row swipes.
- `FastScrollbarTest`, `LibraryFastScrollTest`, `FastScrollTouchThroughTest`, `AlphabetIndexTest`,
  `AlphabetRailTest`: scrubbing 3,200 songs in every sort order, and touches that must reach what
  is under the rail.

### Player screens

- `PlayerLayoutsTest`: on a phone, on its side, unfolded and half folded, the player plays,
  skips, seeks, hearts and closes the same way, and has buttons when the artwork is off.
- `PlayerGesturesTest`: every gesture, what it is set to, a flick back the other way, a song
  change in the middle of a drag, and the screen-reader actions. `SeekBarGestureTest`: both seek
  modes in every seek bar style.
- `NowPlayingArtworkTest`, `LyricsViewTest`, `PlaybackFailureMessageTest`: the cover, the lyrics
  and the message about songs that couldn't be played.
- `QueueSheetTest`, `QueueReturnButtonTest`: dragging between the queue's sections, removing and
  selecting rows, and **Back to now playing** in a queue of 3,000 songs.
- `SplitPlayerTest`, `SplitDividerTest`, `TabletopFoldTest`, `TabletopSlideTest`: which windows
  get which layout, and the divider between player and queue.
- `SkipAnimationTest`, `StyledPlayerTest`, `SongChangeTest`, `StyleDrawingTest`, `PlayClockTest`:
  covers rest straight and never jump, everything moves on from where it was when the song
  changes, outlines stay in their place, text keeps a contrast of 4.5:1, and motion stops
  when it should.

### Settings

- `SettingsPreferencesTest`: any combination of settings comes back as it was saved, under the
  names that phones and backups already hold; an unknown value falls back to the usual one, and
  everyone who follows the settings sees a change at once.
- `SettingsRowsTest`: every row changes its own setting and no other. `GestureSettingsTest`,
  `GeneralSettingsTest`, `SoundSettingsTest`, `PlayerStyleSettingsTest`: what each page offers.

### The whole app

- `AppFlowTest`: the real activity, view models and service with a folder from an in-memory
  document provider: scan, play, browse, search, Back (also predictive), the mini player's
  gestures, tabletop and unfolded phones, lyrics, backup, and requests from the assistant.
- `LaunchTest`: the app opens when the next song was deleted, the memory card is gone, or any
  saved file is empty, zero-filled or cut short, as after a dead battery.
- `MenuTransitionsTest`: opening and Back are the same motion, frame by frame.

### Speed

- `MusicAppRecompositionTest`, `PositionTickRecompositionTest`, `TrackRowCostTest`: count what
  recomposes. A scan's progress runs only the progress line, a song change only the rows it
  touches, a position tick nothing, in any player style; a list row runs at most 31 composables.
- `LibrarySpeedTest`: building, sorting and searching 3,000 and 10,000 realistic songs, also with
  many tags missing.

## TODO

Independent tasks: each can be picked up on its own. "Start here" names the
code to change.

### From device testing (v0.1.0)

Reported on a phone with a 2000+ song library.

- [x] **Scrolling the song list lags badly with 2000+ songs.** Every row set up
  Material's eight `ListItem` animations and two of our own. Rows are now plain
  (`ListRow`), and only the playing row animates: scrolling through 3,000 songs
  runs 30 composable functions per row instead of 66, allocates 196 KB instead
  of 382 KB, and takes 1.8 ms instead of 2.4 ms (JVM, debug). Check on the
  device with a release build (item 39).
- [x] **Album art loads slowly at this scale.** Art is loaded and cached by
  Coil, folder images are used when present, songs of one album share one
  image, and at most four files are opened at once. Small copies (640 px) of
  embedded pictures are now kept on disk: after a restart, 40 covers open no
  audio files (it was 40) and decode in 2.5 ms each instead of 6 ms (JVM, 160 px
  rows). Check on the device (item 38).
- [x] **The app crashed at every launch** after the phone's battery died. It
  crashed whenever one of the next three songs in the saved queue couldn't be
  found: opening a missing file through a picked folder throws
  `IllegalArgumentException`, which `PlaybackPreloadCache` didn't expect.
- [x] **Now Playing sits too low.** The controls are too close to the bottom
  edge, and there is a noticeable gap between the "Now playing" label and the
  top of the artwork. Start here: the portrait layout in `NowPlayingScreen`
  (artwork box and spacing around `NowPlayingDetails`).
- [x] **Closing the app from recents stops playback.** A playback setting
  keeps it playing instead.
- [x] **Reveal the list behind the mini player during a drag.**
- [x] **Reverse the opening transition on Back from submenus.**
  System Back from a settings submenu returns to the settings hub with the
  opening slide and fade in reverse. Predictive Back follows the same motion.
- [x] **Playback options and feedback.** Shuffle play can reset the queue, cover
  art animates on pause and resume, the pause badge persists, and the seek bar
  has an optional relative mode.
- [x] **Edit the playback queue.** Reorder or remove played and upcoming rows,
  and move or remove a multi-selection.
- [x] **Keep queue order on jumps.** Record skipped rows in **Played** on
  forward jumps and replay intervening rows from **Up next** on rewinds.
- [x] **Transfer and swipe queue rows.** Drag between all three editable
  sections and configure both queue-row swipes.
- [x] **Tabletop playback on foldables.** Keep artwork and track details above
  the fold and transport, 10-second seek, and queue below it.
- [x] **Unfolded player and queue side by side,** with a draggable divider that
  resizes them or shows either one full screen.
- [x] **Getting the split screen back clashed with the back gesture.** With one side
  full screen, the handle waited in a 12 dp strip at the edge: a swipe beside it
  went back, and one on it couldn't. A button at the top replaces it.
- [x] **Show the active sort in the fast scroller.** Date, year, and count sorts
  use a proportional thumb and matching preview. The alphabet changes direction
  with the text sort.

### Library

- [x] **Select songs on album and artist pages.** Library song rows have square
  edges, and adding a collection or selection to the queue shows confirmation.
- [x] **Favorites.** Heart songs, whole albums and selections; a tab with only them.
- [x] **Lyrics** from `.lrc` files and tags, following the music.
- [ ] **More sort keys** (duration, file name…).
  Start here: add the key to the enum in `LibrarySort` (`SongSortKey` and, for the
  Favorites tab, `FavoriteSortKey`), its comparator in `sortSongs` / `sortAlbums` /
  `sortArtists`, and its label in `LibraryLabels` (`sortLabel`).
- [ ] **Playlists.**
  Start here: a store in `data/` like `FavoritesStore` (a `JsonFile`, and songs found again
  after a rescan the way `FavoriteSongs` does it), and a new route in `Routes` with its page
  in `MusicApp`. A car gets them as one more folder in `BrowseTree`.
- [ ] **Artist settings**: let the user edit the featuring words, separators,
  "maybe" separators, names never split, and the words and symbols ignored when
  sorting ("The", "A", other languages' articles, quotes, ellipses); or list a
  song under every artist it names, or group by album artist. The same sort
  words and symbols for song and album titles are a `SortPrefixes` value too
  (`MusicLibrary.titleSortPrefixes`, set through `LibraryViewModel`'s
  `Input.titleSortPrefixes`).
  Start here: `ArtistRules` (every rule is a list there; pass the chosen rules
  through `LibraryViewModel`'s `Input.artistRules`); grouping is in `MusicLibrary`.
- [ ] **Artist pictures** (today an artist shows their first album's cover).
  Start here: `Artist.artwork`.
- [ ] **Folders and Genres tabs.**
  Start here: a new `LibraryTab` entry and page in `LibraryScreen`; group in
  `MusicLibrary` (`Track.folder` already exists; genre needs a new `Track` field).
- [ ] **More than one music folder.**
  Start here: store several tree uris in `LibraryPreferences`, merge several
  `FolderTrackSource`s into one `TrackSource`, and cache per folder in
  `TrackCache`.
- [ ] **Device-wide (MediaStore) or network library.**
  Start here: implement `TrackSource` and pass it as `LibraryViewModel`'s
  `sourceFor` (see `LibraryViewModel.Factory`).
- [ ] **More song info** (genre, composer…).
  Start here: add a field with a default value to `Track`, read it in
  `FolderTrackSource.readTags`, store it in `JsonFiles` and `MediaItems`, and raise
  `TrackCache.VERSION` so that songs already scanned are read again.
- [ ] **More file types.**
  Start here: `FolderTrackSource.isAudioFile` (and `AudioFileRuleTest`).

### Look and feel

- [x] **Gesture settings.** Choose what each configurable gesture does,
  including queue-row swipes and 10-second seek actions.
- [x] **Back to now playing.** A button in the queue that returns to the current
  song once it is scrolled off screen.
- [x] **Player styles.** Cover shapes, skip animations, seek bars and
  backgrounds for Now Playing, with a live preview in the settings.
- [x] **Button settings.** **Settings → Appearance** shows Now Playing's close
  arrow, play/pause and skip buttons, and the mini player's skip button again.
- [ ] **Choose between folder images and embedded pictures** (folder images
  win today), or more cover file names.
  Start here: `Track.artwork` and `FolderTrackSource.coverPriority`.
- [ ] **Per-song menu** (details, go to album or artist…). Play next and add to
  the end of the queue are swipes already; a menu would make them easier to find.
  Start here: `TrackRow` (its end shows the playing bars, the heart and the length today).
- [ ] **More buttons on Now Playing** (sleep timer…). The queue already opens
  from **Up Next**.
  Start here: `NowPlayingScreen`'s `topBarActions` slot and `PlayerControlsRow`.
- [ ] **Theme** (colors, typography, shapes).
  Start here: `PbmTheme`.

### Playback

- [x] **Say when a song couldn't be played,** and why, instead of skipping it silently.
- [x] **Crossfade** of 1 to 12 seconds, off between consecutive songs of an album.
- [x] **Volume leveling** from the files' ReplayGain tags.
- [x] **Equalizer**, and a link to the phone's own.
- [ ] **Measure the loudness of files without ReplayGain tags**, so that volume leveling
  works for them too.
  Start here: `Waveform` already decodes parts of a song; `SoundProcessor.expect` takes the gain.
- [ ] **Playback speed.**
  Start here: add the command to `PlayerActions`, implement it in
  `PlayerViewModel`, and expose any new state in `PlayerUiState`.
- [ ] **Remember more playback state** (speed, sleep timer…).
  Start here: `QueueStore.Modes`, which `QueueKeeper` saves and restores.
- [ ] **Resume from headset/Bluetooth buttons after the app was closed.**
  Today the play button does nothing once the player service has stopped
  (app swiped away while paused); opening the app restores the queue.
  Start here: declare `androidx.media3.session.MediaButtonReceiver` in the
  manifest and implement `onPlaybackResumption` in `SessionCallback` from
  `QueueStore`. Media3 requires playback to actually start once the receiver
  launches the service, or Android stops the app, so test with an unplayable
  saved queue on a device.
- [ ] **Custom notification buttons** (shuffle, repeat, heart…). The notification has only
  the standard buttons.
  Start here: `setMediaButtonPreferences` on the session in `PlaybackService`; a command that
  Media3 doesn't have needs a branch in `SessionCallback.onConnect` and `onCustomCommand`.
- [x] **Home-screen widget.**
- [x] **Backup** of settings and favorites to a file.
- [x] **Android Auto**: browsing, search and voice requests.
- [x] **Limit which apps can control playback.** Media3 lets only the system, cars and
  apps with access to notifications control PBM; others see the current song, no more.

### From the code review (December 2026)

A review of the whole codebase found these; the bugs it found are fixed.
Each is independent.

- [x] **Songs queued while nothing plays** become the playing list (like
  any list, repeat and shuffle apply), instead of one-time requests.
- [x] **Letting go after the song changed mid-swipe** settles on the new song
  without skipping. Judging from the cover under the finger instead would send
  "previous" in the common case of dragging the next cover in as a song ends.
- [x] **Play history keeps its newest ~1,000 visits**, so saving it on every
  song change stays quick.
- [x] **Post-listing scan work runs off the main thread.** Matching 3,000
  unchanged songs to the cache used 13–19 ms of the calling (main) thread at
  launch; now under 1 ms. Each folder's cover URI is built once.
- [x] **Each artist tag is read once.** `ArtistNames` reads the library's
  distinct tags when it's built, and a song sort keys each distinct artist and
  album once: building and sorting 3,000 songs by artist went from 50–72 ms to
  24–36 ms (10,000 songs: 159–194 → 75–87 ms).
- [x] **Position ticks stay out of Now Playing and the queue.** The position
  is its own flow (`PlayerViewModel.position`), read only while drawing. Over
  5 s of playback, Now Playing went from 8,317 composable runs to 160, the
  queue and mini player from 2,890 and 520 to none. The seek bar draws every
  frame of its glide but recomposes once a second (it was 60 times a second).
- [x] **Recompose less on library changes.** Each file read during a scan
  rebuilt the navigation graph and recomposed the visible rows. Over 30 progress
  updates, the graph, the library screen and the song list went from 30 runs
  each to none, and song rows from 300 to none. A song change no longer runs the
  library screen, and a setting no longer rebuilds the graph.
- [x] **Simplify.** One row-swipe callback for `TrackRow`'s three callers and
  one helper for the album and artist pages' play/shuffle/queue callbacks;
  before that, dropped `PlayerUiState.artworkUri`, deleted unused gesture
  helpers, and shared one fling threshold, easing (`Emphasized`) and play/pause
  icon.
- [x] **Holding the visible fast-scroll thumb** fast-scrolls. A hold on the
  strip beside the thumb still selects the song under it.

### From the second code review (December 2026)

Architecture, every class, and the tests. What was unclear is a question in `todo.md`.

- [x] **Playing goes on.** Every play button (the app's, the notification's, a headset's, a
  car's) starts a finished queue from its top, or with a song that was added after its end.
  What the queue is from ("Next from …") and shuffle without a queue survive a restart. The
  service no longer crashes when the sound's format changes while the equalizer turns off.
- [x] **Nothing saved is lost.** A file that was saved while something else read it could keep
  its old content (favorites, queue, library). A setting changed right after restoring a backup
  undid the restore.
- [x] **Cars** show albums and artists of more than 200 songs whole, play an album they are
  asked for in order, and find what the app finds (accents, album artists). Apps PBM doesn't
  know can no longer read the queue.
- [x] **Library.** Pull to refresh on every tab, a way to scan again after an empty scan, a
  steady scrollbar in the album grid's year and date orders, and a search that comes back where
  it was. A new message replaces the one on screen.
- [x] **Player and queue.** Play and skip buttons when the artwork is off. The queue stays open
  when the phone is turned, Back ends its selection first, and dragging its first visible row no
  longer scrolls the list. A page isn't opened over itself. The mini player's gestures can open
  the album and the artist, and the settings offer only actions that do something there.
- [x] **Screen readers** get the actions of every row's and the mini player's swipes, and of a
  hidden favorite button on a half-folded phone.
- [x] **Simplify.** One session callback, one way into the queue (`QueueCommands`), one settings
  store, one frame for the library's tabs (`IndexedLibraryTab`), one search (`SearchText`), one
  multi-selection (`IdSelection`), one JSON file class (`JsonFile`). The three largest files are
  split.
- [x] **Tests.** Fewer, and they check more: rules over random settings, sort orders, queue
  commands and covers instead of examples, and tables over all tabs, layouts and pages instead
  of a few of them. A test was removed only if another fails when the code is broken the same
  way. The random covers found text with too little contrast over the moving backgrounds; fixed.

### Release

- [x] **Add the release signing key to the repository secrets** (see "Release
  signing" above). v0.1.0, v0.1.5 and v0.1.6 carry optimized APKs signed with the
  same key, so newer builds install over older ones.
- [x] **Test v0.1.0 on a real device.** Its whole checklist passed (items 1–10
  below), including unplugging headphones while playing (item 7) and adding and
  rescanning a song (item 9).
- [ ] **Test what came after v0.1.0 on a real device.** Not yet confirmed: the
  search button (item 14), the queue and gesture changes (items 22–24), tabletop
  posture on a foldable (item 25), closing from recents (item 26), the unfolded
  player and queue (item 27), the fixes from the code review (items 28–35),
  shuffling albums (item 36), opening the app with a song missing (item 37),
  covers after a restart (item 38), scrolling (item 39), the player styles
  (items 40–44), the queue's return button (item 45), favorites (item 46), the
  message about songs that can't be played (item 47), crossfade, volume leveling and
  the equalizer (items 48–51), lyrics (item 52), Android Auto and voice requests
  (items 53–54), the widget (item 55), the backup (item 56), seeking with KDE Connect
  (item 57) and the fixes from the second code review (items 58–66).
- [x] **Tell releases apart.** Every release up to v0.1.6 called itself 0.1.0
  (code 1), so crash reports couldn't say which one crashed. The version now
  comes from the release tag (see "Build and run").
- [ ] **Target Android 17 (`targetSdk` 37)** after checking its behavior
  changes on a device; this clears lint's `OldTargetApi` warning.
  Start here: `app/build.gradle.kts`.

## Manual test checklist (on a device)

1. First launch shows "Choose your music folder"; picking a folder lists its songs.
2. Kill and reopen the app: the folder and list come back without asking again.
3. Tap a song: it plays, the row is highlighted, the mini player appears.
4. Queue a request, skip a song, then press Shuffle. The new list starts with
   no played songs or requests. Turn off **Clear queue on shuffle play** in
   Settings → Playback and repeat to check that both are kept.
5. Now Playing: tap the seek bar to jump. Enable **Relative seeking**, start
   halfway through a track, and drag from the right end to the middle. The
   position moves toward the start. Check that tapping leaves the position alone.
   Try previous, next, shuffle, and repeat as well.
6. Leave the app: playback continues; notification and lock-screen controls work.
7. Unplug headphones while playing: playback pauses.
8. Pause, swipe the app away from recents, reopen: the same song is shown at
   the same position, paused; Play continues from there.
9. Add a song to the folder and pull down on the Songs list to refresh. It appears without the list blanking,
   and sorting Songs by Date added (reversed) lists it first.
10. Rotate on Now Playing: the landscape layout shows artwork beside controls.
11. Albums tab: albums show their `cover.jpg` (or embedded art); open one: songs
    are numbered in track order, multi-disc albums show "Disc 1", "Disc 2".
12. On an album, tap the artist: their albums and songs are listed; tap an album
    there to open it.
13. Change the sort order and reverse it on each tab; close and reopen the app:
    the orders are kept.
14. Drag to a letter on the right of Songs, Albums or Artists. The list jumps
    to that letter; `#` is at the top. Reverse the sort and check that the rail
    runs from Z to A with `#` last. Switch to Date added, Year, or an artist count sort and
    drag the thumb in both directions. The preview follows the sorted entries.
    Tap the search button beside **Settings**: the field slides in with the
    keyboard open. Search for a song, album or artist and switch tabs to check
    that each tab shows results for the same query. Open an album and come back:
    the search is still there, without the keyboard. Back or the button closes
    it, and the whole library is back.
15. Songs tagged "X feat. Y", "X; Y", "X w/ Y", "X × Y" appear on X's artist
    page, and "X & Y" / "X, Y" too when X has songs of their own; band names
    like "Simon & Garfunkel" stay whole; "The Beatles", "A Perfect Circle" and
    "...And You Will Know Us" are listed under B, P and A; songs and albums named
    "The Wall", "...Baby One More Time" or `"Heroes"` under W, B and H.
16. Now Playing: tap the artwork (pause/play with a round badge and smooth
    cover scaling), double-tap
    (album opens, the player slides away), press and hold (artist opens), swipe
    left/right (next/previous, the art slides with the finger); swipe the screen
    down to close it: a quick flick keeps its speed and leaves without pausing.
    The back gesture (swipe from the screen's edge) slides Now Playing down with
    the finger. Let go to finish or reverse the gesture to cancel. Skip tracks
    while paused and check that both covers stay the same size.
17. Swipe up on the mini player to open the player. Swipe left or right to skip.
    Drag it partway down and hold. The rows behind the card are visible. Release
    to return the card to its resting position, then swipe farther down to
    dismiss the player and clear playback.
18. Open an album, artist, or settings submenu. Let it finish opening, then use
    the toolbar arrow or system Back and check that the slide and fade play in
    reverse at the same speed. With gesture navigation enabled, swipe from either
    edge and check that the same motion follows the gesture. Try both completing
    and canceling Back. Press Back immediately after opening a submenu and check
    that the opening animation reverses smoothly from its current position.
    In Settings, Back from a submenu returns to the hub and Back again returns
    to the library. The mini player stays hidden in Settings.
19. With a large library (thousands of songs) playing from the Songs list, swipe
    the Now Playing artwork forward repeatedly through songs not played yet:
    the slide stays smooth when you let go. The notification and lock screen
    still show the song, and their skip buttons work.
20. In dark mode, swipe a song in the library and on an album or artist page.
    The reveal fills the row to its corners. Queue an album, an artist, and a
    selection of songs, and watch the confirmation appear and dismiss each time.
21. Pause from the artwork, transport button, and notification. The pause badge
    persists. Resume and check that the play badge fades away.
22. Open the queue with played songs, requests, and playlist tracks. Drag
    between **Played**, **Up next**, and **Then from**, including onto an
    empty section and near the viewport edges. Check that **Current** stays
    pinned and playback continues from its current position. Long-press to
    select rows across sections and try Cancel, Remove, and Move to end.
23. In a playlist with several queued requests, jump forward across multiple
    rows. Check that **Played** shows the outgoing song followed by each
    bypassed row in playback order and that passed requests disappear from
    **Up next**. Add another request and tap an older **Played** row. Check that
    the intervening rows and outgoing song appear in order ahead of the
    existing request, and that older history stays in **Played**. Check that
    playback resumes the selected playlist after these requests.
24. Queue the same song twice. Swipe one occurrence left and right to move it
    to the back and front, then swipe **Current** to add a copy. Change a queue
    swipe in **Settings → Gestures**, try it on a queue row, and reopen the app
    to check the saved binding. Bind the two 10-second seek actions and try
    both, including near the start and end of a track.
25. On a foldable, open Now Playing, rotate to landscape, and half-open the
    device with the fold horizontal. Check for artwork on the upper left and
    the title, artist, and next song on the upper right. Use the seek bar,
    shuffle, repeat, transport, and both 10-second seek buttons below the
    fold. Open and scroll the queue and check that it stays below the fold
    and the artwork stays visible. Fully open the device, rotate to portrait,
    and close the device. Check at each change that the standard player
    returns whenever the app is visible outside tabletop posture.
26. Play a song and swipe the app away from recents: playback and the
    notification stop. Turn on **Settings → Playback → Keep playing after
    closing the app**, play again and swipe the app away: the music keeps
    playing and the notification stays.
27. On a foldable held upright, unfold it with Now Playing open: the player is
    on the left half and the queue on the right. Drag the handle between them:
    it ticks at each stop and snaps to 1:2, 1:1 or 2:1 when let go nearby. Let
    go near the right edge to show only the player, and near the left edge to
    show only the queue. The handle goes away: swipe Back from both edges, also at
    half height, and check that it closes the player. Reopen it and tap the
    split-screen button in the top right corner: both sides come back as wide as
    they were. **Up Next** does the same when the queue is hidden.
    Swipe the queue's songs, reorder them, and swipe down on the player to
    close it. Fold the phone: the usual player comes back, without the queue.
    Drag from 1:2 to 2:1: the cover stays sharp. With only the queue showing,
    tap songs near the left edge: they play.
28. Remove the memory card (or move the music folder) and press Play on a
    restored queue: playback stops after 10 songs, and **Played** gains no rows.
29. With 100 songs in Up next, swipe back on the artwork: no stutter. Queue a
    whole artist at once: it's added in one go.
30. Hold a queue row while the song ends: the drag carries on. Near 3 s into a
    song, swipe right on the artwork: the cover doesn't slide away and back.
31. With TalkBack on, use the artwork's actions and a queue row's actions.
32. A multi-disc album kept in CD1/CD2 folders without an album artist tag
    shows as one album, disc 1 then disc 2.
33. On an album page and on Songs sorted by date, tap and swipe songs at their
    right edge: they react. Hold a song there: it's selected, no fast scroll.
    Hold the scrollbar's visible thumb instead, wait a second, then drag: the
    list fast-scrolls and no song is selected.
34. On Songs, tap the title, scroll down, switch tabs and come back: the list
    is where you left it. Select songs, rotate (or fold/unfold, or open Now
    Playing and come back): the selection is still there.
35. While a song plays, the seek bar and the mini player's progress line glide
    smoothly, and the seek bar's thumb stays centered in its gap. Tap, drag and
    relative seeking still work, TalkBack reads the seek bar's progress, and
    the big play/pause button morphs cleanly. Swiping right on the artwork
    after about 3 s restarts the song.
36. On the Albums tab, tap **Shuffle**: a random album plays from its first
    song, Up next lists the rest of that album and then other albums, and the
    player's shuffle button is off. Search first: only the albums found play.
37. Play an album, pause during a song and swipe the app away. In a file
    manager, rename the album's next song, then open the app: it opens with
    the queue, and playing past the renamed song skips it. If the music is on
    a memory card, repeat with the card taken out.
38. With albums whose covers are embedded in the files, scroll through Albums,
    close the app from recents, reopen it and scroll again: the covers now
    appear at once. Change a song's embedded cover on a computer and refresh:
    the new cover shows. Covers on Now Playing stay sharp.
39. On a release build with 2,000+ songs, fling through Songs, also while a
    refresh runs: it stays smooth. The playing song's title is colored and
    marked, and the mark moves to the next song when you skip.
40. Settings → Appearance → Player style: the preview shows your covers. Try
    every album cover, skip animation, seek bar and background, then open Now
    Playing: it looks like the preview. Swipe slowly, let go halfway, flick, and
    flick again before the last skip has finished: covers follow the finger and
    never jump or flicker, and it stays smooth. Close and reopen the app: the
    style is still there. **Reset player style** brings the plain player back.
41. With the **Turntable** cover, pause and play: the record slows down and spins
    up, and the arm lifts and returns. Skip near a song's end: the arm lifts off
    from there and comes down at the start of the next record.
42. With the **Waveform** seek bar, play an MP3, FLAC, M4A and OGG or Opus song
    of a few minutes each: within a few seconds the bar shows the song's quiet
    and loud parts in the right places (a quiet start or a break is easy to
    check), and at once when you play it again. Check that a very long file (a
    mix) still seeks.
43. With **Aurora** or **Blurred cover**, check very light and very dark covers in
    light and dark theme: all text stays easy to read.
44. While music plays, turn on **Remove animations** in Android's accessibility
    settings and return: skips are instant and nothing moves by itself. Turn it
    off, leave a moving style playing with the screen on for half an hour, and
    compare Android's battery use with the plain style.
45. In a long queue, scroll down until the current song is out of view: **Back to
    now playing** pops up from the bottom. Tap it: the list glides back to the
    song and the button leaves. Scroll up into **Played**: it's there too, with
    the arrow down. Scroll to the very end: the last row can be moved clear of
    the button.
46. Heart a song on Now Playing, an album on its page, and a few songs by holding
    one and tapping others: all are in **Favorites**, the last hearted first.
    **Undo** in the message puts things back. In a file manager, rename a hearted
    song's file and refresh the library: its heart is still there.
47. Rename a queued song's file without refreshing, and put a text file renamed to
    `.mp3` in the library: when their turn comes both are skipped, and a message
    names each song and why. If it happens with the screen off, the message is
    there when you open the app.
48. Set **Settings → Sound → Crossfade** to 5 and then 12 seconds, and listen to song
    changes on shuffle, with headphones: the songs overlap without a click, a
    stutter or a dip, with MP3, FLAC, M4A and Opus files next to one another. Pause,
    skip and seek during an overlap. Lock the phone and listen to a few more.
49. With crossfade on, play an album whose songs run into each other: no gap and no
    crossfade between them.
50. Turn **Volume leveling** on with files that have ReplayGain tags: a loud and a quiet
    song are about equally loud, and turning it on mid-song is heard at once.
51. In **Equalizer**, try **Bass boost** and move single bands while music plays: the sound
    follows without clicks and doesn't distort. If **Phone's sound effects** is there, it
    opens, and what you change there is heard in PBM (also over Bluetooth).
52. Put a `.lrc` file beside a song, refresh the library and open its **Lyrics** on Now
    Playing: the lines light up as they are sung. Scroll away and wait, tap a line,
    rotate the phone, and go on to a song without lyrics and back. Also try a song whose
    lyrics are in its tags.
53. With Android Auto (allow **Unknown sources** first, see Features) or its Desktop Head
    Unit: open PBM with the app closed on the phone. All four tabs have covers, a long
    list is split by letter, a song goes on through its album, **Shuffle** and search
    work, and so does "play <album> on PBM". Heart a song on the phone: it shows up.
54. Ask the phone's assistant to play an album, an artist and a song "on PBM", also while
    PBM is closed.
55. Add the PBM widget to the home screen (4 x 1), then drag it to other sizes: nothing is
    cut off, and it follows song changes. Close PBM, wait a few minutes and press play on
    the widget: the music goes on where it stopped. Restart the phone: the widget still
    shows the song, with a play button.
56. **Settings → General → Save to file**, to the phone and to a cloud drive. Change some
    settings, take a few hearts off, and **Restore** each file: settings, sort orders
    and hearts are back. On another phone (or after installing PBM again), restore first
    and pick the music folder afterwards: the hearts appear once the songs are read.
57. With KDE Connect connected to a PC, play a song and seek a few times, in PBM and in
    Android's media controls: the play button there doesn't flash and the PC shows no
    "now playing" message, but its player follows to the new position. Skip to another
    song: one message. Pause and play: the PC follows.
58. In Android Auto, open an album (or an artist) with more than 200 songs: all of it can be
    reached. With shuffle on, say "play <album> on PBM": it plays in order. Search for a name
    with an accent, typed without it.
59. With TalkBack, focus a song in the library and one in the queue and open its actions: what
    swiping the row does is there, and in the queue moving it up and down.
60. Scroll the queue down and drag its topmost visible row down a few places: the list stays
    where it is and the row follows the finger.
61. Hold a queue row to select it, tap a few more, then go Back: the selection ends and the
    queue stays open. Back again closes it.
62. Sort Albums by year or date added and drag the scrollbar slowly from top to bottom: the
    covers pass steadily, without jumps.
63. Let the last song of a queue end, then add a song to the queue: the mini player shows it,
    and play starts it. Without adding one, play starts the list from its top.
64. Open the queue and turn the phone: it stays open. On an album's page, open its song's
    player and choose the album there: the same page comes back, once.
65. On a half-folded phone with **Favorite button** off, TalkBack offers "Add to favorites" on
    the song's title.
66. Turn **Album artwork** off: Now Playing has play/pause and skip buttons. Set a mini player
    gesture to open the album or the artist and try it. Pull down on every library tab.
