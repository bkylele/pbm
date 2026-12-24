package com.pbm.player.ui.player.style

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.floor

/**
 * Places a cover where [animation] has it while the covers are scrolled to [position] (1 per
 * song; the cover's own place is [index]). Only the graphics layer and, when covers change places
 * in depth, the drawing order follow [position], so scrolling recomposes nothing.
 *
 * [scale] applies to all covers alike, and [slideDistance] is the distance between two covers of
 * the plain slide for a cover of the given width, in pixels.
 */
@Composable
internal fun Modifier.coverPlace(
    animation: SkipAnimation,
    shape: CoverShape,
    index: Int,
    position: () -> Float,
    scale: () -> Float,
    slideDistance: (Float) -> Float,
    pose: CoverPose,
): Modifier {
    // Which cover is on top only changes when the scroll passes a song or the middle between two.
    val depth by remember(animation, index) {
        val order = CoverPose()
        derivedStateOf {
            animation.pose(index - (floor(position() * 2f) / 2f + 0.25f), order)
            order.z
        }
    }
    val elevation = with(LocalDensity.current) { SHADOW.toPx() }
    val outline = remember(shape) { shape.outline() }
    return layout { measurable, constraints ->
        val cover = measurable.measure(constraints)
        layout(cover.width, cover.height) {
            cover.placeWithLayer(0, 0, zIndex = depth) {
                val width = cover.width.toFloat().coerceAtLeast(1f)
                animation.pose(index - position(), pose, slideDistance(width) / width, shape.round)
                translationX = pose.x * width
                translationY = pose.y * width
                scaleX = pose.scale * scale()
                scaleY = scaleX
                rotationX = pose.rotationX
                rotationY = pose.rotationY
                rotationZ = pose.rotationZ
                transformOrigin = TransformOrigin(pose.pivotX, pose.pivotY)
                // In inches of 72 px, whatever the screen: the default would be closer to a large
                // cover than its own width and distort it beyond recognition.
                cameraDistance = CAMERA_DISTANCE * width / 72f
                alpha = pose.alpha
                shadowElevation = elevation * pose.shadow
                this.shape = outline
            }
        }
    }
}

/**
 * Cuts covers off at the sides but lets them rise and sink past the top and bottom. With [fade]
 * they disappear gradually, for sides that aren't the edge of the screen.
 */
internal fun Modifier.clipToSides(fade: Boolean) = drawWithCache {
    val room = size.height * 0.5f
    val area = Rect(0f, -room, size.width, size.height + room)
    val edge = (SIDE_FADE.toPx() / size.width.coerceAtLeast(1f)).coerceAtMost(0.5f)
    val mask = Brush.horizontalGradient(0f to Color.Transparent, edge to Color.Black, 1f - edge to Color.Black, 1f to Color.Transparent)
    val paint = Paint()
    onDrawWithContent {
        clipRect(top = area.top, bottom = area.bottom) {
            if (!fade) return@clipRect this@onDrawWithContent.drawContent()
            drawContext.canvas.saveLayer(area, paint)
            this@onDrawWithContent.drawContent()
            drawRect(mask, area.topLeft, area.size, blendMode = BlendMode.DstIn)
            drawContext.canvas.restore()
        }
    }
}

private val SIDE_FADE = 28.dp
private val SHADOW = 10.dp

/** How far the viewer is, in cover widths. */
private const val CAMERA_DISTANCE = 3f
