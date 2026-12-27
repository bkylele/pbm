package com.pbm.player.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.pbm.player.testing.NativeBuffersRule
import com.pbm.player.data.Album
import com.pbm.player.data.Artist
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.Lyrics
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.data.sortSongs
import com.pbm.player.playback.NoOpPlayerActions
import com.pbm.player.playback.PlayerActions
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.playback.RepeatMode
import com.pbm.player.playback.sound.EqualizerPreset
import com.pbm.player.playback.sound.EqualizerSettings
import com.pbm.player.playback.sound.SoundSettings
import com.pbm.player.playback.sound.VolumeLeveling
import com.pbm.player.ui.components.ALPHABET_INDEX_TAG
import com.pbm.player.ui.library.AlbumScreen
import com.pbm.player.ui.library.ArtistScreen
import com.pbm.player.ui.library.LibraryScreen
import com.pbm.player.ui.library.LibraryUiState
import com.pbm.player.ui.library.ScanError
import com.pbm.player.ui.player.MiniPlayer
import com.pbm.player.ui.player.NowPlayingScreen
import com.pbm.player.ui.player.PlayerButtons
import com.pbm.player.ui.player.PlayerSplitState
import com.pbm.player.ui.player.QUEUE_LIST_TAG
import com.pbm.player.ui.player.QueueSheet
import com.pbm.player.ui.player.SPLIT_DIVIDER_TAG
import com.pbm.player.ui.player.SPLIT_START_PANE_TAG
import com.pbm.player.ui.settings.EqualizerScreen
import com.pbm.player.ui.settings.GeneralSettingsScreen
import com.pbm.player.ui.settings.PlaybackSettingsScreen
import com.pbm.player.ui.settings.SettingsState
import com.pbm.player.ui.settings.SoundSettingsScreen
import com.pbm.player.ui.theme.PbmTheme
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders each screen on the JVM (Robolectric), checks the key controls are wired, and saves a
 * screenshot of each to `app/build/screenshots/` for a quick visual check without a device.
 */
@OptIn(ExperimentalTestApi::class) // performCustomAccessibilityActionWithLabel
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenRenderTest {

    @get:Rule(order = 0)
    val buffers = NativeBuffersRule()

    @get:Rule
    val compose = createComposeRule()

    private val tracks = listOf(
        Track("1", Uri.EMPTY, "First Song", "Sample Artist", "Sample Album", 200_000),
        Track("2", Uri.EMPTY, "A rather long song title that does not fit on a single line", "Another Artist", null, 245_000),
        Track("3", Uri.EMPTY, "untitled-recording", null, null, 0),
    )

    private val playing = PlayerUiState(
        currentTrackId = "2",
        title = "A rather long song title that does not fit on a single line",
        artist = "Another Artist",
        isPlaying = true,
        positionMs = 61_000,
        durationMs = 245_000,
        shuffleEnabled = true,
        repeatMode = RepeatMode.All,
    )

    @Test
    fun queueEditing() {
        val songs = libraryState().tracks
        val entries = songs.take(5).map { song ->
            QueueEntry(song.id, song.id, song.title, song.artist, song.artwork)
        }
        val state = playing.copy(
            currentArtwork = songs[5].artwork,
            playbackHistory = entries.take(1),
            queued = entries.subList(1, 3),
            upcomingContext = entries.drop(3),
            upcomingContextName = "Songs",
        )
        compose.setContent {
            PbmTheme(darkTheme = true, dynamicColor = false) { QueueSheet(state, NoOpPlayerActions) {} }
        }
        val sheet = compose.onNode(isDialog())
        snapshot("queue", waitForImages = true, root = sheet)
        compose.onNodeWithText(entries[1].title).performTouchInput { longClick() }
        compose.onNodeWithText(entries[3].title).performClick()
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        snapshot("queue_selection", root = sheet)
    }

    @Test
    fun queueScrolledAwayFromTheCurrentSong() {
        val songs = libraryState().tracks
        val state = playing.copy(
            currentArtwork = songs[5].artwork,
            upcomingContext = List(40) { n -> songs[n % songs.size].let { QueueEntry("$n", it.id, it.title, it.artist, it.artwork) } },
            upcomingContextName = "Songs",
        )
        compose.setContent {
            PbmTheme(darkTheme = true, dynamicColor = false) { QueueSheet(state, NoOpPlayerActions) {} }
        }
        compose.onNodeWithTag(QUEUE_LIST_TAG).performScrollToIndex(20)
        compose.onNodeWithText("Back to now playing").assertIsDisplayed()
        snapshot("queue_scrolled", waitForImages = true, root = compose.onNode(isDialog()))
    }

    @Test
    fun generalSettings() {
        render("settings_general", darkTheme = false) { GeneralSettingsScreen("Music", {}, {}) }
    }

    @Test
    fun playbackSettings() {
        render("settings_playback", darkTheme = false) {
            PlaybackSettingsScreen(SettingsState(), onChange = {}, onBack = {})
        }
        compose.onNodeWithText("Clear queue on shuffle play").assertIsDisplayed()
        compose.onNodeWithText("Relative seeking").assertIsDisplayed()
    }

    @Test
    fun soundSettings() {
        render("settings_sound", darkTheme = false) {
            SoundSettingsScreen(
                SoundSettings(6, VolumeLeveling.Album, EqualizerSettings(enabled = true)), onChange = {}, onEqualizer = {}, onBack = {},
            )
        }
        compose.onNodeWithText("6 seconds").assertIsDisplayed()
    }

    @Test
    fun equalizer() {
        render("settings_equalizer", darkTheme = true) {
            EqualizerScreen(EqualizerSettings(true, EqualizerPreset.Rock.gainsDb), onChange = {}, onBack = {}, onSystemEffects = {})
        }
        compose.onNodeWithText("Rock").assertIsDisplayed()
    }

    @Test
    fun pausedNowPlaying() {
        render("now_playing_paused", darkTheme = true) {
            NowPlayingScreen(playing.copy(isPlaying = false), NoOpPlayerActions, onCollapse = {})
        }
        compose.onNodeWithContentDescription("Album artwork").assertIsDisplayed()
    }

    @Test
    fun libraryWithTracks() {
        var playedTracks = emptyList<Track>()
        var clickedIndex = -1
        var shuffled = false
        val state = libraryState()
        render("library", darkTheme = false, waitForImages = true) {
            LibraryScreen(
                state = { state },
                currentTrackId = { state.tracks[1].id },
                onChooseFolder = {},
                onRescan = {},
                onTrackClick = { tracks, index ->
                    playedTracks = tracks
                    clickedIndex = index
                },
                onShufflePlay = { shuffled = true },
            )
        }
        compose.onNodeWithText("${state.tracks.size} songs").assertIsDisplayed()
        compose.onNodeWithText("Play").assertDoesNotExist()
        compose.onNodeWithContentDescription("Shuffle").performClick()
        compose.onNodeWithText(state.tracks[0].title).performClick()
        assertEquals(true, shuffled)
        assertEquals(state.tracks, playedTracks)
        assertEquals(0, clickedIndex)
    }

    @Test
    fun sortMenu() {
        val state = libraryState()
        var order: SortOrder<SongSortKey>? = null
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {}, onSongSortChange = { order = it })
                }
            }
        }
        compose.onNodeWithContentDescription("Sort by Title, ascending").performClick()
        snapshot("library_sort_menu", waitForImages = true)
        compose.onNodeWithText("Year").performClick()
        assertEquals("the newest first", SortOrder(SongSortKey.Year, reversed = true), order)
        compose.onNodeWithContentDescription("Sort by Title, ascending").performClick()
        compose.onNodeWithText("Reverse order").performClick()
        assertEquals(SortOrder(SongSortKey.Title, reversed = true), order)
    }

    @Test
    fun draggingTheAlphabetJumpsToTheExactSection() {
        val songs = ('A'..'Z').flatMap { letter ->
            (1..10).map { n -> Track("$letter$n", Uri.EMPTY, "$letter song $n", "Artist", "Album $letter", 180_000, path = "$letter/$n.mp3") }
        }
        val library = MusicLibrary(songs)
        val state = LibraryUiState(
            folderName = "Music",
            library = library,
            tracks = sortSongs(songs, SortOrder(SongSortKey.Title)),
            albums = library.albums,
            artists = library.artists,
        )
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {})
                }
            }
        }
        val index = compose.onNodeWithTag(ALPHABET_INDEX_TAG)
        index.assertIsDisplayed()
        index.performTouchInput {
            down(Offset(centerX, height * 1.5f / 27f))
            moveTo(Offset(centerX, height * 5.5f / 27f))
        }
        compose.onNodeWithText("F song 1").assertIsDisplayed()
        snapshot("library_fast_scroll")
        index.performTouchInput { up() }
        compose.onNodeWithText("PBM").performClick()
        compose.onNodeWithText("260 songs").assertIsDisplayed()
    }

    @Test
    fun libraryAlbumsAndArtistsTabs() {
        var album: Album? = null
        var artist: Artist? = null
        val state = libraryState()
        compose.setContent {
            PbmTheme(darkTheme = true, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    LibraryScreen(
                        { state }, { null }, {}, {}, { _, _ -> }, {},
                        onAlbumClick = { album = it },
                        onArtistClick = { artist = it },
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("Albums").performClick()
        compose.onNodeWithText("${state.albums.size} albums").assertIsDisplayed()
        snapshot("library_albums", waitForImages = true)
        compose.onNodeWithText("Northern Lights").performClick()
        assertEquals("Northern Lights", album?.title)

        compose.onNodeWithContentDescription("Artists").performClick()
        compose.onNodeWithText("${state.artists.size} artists").assertIsDisplayed()
        snapshot("library_artists", waitForImages = true)
        compose.onNodeWithText("The Coastlines").performClick()
        assertEquals("The Coastlines", artist?.name)
    }

    @Test
    fun libraryFavoritesTabAndSelection() {
        val library = libraryState()
        val hearted = FavoriteSongs().plus(library.tracks.filterIndexed { index, _ -> index % 2 == 0 }, nowMs = 1)
        val state = library.copy(favoriteSongs = hearted, favorites = hearted.among(library.tracks))
        compose.setContent {
            PbmTheme(darkTheme = true, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    LibraryScreen({ state }, { state.favorites[1].id }, {}, {}, { _, _ -> }, {})
                }
            }
        }
        compose.onNodeWithContentDescription("Favorites").performClick()
        compose.onNodeWithText("${state.favorites.size} songs").assertIsDisplayed()
        snapshot("library_favorites", waitForImages = true)

        compose.onNodeWithContentDescription("Songs").performClick()
        compose.onNodeWithText(state.tracks[1].title).performTouchInput { longClick() }
        compose.onNodeWithText(state.tracks[2].title).performClick()
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        snapshot("library_selection", waitForImages = true)
    }

    @Test
    fun libraryWithoutFavorites() {
        val state = libraryState()
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) { LibraryScreen({ state }, { null }, {}, {}, { _, _ -> }, {}) }
            }
        }
        compose.onNodeWithContentDescription("Favorites").performClick()
        compose.onNodeWithText("No favorites yet").assertIsDisplayed()
        snapshot("library_no_favorites")
    }

    @Test
    fun librarySearchSharesTheQueryAndPlaysTheMatchingSongs() {
        val state = libraryState()
        var played = emptyList<Track>()
        var position = -1
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    LibraryScreen({ state }, { null }, {}, {}, { tracks, index ->
                        played = tracks
                        position = index
                    }, {})
                }
            }
        }
        compose.onNodeWithContentDescription("Search").performClick()
        val search = compose.onNodeWithContentDescription("Search songs, albums, artists")
        val album = state.albums.first { it.title == "Northern Lights" }
        val track = album.tracks.first()
        search.performTextReplacement("aurora fields")
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("6 songs").fetchSemanticsNodes().isNotEmpty()
        }
        snapshot("library_search", waitForImages = true)
        search.performTextReplacement("northern lights")
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("${album.tracks.size} songs").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(track.title).performClick()
        assertEquals(album.tracks.map { it.id }.toSet(), played.map { it.id }.toSet())
        assertEquals(track.id, played[position].id)

        compose.onNodeWithContentDescription("Albums").performClick()
        compose.onNodeWithText("Northern Lights").assertIsDisplayed()
        search.performTextReplacement(track.title)
        compose.onNodeWithContentDescription("Artists").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Aurora Fields").fetchSemanticsNodes().isNotEmpty()
        }
        search.performTextReplacement("no matching track")
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("No matches").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Clear search").performClick()
        val count = "${state.artists.size} artists"
        compose.onNodeWithText(count).assertIsDisplayed()
    }

    @Test
    fun albumScreen() {
        val album = libraryState().library.albums.first { it.title == "Northern Lights" }
        var played = -1
        var openedArtist = false
        render("album", darkTheme = false, waitForImages = true) {
            AlbumScreen(
                album = album,
                loading = false,
                currentTrackId = album.tracks[1].id,
                onBack = {},
                onTrackClick = { played = it },
                onShufflePlay = {},
                onPlayAll = {},
                onArtistClick = { openedArtist = true },
                onQueueAlbum = {},
            )
        }
        compose.onNodeWithText("Disc 2").assertExists()
        compose.onNodeWithText("2019 · 4 songs · 16 min").assertIsDisplayed()
        // The header's artist line comes first; each song row names its artist too.
        compose.onAllNodesWithText("Aurora Fields").onFirst().performClick()
        assertTrue(openedArtist)
        compose.onNodeWithText("Glacier").performClick()
        assertEquals(album.tracks.indexOfFirst { it.title == "Glacier" }, played)
    }

    @Test
    fun albumThatIsGone() {
        render("album_missing", darkTheme = false) {
            AlbumScreen(null, loading = false, currentTrackId = null, onBack = {}, onTrackClick = {}, onShufflePlay = {}, onPlayAll = {})
        }
        compose.onNodeWithText("This isn't in your library anymore.").assertIsDisplayed()
    }

    @Test
    fun artistScreen() {
        val artist = libraryState().library.artists.first { it.name == "Aurora Fields" }
        var album: Album? = null
        render("artist", darkTheme = true, waitForImages = true) {
            ArtistScreen(
                artist = artist,
                loading = false,
                currentTrackId = null,
                onBack = {},
                onAlbumClick = { album = it },
                onTrackClick = {},
                onShufflePlay = {},
                onPlayAll = {},
                onQueueArtist = {},
            )
        }
        compose.onNodeWithText("2 albums · 6 songs").assertIsDisplayed()
        // The album card comes before the song of the same name.
        compose.onAllNodesWithText("Paper Boats").onFirst().performClick()
        assertEquals("Paper Boats", album?.title)
    }

    @Test
    fun artistScreenOfAGuest() {
        val library = libraryState().library
        val artist = library.artists.first { it.name == "Lena Park" }
        render("artist_guest", darkTheme = false, waitForImages = true) {
            ArtistScreen(artist, false, null, {}, {}, {}, {}, {}, library = library, onQueueArtist = {})
        }
        compose.onNodeWithText("Appears on").assertIsDisplayed()
    }

    @Test
    fun libraryWithoutFolder() {
        var choseFolder = false
        render("library_empty", darkTheme = false) {
            LibraryScreen(
                state = { LibraryUiState() },
                currentTrackId = { null },
                onChooseFolder = { choseFolder = true },
                onRescan = {},
                onTrackClick = { _, _ -> },
                onShufflePlay = {},
            )
        }
        compose.onNodeWithText("Choose your music folder").assertIsDisplayed()
        compose.onNodeWithText("Choose folder").performClick()
        assertEquals(true, choseFolder)
    }

    @Test
    fun libraryStates() {
        var state by mutableStateOf(LibraryUiState(folderName = "Music", isLoading = true, scanProgress = ScanProgress(120, 2000)))
        var retried = false
        compose.setContent {
            PbmTheme(darkTheme = false, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    LibraryScreen({ state }, { null }, {}, { retried = true }, { _, _ -> }, {})
                }
            }
        }
        compose.onNodeWithText("Reading 120 of 2000 songs…").assertIsDisplayed()
        snapshot("library_scanning")

        state = LibraryUiState(folderName = "Music", tracks = tracks, isRefreshing = true, scanProgress = ScanProgress(1, 3))
        compose.onNodeWithText("First Song").assertIsDisplayed()
        snapshot("library_refreshing")

        state = LibraryUiState(folderName = "Music", error = ScanError.NoAccess)
        compose.onNodeWithText("Try again").performClick()
        assertEquals(true, retried)
        snapshot("library_error")

        // The songs of the last scan are better than an error (the message comes from MusicApp).
        state = LibraryUiState(folderName = "Music", tracks = tracks, error = ScanError.Failed)
        compose.onNodeWithText("First Song").assertIsDisplayed()
    }

    @Test
    fun nowPlaying() {
        val actions = RecordingActions()
        render("now_playing", darkTheme = true, waitForImages = true) {
            NowPlayingScreen(state = playing.copy(isFavorite = true), actions = actions, onCollapse = {})
        }
        // By default only the heart, shuffle and repeat are buttons; the artwork's gestures do the rest, and
        // screen readers get them as actions on the title.
        listOf("Pause", "Next track", "Previous track", "Collapse player").forEach {
            compose.onAllNodesWithContentDescription(it).assertCountEquals(0)
        }
        compose.onNodeWithContentDescription("Shuffle").performClick()
        compose.onNodeWithContentDescription("Repeat").performClick()
        compose.onNodeWithContentDescription("Remove from favorites").performClick()
        val title = compose.onNodeWithText("Now playing")
        listOf("Pause", "Next track", "Previous track").forEach { title.performCustomAccessibilityActionWithLabel(it) }
        assertEquals(
            listOf("toggleShuffle", "cycleRepeatMode", "toggleFavorite", "togglePlayPause", "skipToNext", "skipToPrevious"),
            actions.calls,
        )
    }

    @Test
    fun nowPlayingWithLyrics() {
        val text = listOf("Night falls over the harbor", "Lamps along the pier", "", "Count the waves until the morning", "Every one of them is near", "Hold the line and pull it closer", "Let the quiet water steer", "Slowly now", "Home is right here")
        val lyrics = Lyrics(text.mapIndexed { index, line -> Lyrics.Line(index * 12_000L, line) }, isSynced = true)
        compose.setContent {
            PbmTheme(darkTheme = true, dynamicColor = false) {
                Surface { NowPlayingScreen(playing, NoOpPlayerActions, onCollapse = {}, positionMs = { 49_000 }, lyrics = lyrics) }
            }
        }
        compose.onNodeWithContentDescription("Lyrics").performClick()
        snapshot("now_playing_lyrics", waitForImages = true)
    }

    @Test
    fun nowPlayingWithoutTheHeartOffersItToScreenReaders() {
        val actions = RecordingActions()
        render("now_playing_no_heart", darkTheme = true) {
            NowPlayingScreen(playing, actions, onCollapse = {}, buttons = PlayerButtons(nowPlayingFavorite = false))
        }
        compose.onAllNodesWithContentDescription("Add to favorites").assertCountEquals(0)
        compose.onNodeWithText("Now playing").performCustomAccessibilityActionWithLabel("Add to favorites")
        assertEquals(listOf("toggleFavorite"), actions.calls)
    }

    @Test
    fun nowPlayingWithoutTheTitleKeepsTheHeart() {
        val actions = RecordingActions()
        render("now_playing_no_title", darkTheme = true) {
            NowPlayingScreen(playing, actions, onCollapse = {}, showTrackDetails = false)
        }
        compose.onNodeWithContentDescription("Add to favorites").performClick()
        assertEquals(listOf("toggleFavorite"), actions.calls)
    }

    @Test
    fun nowPlayingWithEveryButton() {
        val actions = RecordingActions()
        render("now_playing_all_buttons", darkTheme = true) {
            NowPlayingScreen(state = playing, actions = actions, onCollapse = {}, buttons = PlayerButtons.All)
        }
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.onNodeWithContentDescription("Next track").performClick()
        compose.onNodeWithContentDescription("Previous track").performClick()
        compose.onNodeWithContentDescription("Shuffle").performClick()
        compose.onNodeWithContentDescription("Repeat").performClick()
        assertEquals(listOf("togglePlayPause", "skipToNext", "skipToPrevious", "toggleShuffle", "cycleRepeatMode"), actions.calls)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun nowPlayingOnASmallPhone() {
        // With every button shown, the strictest case for fitting.
        render("now_playing_small", darkTheme = true) {
            NowPlayingScreen(state = playing, actions = NoOpPlayerActions, onCollapse = {}, buttons = PlayerButtons.All)
        }
        // The artwork shrinks; every control stays on screen.
        listOf("Shuffle", "Previous track", "Pause", "Next track", "Repeat").forEach {
            compose.onNodeWithContentDescription(it).assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun nowPlayingLandscape() {
        render("now_playing_landscape", darkTheme = false) {
            NowPlayingScreen(state = playing, actions = NoOpPlayerActions, onCollapse = {})
        }
        compose.onNodeWithContentDescription("Shuffle").assertIsDisplayed()
        compose.onNodeWithContentDescription("Repeat").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w891dp-h560dp-land-xxhdpi")
    fun nowPlayingTabletopKeepsControlsAndQueueBelowTheHinge() {
        val tracks = libraryState().tracks
        val first = tracks.first()
        val second = tracks.first { it.title == "Exit 42" }
        val next = QueueEntry(second.id, second.id, second.title, second.artist, second.artwork)
        val later = tracks.filter { it != first && it != second }.take(3).map {
            QueueEntry(it.id, it.id, it.title, it.artist)
        }
        val state = playing.copy(
            title = first.title,
            artist = first.artist,
            currentArtwork = first.artwork,
            next = next,
            queued = listOf(next),
            upcomingContext = later,
            upcomingContextName = "Songs",
        )
        val actions = RecordingActions()
        val hingeTop = 248.dp
        val hingeBottom = 260.dp
        var halfOpened by mutableStateOf(true)
        var queueOpen by mutableStateOf(false)
        render("now_playing_tabletop", darkTheme = true, waitForImages = true) {
            val fold = with(LocalDensity.current) {
                IntRect(0, hingeTop.roundToPx(), 891.dp.roundToPx(), hingeBottom.roundToPx())
            }
            NowPlayingScreen(
                state, actions, onCollapse = {}, onOpenQueue = { queueOpen = true },
                tabletopFold = fold.takeIf { halfOpened },
                tabletopQueue = if (queueOpen) {
                    { QueueSheet(state, actions, embedded = true) { queueOpen = false } }
                } else null,
            )
        }
        val artwork = compose.onNodeWithContentDescription("Album artwork").assertIsDisplayed().getBoundsInRoot()
        val title = compose.onNodeWithText(first.title).assertIsDisplayed().getBoundsInRoot()
        val artist = compose.onNodeWithText(checkNotNull(first.artist)).assertIsDisplayed().getBoundsInRoot()
        val upcoming = compose.onNodeWithText("Up Next: Exit 42 • The Coastlines").assertIsDisplayed().getBoundsInRoot()
        assertTrue(artwork.bottom <= hingeTop)
        assertTrue(title.left >= artwork.right)
        assertTrue(title.bottom <= hingeTop && artist.bottom <= hingeTop && upcoming.bottom <= hingeTop)
        val controls = listOf(
            "Seek bar", "Shuffle", "Repeat", "Previous track", "Pause", "Next track", "Collapse player",
            "Queue", "Seek back 10 seconds", "Seek forward 10 seconds",
        )
        for (control in controls) {
            val bounds = compose.onNodeWithContentDescription(control).assertIsDisplayed().getBoundsInRoot()
            assertTrue("$control must be below the hinge", bounds.top >= hingeBottom)
        }
        compose.onNodeWithContentDescription("Seek back 10 seconds").performClick()
        compose.onNodeWithContentDescription("Seek forward 10 seconds").performClick()
        assertEquals(listOf("seekBy:-10000", "seekBy:10000"), actions.calls)

        compose.onNodeWithContentDescription("Queue").performClick()
        val list = compose.onNodeWithTag(QUEUE_LIST_TAG).assertIsDisplayed().getBoundsInRoot()
        val toolbar = compose.onNodeWithText("Queue").assertIsDisplayed().getBoundsInRoot()
        assertTrue(list.top >= hingeBottom && toolbar.top >= hingeBottom)
        compose.onAllNodesWithContentDescription("Seek bar").assertCountEquals(0)
        compose.onNodeWithContentDescription("Album artwork").assertIsDisplayed()
        snapshot("now_playing_tabletop_queue", waitForImages = true)
        compose.onNodeWithContentDescription("Close queue").performClick()
        compose.onNodeWithContentDescription("Seek bar").assertIsDisplayed()

        compose.runOnIdle { halfOpened = false }
        compose.onAllNodesWithContentDescription("Seek back 10 seconds").assertCountEquals(0)
        compose.onNodeWithContentDescription("Seek bar").assertIsDisplayed()
        compose.onAllNodesWithText("Queue").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w690dp-h841dp-xxhdpi")
    fun unfoldedPortraitShowsThePlayerBesideTheQueueWithAResizableDivider() {
        val tracks = libraryState().tracks
        val first = tracks.first()
        val upcoming = tracks.drop(1).take(6).map { QueueEntry(it.id, it.id, it.title, it.artist, it.artwork) }
        val state = playing.copy(
            title = first.title,
            artist = first.artist,
            currentArtwork = first.artwork,
            next = upcoming.first(),
            upcomingContext = upcoming,
            upcomingContextName = "Songs",
        )
        val split = PlayerSplitState()
        var unfolded by mutableStateOf(true)
        render("now_playing_split", darkTheme = true, waitForImages = true) {
            NowPlayingScreen(
                state, NoOpPlayerActions, onCollapse = {},
                splitQueue = if (unfolded) {
                    { header -> QueueSheet(state, NoOpPlayerActions, embedded = true, containerColor = Color.Transparent, headerActions = header, onDismiss = null) }
                } else null,
                splitState = split,
            )
        }
        val width = 690.dp
        fun bounds(tag: String) = compose.onNodeWithTag(tag).getBoundsInRoot()
        fun near(expected: androidx.compose.ui.unit.Dp, actual: androidx.compose.ui.unit.Dp) =
            assertTrue("expected about $expected, was $actual", abs(expected.value - actual.value) <= 2f)

        // Half and half: the phone-sized player on the left, the queue on the right.
        near(width / 2, bounds(SPLIT_START_PANE_TAG).right)
        val artwork = compose.onNodeWithContentDescription("Album artwork").assertIsDisplayed().getBoundsInRoot()
        val list = compose.onNodeWithTag(QUEUE_LIST_TAG).assertIsDisplayed().getBoundsInRoot()
        assertTrue(artwork.right <= width / 2 && list.left >= width / 2)
        compose.onNodeWithText("Queue").assertIsDisplayed()
        compose.onNodeWithContentDescription("Shuffle").assertIsDisplayed()
        // The queue is part of the screen here: nothing to close.
        compose.onAllNodesWithContentDescription("Close queue").assertCountEquals(0)
        near(width / 2, bounds(SPLIT_DIVIDER_TAG).let { (it.left + it.right) / 2 })

        // Let go anywhere, the divider snaps to the nearest stop: here back to 1:1.
        // Touch positions are relative to the handle; x is where on screen to let go.
        fun dragDividerTo(x: androidx.compose.ui.unit.Dp) {
            val handleLeft = bounds(SPLIT_DIVIDER_TAG).left
            compose.onNodeWithTag(SPLIT_DIVIDER_TAG).performTouchInput {
                swipe(center, Offset((x - handleLeft).toPx(), centerY), 1_000)
            }
        }
        dragDividerTo(width / 2 - 40.dp)
        compose.waitForIdle()
        near(width / 2, bounds(SPLIT_START_PANE_TAG).right)

        // Near a third: player to queue 1:2.
        dragDividerTo(width / 3 + 16.dp)
        compose.waitForIdle()
        near(width / 3, bounds(SPLIT_START_PANE_TAG).right)
        compose.onNodeWithContentDescription("Album artwork").assertIsDisplayed()
        compose.onNodeWithTag(QUEUE_LIST_TAG).assertIsDisplayed()
        snapshot("now_playing_split_one_third")

        // Near two thirds: 2:1.
        dragDividerTo(width * 2 / 3 - 16.dp)
        compose.waitForIdle()
        near(width * 2 / 3, bounds(SPLIT_START_PANE_TAG).right)
        compose.onNodeWithContentDescription("Shuffle").assertIsDisplayed()
        snapshot("now_playing_split_two_thirds")

        // Near the edge, the queue closes and the player fills the screen.
        dragDividerTo(width - 40.dp)
        compose.waitForIdle()
        assertEquals(1f, split.fraction)
        compose.onAllNodesWithTag(QUEUE_LIST_TAG).assertCountEquals(0)
        near(width, bounds(SPLIT_START_PANE_TAG).right)
        // The handle leaves the edge to the back gesture; a button at the top brings the queue back.
        compose.onAllNodesWithTag(SPLIT_DIVIDER_TAG).assertCountEquals(0)
        snapshot("now_playing_split_player_only")
        compose.onNodeWithContentDescription("Show player and queue").performClick()
        compose.waitForIdle()
        near(width * 2 / 3, bounds(SPLIT_START_PANE_TAG).right)
        compose.onAllNodesWithContentDescription("Show player and queue").assertCountEquals(0)
        dragDividerTo(width - 40.dp)
        compose.waitForIdle()
        assertEquals(1f, split.fraction)

        // "Up Next" brings the queue back at the last ratio.
        compose.onNodeWithText("Up Next:", substring = true).performClick()
        compose.waitForIdle()
        near(width * 2 / 3, bounds(SPLIT_START_PANE_TAG).right)
        compose.onNodeWithTag(QUEUE_LIST_TAG).assertIsDisplayed()

        // Screen readers get the same choices on the divider.
        val divider = compose.onNodeWithTag(SPLIT_DIVIDER_TAG)
        divider.performCustomAccessibilityActionWithLabel("Queue full screen")
        compose.waitForIdle()
        assertEquals(0f, split.fraction)
        compose.onAllNodesWithContentDescription("Album artwork").assertCountEquals(0)
        compose.onNodeWithTag(QUEUE_LIST_TAG).assertIsDisplayed()
        compose.onAllNodesWithTag(SPLIT_DIVIDER_TAG).assertCountEquals(0)
        snapshot("now_playing_split_queue_only")
        compose.onNodeWithContentDescription("Show player and queue").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Album artwork").assertIsDisplayed()
        compose.onNodeWithTag(QUEUE_LIST_TAG).assertIsDisplayed()
        divider.performCustomAccessibilityActionWithLabel("Larger queue")
        compose.waitForIdle()
        near(width / 2, bounds(SPLIT_START_PANE_TAG).right)

        // Folding the phone brings back the usual player, without the queue.
        compose.runOnIdle { unfolded = false }
        compose.onAllNodesWithTag(SPLIT_DIVIDER_TAG).assertCountEquals(0)
        compose.onAllNodesWithTag(QUEUE_LIST_TAG).assertCountEquals(0)
        compose.onNodeWithContentDescription("Album artwork").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w732dp-h336dp-land-xhdpi")
    fun shortTabletopPaneScrollsToQueueAndKeepsItBelowTheFold() {
        val hinge = 168.dp
        var queueOpen by mutableStateOf(false)
        compose.setContent {
            val fold = with(LocalDensity.current) { IntRect(0, hinge.roundToPx(), 732.dp.roundToPx(), hinge.roundToPx()) }
            PbmTheme {
                NowPlayingScreen(
                    playing, NoOpPlayerActions, onCollapse = {}, onOpenQueue = { queueOpen = true },
                    tabletopFold = fold,
                    tabletopQueue = if (queueOpen) {
                        { QueueSheet(playing, NoOpPlayerActions, embedded = true) { queueOpen = false } }
                    } else null,
                )
            }
        }
        compose.onNodeWithContentDescription("Queue").performScrollTo().performClick()
        val list = compose.onNodeWithTag(QUEUE_LIST_TAG).assertIsDisplayed().getBoundsInRoot()
        assertTrue(list.top >= hinge)
        assertTrue(list.bottom <= 336.dp)
        compose.onNodeWithContentDescription("Close queue").assertIsDisplayed()
    }

    @Test
    fun miniPlayer() {
        var expanded = false
        render("mini_player", darkTheme = false, fullScreen = false) {
            MiniPlayer(state = playing, actions = NoOpPlayerActions, onClick = { expanded = true })
        }
        compose.onNodeWithText("Another Artist").performClick()
        assertEquals(true, expanded)
    }

    private fun render(
        name: String,
        darkTheme: Boolean,
        fullScreen: Boolean = true,
        waitForImages: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        compose.setContent {
            PbmTheme(darkTheme = darkTheme, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    if (fullScreen) content() else Box(Modifier.fillMaxSize(), Alignment.BottomCenter) { content() }
                }
            }
        }
        snapshot(name, waitForImages)
    }

    /**
     * Saves a screenshot. Artwork loads in the background with no signal to wait for, so
     * [waitForImages] just gives it a moment (only the picture is affected, not the checks).
     */
    private fun snapshot(name: String, waitForImages: Boolean = false, root: SemanticsNodeInteraction = compose.onRoot()) {
        if (waitForImages) {
            repeat(20) {
                Thread.sleep(50)
                compose.mainClock.advanceTimeBy(100)
            }
            compose.waitForIdle()
            // Coil's crossfade starts timing at an image's first draw, in real time; under the
            // test clock that first draw can be the capture itself. Draw once, let it finish.
            root.captureToImage()
            Thread.sleep(400)
        }
        val bitmap = root.captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * A small library with real cover images (written to files, like a folder's cover.jpg): a
     * two-disc album, an artist with two albums, a compilation, and a song with no tags.
     */
    private fun libraryState(): LibraryUiState {
        val dir = File(RuntimeEnvironment.getApplication().cacheDir, "covers").apply { mkdirs() }
        fun cover(name: String, from: Int, to: Int): Uri {
            val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            for (x in 0 until 96) for (y in 0 until 96) {
                bitmap.setPixel(x, y, androidx.core.graphics.ColorUtils.blendARGB(from, to, (x + y) / 190f))
            }
            val file = File(dir, "$name.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return Uri.fromFile(file)
        }
        val northern = cover("northern", 0xFF1B3A6B.toInt(), 0xFF38D9A9.toInt())
        val paper = cover("paper", 0xFFF2E8CF.toInt(), 0xFFBC6C25.toInt())
        val night = cover("night", 0xFF240046.toInt(), 0xFFFF6D00.toInt())
        val summer = cover("summer", 0xFFFFD166.toInt(), 0xFFEF476F.toInt())
        var n = 0
        fun song(title: String, artist: String?, album: String?, year: Int?, track: Int?, disc: Int? = null, art: Uri? = null, minutes: Int = 4) =
            Track(
                id = "song${++n}", uri = Uri.EMPTY, title = title, artist = artist, album = album,
                durationMs = minutes * 60_000L, trackNumber = track, discNumber = disc, year = year,
                path = "${album ?: "loose"}/$n.mp3", artworkUri = art,
            )
        val songs = listOf(
            song("Aurora", "Aurora Fields", "Northern Lights", 2019, 1, disc = 1, art = northern),
            song("Glacier", "Aurora Fields", "Northern Lights", 2019, 2, disc = 1, art = northern),
            song("Polar Night", "Aurora Fields", "Northern Lights", 2019, 1, disc = 2, art = northern),
            song("Thaw", "Aurora Fields", "Northern Lights", 2019, 2, disc = 2, art = northern),
            song("Origami", "Aurora Fields", "Paper Boats", 2015, 1, art = paper),
            song("Paper Boats", "Aurora Fields", "Paper Boats", 2015, 2, art = paper),
            song("Highway Lights", "The Coastlines", "Night Drive", 2021, 1, art = night),
            song("Exit 42", "The Coastlines", "Night Drive", 2021, 2, art = night),
            song("Sunburn", "Lena Park", "Summer Mix", 2023, 1, art = summer),
            song("Lemonade", "The Coastlines", "Summer Mix", 2023, 2, art = summer),
            song("voice-memo-0412", null, null, null, null, minutes = 1),
        )
        val library = MusicLibrary(songs)
        return LibraryUiState(
            folderName = "Music",
            library = library,
            tracks = sortSongs(songs, SortOrder(SongSortKey.Title)),
            albums = library.albums,
            artists = library.artists,
        )
    }

    private class RecordingActions : PlayerActions {
        val calls = mutableListOf<String>()
        override fun playTracks(tracks: List<Track>, startIndex: Int, contextName: String?) { calls += "playTracks" }
        override fun shufflePlay(tracks: List<Track>, clearQueue: Boolean, contextName: String?) { calls += "shufflePlay" }
        override fun playAll(tracks: List<Track>, contextName: String?) { calls += "playAll" }
        override fun togglePlayPause() { calls += "togglePlayPause" }
        override fun skipToNext() { calls += "skipToNext" }
        override fun skipToPrevious() { calls += "skipToPrevious" }
        override fun seekTo(positionMs: Long) { calls += "seekTo" }
        override fun seekBy(positionOffsetMs: Long) { calls += "seekBy:$positionOffsetMs" }
        override fun toggleShuffle() { calls += "toggleShuffle" }
        override fun cycleRepeatMode() { calls += "cycleRepeatMode" }
        override fun toggleFavorite() { calls += "toggleFavorite" }
    }
}
