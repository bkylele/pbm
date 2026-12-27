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
* Keep README.md in sync: features, TODO, the tests list, and the manual
  test checklist (add steps for anything that needs a real phone to verify).
* Don't change CI workflows, signing setup, or dependency versions unless a
  task requires it. Explain why if you do.
* Commit in small, focused commits with messages that explain why.
* If something is ambiguous, decide using the notes above, record the decision
  and any open question under "Questions" in todo.md, and keep going.
* When done, report: what was finished, the evidence for each item (tests or
  commands), what was skipped and why, and what needs checking on a phone.

# Subagents

* Delegate small, self-contained tasks to a faster/cheaper model, for example:
  a README update, one new test file, a lookup across many files, or a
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
* You make the decision. Record it and the reason in the README architecture
  section.

# Notes for agent sessions

Start with README's "Architecture": where things are, the data types, the files on the phone,
the reusable pieces. What follows is what the compiler doesn't tell you.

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
* There is no emulator. Robolectric runs the real service and ExoPlayer: `silentSong` writes a
  playable file, `startBindablePlaybackService` makes the service reachable for controllers,
  `ClockSpeedSpeaker` and `FakeSpeaker` stand in for the phone's speaker, `FakeDecoder` for its
  decoders, `FakeDocuments` for a picked folder, `TaggedMp3` for tags. They are in `testing/`.
* `realisticLibrary(n)` makes a large library, `medianMs` measures; `CompositionCounter` and
  `RecompositionCounter` count what recomposes.
* `QueueModelTest` checks every queue command against plain lists. Add new commands there.
* `ScreenRenderTest` writes pictures of all screens to `app/build/screenshots/`.
* Main-thread work posted by Media3 needs `shadowOf(Looper.getMainLooper()).idle()`; what waits for
  another thread needs a loop with a timeout (`waitUntil`), never a fixed sleep.
