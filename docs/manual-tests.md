# Manual test checklist

For what the automated tests can't show, on a real phone. Other documents refer to the numbers, so
add new steps at the end.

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
67. Play an album, queue a song from another one, and let both it and the next album song start.
    Previous (the button, a swipe on the cover, the notification, a headset) goes to the queued song,
    then to the album song before it, and the covers move the same way as when swiping back. Next
    returns to where you were.
68. Take the memory card out, or rename the music folder, and pull down on the Songs tab: the songs
    stay, and a message offers **Try again**. Put it back and tap that.
69. Artists tab: guests ("feat.") and the performers of a compilation are listed. Open one: the songs
    are under **Appears on** and play from there.
70. On each library tab, pick another sort order: names start at A, dates at the newest, counts at the
    most.
71. Make the widget two rows high and as wide as the screen, then three rows high: it has shuffle and a
    heart. Try both while music plays, paused, and after swiping PBM away from the recent apps. The
    heart also changes when you tap the one in the app.
72. The launcher shows the mascot whole. With **Themed icons** on (Wallpaper & style, Android 13 and
    newer) it has the wallpaper's colors, like the small one beside "PBM" in the app.
73. Leave PBM open on the Songs tab and get a song into the music folder in each way you use: a
    download, a file manager, a sync app, and a USB cable from a PC. It appears within a few seconds,
    without pulling down. Copy a whole album: its songs come in, in order, and none keeps its file
    name as its title. Delete one again: it goes.
74. Scroll down in a list while songs come in: what you are looking at stays where it is.
75. Leave PBM for another app, add a song there, and come back: it appears after a moment.
