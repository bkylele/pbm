package com.pbm.player.ui.settings

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.player.PlayerGestures
import com.pbm.player.ui.player.label

/** Links from the settings hub to each settings destination. */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onGeneral: () -> Unit,
    onPlayback: () -> Unit,
    onSound: () -> Unit,
    onAppearance: () -> Unit,
    onGestures: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsPage(stringResource(R.string.settings_title), onBack, modifier) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SettingsLink(
                title = stringResource(R.string.settings_general),
                summary = stringResource(R.string.settings_general_summary),
                onClick = onGeneral,
            )
            HorizontalDivider()
            SettingsLink(stringResource(R.string.settings_playback), stringResource(R.string.settings_playback_summary), onPlayback)
            HorizontalDivider()
            SettingsLink(stringResource(R.string.settings_sound), stringResource(R.string.settings_sound_summary), onSound)
            HorizontalDivider()
            SettingsLink(stringResource(R.string.settings_appearance), stringResource(R.string.settings_appearance_summary), onAppearance)
            HorizontalDivider()
            SettingsLink(stringResource(R.string.settings_gestures), stringResource(R.string.settings_gestures_summary), onGestures)
        }
    }
}

@Composable
fun GeneralSettingsScreen(
    folderName: String?,
    onChooseFolder: () -> Unit,
    onBack: () -> Unit,
    onSaveBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    SettingsPage(stringResource(R.string.settings_general), onBack, modifier) {
        LazyColumn {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(stringResource(R.string.settings_music_folder), style = MaterialTheme.typography.titleMedium)
                    Text(
                        folderName ?: stringResource(R.string.settings_no_music_folder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(onClick = onChooseFolder, modifier = Modifier.padding(top = 8.dp)) {
                        Text(stringResource(R.string.library_action_choose_folder))
                    }
                }
            }
            item { HorizontalDivider() }
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(stringResource(R.string.settings_backup), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.settings_backup_summary),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = onSaveBackup) { Text(stringResource(R.string.settings_backup_save)) }
                        FilledTonalButton(onClick = onRestoreBackup) { Text(stringResource(R.string.settings_backup_restore)) }
                    }
                }
            }
            item { HorizontalDivider() }
            item {
                val context = LocalContext.current
                val version = remember(context) { context.appVersionName() }
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(stringResource(R.string.settings_version), style = MaterialTheme.typography.titleMedium)
                    Text(
                        version,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** The installed build, such as "0.1.7", or "0.1.7-3-g1a2b3c4" three commits after it. */
private fun Context.appVersionName(): String = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

@Composable
fun PlaybackSettingsScreen(state: SettingsState, onChange: (SettingsState) -> Unit, onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.settings_playback), onBack) {
        LazyColumn {
            item {
                ToggleRow(
                    title = stringResource(R.string.settings_queue_on_shuffle_play),
                    summary = stringResource(R.string.settings_queue_on_shuffle_play_summary),
                    checked = state.clearQueueOnShufflePlay,
                    onCheckedChange = { onChange(state.copy(clearQueueOnShufflePlay = it)) },
                )
            }
            item {
                ToggleRow(
                    title = stringResource(R.string.settings_relative_seeking),
                    summary = stringResource(R.string.settings_relative_seeking_summary),
                    checked = state.relativeSeeking,
                    onCheckedChange = { onChange(state.copy(relativeSeeking = it)) },
                )
            }
            item {
                ToggleRow(
                    title = stringResource(R.string.settings_keep_playing_when_closed),
                    summary = stringResource(R.string.settings_keep_playing_when_closed_summary),
                    checked = state.keepPlayingWhenClosed,
                    onCheckedChange = { onChange(state.copy(keepPlayingWhenClosed = it)) },
                )
            }
        }
    }
}

@Composable
fun AppearanceSettingsScreen(
    value: AppearanceSettings,
    onChange: (AppearanceSettings) -> Unit,
    onBack: () -> Unit,
    onPlayerStyle: () -> Unit = {},
) {
    SettingsPage(stringResource(R.string.settings_appearance), onBack) { AppearancePage(value, onChange, onPlayerStyle) }
}

@Composable
fun GestureSettingsScreen(value: PlayerGestures, onChange: (PlayerGestures) -> Unit, onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.settings_gestures), onBack) { GesturesPage(value, onChange) }
}

@Composable
internal fun SettingsPage(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxSize().windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        ),
    ) {
        SettingsTopBar(title, onBack)
        content()
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun SettingsTopBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.library_navigate_back))
            }
        },
    )
}

@Composable
internal fun SettingsLink(title: String, summary: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null)
    }
}

@Composable
private fun AppearancePage(value: AppearanceSettings, onChange: (AppearanceSettings) -> Unit, onPlayerStyle: () -> Unit) {
    LazyColumn {
        item { SettingsLink(stringResource(R.string.style_title), stringResource(R.string.style_summary), onPlayerStyle) }
        item { HorizontalDivider() }
        item { SectionHeading("Now Playing") }
        item { ToggleRow("Album artwork", "Show the large cover", value.showArtwork) { onChange(value.copy(showArtwork = it)) } }
        item { ToggleRow("Track details", "Show title and artist", value.showTrackDetails) { onChange(value.copy(showTrackDetails = it)) } }
        item { ToggleRow("Close button", "Show the button at the top of Now Playing", value.nowPlayingClose) { onChange(value.copy(nowPlayingClose = it)) } }
        item { ToggleRow("Play / pause button", "Show the main playback button", value.nowPlayingPlayPause) { onChange(value.copy(nowPlayingPlayPause = it)) } }
        item { ToggleRow("Previous button", "Show the previous track button", value.nowPlayingSkipPrevious) { onChange(value.copy(nowPlayingSkipPrevious = it)) } }
        item { ToggleRow("Next button", "Show the next track button", value.nowPlayingSkipNext) { onChange(value.copy(nowPlayingSkipNext = it)) } }
        item { ToggleRow("Favorite button", "Show a heart that adds the song to your favorites", value.nowPlayingFavorite) { onChange(value.copy(nowPlayingFavorite = it)) } }
        item { SectionHeading("Mini player") }
        item { ToggleRow("Next button", "Show the skip button in the mini player", value.miniPlayerSkipNext) { onChange(value.copy(miniPlayerSkipNext = it)) } }
    }
}

private data class GestureOption(val title: String, val get: (PlayerGestures) -> PlayerGestureAction, val set: (PlayerGestures, PlayerGestureAction) -> PlayerGestures)

private val gestureOptions = listOf(
    GestureOption("Artwork · tap", { it.artworkTap }, { g, a -> g.copy(artworkTap = a) }),
    GestureOption("Artwork · double tap", { it.artworkDoubleTap }, { g, a -> g.copy(artworkDoubleTap = a) }),
    GestureOption("Artwork · press and hold", { it.artworkLongPress }, { g, a -> g.copy(artworkLongPress = a) }),
    GestureOption("Artwork · swipe left", { it.artworkSwipeLeft }, { g, a -> g.copy(artworkSwipeLeft = a) }),
    GestureOption("Artwork · swipe right", { it.artworkSwipeRight }, { g, a -> g.copy(artworkSwipeRight = a) }),
    GestureOption("Now Playing · swipe down", { it.nowPlayingSwipeDown }, { g, a -> g.copy(nowPlayingSwipeDown = a) }),
    GestureOption("Mini player · swipe left", { it.miniPlayerSwipeLeft }, { g, a -> g.copy(miniPlayerSwipeLeft = a) }),
    GestureOption("Mini player · swipe right", { it.miniPlayerSwipeRight }, { g, a -> g.copy(miniPlayerSwipeRight = a) }),
    GestureOption("Mini player · swipe up", { it.miniPlayerSwipeUp }, { g, a -> g.copy(miniPlayerSwipeUp = a) }),
    GestureOption("Song row · swipe left", { it.listSwipeLeft }, { g, a -> g.copy(listSwipeLeft = a) }),
    GestureOption("Song row · swipe right", { it.listSwipeRight }, { g, a -> g.copy(listSwipeRight = a) }),
    GestureOption("Queue row · swipe left", { it.queueSwipeLeft }, { g, a -> g.copy(queueSwipeLeft = a) }),
    GestureOption("Queue row · swipe right", { it.queueSwipeRight }, { g, a -> g.copy(queueSwipeRight = a) }),
)

@Composable
private fun GesturesPage(value: PlayerGestures, onChange: (PlayerGestures) -> Unit) {
    LazyColumn {
        item { Text("Select an action for each gesture. Choose None to turn a gesture off.", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(gestureOptions, key = { it.title }) { option ->
            ActionRow(option.title, option.get(value)) { onChange(option.set(value, it)) }
        }
    }
}

@Composable
private fun ActionRow(label: String, action: PlayerGestureAction, onSelect: (PlayerGestureAction) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth().clickable { expanded = true }.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                Text(action.label(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = "Choose action")
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                PlayerGestureAction.entries.forEach { item ->
                    DropdownMenuItem(text = { Text(item.label()) }, onClick = { onSelect(item); expanded = false })
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
internal fun ToggleRow(title: String, summary: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
        .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
internal fun SectionHeading(text: String) {
    Text(text, Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}
