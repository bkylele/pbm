package com.pbm.player.ui.player.style

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every skip animation is one continuous movement, wherever a finger, a spring or a fling takes it. */
class SkipAnimationTest {
    private val step = 0.002f

    private fun SkipAnimation.at(offset: Float, round: Boolean = false) = CoverPose().also { pose(offset, it, round = round) }

    @Test
    fun theCurrentCoverRestsStraightAndFullyVisible() {
        for (animation in SkipAnimation.entries) {
            val rest = animation.at(0f)
            assertEquals("$animation x", 0f, rest.x, 0f)
            assertEquals("$animation tilt", 0f, abs(rest.rotationX) + abs(rest.rotationY) + abs(rest.rotationZ), 0f)
            assertEquals("$animation alpha", 1f, rest.alpha, 0f)
            assertEquals("$animation shade", 0f, rest.shade, 0f)
            assertTrue("$animation is ${rest.scale} of its place", rest.scale in 0.8f..1f)
        }
    }

    @Test
    fun coversNeverJump() {
        for (animation in SkipAnimation.entries) for (round in listOf(false, true)) {
            var last = animation.at(-3f, round)
            var offset = -3f
            while (offset < 4f) {
                offset += step
                val pose = animation.at(offset, round)
                // An invisible cover may be anywhere.
                if (pose.alpha > 0.01f && last.alpha > 0.01f) {
                    val name = "$animation near $offset"
                    assertEquals("$name: x", last.x, pose.x, 0.02f)
                    assertEquals("$name: y", last.y, pose.y, 0.02f)
                    assertEquals("$name: scale", last.scale, pose.scale, 0.01f)
                    assertEquals("$name: rotationX", last.rotationX, pose.rotationX, 1.5f)
                    assertEquals("$name: rotationY", last.rotationY, pose.rotationY, 1.5f)
                    assertEquals("$name: rotationZ", last.rotationZ, pose.rotationZ, 1.5f)
                    assertEquals("$name: shade", last.shade, pose.shade, 0.02f)
                    assertEquals("$name: shadow", last.shadow, pose.shadow, 0.05f)
                    if (pose.pivotX != last.pivotX || pose.pivotY != last.pivotY) {
                        assertEquals("$name: turns around another point only when straight", 0f, abs(pose.rotationX) + abs(pose.rotationY), 1f)
                    }
                }
                // Covers may appear and disappear at once while edge-on, where there is nothing to see.
                val edgeOn = minOf(abs(cos(Math.toRadians(pose.rotationY.toDouble()))), abs(cos(Math.toRadians(pose.rotationX.toDouble())))) < 0.02
                if (!edgeOn) assertEquals("$animation near $offset: alpha", last.alpha, pose.alpha, 0.06f)
                last = pose
            }
        }
    }

    /** Which cover is on top changes at songs and halfway between them; nobody may see it happen. */
    @Test
    fun coversChangePlacesInDepthOnlyWhereTheyDoNotOverlap() {
        for (animation in SkipAnimation.entries) for (swapAt in listOf(-0.5f, 0f)) {
            // Each cover's distance from the scroll position at the swap, with its depth just before and after.
            val offsets = (-3..3).map { it - swapAt }
            val before = offsets.map { it to animation.at(it + 0.25f).z }
            val after = offsets.map { it to animation.at(it - 0.25f).z }
            for (a in before.indices) for (b in 0 until a) {
                val order = before[a].second.compareTo(before[b].second)
                if (order == 0 || order == after[a].second.compareTo(after[b].second)) continue
                val first = animation.at(before[a].first)
                val second = animation.at(before[b].first)
                val overlap = visibleHalfWidth(first) + visibleHalfWidth(second) - abs(first.x - second.x)
                assertTrue("$animation: covers at ${before[a].first} and ${before[b].first} overlap by $overlap when they swap", overlap <= 0.02f)
            }
        }
    }

    /** Half the width a cover takes up on screen, leaving out perspective. */
    private fun visibleHalfWidth(pose: CoverPose): Float {
        if (pose.alpha < 0.01f) return -10f
        val tilt = Math.toRadians(abs(pose.rotationZ).toDouble())
        val turned = abs(cos(Math.toRadians(pose.rotationY.toDouble())))
        // Turned around its edge, a cover's middle isn't where x says.
        if (pose.pivotX != 0.5f) return 0f
        return (pose.scale / 2f * (cos(tilt) + sin(tilt)) * turned).toFloat()
    }

    @Test
    fun theDeckTakesTheTopCardBackUnderTheOthers() {
        val out = SkipAnimation.CardDeck.at(-0.45f)
        val back = SkipAnimation.CardDeck.at(-0.8f)
        val top = SkipAnimation.CardDeck.at(0f)
        assertTrue("thrown clear to the side", out.x < -0.95f)
        assertTrue("above the deck on the way out", out.z > SkipAnimation.CardDeck.at(0.55f).z)
        assertTrue("under the deck on the way back", back.z < SkipAnimation.CardDeck.at(2f).z)
        assertTrue("still solid when it slides under", back.alpha == 1f)
        assertTrue(abs(back.x) < abs(out.x) / 2f)
        assertTrue(top.z > SkipAnimation.CardDeck.at(1f).z)
    }

    /** A cover seen through another looks like a fault, so covers in front stay solid until they are out of the way. */
    @Test
    fun noGhostsLieOverTheNextCover() {
        for (animation in listOf(SkipAnimation.CardDeck, SkipAnimation.RecordCrate)) for (i in 0..1_000) {
            val leaving = animation.at(-i / 1_000f)
            if (leaving.alpha == 1f || leaving.alpha < 0.01f) continue
            // See-through only underneath the deck, exactly behind its last card.
            val last = animation.at(3f - i / 1_000f)
            assertTrue("$animation at $i: in front", leaving.z < last.z)
            assertEquals("$animation at $i: x", SkipAnimation.CardDeck.at(2f).x, leaving.x, 0.005f)
            assertEquals("$animation at $i: y", SkipAnimation.CardDeck.at(2f).y, leaving.y, 0.005f)
            assertEquals("$animation at $i: tilt", SkipAnimation.CardDeck.at(2f).rotationZ, leaving.rotationZ, 0.5f)
        }
    }

    @Test
    fun theCubesSidesShareAnEdge() {
        for (offset in listOf(0.2f, 0.5f, 0.8f)) {
            val incoming = SkipAnimation.Cube.at(offset)
            val outgoing = SkipAnimation.Cube.at(offset - 1f)
            // The incoming side turns around its left edge, the outgoing one around its right edge.
            assertEquals(0f, incoming.pivotX, 0f)
            assertEquals(1f, outgoing.pivotX, 0f)
            assertEquals(incoming.x - 0.5f, outgoing.x + 0.5f, 0.0001f)
            assertEquals(90f, incoming.rotationY - outgoing.rotationY, 0.001f)
        }
    }

    @Test
    fun roundCoversRollWithoutSliding() {
        // Rolling a radius of a third of its place over the wheel turns a disc by about this much per song.
        val turned = SkipAnimation.Jukebox.at(1f, round = true).rotationZ
        assertTrue("$turned", turned in 90f..240f)
        assertTrue(SkipAnimation.Jukebox.at(1f, round = false).rotationZ < 45f)
    }
}
