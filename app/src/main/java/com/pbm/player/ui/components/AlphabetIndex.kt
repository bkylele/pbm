package com.pbm.player.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pbm.player.R
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow

const val ALPHABET_INDEX_TAG = "AlphabetIndex"

private const val CATCH_ALL = "#"
private val letters = ('A'..'Z').map(Char::toString)
private val descendingLetters = letters.asReversed()

/**
 * The rail's labels, top to bottom: the letters in list order, with the catch-all [CATCH_ALL]
 * (digits, symbols, other scripts, missing metadata) at the end where its first item is. Digits
 * and symbols sort before A, so in A to Z order it usually heads the rail; reversed, or with only
 * missing metadata (which the library sorts last in both directions), it is at the bottom.
 */
internal fun alphabetRail(sections: Map<String, Int>, reversed: Boolean): List<String> {
    val letterOrder = if (reversed) descendingLetters else letters
    val catchAll = sections[CATCH_ALL]
    val firstLetter = sections.filterKeys { it != CATCH_ALL }.values.minOrNull()
    val catchAllFirst = catchAll != null && firstLetter != null && catchAll < firstLetter
    return if (catchAllFirst) listOf(CATCH_ALL) + letterOrder else letterOrder + CATCH_ALL
}

/** Uses the available height for equally spaced letters and jumps to the mapped lazy item. */
@Composable
fun AlphabetIndex(
    sections: Map<String, Int>,
    onJump: suspend (Int) -> Unit,
    modifier: Modifier = Modifier,
    reversed: Boolean = false,
) {
    val alphabet = remember(sections, reversed) { alphabetRail(sections, reversed) }
    val jumps = remember(sections) { Channel<Int>(Channel.CONFLATED) }
    val latestJump by rememberUpdatedState(onJump)
    LaunchedEffect(jumps) {
        jumps.receiveAsFlow().collectLatest { latestJump(it) }
    }

    var selected by remember(sections, alphabet) { mutableStateOf<String?>(null) }
    val haptics = LocalHapticFeedback.current
    val description = stringResource(R.string.alphabet_index)
    fun jumpTo(letter: String): Boolean = sections[letter]?.let { jumps.trySend(it).isSuccess } == true
    val actions = alphabet.filter(sections::containsKey).map { letter ->
        CustomAccessibilityAction(stringResource(R.string.alphabet_index_jump, letter)) { jumpTo(letter) }
    }

    val measurer = rememberTextMeasurer(cacheSize = alphabet.size)
    val labelStyle = MaterialTheme.typography.labelSmall
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxHeight()
            .width(32.dp)
            .testTag(ALPHABET_INDEX_TAG)
            .semantics {
                contentDescription = description
                customActions = actions
                selected?.let { stateDescription = it }
            }
            .pointerInput(sections, alphabet, haptics) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (size.height <= 0 || down.position.x !in 0f..size.width.toFloat()) return@awaitEachGesture
                    var change = down
                    try {
                        while (true) {
                            val index = (change.position.y * alphabet.size / size.height).toInt().coerceIn(alphabet.indices)
                            val letter = alphabet[index]
                            if (letter != selected && jumpTo(letter)) {
                                selected = letter
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            }
                            change.consume()
                            change = awaitPointerEvent().changes.firstOrNull { it.id == down.id && it.pressed } ?: break
                        }
                    } finally {
                        selected = null
                    }
                }
            }
            .drawWithCache {
                val rowHeight = size.height / alphabet.size
                val style = labelStyle.copy(
                    fontSize = (rowHeight * 0.8f).toSp().value.coerceAtMost(labelStyle.fontSize.value).sp,
                    lineHeight = TextUnit.Unspecified,
                )
                val labels = alphabet.map { measurer.measure(it, style = style, maxLines = 1) }
                onDrawBehind {
                    labels.forEachIndexed { index, layout ->
                        val letter = alphabet[index]
                        val center = Offset(size.width / 2f, (index + 0.5f) * rowHeight)
                        if (letter == selected) {
                            drawCircle(colors.primaryContainer, (rowHeight / 2f).coerceAtMost(10.dp.toPx()), center)
                        }
                        val textColor = when {
                            letter == selected -> colors.onPrimaryContainer
                            letter in sections -> colors.onSurface
                            else -> colors.onSurfaceVariant.copy(alpha = 0.45f)
                        }
                        drawText(
                            layout,
                            color = textColor,
                            topLeft = center - Offset(layout.size.width / 2f, layout.size.height / 2f),
                        )
                    }
                }
            },
    )
}
