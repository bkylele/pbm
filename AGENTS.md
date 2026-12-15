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
  and any open question under "Questions" in this file, and keep going.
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
