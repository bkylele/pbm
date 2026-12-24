package com.pbm.player.playback

import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import com.pbm.player.data.Track
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Runs random queue commands on the real player and compares the queue sheet's three lists (Played,
 * Up next, and the album or list) with plain lists edited the way the command describes.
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
    )

    private class Rig {
        val app = RuntimeEnvironment.getApplication()
        val player = ExoPlayer.Builder(app).build()
        val history = PlaybackHistory()
        val queue = ManualQueue(player, history)
        val session = MediaSession.Builder(app, player).setCallback(queue).build()
        val controller = MediaSession.ControllerInfo.createTestOnlyControllerInfo(app.packageName, 0, 0, 0, 0, true, Bundle.EMPTY, true)

        init {
            player.setShuffleOrder(CurrentFirstShuffleOrder())
            player.addListener(ShuffleFromCurrent(player))
            player.addListener(queue)
        }

        fun send(command: SessionCommand, args: Bundle.() -> Unit = {}) {
            queue.onCustomCommand(session, controller, command, Bundle().apply(args))
            shadowOf(Looper.getMainLooper()).idle()
        }

        fun lists(): Lists {
            val upcoming = player.upcomingIndices()
            fun id(index: Int) = player.getMediaItemAt(index).occurrenceId(index)
            val (manual, context) = upcoming.partition { player.getMediaItemAt(it).queueEntryId != null }
            assertEquals("requests come first", manual + context, upcoming)
            assertEquals("each song is somewhere", player.mediaItemCount, player.currentTimeline.playOrder(player.shuffleModeEnabled).toSet().size)
            val lists = Lists(
                played = history.visits.value.map { it.entryId },
                current = player.currentMediaItem?.let { id(player.currentMediaItemIndex) },
                upNext = manual.map(::id),
                context = context.map(::id),
            )
            // They key the rows of the queue sheet, and a list with the same key twice crashes.
            val ids = lists.played + listOfNotNull(lists.current) + lists.upNext + lists.context
            assertEquals("ids are unique", ids.distinct(), ids)
            return lists
        }

        fun release() {
            session.release()
            player.release()
        }
    }

    private fun <T> List<T>.moved(from: T, to: T): List<T> = toMutableList().apply {
        val target = indexOf(to)
        remove(from)
        add(target, from)
    }

    private fun Lists.without(ids: Set<String>) =
        copy(played = played - ids, upNext = upNext - ids, context = context - ids)

    private fun run(seed: Int, steps: Int) {
        val random = Random(seed)
        val rig = Rig()
        val log = mutableListOf<String>()
        var songs = 0
        fun track() = "song-${songs++}".let { Track(it, Uri.parse("file:///$it.mp3"), it) }
        try {
            rig.player.setMediaItems(List(random.nextInt(1, 9)) { track().toMediaItem() }, 0, 0L)
            rig.player.repeatMode = if (random.nextInt(3) == 0) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
            if (random.nextBoolean()) rig.player.shuffleModeEnabled = true
            shadowOf(Looper.getMainLooper()).idle()
            repeat(steps) {
                val before = rig.lists()
                val everything = before.played + before.upNext + before.context
                val some = everything.filter { random.nextInt(3) == 0 }.toSet()
                val expected: Lists? = when (random.nextInt(14)) {
                    0, 1 -> {
                        val front = random.nextBoolean()
                        log += "enqueue front=$front"
                        rig.send(QueueCommands.add) { putAll(QueueCommands.enqueueArgs(track(), front)) }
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
                        val section = random.nextInt(3)
                        val list = listOf(before.played, before.upNext, before.context)[section]
                        if (list.size < 2) null else {
                            val (from, to) = list.shuffled(random)
                            log += "move $from to $to"
                            rig.send(listOf(QueueCommands.moveHistory, QueueCommands.move, QueueCommands.moveContext)[section]) {
                                putString(QueueCommands.ENTRY, from)
                                putString(QueueCommands.DESTINATION, to)
                            }
                            val moved = list.moved(from, to)
                            when (section) {
                                0 -> before.copy(played = moved)
                                1 -> before.copy(upNext = moved)
                                else -> before.copy(context = moved)
                            }
                        }
                    }
                    5, 6, 7 -> if (everything.isEmpty()) null else {
                        val id = everything.random(random)
                        val section = QueueSection.entries.random(random)
                        val destination = when (section) {
                            QueueSection.Played -> before.played
                            QueueSection.UpNext -> before.upNext
                            else -> before.context
                        }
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
                            val rest = before.without(setOf(id))
                            when (section) {
                                QueueSection.Played -> rest.copy(played = inserted)
                                QueueSection.UpNext -> rest.copy(upNext = inserted)
                                else -> rest.copy(context = inserted)
                            }
                        }
                    }
                    8, 9 -> if (before.upNext.isEmpty() && before.context.isEmpty()) null else {
                        log += "next"
                        rig.player.seekToNextMediaItem()
                        shadowOf(Looper.getMainLooper()).idle()
                        val now = rig.lists()
                        assertEquals((before.upNext + before.context).first(), now.current)
                        assertEquals(before.played, now.played.dropLast(1))
                        assertEquals(before.upNext.drop(1), now.upNext)
                        null
                    }
                    10 -> if (everything.isEmpty()) null else {
                        val id = everything.random(random)
                        log += "tap $id"
                        rig.send(QueueCommands.seek) { putString(QueueCommands.ENTRY, id) }
                        val now = rig.lists()
                        if (id in before.played) {
                            assertEquals(before.played.takeWhile { it != id }, now.played)
                        } else {
                            assertEquals(id, now.current)
                            val passed = (before.upNext + before.context).takeWhile { it != id }
                            assertEquals(before.played.size + 1 + passed.size, now.played.size)
                            assertEquals(before.upNext - passed.toSet() - id, now.upNext)
                        }
                        null
                    }
                    11 -> if (everything.isEmpty()) null else {
                        val id = everything.random(random)
                        val front = random.nextBoolean()
                        log += "add $id to the queue front=$front"
                        rig.send(QueueCommands.queueEntry) {
                            putString(QueueCommands.ENTRY, id)
                            putBoolean(QueueCommands.FRONT, front)
                        }
                        before.without(setOf(id)).let { it.copy(upNext = if (front) listOf(id) + it.upNext else it.upNext + id) }
                    }
                    12 -> if (random.nextInt(4) > 0) null else {
                        log += "clear"
                        rig.send(QueueCommands.clear)
                        before.copy(played = emptyList(), upNext = emptyList())
                    }
                    else -> {
                        log += "shuffle"
                        rig.player.shuffleModeEnabled = !rig.player.shuffleModeEnabled
                        shadowOf(Looper.getMainLooper()).idle()
                        val now = rig.lists()
                        assertEquals(before.upNext, now.upNext)
                        null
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
        repeat(120) { seed -> run(seed, steps = 40) }
    }
}
