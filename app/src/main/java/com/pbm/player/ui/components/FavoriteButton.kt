package com.pbm.player.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pbm.player.R

/**
 * A heart: filled when what it stands for (a song, or every song of an album or selection) is a
 * favorite. It is described as what a tap does, and beats when its heart is given.
 *
 * [subject] tells the hearts of different songs apart: moving on to the next song changes the
 * heart without a beat.
 */
@Composable
fun FavoriteButton(
    isFavorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subject: Any? = null,
    iconSize: Dp = 24.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val beat = remember { Animatable(1f) }
    var shown by remember(subject) { mutableStateOf(isFavorite) }
    LaunchedEffect(subject, isFavorite) {
        val given = isFavorite && !shown
        shown = isFavorite
        if (given) {
            beat.snapTo(0.6f)
            beat.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
        } else {
            beat.snapTo(1f)
        }
    }
    IconButton(onClick = onClick, modifier = modifier.pressScale(interaction), interactionSource = interaction) {
        Icon(
            if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = stringResource(if (isFavorite) R.string.favorite_remove else R.string.favorite_add),
            modifier = Modifier.size(iconSize).graphicsLayer {
                scaleX = beat.value
                scaleY = beat.value
            },
            tint = if (isFavorite) MaterialTheme.colorScheme.primary else LocalContentColor.current,
        )
    }
}
