package com.galaxyrio.gracelauncher.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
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
    var choosingOriginalMethod by rememberSaveable(feed.directOpenOriginal) { mutableStateOf(false) }
    var choosingInterval by rememberSaveable { mutableStateOf(false) }
    if (feed.directOpenOriginal && choosingOriginalMethod) SettingsSelectionDialog(
        title = stringResource(R.string.feed_original_method), items = listOf(false, true),
        selectedItem = feed.useBrowserForOriginal, tag = "feed_original_method",
        itemKey = { if (it) "browser" else "feed" }, itemLabel = { feedOriginalMethodLabel(it) },
        onSelect = { browser ->
            actions.updateFeed { copy(useBrowserForOriginal = browser) }
            choosingOriginalMethod = false
        },
        onDismiss = { choosingOriginalMethod = false },
    )
    if (choosingInterval) SettingsSelectionDialog(
        title = stringResource(R.string.feed_sync_frequency), items = FeedScreenSettings.SyncIntervalOptions,
        selectedItem = feed.syncIntervalMinutes, tag = "feed_sync_interval",
        itemKey = { it.toString() }, itemLabel = { feedSyncLabel(it) },
        onSelect = { minutes ->
            actions.updateFeed { copy(syncIntervalMinutes = minutes) }
            choosingInterval = false
        },
        onDismiss = { choosingInterval = false },
    )
    SettingsScaffold(stringResource(R.string.settings_feed_screen), "feed_screen_settings", back) { padding ->
        SettingsList(padding) {
            val count = if (feed.directOpenOriginal) 6 else 5
            item {
                SettingsFeatureBanner(stringResource(R.string.feed_enable), feed.enabled, "feed_screen_enabled") { value ->
                    actions.updateFeed { copy(enabled = value) }
                }
            }
            item {
                SettingsActionItem(stringResource(R.string.feed_edit), null, 0, count, "feed_screen_edit",
                    leading = { SettingsIcon(R.drawable.ms_edit) }) { navigate(SettingsPage.FeedEditor) }
            }
            item {
                SettingsActionItem(stringResource(R.string.feed_appearance), null, 1, count, "feed_appearance",
                    leading = { SettingsIcon(R.drawable.ms_palette) }) { navigate(SettingsPage.FeedAppearance) }
            }
            item {
                SettingsToggleItem(stringResource(R.string.feed_swipe),
                    if (feed.swipeToOpen) null else stringResource(R.string.feed_swipe_hint),
                    feed.swipeToOpen, 2, count, "feed_screen_swipe",
                    leading = { SettingsIcon(R.drawable.ms_gesture) }) { value ->
                    actions.updateFeed { copy(swipeToOpen = value) }
                }
            }
            item {
                SettingsToggleItem(stringResource(R.string.feed_direct_original), stringResource(R.string.feed_direct_original_hint),
                    feed.directOpenOriginal, 3, count, "feed_direct_original",
                    leading = { SettingsIcon(R.drawable.ms_open_in_new) }) { value ->
                    actions.updateFeed { copy(directOpenOriginal = value) }
                }
            }
            if (feed.directOpenOriginal) animatedSettingsItem("feed_original_method") {
                SettingsActionItem(stringResource(R.string.feed_original_method), feedOriginalMethodLabel(feed.useBrowserForOriginal),
                    4, count, "feed_original_method", leading = { SettingsIcon(R.drawable.ms_link) }) {
                    choosingOriginalMethod = true
                }
            }
            animatedSettingsItem("feed_sync_frequency") {
                SettingsActionItem(stringResource(R.string.feed_sync_frequency),
                    stringResource(R.string.feed_sync_summary, feedSyncLabel(feed.syncIntervalMinutes)),
                    count - 1, count, "feed_sync_frequency", leading = { SettingsIcon(R.drawable.ms_schedule) }) {
                    choosingInterval = true
                }
            }
        }
    }
}

@Composable
private fun feedOriginalMethodLabel(browser: Boolean): String =
    stringResource(if (browser) R.string.feed_original_method_browser else R.string.feed_original_method_feed)

@Composable
private fun feedSyncLabel(minutes: Int): String = when {
    minutes == 0 -> stringResource(R.string.feed_sync_live)
    minutes < 60 -> pluralStringResource(R.plurals.feed_sync_minutes, minutes, minutes)
    else -> pluralStringResource(R.plurals.feed_sync_hours, minutes / 60, minutes / 60)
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
