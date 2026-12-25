package com.pbm.player.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.components.MOTION_SHORT

/**
 * Brings the player and the queue back side by side. It sits at the top of whichever side fills the
 * screen, only while one does; [queueReturns] tells which side the icon shows as coming back.
 *
 * [onClick] must not run in a scope of this button's: it leaves as soon as the panes move.
 */
@Composable
internal fun SplitRestoreButton(state: PlayerSplitState, queueReturns: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shown by remember(state) { derivedStateOf { state.isOneSideOnly } }
    AnimatedVisibility(
        visible = shown,
        modifier = modifier,
        enter = fadeIn(tween(MOTION_MEDIUM)) + expandHorizontally(tween(MOTION_SHORT), expandFrom = Alignment.End),
        exit = fadeOut(tween(MOTION_SHORT)) + shrinkHorizontally(tween(MOTION_MEDIUM), shrinkTowards = Alignment.End),
    ) {
        FilledTonalIconButton(onClick = onClick) {
            Icon(if (queueReturns) SplitQueueReturns else SplitPlayerReturns, stringResource(R.string.player_split_show_both))
        }
    }
}

/** A window split down the middle, with the right half (the queue) filled in. */
private val SplitQueueReturns by lazy { splitIcon("SplitQueueReturns", filledLeft = 12f) }

/** A window split down the middle, with the left half (the player) filled in. */
private val SplitPlayerReturns by lazy { splitIcon("SplitPlayerReturns", filledLeft = 3f) }

private fun splitIcon(name: String, filledLeft: Float) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
    val ink = SolidColor(Color.Black) // Tinted by Icon.
    path(stroke = ink, strokeLineWidth = 2f) {
        moveTo(5f, 4f)
        horizontalLineTo(19f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 22f, y1 = 7f)
        verticalLineTo(17f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 19f, y1 = 20f)
        horizontalLineTo(5f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 2f, y1 = 17f)
        verticalLineTo(7f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 5f, y1 = 4f)
        close()
        moveTo(12f, 4f)
        verticalLineTo(20f)
    }
    path(fill = ink) {
        moveTo(filledLeft, 5f)
        horizontalLineToRelative(9f)
        verticalLineToRelative(14f)
        horizontalLineToRelative(-9f)
        close()
    }
}.build()
