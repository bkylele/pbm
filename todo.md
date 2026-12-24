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
