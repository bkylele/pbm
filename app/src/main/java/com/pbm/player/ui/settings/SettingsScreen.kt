package com.pbm.player.ui.settings

import android.content.Context
import androidx.annotation.StringRes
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.ui.player.PlayerButtons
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
    modifier: Modifier = Modifier,
    onSaveBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
) {
    SettingsPage(stringResource(R.string.settings_general), onBack, modifier) {
        LazyColumn {
            item {
                TitleAndSummary(
                    stringResource(R.string.settings_music_folder),
                    folderName ?: stringResource(R.string.settings_no_music_folder),
                    ItemPadding,
                ) {
                    FilledTonalButton(onClick = onChooseFolder, modifier = Modifier.padding(top = 8.dp)) {
                        Text(stringResource(R.string.library_action_choose_folder))
                    }
                }
            }
            item { HorizontalDivider() }
            item {
                TitleAndSummary(stringResource(R.string.settings_backup), stringResource(R.string.settings_backup_summary), ItemPadding) {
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
                TitleAndSummary(stringResource(R.string.settings_version), version, ItemPadding)
            }
        }
    }
}

private val ItemPadding = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)

/** The installed build, such as "0.1.7", or "0.1.7-3-g1a2b3c4" three commits after it. */
private fun Context.appVersionName(): String = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

@Composable
fun PlaybackSettingsScreen(state: SettingsState, onChange: ((SettingsState) -> SettingsState) -> Unit, onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.settings_playback), onBack) {
        LazyColumn {
            item {
                ToggleRow(
                    title = stringResource(R.string.settings_queue_on_shuffle_play),
                    summary = stringResource(R.string.settings_queue_on_shuffle_play_summary),
                    checked = state.clearQueueOnShufflePlay,
                    onCheckedChange = { on -> onChange { it.copy(clearQueueOnShufflePlay = on) } },
                )
            }
            item {
                ToggleRow(
                    title = stringResource(R.string.settings_relative_seeking),
                    summary = stringResource(R.string.settings_relative_seeking_summary),
                    checked = state.relativeSeeking,
                    onCheckedChange = { on -> onChange { it.copy(relativeSeeking = on) } },
                )
            }
            item {
                ToggleRow(
                    title = stringResource(R.string.settings_keep_playing_when_closed),
                    summary = stringResource(R.string.settings_keep_playing_when_closed_summary),
                    checked = state.keepPlayingWhenClosed,
                    onCheckedChange = { on -> onChange { it.copy(keepPlayingWhenClosed = on) } },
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
    val buttons = value.buttons
    fun change(changed: PlayerButtons) = onChange(value.copy(buttons = changed))
    SettingsPage(stringResource(R.string.settings_appearance), onBack) {
        LazyColumn {
            item { SettingsLink(stringResource(R.string.style_title), stringResource(R.string.style_summary), onPlayerStyle) }
            item { HorizontalDivider() }
            item { SectionHeading(stringResource(R.string.settings_now_playing)) }
            item {
                ToggleRow(R.string.settings_show_artwork, R.string.settings_show_artwork_summary, value.showArtwork) {
                    onChange(value.copy(showArtwork = it))
                }
            }
            item {
                ToggleRow(R.string.settings_show_track_details, R.string.settings_show_track_details_summary, value.showTrackDetails) {
                    onChange(value.copy(showTrackDetails = it))
                }
            }
            item {
                ToggleRow(R.string.settings_close_button, R.string.settings_close_button_summary, buttons.nowPlayingClose) {
                    change(buttons.copy(nowPlayingClose = it))
                }
            }
            item {
                ToggleRow(R.string.settings_play_pause_button, R.string.settings_play_pause_button_summary, buttons.nowPlayingPlayPause) {
                    change(buttons.copy(nowPlayingPlayPause = it))
                }
            }
            item {
                ToggleRow(R.string.settings_previous_button, R.string.settings_previous_button_summary, buttons.nowPlayingSkipPrevious) {
                    change(buttons.copy(nowPlayingSkipPrevious = it))
                }
            }
            item {
                ToggleRow(R.string.settings_next_button, R.string.settings_next_button_summary, buttons.nowPlayingSkipNext) {
                    change(buttons.copy(nowPlayingSkipNext = it))
                }
            }
            item {
                ToggleRow(R.string.settings_favorite_button, R.string.settings_favorite_button_summary, buttons.nowPlayingFavorite) {
                    change(buttons.copy(nowPlayingFavorite = it))
                }
            }
            item { SectionHeading(stringResource(R.string.settings_mini_player)) }
            item {
                ToggleRow(R.string.settings_next_button, R.string.settings_mini_next_button_summary, buttons.miniPlayerSkipNext) {
                    change(buttons.copy(miniPlayerSkipNext = it))
                }
            }
        }
    }
}

@Composable
fun GestureSettingsScreen(value: PlayerGestures, onChange: (PlayerGestures) -> Unit, onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.settings_gestures), onBack) {
        LazyColumn {
            item {
                Text(
                    stringResource(R.string.settings_gestures_hint),
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(GestureSettings, key = { it.key }) { setting ->
                ActionRow(stringResource(setting.title), setting.get(value), setting.place.actions) { onChange(setting.set(value, it)) }
            }
        }
    }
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

/**
 * A setting's name over a muted line about it, the layout all settings pages share. [trailing] is
 * the current value at the end of the name's line, [below] whatever else belongs to the setting.
 */
@Composable
internal fun TitleAndSummary(
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = MaterialTheme.typography.titleMedium,
    trailing: String? = null,
    below: @Composable () -> Unit = {},
) {
    Column(modifier) {
        if (trailing == null) {
            Text(title, style = titleStyle)
        } else {
            Row {
                Text(title, Modifier.weight(1f), style = titleStyle)
                Text(trailing, style = titleStyle, color = MaterialTheme.colorScheme.primary)
            }
        }
        Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        below()
    }
}

@Composable
internal fun SettingsLink(title: String, summary: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        TitleAndSummary(title, summary, Modifier.weight(1f))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null)
    }
}

@Composable
private fun ActionRow(label: String, action: PlayerGestureAction, choices: List<PlayerGestureAction>, onSelect: (PlayerGestureAction) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth().clickable { expanded = true }.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TitleAndSummary(label, action.label(), Modifier.weight(1f), titleStyle = MaterialTheme.typography.titleSmall)
            Icon(Icons.Rounded.ChevronRight, contentDescription = stringResource(R.string.settings_choose_action))
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                choices.forEach { item ->
                    DropdownMenuItem(text = { Text(item.label()) }, onClick = { onSelect(item); expanded = false })
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun ToggleRow(@StringRes title: Int, @StringRes summary: Int, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    ToggleRow(stringResource(title), stringResource(summary), checked, onCheckedChange)
}

@Composable
internal fun ToggleRow(title: String, summary: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
        .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        TitleAndSummary(title, summary, Modifier.weight(1f).padding(end = 16.dp), titleStyle = MaterialTheme.typography.titleSmall)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
internal fun SectionHeading(text: String) {
    Text(text, Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}
