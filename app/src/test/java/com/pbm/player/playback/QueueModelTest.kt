package com.pbm.player.playback

import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.SessionCommand
import com.pbm.player.data.Track
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Runs random queue commands on the real player and compares what the queue sheet shows (Played, the
 * current song, Up next, and the album or list) with plain lists edited the way the command describes.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QueueModelTest {
    /** The queue as the sheet shows it: ids in the order the songs play. */
    private data class Lists(
        val played: List<String>,
        val current: String?,
        val upNext: List<String>,
        val context: List<String>,
    ) {
        fun of(section: QueueSection) = when (section) {
            QueueSection.Played -> played
            QueueSection.UpNext -> upNext
            QueueSection.Playlist -> context
        }

        fun with(section: QueueSection, rows: List<String>) = when (section) {
            QueueSection.Played -> copy(played = rows)
            QueueSection.UpNext -> copy(upNext = rows)
            QueueSection.Playlist -> copy(context = rows)
        }
    }

    private class Rig {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        val history = PlaybackHistory()
        val queue = ManualQueue(player, history)

        /** The song in each place the queue has ever shown. */
        val trackOf = mutableMapOf<String, String>()

        init {
            player.setShuffleOrder(CurrentFirstShuffleOrder())
            player.addListener(ShuffleFromCurrent(player))
            player.addListener(queue)
        }

        fun send(command: SessionCommand, args: Bundle.() -> Unit = {}) {
            queue.run(command, Bundle().apply(args))
            shadowOf(Looper.getMainLooper()).idle()
        }

        fun lists(): Lists {
            val upcoming = player.upcomingIndices()
            val (manual, context) = upcoming.partition { player.getMediaItemAt(it).queueEntryId != null }
            assertEquals("requests come first", manual + context, upcoming)
            assertEquals("each song is somewhere", player.mediaItemCount, player.currentTimeline.playOrder(player.shuffleModeEnabled).toSet().size)
            val lists = Lists(
                played = history.visits.value.map { it.entryId },
                current = player.currentMediaItem?.let { id(player.currentMediaItemIndex) },
                upNext = manual.map(::id),
                context = context.map(::id),
            )
            (0 until player.mediaItemCount).forEach { trackOf[id(it)] = player.getMediaItemAt(it).mediaId }
            history.visits.value.forEach { trackOf[it.entryId] = it.track.id }
            // They key the rows of the queue sheet, and a list with the same key twice crashes.
            val ids = lists.played + listOfNotNull(lists.current) + lists.upNext + lists.context
            assertEquals("ids are unique", ids.distinct(), ids)
            return lists
        }

        fun idle() = shadowOf(Looper.getMainLooper()).idle()

        private fun id(index: Int) = player.getMediaItemAt(index).occurrenceId(index)

        /** Whether the current song was asked for: it leaves the queue once another one plays. */
        val playingARequest get() = player.currentMediaItem?.queueEntryId != null

        /** The songs of the list itself, wherever they are, without the current one. */
        fun listSongs() = (0 until player.mediaItemCount)
            .filter { it != player.currentMediaItemIndex && player.getMediaItemAt(it).queueEntryId == null }.map(::id)

        /** What is to come of the list: the songs after the current one and, with repeat all, those before it. */
        fun contextFromThePlaylist(): List<String> {
            val order = if (player.shuffleModeEnabled) player.currentTimeline.playOrder(shuffled = true) else (0 until player.mediaItemCount).toList()
            val at = order.indexOf(player.currentMediaItemIndex)
            val ahead = order.drop(at + 1) + if (player.repeatMode == Player.REPEAT_MODE_ALL) order.take(at) else emptyList()
            return ahead.filter { player.getMediaItemAt(it).queueEntryId == null }.map(::id)
        }

        fun release() = player.release()
    }

    private fun <T> List<T>.moved(from: T, to: T): List<T> = toMutableList().apply {
        val target = indexOf(to)
        remove(from)
        add(target, from)
    }

    private fun Lists.without(ids: Set<String>) =
        copy(played = played - ids, upNext = upNext - ids, context = context - ids)

    /** The lists once [target], one of the songs to come, plays: [played] are the rows that history gained. */
    private fun Lists.playing(target: String, played: List<String>, wasARequest: Boolean, repeatAll: Boolean): Lists {
        val passed = (upNext + context).takeWhile { it != target }
        // With repeat all, what was passed of the list comes round again.
        val old = listOfNotNull(current.takeIf { !wasARequest })
        val newContext = when {
            !repeatAll -> if (target in context) context.dropWhile { it != target }.drop(1) else context
            target in context -> context.dropWhile { it != target }.drop(1) + old + context.takeWhile { it != target }
            else -> context + old
        }
        return Lists(this.played + played, target, upNext - passed.toSet() - target, newContext)
    }

    /** The lists after going back to [target], a song of the list that is no longer in the queue or, with repeat all, its last one. */
    private fun Lists.backTo(target: String, played: List<String>, wasARequest: Boolean) =
        Lists(played, target, upNext - target, listOfNotNull(current.takeIf { !wasARequest }) + context - target)

    /** The new row [again] of the song that was playing, which is to be heard again. */
    private fun Rig.checkAgain(before: Lists, again: String) {
        assertTrue("$again is new", again !in before.played + before.upNext + before.context && again != before.current)
        assertEquals(before.current?.let(trackOf::getValue), trackOf.getValue(again))
    }

    /**
     * The lists after going back to the first of [visits], which are the end of what was played.
     * [previous] is the song before the current one in the playlist.
     */
    private fun Rig.rewound(before: Lists, visits: List<HistoryVisit>, previous: String?, wasARequest: Boolean, repeatAll: Boolean): Lists {
        val target = visits.first()
        val played = before.played.takeWhile { it != target.entryId }
        // The song just heard is simply gone back to.
        if (visits.size == 1 && !wasARequest && before.upNext.isEmpty() && target.originalEntryId == previous) {
            return before.backTo(target.originalEntryId, played, wasARequest)
        }
        // What was played since comes again, then the song playing now, as requests.
        val again = lists().upNext.getOrElse(visits.size - 1) { "missing" }
        checkAgain(before, again)
        val old = listOfNotNull(before.current.takeIf { repeatAll && !wasARequest })
        return Lists(played, target.entryId, visits.drop(1).map { it.entryId } + again + before.upNext, before.context + old)
    }

    /** The rows history gained since [before], which must be for the songs [of]. */
    private fun Rig.newVisits(before: Lists, of: List<String?>): List<String> {
        val added = history.visits.value.drop(before.played.size)
        assertEquals("what history gained", of, added.map { it.originalEntryId })
        return added.map { it.entryId }
    }

    private fun run(seed: Int, steps: Int) {
        val random = Random(seed)
        val rig = Rig()
        val log = mutableListOf<String>()
        var songs = 0
        fun track() = "song-${songs++}".let { Track(it, Uri.parse("file:///$it.mp3"), it) }
        val repeatModes = listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL, Player.REPEAT_MODE_ONE)
        try {
            rig.player.setMediaItems(List(random.nextInt(1, 9)) { track().toMediaItem() }, 0, 0L)
            rig.player.repeatMode = repeatModes.random(random)
            if (random.nextBoolean()) rig.player.shuffleModeEnabled = true
            rig.idle()
            repeat(steps) {
                val before = rig.lists()
                val everything = before.played + before.upNext + before.context
                val some = everything.filter { random.nextInt(3) == 0 }.toSet()
                val wasARequest = rig.playingARequest
                val repeatAll = rig.player.repeatMode == Player.REPEAT_MODE_ALL
                // The player's song before this one: itself, if it is all there is and repeats.
                val previous = rig.player.previousMediaItemIndex.takeIf { it != C.INDEX_UNSET }
                    ?.let { rig.player.getMediaItemAt(it).occurrenceId(it) }
                val expected: Lists? = when (random.nextInt(16)) {
                    0, 1 -> {
                        val front = random.nextBoolean()
                        log += "enqueue front=$front"
                        rig.send(QueueCommands.add) { putAll(QueueCommands.addArgs(listOf(track()), front)) }
                        val added = rig.lists().upNext.let { if (front) it.first() else it.last() }
                        before.copy(upNext = if (front) listOf(added) + before.upNext else before.upNext + added)
                    }
                    2 -> {
                        log += "remove $some"
                        rig.send(QueueCommands.remove) { putStringArrayList(QueueCommands.ENTRIES, ArrayList(some)) }
                        before.without(some)
                    }
                    3 -> {
                        log += "to end $some"
                        rig.send(QueueCommands.moveToEnd) { putStringArrayList(QueueCommands.ENTRIES, ArrayList(some)) }
                        before.without(some).let { it.copy(upNext = it.upNext + everything.filter(some::contains)) }
                    }
                    4 -> {
                        val section = QueueSection.entries.random(random)
                        val list = before.of(section)
                        if (list.size < 2) null else {
                            val (from, to) = list.shuffled(random)
                            log += "move $from to $to"
                            rig.send(QueueCommands.move) {
                                putString(QueueCommands.SECTION, section.name)
                                putString(QueueCommands.ENTRY, from)
                                putString(QueueCommands.DESTINATION, to)
                            }
                            before.with(section, list.moved(from, to))
                        }
                    }
                    5, 6, 7 -> if (everything.isEmpty()) null else {
                        val id = everything.random(random)
                        val section = QueueSection.entries.random(random)
                        val destination = before.of(section)
                        if (id in destination) null else {
                            val anchor = destination.randomOrNull(random)?.takeIf { random.nextInt(4) > 0 }
                            val after = random.nextBoolean()
                            log += "transfer $id to $section anchor=$anchor after=$after"
                            rig.send(QueueCommands.transfer) {
                                putString(QueueCommands.ENTRY, id)
                                putString(QueueCommands.SECTION, section.name)
                                putString(QueueCommands.DESTINATION, anchor)
                                putBoolean(QueueCommands.AFTER, after)
                            }
                            val at = if (anchor == null) (if (after) destination.size else 0) else destination.indexOf(anchor) + if (after) 1 else 0
                            val inserted = destination.toMutableList().apply { add(at, id) }
                            before.without(setOf(id)).with(section, inserted)
                        }
                    }
                    8 -> (before.upNext + before.context).firstOrNull()?.let { next ->
                        log += "next"
                        rig.player.seekToNextMediaItem()
                        rig.idle()
                        before.playing(next, rig.newVisits(before, listOf(before.current)), wasARequest, repeatAll)
                    }
                    // The players aren't prepared, so no song is far enough along for Previous to restart it.
                    9 -> {
                        log += "previous"
                        val heard = rig.history.visits.value.lastOrNull()
                        rig.send(QueueCommands.previous)
                        val inTheList = previous?.takeIf { it != before.current && (heard == null || heard.originalEntryId == it) }
                        val target = inTheList ?: heard?.entryId
                        if (target == null) before else {
                            if (inTheList != null) {
                                // With repeat all, the song before this one is the last to come.
                                if (repeatAll) assertEquals((before.upNext + before.context).last(), previous)
                                else assertTrue("$previous is still to come", previous !in before.upNext + before.context)
                            }
                            // The song that was left comes again: a request first of all, a song of the list after the requests.
                            val again = if (wasARequest) listOf(rig.lists().upNext.first()).onEach { rig.checkAgain(before, it) } else emptyList()
                            before.backTo(target, before.played.dropLast(1), wasARequest).let { it.copy(upNext = again + it.upNext) }
                        }
                    }
                    10 -> if (everything.isEmpty()) null else {
                        val id = everything.random(random)
                        log += "tap $id"
                        val visits = rig.history.visits.value.dropWhile { it.entryId != id }
                        rig.send(QueueCommands.seek) { putString(QueueCommands.ENTRY, id) }
                        if (id !in before.played) {
                            val passed = (before.upNext + before.context).takeWhile { it != id }
                            before.playing(id, rig.newVisits(before, listOf(before.current) + passed), wasARequest, repeatAll)
                        } else rig.rewound(before, visits, previous, wasARequest, repeatAll)
                    }
                    11 -> {
                        // Also the current song, which gets a second place.
                        val id = if (everything.isEmpty() || random.nextInt(5) == 0) before.current!! else everything.random(random)
                        val front = random.nextBoolean()
                        log += "add $id to the queue front=$front"
                        rig.send(QueueCommands.queueEntry) {
                            putString(QueueCommands.ENTRY, id)
                            putBoolean(QueueCommands.FRONT, front)
                        }
                        val queued = if (id != before.current) id else rig.lists().upNext.let { if (front) it.first() else it.last() }
                        before.without(setOf(id)).let { it.copy(upNext = if (front) listOf(queued) + it.upNext else it.upNext + queued) }
                    }
                    12 -> if (random.nextInt(4) > 0) null else {
                        log += "clear"
                        rig.send(QueueCommands.clear)
                        before.copy(played = emptyList(), upNext = emptyList())
                    }
                    13 -> {
                        val mode = repeatModes.random(random)
                        log += "repeat $mode"
                        rig.player.repeatMode = mode
                        rig.idle()
                        before.copy(context = rig.contextFromThePlaylist())
                    }
                    else -> {
                        log += "shuffle"
                        rig.player.shuffleModeEnabled = !rig.player.shuffleModeEnabled
                        rig.idle()
                        // A new order starts at the current song, so everything else is to come.
                        if (rig.player.shuffleModeEnabled) assertEquals(rig.listSongs().toSet(), rig.contextFromThePlaylist().toSet())
                        before.copy(context = rig.contextFromThePlaylist())
                    }
                }
                if (expected != null) assertEquals(expected, rig.lists())
            }
        } catch (failure: Throwable) {
            throw AssertionError("seed $seed after:\n${log.joinToString("\n")}\nshuffle=${rig.player.shuffleModeEnabled} repeat=${rig.player.repeatMode}: ${failure.message}", failure)
        } finally {
            rig.release()
        }
    }

    @Test
    fun randomCommandsMatchPlainLists() {
        repeat(200) { seed -> run(seed, steps = 40) }
    }
}
