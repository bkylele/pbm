package com.pbm.player.ui.library

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** Observes an unconsumed tap in the narrow strip at the top of a screen. */
@Composable
internal fun Modifier.observeTopEdgeTap(onTap: () -> Unit): Modifier {
    val density = LocalDensity.current
    val edgePx = with(density) { 36.dp.toPx() }
    val centerRadiusPx = with(density) { 56.dp.toPx() }
    return pointerInput(edgePx, centerRadiusPx, onTap) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                val centerX = size.width / 2f
                if (down != null && down.position.y <= edgePx && kotlin.math.abs(down.position.x - centerX) <= centerRadiusPx) {
                    val pointerId = down.id
                    val start = down.position
                    var moved = false
                    var consumed = false
                    while (true) {
                        val next = awaitPointerEvent(PointerEventPass.Final)
                        val change = next.changes.firstOrNull { it.id == pointerId } ?: break
                        if (change.pressed && (change.position - start).getDistance() > 12f) moved = true
                        if (!change.pressed) {
                            consumed = change.isConsumed
                            if (!moved && !consumed) onTap()
                            break
                        }
                    }
                }
            }
        }
    }
}
