package com.pbm.player.ui.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.data.SortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.usualOrder
import com.pbm.player.ui.components.MOTION_MEDIUM
import com.pbm.player.ui.components.MOTION_SHORT

/**
 * Shows the current sort order ("Title ↑") and opens a menu to pick another key, which starts in
 * its usual direction, or to reverse it. Works for any list: pass its [keys] and how to [label] them.
 */
@Composable
fun <K> SortButton(
    order: SortOrder<K>,
    keys: List<K>,
    label: @Composable (K) -> String,
    onOrderChange: (SortOrder<K>) -> Unit,
    modifier: Modifier = Modifier,
) where K : Enum<K>, K : SortKey {
    var expanded by remember { mutableStateOf(false) }
    val current = label(order.key)
    val direction = stringResource(if (order.reversed) R.string.sort_descending else R.string.sort_ascending)
    val description = stringResource(R.string.sort_menu_description, "$current, $direction")
    Box(modifier) {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = description },
        ) {
            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            // The label fades to the new key, and the arrow turns over when the order reverses.
            AnimatedContent(
                targetState = current,
                transitionSpec = { fadeIn(tween(MOTION_MEDIUM)) togetherWith fadeOut(tween(MOTION_SHORT)) },
                label = "sortLabel",
            ) { Text(it) }
            Spacer(Modifier.width(4.dp))
            val rotation by animateFloatAsState(
                targetValue = if (order.reversed) 180f else 0f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "sortArrow",
            )
            Icon(
                Icons.Rounded.ArrowUpward,
                contentDescription = null,
                modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = rotation },
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            keys.forEach { key ->
                DropdownMenuItem(
                    text = { Text(label(key)) },
                    onClick = {
                        expanded = false
                        if (key != order.key) onOrderChange(usualOrder(key))
                    },
                    leadingIcon = {
                        if (key == order.key) Icon(Icons.Rounded.Check, contentDescription = null)
                        else Spacer(Modifier.size(24.dp))
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.sort_reverse)) },
                onClick = {
                    expanded = false
                    onOrderChange(order.copy(reversed = !order.reversed))
                },
                trailingIcon = { Checkbox(checked = order.reversed, onCheckedChange = null) },
            )
        }
    }
}
