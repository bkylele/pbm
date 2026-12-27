package com.pbm.player.data

import android.net.Uri
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Which songs are favorites, in what order, and how their hearts survive scans, moves and restarts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FavoritesTest {
    private val context = RuntimeEnvironment.getApplication()
    private val file = File(context.filesDir, "favorites.json")
    private var clock = 1_000L

    private fun song(id: String, title: String = "Song $id", album: String? = "Album", durationMs: Long = 200_000) =
        Track(id, Uri.parse(id), title, "Artist", album, durationMs)

    /** The stores' background thread. Each change is made and saved there, one after the other. */
    private val background = Executors.newSingleThreadExecutor()

    private fun store() = FavoritesStore(context, background.asCoroutineDispatcher(), now = { clock++ })

    /** Waits until every change asked for so far has been made and saved. */
    private fun settle() {
        background.submit {}.get()
    }

    private fun FavoritesStore.ids(): List<String> {
        settle()
        return state.value!!.songs.map { it.id }
    }

    @Before
    fun noFavorites() {
        file.delete()
    }

    @After
    fun stopBackground() {
        background.shutdown()
    }

    @Test
    fun theLastHeartedSongComesFirstAndAnAlbumKeepsItsOrder() {
        val store = store()
        store.set(listOf(song("a")), true)
        store.set(listOf(song("1"), song("2"), song("3")), true)
        assertEquals(listOf("1", "2", "3", "a"), store.ids())
        // Hearting a song again (say, with the rest of its album) doesn't move it.
        store.set(listOf(song("a"), song("b")), true)
        assertEquals(listOf("b", "1", "2", "3", "a"), store.ids())
    }

    /** A clock can stand still between two quick hearts, or jump back, say after the battery died. */
    @Test
    fun heartsStayInTheOrderTheyWereGivenWhateverTheClockSays() {
        val library = listOf(song("a"), song("b"), song("1"), song("2"), song("c"))
        val store = store()
        for (songs in listOf(listOf("a"), listOf("b"), listOf("1", "2"), listOf("c"))) {
            clock = if (songs == listOf("c")) 5 else 1_000
            store.set(library.filter { it.id in songs }, true)
            settle()
        }
        fun sorted(reversed: Boolean) =
            sortFavorites(library, store.state.value!!, SortOrder(FavoriteSortKey.DateHearted, reversed)).map { it.id }
        assertEquals(listOf("c", "1", "2", "b", "a"), sorted(reversed = true))
        assertEquals(listOf("a", "b", "1", "2", "c"), sorted(reversed = false))

        // Taken off and put back by Undo, each finds its place again.
        for (id in listOf("b", "c")) {
            val removed = store.state.value!!.of(listOf(song(id)))
            store.set(listOf(song(id)), false)
            store.add(removed)
            assertEquals(listOf("c", "1", "2", "b", "a"), store.ids())
        }
    }

    @Test
    fun favoritesAreStillThereAfterARestart() {
        store().apply { set(listOf(song("a"), song("b")), true) }
        settle()
        val reopened = store()
        assertEquals(listOf("a", "b"), runBlocking { reopened.current() }.songs.map { it.id })
        assertEquals("Song a", reopened.state.value!!.songs.first().title)
    }

    @Test
    fun aHeartGivenBeforeTheFileIsReadJoinsTheSavedOnes() {
        store().apply { set(listOf(song("old")), true) }
        settle()
        val reopened = store()
        reopened.set(listOf(song("new")), true) // Right away: the file may not have been read yet.
        assertEquals(listOf("new", "old"), reopened.ids())
    }

    /** Whichever songs are taken off, alone or out of an album hearted as one, Undo puts them back where they were. */
    @Test
    fun undoingARemovalPutsTheSongsBackWhereTheyWere() {
        val store = store()
        listOf(listOf("a"), listOf("1", "2", "3"), listOf("b"), listOf("4", "5")).forEach { group -> store.set(group.map { song(it) }, true) }
        val all = listOf("4", "5", "b", "1", "2", "3", "a")
        assertEquals(all, store.ids())
        for (subset in 1 until (1 shl all.size)) {
            val off = all.filterIndexed { i, _ -> subset and (1 shl i) != 0 }
            val removed = store.state.value!!.of(off.map { song(it) })
            store.set(off.map { song(it) }, false)
            assertEquals("without $off", all - off.toSet(), store.ids())
            store.add(removed)
            assertEquals("$off put back", all, store.ids())
        }
    }

    @Test
    fun aMovedOrRenamedSongKeepsItsHeart() {
        val hearted = FavoriteSongs().plus(listOf(song("music/a.mp3", "A"), song("music/b.mp3", "B")), nowMs = 1)
        val library = listOf(song("music/new/a.mp3", " a "), song("music/b.mp3", "B"), song("music/c.mp3", "C"))
        assertEquals(listOf("music/new/a.mp3", "music/b.mp3"), hearted.relinkedTo(library).songs.map { it.id })
    }

    @Test
    fun aSongWhoseTagsWereCorrectedIsStillFoundWhenItMovesLater() {
        val hearted = FavoriteSongs().plus(listOf(song("a.mp3", "Yelow")), nowMs = 5)
        val corrected = hearted.relinkedTo(listOf(song("a.mp3", "Yellow", album = "Parachutes", durationMs = 201_000)))
        assertEquals(listOf(Favorite("a.mp3", "Yellow", "Artist", "Parachutes", 201_000, addedMs = 5)), corrected.songs)
        val moved = song("new/a.mp3", "Yellow", album = "Parachutes", durationMs = 201_000)
        assertEquals(listOf("new/a.mp3"), corrected.relinkedTo(listOf(moved)).songs.map { it.id })

        // A file that couldn't be read this time only has its name: the tags known from before stay.
        val unread = Track("a.mp3", Uri.parse("a.mp3"), "a")
        assertSame(corrected, corrected.relinkedTo(listOf(unread)))
    }

    @Test
    fun aSongThatIsGoneKeepsItsHeartForWhenItComesBack() {
        val hearted = FavoriteSongs().plus(listOf(song("sdcard/a.mp3", "A")), nowMs = 1)
        val without = hearted.relinkedTo(listOf(song("phone/b.mp3", "B")))
        assertSame(hearted, without)
        assertTrue("sdcard/a.mp3" in without)
        assertEquals(emptyList<Track>(), without.among(listOf(song("phone/b.mp3", "B"))))
    }

    @Test
    fun anotherVersionOfALostSongDoesNotTakeItsHeart() {
        val hearted = FavoriteSongs().plus(listOf(song("a.mp3", "A", durationMs = 200_000)), nowMs = 1)
        val live = song("live.mp3", "A", durationMs = 320_000)
        val otherAlbum = song("best of.mp3", "A", album = "Best of")
        assertEquals(listOf("a.mp3"), hearted.relinkedTo(listOf(live, otherAlbum)).songs.map { it.id })
        assertEquals(listOf("copy.mp3"), hearted.relinkedTo(listOf(live, song("copy.mp3", "A", durationMs = 200_500))).songs.map { it.id })
    }

    @Test
    fun twoHeartedCopiesMoveToTwoPlaces() {
        val hearted = FavoriteSongs().plus(listOf(song("x/1", "A"), song("x/2", "A")), nowMs = 1)
        val moved = hearted.relinkedTo(listOf(song("y/1", "A"), song("y/2", "A")))
        assertEquals(setOf("y/1", "y/2"), moved.songs.mapTo(HashSet()) { it.id })
    }

    @Test
    fun oneUnreadableEntryDoesNotLoseTheOthers() {
        file.writeText("""{"version":1,"songs":[{"id":"a","title":"A"},{"title":"no id"},7,{"id":"b","title":"B"}]}""")
        assertEquals(listOf("a", "b"), runBlocking { store().current() }.songs.map { it.id })
        file.writeText("not json")
        assertEquals(emptyList<Favorite>(), runBlocking { store().current() }.songs)
    }

    @Test
    fun favoritesSortByWhenTheyWereHeartedOrLikeTheSongsTab() {
        val songs = listOf(song("1", "Banana"), song("2", "Apple"), song("3", "Cherry"), song("4", "Not hearted"))
        val hearted = FavoriteSongs().plus(songs.take(2), nowMs = 1).plus(listOf(songs[2]), nowMs = 2)
        fun titles(key: FavoriteSortKey, reversed: Boolean) =
            sortFavorites(songs, hearted, SortOrder(key, reversed)).map { it.title }
        assertEquals(listOf("Cherry", "Banana", "Apple"), titles(FavoriteSortKey.DateHearted, reversed = true))
        assertEquals(listOf("Banana", "Apple", "Cherry"), titles(FavoriteSortKey.DateHearted, reversed = false))
        assertEquals(listOf("Apple", "Banana", "Cherry"), titles(FavoriteSortKey.Title, reversed = false))
    }

    @Test
    fun aSelectionIsAFavoriteOnlyIfEverySongIs() {
        val hearted = FavoriteSongs().plus(listOf(song("1"), song("2")), nowMs = 1)
        assertTrue(hearted.containsAll(listOf(song("1"), song("2"))))
        assertFalse(hearted.containsAll(listOf(song("1"), song("3"))))
        assertFalse(hearted.containsAll(emptyList()))
    }
}
