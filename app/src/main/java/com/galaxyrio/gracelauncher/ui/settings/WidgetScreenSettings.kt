package com.galaxyrio.gracelauncher.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState

@Composable
internal fun WidgetScreenSettingsPage(uiState: LauncherUiState, actions: LauncherActions, onBack: () -> Unit, navigate: (SettingsPage) -> Unit) {
    val settings = uiState.settings.widgetScreen
    var columns by remember(settings.columns) { mutableFloatStateOf(settings.columns.toFloat()) }
    SettingsScaffold(stringResource(R.string.widget_screen_title), "widget_screen_settings", onBack) { padding ->
        SettingsList(padding) {
            item {
                SettingsFeatureBanner(stringResource(R.string.widget_screen_enable), settings.enabled, "widget_screen_enabled") { enabled ->
                    actions.updateSettings { it.copy(widgetScreen = it.widgetScreen.copy(enabled = enabled)) }
                }
            }
            item {
                SettingsActionItem(stringResource(R.string.widget_screen_edit), stringResource(R.string.desktop_edit_widgets_summary),
                    0, 1, "widget_screen_edit", leading = { SettingsIcon(R.drawable.ms_edit) }) {
                    navigate(SettingsPage.WidgetScreenEditor)
                }
            }
            item { SettingsHeading(stringResource(R.string.desktop_widget_layout)) }
            item {
                SettingsToggleItem(stringResource(R.string.widget_screen_swipe),
                    if (settings.swipeToOpen) null else stringResource(R.string.widget_screen_swipe_disabled),
                    settings.swipeToOpen, 0, 4, "widget_screen_swipe",
                    leading = { SettingsIcon(R.drawable.ms_gesture) }) { enabled ->
                    actions.updateSettings { it.copy(widgetScreen = it.widgetScreen.copy(swipeToOpen = enabled)) }
                }
            }
            item {
                SettingsToggleItem(stringResource(R.string.home_disable_scrolling), stringResource(R.string.widget_screen_disable_scrolling_summary),
                    settings.disableScrolling, 1, 4, "widget_screen_disable_scrolling",
                    leading = { SettingsIcon(R.drawable.ms_unfold_more) }) { disabled ->
                    actions.updateSettings { it.copy(widgetScreen = it.widgetScreen.copy(disableScrolling = disabled)) }
                }
            }
            item {
                SettingsToggleItem(stringResource(R.string.favorites_lock_editing), null,
                    settings.editingLocked, 2, 4, "widget_screen_lock_editing",
                    leading = { SettingsIcon(R.drawable.ms_lock) }) { locked ->
                    actions.updateSettings { it.copy(widgetScreen = it.widgetScreen.copy(editingLocked = locked)) }
                }
            }
            item {
                DesignerSegment(3, 4, "widget_screen_columns_item") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        SettingsIcon(R.drawable.ms_view_week)
                        DesignerSlider(stringResource(R.string.widget_screen_columns), columns, 4f, 2f..8f,
                            LocalSettingsStorageState.current.canEdit, "widget_screen_columns", suffix = "",
                            onFinished = { value ->
                                actions.updateSettings { it.copy(widgetScreen = it.widgetScreen.copy(columns = value.toInt().coerceIn(2, 8))) }
                            }) { columns = it }
                    }
                }
            }
            relatedSettings(navigate,
                SettingsPage.WidgetStacks to R.string.widget_stacks_title,
                SettingsPage.Homepage to R.string.edit_homepage,
                SettingsPage.AgendaAppearance to R.string.settings_agenda_panel,
                SettingsPage.Glance to R.string.settings_glance,
                SettingsPage.TabletsFoldables to R.string.settings_tablets_foldables,
                SettingsPage.GraceButton to R.string.settings_grace_button,
            )
        }
    }
}
