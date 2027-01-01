# To do

Independent tasks: each can be picked up on its own. "Start here" names the code to change; how it
all fits together is in `AGENTS.md`.

## Library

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
  sorting ("The", "A", other languages' articles, quotes, ellipses). The same sort
  words and symbols for song and album titles are a `SortPrefixes` value too
  (`MusicLibrary.titleSortPrefixes`, set through `LibraryViewModel`'s
  `Input.titleSortPrefixes`).
  Start here: `ArtistRules` (every rule is a list there; pass the chosen rules
  through `LibraryViewModel`'s `Input.artistRules`); grouping is in `MusicLibrary`.
- [ ] **Guests named in the title** ("Song (feat. Y)"), as some stores write them. Only the artist
  tags are read for guests today.
  Start here: `ArtistRules.guestParts`, and `buildArtists` in `MusicLibrary`.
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

## Look and feel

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

## Playback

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

## Release

- [ ] **Test what came after v0.1.0 on a real device.** Not yet confirmed, by the
  numbers of `docs/manual-tests.md`: the search button (item 14), the queue and gesture changes (items 22–24), tabletop
  posture on a foldable (item 25), closing from recents (item 26), the unfolded
  player and queue (item 27), the fixes from the code review (items 28–35),
  shuffling albums (item 36), opening the app with a song missing (item 37),
  covers after a restart (item 38), scrolling (item 39), the player styles
  (items 40–44), the queue's return button (item 45), favorites (item 46), the
  message about songs that can't be played (item 47), crossfade, volume leveling and
  the equalizer (items 48–51), lyrics (item 52), Android Auto and voice requests
  (items 53–54), the widget (item 55), the backup (item 56), seeking with KDE Connect
  (item 57), the fixes from the second code review (items 58–66) and what came of the answered
  questions (items 67–71), the icon (item 72), and songs that show up by themselves (items 73–75).
- [ ] **Target Android 17 (`targetSdk` 37)** after checking its behavior
  changes on a device; this clears lint's `OldTargetApi` warning.
  Start here: `app/build.gradle.kts`.

# Questions

What is still open. Most need a phone to answer.

- **Was a missing song the cause of the crash after the battery died?** It is the only cause found that
  crashes at every launch, and it matches the symptoms, but there was no report to compare with. If
  it happens again, PBM now offers the report before it starts the library and player.
- **Is a baseline profile worth it?** It could make the first launch and first scroll after an install or
  update smoother. Making and measuring one needs a phone or emulator.
- **How much battery do the moving styles use?** They draw only while music plays and the player is on
  screen, but how much that costs can only be measured on a phone (step 44 of
  `docs/manual-tests.md`).
- **Should cover image files (`cover.jpg`) get small copies on disk too?** Only pictures embedded in audio
  files do, because finding those is the slow part. Worth adding if very large image files still load
  slowly on a phone.
- **Should PBM look for new songs while it isn't on screen?** It does when it comes back. Following the
  folder all the time would keep Android's storage provider busy for lists that nobody sees; but in a
  car, songs copied meanwhile are missing until PBM was opened.
- **How long does a look at the folder take on a phone?** It lists every folder, which takes a fraction
  of a second here with 3,000 songs, and up to seconds on a slow memory card.
- **Should releases run lint as well?** `release.yml` only tests and builds. Every push runs lint, so a
  tag on a pushed commit was linted already.

## Answered

By the owner, December 2026:

- Previous goes back to the song heard last, not to the one before in the list.
- A failed scan is a message over the lists, not a page instead of them.
- Guests and featured artists get pages and are in the Artists tab.
- Another sort order starts in its usual direction, on every tab.
- The larger widgets have shuffle and heart buttons.
- A song shows its album's cover in the library, and its own in the player and the queue.
- Volume leveling leaves files without ReplayGain tags as they are.
- Android Auto stays as it is: the latest hearts first, and no shuffle for all albums or search results.
- No heart button on song rows, no ready-made player styles, and the mini player doesn't follow the
  player style.
- Skipping doesn't crossfade.
- Closing the search clears its text.
- The dialog that offers a crash report when PBM keeps stopping stays.

Decided along the way, without asking:

- Some cover shapes crop the cover, as the real things do.
- "Back to now playing" also shows above the current song, in a long **Played**.
- With one side full screen, the divider's handle is gone from the edge, because it would clash with the
  back gesture there.
- An album's heart takes all its songs off, also those hearted one by one. **Undo** brings them back.
- There is no switch for gapless playback: it is always on.
- A backup holds settings, sort orders and favorites; not the folder (Android's permission can't be
  moved) nor the queue (it points at files of this phone). Restoring only adds favorites.
- Android Auto splits lists above 200 entries.
- If Android closes PBM in the middle of a song, the widget keeps its pause button until PBM runs again;
  tapping it goes on with the music.
- Other apps hear that PBM is loading only after a second, so that a seek doesn't look like a pause.

# Done

## From device testing (v0.1.0)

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

## Library

- [x] **New songs show up by themselves** while PBM is on screen, and when it comes back.
- [x] **Select songs on album and artist pages.** Library song rows have square
  edges, and adding a collection or selection to the queue shows confirmation.
- [x] **Favorites.** Heart songs, whole albums and selections; a tab with only them.
- [x] **Lyrics** from `.lrc` files and tags, following the music.

## Look and feel

- [x] **Gesture settings.** Choose what each configurable gesture does,
  including queue-row swipes and 10-second seek actions.
- [x] **Back to now playing.** A button in the queue that returns to the current
  song once it is scrolled off screen.
- [x] **Player styles.** Cover shapes, skip animations, seek bars and
  backgrounds for Now Playing, with a live preview in the settings.
- [x] **Button settings.** **Settings → Appearance** shows Now Playing's close
  arrow, play/pause and skip buttons, and the mini player's skip button again.

## Playback

- [x] **Say when a song couldn't be played,** and why, instead of skipping it silently.
- [x] **Crossfade** of 1 to 12 seconds, off between consecutive songs of an album.
- [x] **Volume leveling** from the files' ReplayGain tags.
- [x] **Equalizer**, and a link to the phone's own.
- [x] **Home-screen widget.**
- [x] **Backup** of settings and favorites to a file.
- [x] **Android Auto**: browsing, search and voice requests.
- [x] **Limit which apps can control playback.** Media3 lets only the system, cars and
  apps with access to notifications control PBM; others see the current song, no more.

## From the code review (December 2026)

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

## From the second code review (December 2026)

Architecture, every class, and the tests. What was unclear became the questions below.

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

## Release

- [x] **Add the release signing key to the repository secrets** (see
  `docs/releasing.md`). v0.1.0, v0.1.5 and v0.1.6 carry optimized APKs signed with the
  same key, so newer builds install over older ones.
- [x] **Test v0.1.0 on a real device.** Its whole checklist passed (items 1–10
  of `docs/manual-tests.md`), including unplugging headphones while playing (item 7) and adding and
  rescanning a song (item 9).
- [x] **Tell releases apart.** Every release up to v0.1.6 called itself 0.1.0
  (code 1), so crash reports couldn't say which one crashed. The version now
  comes from the release tag (see `docs/releasing.md`).
