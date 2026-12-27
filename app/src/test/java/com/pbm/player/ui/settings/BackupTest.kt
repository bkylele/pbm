package com.pbm.player.ui.settings

import android.app.Application
import android.content.Context
import android.net.Uri
import com.pbm.player.PbmApplication
import com.pbm.player.R
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.FavoriteSortKey
import com.pbm.player.data.FavoritesStore
import com.pbm.player.data.LibraryPreferences
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.data.TrackCache
import com.pbm.player.data.realisticLibrary
import com.pbm.player.playback.sound.EqualizerSettings
import com.pbm.player.playback.sound.SoundSettings
import com.pbm.player.playback.sound.VolumeLeveling
import com.pbm.player.ui.player.PlayerButtons
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.player.PlayerGestures
import com.pbm.player.ui.player.style.CoverShape
import com.pbm.player.ui.player.style.PlayerBackground
import com.pbm.player.ui.player.style.PlayerStyle
import com.pbm.player.ui.player.style.SeekBarStyle
import com.pbm.player.ui.player.style.SkipAnimation
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val favorites: FavoritesStore by lazy { (context as PbmApplication).favorites }
    private val file = File(context.cacheDir, "backup.json")
    private val uri = Uri.fromFile(file)

    /** Every setting differs from its default. */
    private val changed = SettingsState(
        gestures = PlayerGestures(
            artworkTap = PlayerGestureAction.Next, artworkDoubleTap = PlayerGestureAction.Previous,
            artworkLongPress = PlayerGestureAction.None, artworkSwipeLeft = PlayerGestureAction.ShowAlbum,
            artworkSwipeRight = PlayerGestureAction.ShowArtist, nowPlayingSwipeDown = PlayerGestureAction.None,
            miniPlayerSwipeLeft = PlayerGestureAction.PlayPause, miniPlayerSwipeRight = PlayerGestureAction.None,
            miniPlayerSwipeUp = PlayerGestureAction.Next, listSwipeLeft = PlayerGestureAction.QueueFront,
            listSwipeRight = PlayerGestureAction.QueueBack, queueSwipeLeft = PlayerGestureAction.None,
            queueSwipeRight = PlayerGestureAction.QueueBack,
        ),
        appearance = AppearanceSettings(
            PlayerButtons.All.copy(nowPlayingFavorite = false), showArtwork = false, showTrackDetails = false,
            playerStyle = PlayerStyle(
                CoverShape.entries.last(), SkipAnimation.entries.last(), SeekBarStyle.entries.last(), PlayerBackground.entries.last(),
            ),
        ),
        clearQueueOnShufflePlay = false, relativeSeeking = true, keepPlayingWhenClosed = true,
        sound = SoundSettings(7, VolumeLeveling.Album, EqualizerSettings(true, List(EqualizerSettings.BANDS_HZ.size) { it - 4.5f })),
    )

    private fun track(id: String, title: String = "Song $id") = Track(id, Uri.parse("content://music/$id"), title, "Artist", "Album", 200_000)

    private suspend fun restoreWith(tracks: List<Track>): Backup.Result {
        (context as PbmApplication).library.show(MusicLibrary(tracks))
        return Backup.restore(context, uri)
    }

    private fun clear() {
        listOf("settings", "library").forEach { context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
    }

    @Before
    fun setUp() = clear()

    @Test
    fun everythingComesBackOnAnotherPhone() = runBlocking {
        SettingsPreferences(context).write(changed)
        with(LibraryPreferences(context)) {
            folderUri = Uri.parse("content://docs/tree/private-folder")
            songSort = SortOrder(SongSortKey.Artist, reversed = true)
            albumSort = SortOrder(AlbumSortKey.Year)
            artistSort = SortOrder(ArtistSortKey.Name, reversed = true)
            favoriteSort = SortOrder(FavoriteSortKey.Title)
        }
        favorites.set(listOf(track("a"), track("b")), true)
        assertEquals(Backup.Saved(2), Backup.save(context, uri))
        assertFalse("the folder stays private", "private-folder" in file.readText())

        clear()
        favorites.set(listOf(track("a"), track("b")), false)
        assertEquals(0, favorites.current().songs.size)
        assertEquals(SettingsState(), SettingsPreferences(context).read())

        // There, the same songs have other addresses.
        val there = listOf(track("x", "Something else"), track("y", "Song b"), track("z", "Song a"))
        assertEquals(Backup.Restored(2), restoreWith(there))
        assertEquals(changed, SettingsPreferences(context).read())
        with(LibraryPreferences(context)) {
            assertEquals(null, folderUri)
            assertEquals(SortOrder(SongSortKey.Artist, reversed = true), songSort)
            assertEquals(SortOrder(AlbumSortKey.Year), albumSort)
            assertEquals(SortOrder(ArtistSortKey.Name, reversed = true), artistSort)
            assertEquals(SortOrder(FavoriteSortKey.Title), favoriteSort)
        }
        assertEquals(listOf("z", "y"), favorites.current().songs.map { it.id })
    }

    @Test
    fun restoringTwiceAddsNothingAndARemovedHeartStaysRemoved() = runBlocking {
        favorites.set(listOf(track("old")), true)
        Backup.save(context, uri)
        favorites.set(listOf(track("old")), false)
        val here = listOf(track("new", "Song old"))
        favorites.set(here, true) // Hearted again here, before the backup is restored.
        repeat(2) { restoreWith(here) }
        assertEquals(listOf("new"), favorites.current().songs.map { it.id })

        favorites.set(here, false)
        favorites.relink(here) // The next scan.
        assertEquals(emptyList<Any>(), favorites.current().songs)
    }

    /** Android may close PBM while the file picker is open, and start it again with the picked file. */
    @Test
    fun findsTheSongsBeforeTheLibraryIsOnScreen() = runBlocking {
        val folder = Uri.parse("content://docs/tree/music")
        val here = listOf(track("new", "Song old"))
        LibraryPreferences(context).folderUri = folder
        TrackCache(context).save(folder, "Music", here)
        favorites.set(listOf(track("old")), true)
        Backup.save(context, uri)
        favorites.set(listOf(track("old")), false)
        favorites.set(here, true)
        assertEquals(Backup.Restored(1), Backup.restore(context, uri))
        assertEquals(listOf("new"), favorites.current().songs.map { it.id })
    }

    @Test
    fun aFileFromElsewhereChangesNothing() = runBlocking {
        SettingsPreferences(context).write(changed)
        for ((content, reason) in listOf(
            "" to R.string.backup_unknown_file,
            "not JSON" to R.string.backup_unknown_file,
            "[1, 2]" to R.string.backup_unknown_file,
            """{"version": 1, "settings": {"equalizer": false}}""" to R.string.backup_unknown_file,
            """{"app": "PBM", "version": 2, "settings": {"equalizer": false}}""" to R.string.backup_too_new,
        )) {
            file.writeText(content)
            assertEquals(content, Backup.Failed(reason), Backup.restore(context, uri))
        }
        file.writeBytes(ByteArray(33 * 1024 * 1024) { ' '.code.toByte() })
        assertEquals("a film, say", Backup.Failed(R.string.backup_unknown_file), Backup.restore(context, uri))
        file.delete()
        assertEquals(Backup.Failed(R.string.backup_not_read), Backup.restore(context, uri))
        assertEquals(Backup.Failed(R.string.backup_not_written), Backup.save(context, Uri.fromFile(File(context.cacheDir, "no/such/folder.json"))))
        assertEquals(changed, SettingsPreferences(context).read())
    }

    @Test
    fun valuesOfTheWrongKindAreIgnoredOneByOne() = runBlocking {
        file.writeText(
            """{"app": "PBM", "version": 1,
            "settings": {"equalizer": "yes", "crossfade_seconds": 99, "style_cover": 3, "volume_leveling": "Loudest", "relative_seeking": true, "unknown": 1},
            "sorting": {"song_sort": "Color", "song_sort_reversed": true, "folder_uri": "content://elsewhere"},
            "favorites": {"songs": [{"id": "a", "title": "Song a"}, {"title": "no id"}, 5]}}""",
        )
        assertEquals(Backup.Restored(1), Backup.restore(context, uri))
        val expected = SettingsState(relativeSeeking = true, sound = SoundSettings(crossfadeSeconds = SoundSettings.MAX_CROSSFADE_SECONDS))
        assertEquals(expected, SettingsPreferences(context).read())
        assertEquals(SortOrder(SongSortKey.Title, reversed = true), LibraryPreferences(context).songSort)
        assertEquals(null, LibraryPreferences(context).folderUri)
        assertEquals(listOf("a"), favorites.current().songs.map { it.id })
    }

    @Test
    fun aShorterBackupOverALongerFileIsWhole() = runBlocking {
        file.writeText("x".repeat(100_000))
        Backup.save(context, uri)
        assertEquals("PBM", JSONObject(file.readText()).getString("app"))
        assertTrue(file.length() < 100_000)
    }

    @Test
    fun aLargeLibraryIsQuick() = runBlocking {
        val tracks = realisticLibrary(3_200)
        favorites.set(tracks, true)
        assertEquals(Backup.Saved(3_200), Backup.save(context, uri))
        favorites.set(tracks, false)
        val moved = tracks.map { it.copy(id = "moved/${it.id}") }
        val start = System.nanoTime()
        assertEquals(Backup.Restored(3_200), restoreWith(moved))
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(moved.map { it.id }.toSet(), favorites.current().songs.map { it.id }.toSet())
        println("restored 3,200 favorites in $ms ms, ${file.length() / 1024} KB")
        assertTrue("$ms ms", ms < 5_000)
    }

    @Test
    fun theFileNameSaysWhenItWasMade() = assertEquals("pbm-backup-2026-12-25.json", Backup.fileName(LocalDate.of(2026, 12, 25)))
}
