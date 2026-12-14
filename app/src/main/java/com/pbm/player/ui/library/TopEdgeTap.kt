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
    val edgePx = with(density) { 16.dp.toPx() }
    return pointerInput(edgePx, onTap) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                if (down != null && down.position.y <= edgePx) {
                    val pointerId = down.id
                    val start = down.position
                    var moved = false
                    while (true) {
                        val next = awaitPointerEvent(PointerEventPass.Initial)
                        val change = next.changes.firstOrNull { it.id == pointerId } ?: break
                        if (change.pressed && (change.position - start).getDistance() > 12f) moved = true
                        if (!change.pressed) {
                            if (!moved) onTap()
                            break
                        }
                    }
                }
            }
        }
    }
}
