# What the tests cover

How to run them, and their helpers, are in `AGENTS.md`.

## Library and files

- `FolderTrackSourceTest`: the real folder scan against an in-memory document provider:
  subfolders, hidden files, playlists, tags and fallbacks, unreadable folders, progress, cover
  images, disc folders, and rescans that skip unchanged files and retry unreadable ones.
  `FolderWatchTest`: changes in any folder are told, on old and new Android, and nothing stays
  open when nobody listens.
  `AudioFileRuleTest`: what counts as an audio file. `LargeFolderScanTest`: a rescan of 3,000
  songs stays off the calling thread, and a folder's songs share one cover address.
- `LibraryViewModelTest`: the scan's states (first scan with progress, cached list while
  refreshing, lost access, empty scans) with a fake `TrackSource`, and sort orders that apply
  and are remembered, also during a scan. `LibraryLiveUpdateTest`: new songs appear without a sign
  of the scan, a copy is waited for but not to its end, and only while the app is on screen.
  `LibraryBackgroundWorkTest`: sorting and checking
  stay off the main thread. `DateAddedTest`: songs keep their "date added".
- `MusicLibraryTest`, `LibrarySortTest`, `PathOrderTest`: grouping, disc and track order, and
  every sort key in both directions, unknown values last. `ArtistRulesTest`,
  `ArtistNamesTest`, `SortPrefixesTest`: featuring words, separators, guests, names never split,
  words skipped when sorting. Everyone a song names has it on their page.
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

## Playback and the queue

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
  are, what the play button does at the queue's end, and where Previous goes. Songs last as long here as on a phone.
- `CarBrowsingTest`, `BrowseTreeTest`: a Media3 browser on the real service browses, plays,
  shuffles, searches and hears of new favorites; no list is longer than Android lets through and
  no song is missing; what spoken requests play; and what strangers don't get to see.
- `PlayerWidgetTest`, `WidgetRenderTest`: the widget with the real service, also when nothing
  runs; every layout while playing, paused and empty, on Android 11 and 16; and every size in
  light, dark and wallpaper colors without anything cut off.

## Sound

- `CrossfadePlaybackTest`: real files, a real ExoPlayer and `FakeSpeaker`. Every crossfade is as
  long as set and loses nothing; album pairs and crossfade "off" are gapless to the sample;
  pausing, seeking, skipping, queue changes, short songs, different sample rates, files that
  can't be decoded and an output that fails all work in the middle of one.
- `CrossfadePlanTest`: which songs continue an album. `ReplayGainTest`, `SoundProcessorTest`:
  gains from every file type, and what leveling and the equalizer do to the sound.

## Library screens

- `FavoritesTabTest`, `LibrarySearchTest`, `LibraryRescanTest`, `AlbumShuffleButtonTest`,
  `LibraryScrollToTopTest`, `SortButtonTest`: the tabs, the search, rescans, the shuffle button, and
  that every sort order starts in its usual direction.
- `SelectionRestorationTest`, `DetailTrackSelectionTest`, `TrackRowGestureTest`: selections on all
  six lists (they survive rotation, folding and a trip to Now Playing) and row swipes.
- `FastScrollbarTest`, `LibraryFastScrollTest`, `FastScrollTouchThroughTest`, `AlphabetIndexTest`,
  `AlphabetRailTest`: scrubbing 3,200 songs in every sort order, and touches that must reach what
  is under the rail.

## Player screens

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

## Settings

- `SettingsPreferencesTest`: any combination of settings comes back as it was saved, under the
  names that phones and backups already hold; an unknown value falls back to the usual one, and
  everyone who follows the settings sees a change at once.
- `SettingsRowsTest`: every row changes its own setting and no other. `GestureSettingsTest`,
  `GeneralSettingsTest`, `SoundSettingsTest`, `PlayerStyleSettingsTest`: what each page offers.

## The whole app

- `AppFlowTest`: the real activity, view models and service with a folder from an in-memory
  document provider: scan, play, browse, search, Back (also predictive), the mini player's
  gestures, tabletop and unfolded phones, lyrics, backup, and requests from the assistant.
- `LaunchTest`: the app opens when the next song was deleted, the memory card is gone, or any
  saved file is empty, zero-filled or cut short, as after a dead battery.
- `AppIconTest`: no launcher cuts the mascot off, the themed icon is in the same place, and the mascot
  beside the app's name has the theme's color.
- `MenuTransitionsTest`: opening and Back are the same motion, frame by frame.

## Speed

- `MusicAppRecompositionTest`, `PositionTickRecompositionTest`, `TrackRowCostTest`: count what
  recomposes. A scan's progress runs only the progress line, a song change only the rows it
  touches, a position tick nothing, in any player style; a list row runs at most 31 composables.
- `LibrarySpeedTest`: building, sorting and searching 3,000 and 10,000 realistic songs, also with
  many tags missing.
