# Verification (local, same as CI)

* Before every commit, run the same command CI runs and make it pass:
  `./gradlew testDebugUnitTest lintDebug assembleDebug`.
  Treat lint errors as failures. Never skip, delete, or weaken a test to get a pass.
* While iterating, run only the affected tests
  (e.g. `./gradlew testDebugUnitTest --tests 'com.pbm.player.playback.*'`),
  then the full command before committing.
* Before finishing, also run `./gradlew assembleRelease` to check that the
  minified (R8) release build still works.
* Every bug fix gets a regression test. Confirm the test fails with the fix
  reverted, then passes with it.
* Every feature gets tests: Robolectric for UI and gestures, and the real
  `PlaybackService` and ExoPlayer for playback (see `PlaybackServiceTest`,
  `SystemMediaControlsTest`).
* UI changes: run `ScreenRenderTest` and look at the PNGs it writes to
  `app/build/screenshots/`. Update `docs/screenshots/` when the look changes.

# Bugs and performance

* Find the root cause with evidence before fixing. Reproduce it in a test or a
  measurement first, and don't ship a guess.
* Performance work: measure before and after, and report the numbers.
* Test against a large library (3,000+ songs); small albums hide problems
  that only scale with library or queue size.
* To understand library behavior (Media3, Compose, Coil), read its source
  (Gradle can download `-sources.jar` files) rather than assuming.

# Housekeeping

* Use `nix develop` to enter the devshell before working.
* Keep the documents in sync. `README.md` is a short overview for people who use the app: no
  implementation details. `docs/guide.md` describes every feature for them. This file has the
  architecture. `docs/tests.md` says what each test class covers. `todo.md` has what is planned, open
  questions, and what was done. `docs/manual-tests.md` has the steps that need a real phone: add
  some for what tests can't verify.
* Don't change CI workflows, signing setup, or dependency versions unless a
  task requires it. Explain why if you do.
* Commit in small, focused commits with messages that explain why.
* If something is ambiguous, decide using the notes above, record the decision
  and any open question under "Questions" in todo.md, and keep going.
* When done, report: what was finished, the evidence for each item (tests or
  commands), what was skipped and why, and what needs checking on a phone.

# Subagents

* Delegate small, self-contained tasks to a faster/cheaper model, for example:
  a documentation update, one new test file, a lookup across many files, or a
  mechanical rename. Do larger or cross-cutting changes yourself.
* Run independent subtasks in parallel only if they touch different files
  (or give each its own git worktree), so their edits can't collide.
* Brief each subagent like a new teammate: the goal, the exact files it may
  edit, what's already been ruled out, and what it should report back.
  It knows nothing except what you tell it.
* Subagents don't commit or push. Review their diff yourself and run the
  verification command yourself; don't trust a "tests pass" claim unchecked.

# Advisors (Sol 6.2)

* Before a large or hard-to-reverse design decision (new architecture,
  threading model, data format, replacing a library), ask a stronger available
  model for advice.
* Give it the relevant code, the constraints, and the goal, but not your
  preferred answer, so its review isn't anchored on yours.
* Ask for two or three options with trade-offs and one recommendation.
* You make the decision. Record it and the reason under "Architecture" below.

# Notes for agent sessions

What the compiler doesn't tell you. The architecture and the tests are described after it.

## Rules that are easy to break

Queue and playback:
* Songs become media items only through `Track.toMediaItem` (`MediaItems.kt`), which gives each
  an occurrence id: `queueEntryId` for a one-time request, `contextEntryId` for a song of the
  playing list. Name rows by that id, never by index or song id: a song can be there twice.
* Media3 doesn't compare a media item's extras. Requests and list songs therefore also differ in
  their `requestMetadata`; without that an edit can go unnoticed.
* Requests always sit right behind the current song, in the natural and in the shuffled order.
  `ManualQueue.alignPending` keeps it so; an edit in several steps sets `aligning` until it's done.
* The service's own listeners follow the ExoPlayer, only the session sees `SteadyPlayer`.
* A `MediaController` shows what it expects a command to do before the service has done it. Where PBM
  does something else than Media3 would, the app sends a command of its own (`QueueCommands`).
* The controller of the media notification must not get `COMMAND_GET_TIMELINE`: Media3 would copy
  the whole queue to the system on every song change. Apps PBM doesn't know must not get it either.
* `SessionCallback.onGetLibraryRoot` answers at once; Media3 blocks the main thread for it.
* `SoundControls` is written on the main thread and read on the playback thread: replace its values
  whole. No `CrossfadePlan` at all and a plan without a next song mean different things.
* `PbmApplication.playbackFiles` runs one task at a time and outlives the service.
* The app, the service and the widget share objects in memory, so they must stay in one process.

Library and files:
* A new field of `Track` needs a default value, `JsonFiles`, `MediaItems`, and, if it is read from
  the file, a new `TrackCache` version (or old songs never get it).
* A scan that finds nothing never overwrites the cache: the memory card may be out.
* A cursor kept open longer than it is read needs an unstable `ContentProviderClient`: with one from
  `ContentResolver.query`, Android ends PBM when the provider's process dies.
* A new sort key says whether it starts at the end (`SortKey.reversedByDefault`).
* Settings, sort keys and gestures are stored by enum name: renaming an entry loses the user's choice.
* Change settings with `PbmApplication.settings.update { … }`, never by writing an old copy back.
  A new setting needs a field in `SettingsState` and a line in `SettingsPreferences` for reading and
  one for writing; the backup saves whatever is there. A gesture needs a line in `GestureSettings`.
* A new `PlayerGestureAction` that does nothing in some place is left out there in `GesturePlace`.
* Lists and their alphabet rail are made together (`AlphabetSections`) and matched by identity.

Screens:
* `MusicApp` never reads `libraryState.value` or `playerState.value` while composing itself; pass
  lambdas or derived values. The position is a flow of its own, read only while drawing.
* List rows have no animations of their own unless their song is playing (`TrackRowCostTest`).
* Every library tab has exactly one item above its rows; the fast scroller counts on it.
* In the queue, a row's `contentType` is its section. Other items' keys go into `QUEUE_NON_ROW_KEYS`.
* A swipe needs a screen-reader action that does the same.

## Testing

* `--tests 'com.pbm.player.playback.*'` runs one part. The whole suite takes several minutes. Run one
  build at a time: two test runs side by side (say, of two worktrees) can need more than 16 GB.
* There is no emulator: the helpers under "Tests" below stand in for the parts of a phone.
* `QueueModelTest` checks every queue command against plain lists. Add new commands there.
* Main-thread work posted by Media3 needs `shadowOf(Looper.getMainLooper()).idle()`; what waits for
  another thread needs a loop with a timeout (`waitUntil`), never a fixed sleep.
* Test songs last a few seconds, and on a busy machine they end, or pass the 3 seconds after which
  Previous starts a song over, before the test looks. Set the position or the repeat mode first.

# Architecture

## In short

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

## Where things are

```
PbmApplication           what the parts share (see above); starts the crash log, makes the
                         image loader
MainActivity             the app, or the crash report first if it keeps crashing at launch

data/                    where songs come from, and how they are organized
  Track                  one song, as the whole app knows it
  TrackSource            interface: suspend fun loadTracks(previous, onProgress)
  FolderTrackSource      SAF folder scan + tag reading (MediaMetadataRetriever); finds each
                         folder's cover image and lyrics files
  FolderWatch            tells when something in the folder changes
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

The icon is one drawing in three files: `docs/icon.svg`, `ic_launcher_foreground` (in color, on white
and without the ring, as launchers cut their own shape), and `ic_mascot` (one color, to be tinted:
themed icons, and beside the app's name). Change them together.

## The data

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

## What is kept on the phone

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

## The library

`FolderTrackSource` lists the folder on the IO dispatcher and matches the files to the
previous scan on Default; the view model dedupes and dates the songs on Default too, so a
launch rescan of thousands of songs keeps the main thread free. Only new and changed files
are opened for their tags.

New songs appear by themselves. `FolderWatch` keeps a listing of every folder open (up to 500), because
Android's storage provider watches a folder as long as someone has it listed; `FileSystemProvider` in
the SDK's sources shows how. For folders on the phone it also listens to the media index, which
knows of songs copied over USB. Neither says what changed, so `LibraryViewModel.followFolder` waits
for a quiet moment and looks at the whole folder (`TrackSource.updateTracks`), which opens only new
and changed files. Nobody asked for such a look: it shows no progress, reports no failure, and never
empties the lists. If it finds nothing, the state stays the very same object. It runs only while
the app is on screen (`setOnScreen`, from `MusicApp`), and once when the app comes back. The pauses
between looks that find nothing grow to a minute, because some cloud drives announce a change each
time they are listed.

`LibraryViewModel` keeps the scanned songs, the favorites and the sort orders as its input and
derives everything the screens show from them (`derive`): grouping and sorting run on a
background thread, and only again when their input changes. `ArtistNames` reads each distinct
artist tag once, when the library is built. Each sorted list in `LibraryUiState` travels with
its alphabet rail (`AlphabetSections`), made with the list on a background thread; search
results get theirs in the background.

Albums belong to their album artist. Everyone else a song names, on a compilation or as a guest
("feat. Y"), is an `Artist` too, with the song under `appearances`. Whether "Y & Z" are one artist or
two, only the library can tell: `ArtistNames` splits such names where one of them is known by itself,
and never guesses.

A scan that fails is a `ScanError` in the state. With songs on screen it is a message over them, and
gone once it was shown (`errorShown`); the error page is for when there is nothing else to show.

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

## Playback and the queue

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

Previous goes back to the song heard last, the last row of Played, not to the one before in the
playlist (`ManualQueue.seekToPreviousSong`). If that is the same song, the player just steps back.
Otherwise the song is put in before the current one as a request, so that the current one comes next
again and the place in the list isn't lost; replaying everything since as requests, as a tap on a
played row does, would do both. Every Previous comes in through `SteadyPlayer`, except the app's own:
`MediaController.seekToPrevious` would show the playlist's previous song until the service answers.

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

## Sound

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

## Now Playing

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

## Reusable pieces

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

## References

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

# Tests

`./gradlew testDebugUnitTest` runs everything on the computer: there are no tests that need a
phone. Robolectric stands in for Android, so the tests use the real `PlaybackService`,
ExoPlayer, Media3 controllers and Compose screens; only the sound output, the file decoders
and the picked folder are imitated. What that can't show is in `docs/manual-tests.md`.

`ScreenRenderTest` writes pictures of the screens to `app/build/screenshots/`, and
`PlayerStyleRenderTest` and `SkipAnimationRenderTest` film strips of every player style, light
and dark and in every layout, to `app/build/screenshots/styles/`. Look at them after changing
how something looks.

## Helpers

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

What each test class covers is in `docs/tests.md`: look there before writing a new one.
