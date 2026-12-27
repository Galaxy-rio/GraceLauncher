package com.galaxyrio.gracelauncher.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.FeedScreenSettings
import com.galaxyrio.gracelauncher.ui.HeightTarget
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.overlays.AdjustHeightItem

internal fun LauncherActions.updateFeed(change: FeedScreenSettings.() -> FeedScreenSettings) =
    updateSettings { it.copy(feedScreen = it.feedScreen.change()) }

@Composable
internal fun FeedSettings(uiState: LauncherUiState, actions: LauncherActions, back: () -> Unit, navigate: (SettingsPage) -> Unit) {
    val feed = uiState.settings.feedScreen
    SettingsScaffold(stringResource(R.string.settings_feed_screen), "feed_screen_settings", back) { padding ->
        SettingsList(padding) {
            item {
                SettingsFeatureBanner(stringResource(R.string.feed_enable), feed.enabled, "feed_screen_enabled") { value ->
                    actions.updateFeed { copy(enabled = value) }
                }
            }
            item {
                SettingsActionItem(stringResource(R.string.feed_edit), null, 0, 3, "feed_screen_edit",
                    leading = { SettingsIcon(R.drawable.ms_edit) }) { navigate(SettingsPage.FeedEditor) }
            }
            item {
                SettingsActionItem(stringResource(R.string.feed_appearance), null, 1, 3, "feed_appearance",
                    leading = { SettingsIcon(R.drawable.ms_palette) }) { navigate(SettingsPage.FeedAppearance) }
            }
            item {
                SettingsToggleItem(stringResource(R.string.feed_swipe),
                    if (feed.swipeToOpen) null else stringResource(R.string.feed_swipe_hint),
                    feed.swipeToOpen, 2, 3, "feed_screen_swipe",
                    leading = { SettingsIcon(R.drawable.ms_gesture) }) { value ->
                    actions.updateFeed { copy(swipeToOpen = value) }
                }
            }
        }
    }
}

@Composable
internal fun FeedEditor(uiState: LauncherUiState, actions: LauncherActions, back: () -> Unit) {
    val feed = uiState.settings.feedScreen
    SettingsScaffold(stringResource(R.string.feed_edit), "feed_editor", back) { padding ->
        SettingsList(padding) {
            item {
                SettingsFeatureBanner(stringResource(R.string.app_list_align_with_home), feed.alignWithHome, "feed_align") { value ->
                    actions.updateFeed { copy(alignWithHome = value) }
                }
            }
            if (!feed.alignWithHome) item { AdjustHeightItem(uiState, actions, HeightTarget.FeedScreen) }
        }
    }
}
