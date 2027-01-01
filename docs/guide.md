# User guide

What PBM does and how. For a short overview see the [README](../README.md).

- [Your library](#your-library)
- [Playing](#playing)
- [The queue](#the-queue)
- [Now Playing](#now-playing)
- [Sound](#sound)
- [Lyrics](#lyrics)
- [Large and folding screens](#large-and-folding-screens)
- [Widget, car and voice](#widget-car-and-voice)
- [Settings and backup](#settings-and-backup)
- [When something goes wrong](#when-something-goes-wrong)

## Your library

**Choosing a folder.** Pick your music folder in **Settings → General**. PBM scans it and
everything in it. The first scan shows its progress; after that the library is there at once when
you open the app, and is checked in the background. Only new and changed files are opened, so that
takes seconds.

**New songs show up by themselves.** While PBM is on screen it notices songs that are downloaded,
copied or synced into the folder, and shows them a few seconds later; removed and edited files are
noticed too. During a long copy, songs appear as they come in. What happened while you were in
another app is there shortly after you return. You can still pull down on any tab to check at once,
which some cloud drives need because they don't announce changes.

If the folder can't be read when you ask for it, say because its memory card is out, your lists stay
and a message offers to try again.

**Albums** are recognized by their tags: album and album artist or, without an album artist, album
and folder, so that compilations stay together. An album's page has its cover, artist, year and
length, and its songs in order, split by disc.

**Artists** have a page with their albums, their songs and, under **Appears on**, the songs of
others they are on: compilations, and songs that name them as a guest. "X feat. Y" (also "ft." and
"featuring"), "X; Y", "X w/ Y" and "X × Y" always count as X's song with Y as a guest. "X & Y" and
"X, Y" do when X also has songs of their own; otherwise they are one artist, so "Simon & Garfunkel"
and "Earth, Wind & Fire" stay whole.

**Favorites.** The heart on Now Playing, on an album's page (every song of the album), or at the top
while songs, albums or artists are selected adds them to the **Favorites** tab; a filled heart takes
them off again. Hearting several songs at once says how many changed and offers **Undo**. A song
keeps its heart when its file is moved or renamed.

**Sorting.** Every tab has its own order, which is remembered: songs by title, album, artist, date
added or year; albums by name, artist, date added or year; artists by name, number of songs or
number of albums; favorites also by when you hearted them. Names start at A, dates at the newest and
counts at the most; **Reverse order** turns any of them around. Titles and names sort without a
leading "The" or "A", ellipsis or quote: "The Beatles" are under B, `"Weird Al" Yankovic` under W.
"Date added" is when PBM first saw a song; songs of the very first scan use their file's date.

**Search.** The button beside **Settings** opens a search in songs, albums and artists. Case and
accents don't matter ("beyonce" finds Beyoncé), and "yellow coldplay" finds Yellow by Coldplay. The
query follows you between tabs, and playing or shuffling takes what was found. The button or Back
closes the search and clears it.

**Fast scrolling.** In an order by name, tap or drag the alphabet to jump to a letter; `#` stands
for titles that start with a digit or symbol. In the other orders, and on the pages of albums and
artists, drag the scrollbar; it shows the date, year or count you are at.

**Selecting.** Hold a song, album or artist to select it, then tap others. You can play, queue or
heart what is selected. This works in every list, also on the pages of albums and artists.

**Covers** come from the folder's `cover.jpg` (also `folder`, `front`, `album` or `albumart`, as
`.jpg`, `.png` or `.webp`; disc folders like `CD1` use the album folder's), or else from the picture
in the file. In the library a song shows its album's cover, in the player its own.

## Playing

Tap a song and PBM plays on through the list it is in. **Shuffle** plays the list in random order,
every song once; on the Albums tab it shuffles whole albums. **Play** on an album's or artist's page
plays it in order. Swipe a song to queue it (see [Now Playing](#now-playing) for what swipes do).

**Previous** starts the song over once it has been playing for a few seconds. Before that it goes
back to the song you heard last, also if that was a queued one or from another list. **Repeat**
repeats everything, one song, or nothing. A finished queue starts over when you press play, or goes
on with songs you added after its end.

PBM pauses when headphones are unplugged. Swiping the app away from the recent apps stops the music,
unless you turn on **Settings → Playback → Keep playing after closing the app**. When you come
back, the queue, your place in it, shuffle and repeat are as you left them.

## The queue

Tap **Up Next** on Now Playing. The queue has four parts: **Played**, the current song, **Up next**
(what you queued) and the rest of the list you are playing.

- **Jump** by tapping a row. Songs you skip go to **Played**. Tapping a played song brings back
  everything since, in order.
- **Rearrange** with the handles, also from one part to another. Swipe a row left to queue it last or
  right to queue it next. Swiping the current song queues it once more.
- **Hold** a row to select several and remove them or move them to the end of **Up next**.
- **Clear** forgets played and queued songs; the list you are playing goes on.
- **Back to now playing** appears when you have scrolled away from the current song.

## Now Playing

It starts out simple: a cover, the title, a heart, shuffle and repeat. The rest is gestures, and
**Settings → Gestures** changes what each of them does:

| Where | Gesture | Does |
| --- | --- | --- |
| Cover | tap | play or pause |
| Cover | double tap | open the album |
| Cover | hold | open the artist |
| Cover | swipe left or right | next or previous song |
| Now Playing | swipe down | close it |
| Mini player | swipe up | open Now Playing |
| Mini player | swipe left or right | next or previous song |
| Mini player | swipe down | dismiss it and stop (always) |
| Songs, queue | swipe left or right | queue last or next |

If you prefer buttons, turn them on in **Settings → Appearance**, where you can also hide the cover
or the title. Without the cover, play and skip buttons are always there. Screen readers offer every
gesture as an action.

**Player styles** (**Settings → Appearance → Player style**) change how Now Playing looks and
moves. A live preview with your own covers shows each choice; swipe it to try the animation.

- *Album cover*: rounded, square, circle, turntable (a record whose tonearm travels with the song),
  record sleeve, CD, cassette, wavy square, cookie, shapeshifter.
- *Skip animation*: slide, card deck, carousel, cover flow, jukebox, record crate, flip, cube, vortex.
- *Seek bar*: standard, squiggle, waveform (the song's own loudness), slim, dots, liquid, guitar
  string.
- *Background*: gradient, blurred cover, aurora (drifting lights in the cover's colors), plain.

Everything stands still when the music is paused or Android's animations are off.

## Sound

**Settings → Sound** has:

- **Crossfade** of 1 to 12 seconds between songs that end by themselves. Songs that follow each other
  on an album are always played as they are, without a gap. No song gives away more than half of
  itself, and skipping starts the next song at once.
- **Volume leveling** makes songs, or whole albums, equally loud with the ReplayGain values that music
  programs store in MP3, FLAC, Ogg, Opus and M4A files. Files without them play unchanged.
- **Equalizer** with ten bands and twelve presets, and a link to the phone's own sound effects if it
  has any. Equalizer apps find PBM too.

## Lyrics

Songs with lyrics get a button at the top right of Now Playing that shows them in place of the cover.
They come from a `.lrc` file named like the song and beside it, or else from the song's own tags.
Lyrics with times follow the music: scroll to read ahead, tap a line to continue from there.

## Large and folding screens

- **On its side**, the phone shows the cover beside the controls.
- **Half open on a table**, a folding phone shows the cover and title on the upper half and all controls
  on the lower one, with buttons to seek by 10 seconds. The queue opens in the lower half.
- **Unfolded and upright** (or in any window at least 600 dp wide), the player is on the left and the
  queue on the right. Drag the handle between them to make either larger or full screen. The button
  at the top right brings the other side back.

## Widget, car and voice

**The widget** shows the cover, song and artist with buttons to control them. It takes any size from
two cells to most of the screen, and the larger sizes add shuffle and a heart. The buttons also work
when PBM isn't running: play goes on where the music stopped, and the heart doesn't start it.

**Android Auto** lists favorites, albums, artists and songs, searches them, and shuffles the songs, the
favorites, an album or an artist. Long lists are split by letter or number. Android Auto shows
apps that aren't from the Play Store only after you allow them: in its settings, tap **Version** ten
times, then the menu → **Developer settings** → **Unknown sources**.

**Voice.** "Play Parachutes on PBM" works in the car and with the phone's assistant. Asking for an album
plays it in order, asking for an artist shuffles. Only cars and apps the phone trusts can see your
library.

## Settings and backup

**Settings → General → Save to file** keeps the settings, sort orders and favorites in one file,
wherever you like. **Restore** brings them back on a new phone or after installing PBM again; pick
your music folder there too. Favorites find their songs by title, artist, album and length. Restoring
only adds favorites and never removes any.

**Settings → Playback** also has **Clear queue on shuffle play**, which forgets played and queued songs
when you start a shuffled list, and **Relative seeking**, with which you drag anywhere on the seek bar
to move from the current position.

## When something goes wrong

Songs that can't be read or decoded are skipped, and a message says which and why. After ten in a
row PBM stops, as then the whole folder is probably gone.

If PBM crashes or freezes, it offers to share a report the next time you open it (also under ⋮ in the
library). The report has the error, the phone's model and the app's last log lines, and goes only
where you send it.
