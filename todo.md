# Questions

Decisions made without asking, and what is still open. The feature list and
known bugs are in the README's TODO section.

- **Which TODO items count as bug fixes?** Taken as bugs: song list lag, slow
  album art, too much recomposing, holding the fast-scroll thumb, and the
  clean-ups in the same code. "Resume from headset/Bluetooth buttons after the
  app was closed" is a new feature and stays open.
- **Was a missing song the cause of the crash after the battery died?** It is
  the only cause found that crashes at every launch, and it matches the
  symptoms, but there was no report to compare with. If it happens again, PBM
  now offers the report before it starts the library and player.
- **Is the "PBM keeps stopping" dialog wanted?** It was added so that a crash
  at launch can be reported at all. It shows after two crashes within 10
  seconds of opening.
- **Should cover image files (`cover.jpg`) get small copies on disk too?** Only
  pictures embedded in audio files do, because finding those is the slow part.
  Worth adding if very large image files still load slowly on a phone.
- **What should "open artist" do for a guest performer?** Artist pages belong
  to album artists, so for a song by a performer without an album of their own
  (on a compilation, say) the gesture does nothing. It could open the album's
  artist or show a message.
- **Is a baseline profile worth it?** It could make the first launch and first
  scroll after an install or update smoother. Making and measuring one needs a
  phone or emulator.
- **Which player styles, and which is the default?** The request left it open, so
  there are ten cover shapes, nine skip animations, seven seek bars and four
  backgrounds, all chosen separately. The player looks and moves as before
  until something else is picked. Ready-made combinations ("Turntable",
  "Card table") would be a small addition if picking four things is too much.
- **Should the mini player follow the style too?** It keeps its square cover and
  straight progress line: at that size most of the styles can't be made out.
- **Is it all right that some shapes crop the cover?** A cassette's label shows
  a bit more than half of its height, and round shapes cut the corners, so a
  title printed there can be cut off. That is how the real things look; showing
  the whole cover would leave a small square on a big label.
- **How much battery do the moving styles use?** They draw only while music
  plays and the player is on screen, but how much that costs can only be
  measured on a phone (step 44 of the README's checklist).
- **Should closing the search keep its text?** Closing it (with the button or
  Back) clears it, so that a hidden search never leaves songs missing from the
  lists. A search that is open stays open, with its text, until you close it.
- **Should "Back to now playing" also show above the current song?** The request was
  about scrolling low in the queue. It also shows in a long **Played** section,
  where the current song is just as far away.
- **Should the divider's handle stay at the edge as well?** The request was for an easy
  way back to the split screen that doesn't clash with the back gesture. The
  button replaces the handle at the edge instead of joining it, because
  anything that can be dragged there blocks the gesture or is blocked by it.
- **Which songs does an album's heart take off?** A heart is filled when every song
  is a favorite; tapping it then takes all of them off, also ones hearted one by
  one before. The message's **Undo** brings them back in their old order.
- **Should the heart be on every song row?** Rows show a small mark only, so a tap on a
  row's edge still plays the song. To heart a song from a list, select it, or give
  a row swipe the new heart action in **Settings → Gestures**.
- **Should skipping crossfade too?** Only songs that end by themselves do; a skip starts
  the next one at once, because the player should react right away.
- **Is a switch for gapless playback missing?** Spotify has one. PBM always plays without
  gaps, and there seems to be no reason to turn that off.
- **What should volume leveling do with files without ReplayGain tags?** They play
  unchanged, so in a mixed library they stay louder than the rest (most music is mastered
  louder than ReplayGain's level). Turning them down by a fixed amount, or measuring
  them, would help; measuring takes a while for a large library.
- **What belongs in a backup?** Settings, sort orders and favorites. Left out: the music
  folder (Android's permission to read it can't be moved), and the queue and play history
  (they point at files of this phone). Restoring replaces settings but only adds favorites,
  so it can't lose a heart.
- **Should the widget have more buttons?** It has previous, play and next. Shuffle or a heart
  would fit in the larger sizes; a tap elsewhere opens PBM.
- **Is it all right that Android Auto splits long lists?** Above 200 entries they are split by
  letter, because a car shows long lists only in part and scrolling them isn't safe.
- **What if Android closes PBM in the middle of a song?** Nothing of PBM runs then, so the widget
  keeps its pause button until PBM starts again. Tapping it goes on with the music, which is
  what one would want in the silence.
- **When should other apps hear that PBM is loading?** After a second. Every seek and skip takes a
  few milliseconds of loading, which a PC connected with KDE Connect took for a pause and
  announced. Pausing and playing are still passed on, because lock screens, watches and the
  PC's own play button need them; whether the PC shows a message for that is up to the PC.
- **What should Previous do after a jump in the queue?** It goes to the song before the
  current one in the list, as in most players. **Played** shows what was really heard
  last, which can be another song after a jump or a queued song. Spotify's button goes
  by the songs heard.
- **Should a car shuffle all albums, or search results, too?** The app can (whole albums in
  random order, and what a search found). In a car the songs, the favorites, one album and
  one artist have a shuffle entry; two more at the top of long lists seemed too much.
- **Should another sort key keep the direction?** On Songs, Albums and Artists it does, so
  "Date added" can start with the oldest. In Favorites the key brings its usual direction
  (hearted last comes first).
- **Which cover should a song show?** In the library it's the album's, so that an album
  looks the same everywhere (and is loaded once); in the player and the queue it's the
  song's own, which can differ if the files have different pictures.
- **Should a car list favorites in the order set in the app?** It always shows the song
  hearted last first.
- **What if a scan fails while the library is on screen?** The error page replaces the
  lists, with buttons to scan again or pick a folder. Since the last library is still in
  memory, a message over it would be less of a surprise; but its songs may not play.
- **Should releases run lint as well?** `release.yml` only tests and builds. Every push runs
  lint, so a tag on a pushed commit was linted already. Left as it is, because workflows
  are only changed when a task needs it.
