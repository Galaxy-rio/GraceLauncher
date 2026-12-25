@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.galaxyrio.gracelauncher.ui.settings

import com.galaxyrio.gracelauncher.ui.theme.LocalFontShadowEnabled
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.CategoryIcon
import com.galaxyrio.gracelauncher.data.CategoryPlacement
import com.galaxyrio.gracelauncher.data.ListAppearance
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.components.AppListSectionHeader
import com.galaxyrio.gracelauncher.ui.components.DesktopLayout
import com.galaxyrio.gracelauncher.ui.components.FolderRow
import com.galaxyrio.gracelauncher.ui.components.LauncherAppRow
import com.galaxyrio.gracelauncher.ui.components.LocalLauncherInputEnabled
import com.galaxyrio.gracelauncher.ui.components.LocalListAppearance
import com.galaxyrio.gracelauncher.ui.components.LocalPopupGestureSettings
import com.galaxyrio.gracelauncher.ui.components.appListEndPadding
import com.galaxyrio.gracelauncher.ui.components.horizontalPadding
import com.galaxyrio.gracelauncher.ui.drawer.AppListPair
import com.galaxyrio.gracelauncher.ui.theme.LocalLauncherAppearance
import com.galaxyrio.gracelauncher.ui.theme.rememberLauncherAppearance

@Composable
internal fun ListAppearancePreview(uiState: LauncherUiState, list: ListAppearance, iconSize: Int,
    desktop: DesktopLayout, availableWidth: Dp, modifier: Modifier, popupState: ListAppearancePreviewState) {
    val appearance = rememberLauncherAppearance(uiState.textMode, uiState.themedIcons, iconSize, uiState.settings.iconDisplay)
    val content = rememberListAppearancePreviewContent(uiState, popupState)
    val sampleState = rememberListPreviewUiState(uiState, list, content)
    val gestures = rememberListPreviewGestures(sampleState, popupState)
    val popupSettings = sampleState.settings.shortcutsFolders
    val notifications = popupSettings.previewNotifications(content.notifications)
    val showLabel = list.showNames(favorites = false)
    val dualColumn = desktop.dualColumnDrawer
    val outer = desktop.outerMargin(availableWidth, list)
    val start = when (desktop) {
        DesktopLayout.Compact -> list.horizontalPadding
        DesktopLayout.HomeAndApps -> availableWidth / 2
        else -> outer
    }
    val end = if (desktop.wide) outer else list.appListEndPadding
    val heading = if (dualColumn) Modifier.fillMaxWidth() else Modifier

    @Composable
    fun PreviewCells(first: @Composable () -> Unit, second: @Composable () -> Unit = {}) {
        if (dualColumn) AppListPair(first = first, second = second)
        else {
            first()
            second()
        }
    }

    CompositionLocalProvider(
        LocalFontShadowEnabled provides true, LocalLauncherAppearance provides appearance,
        LocalListAppearance provides list,
        LocalLauncherInputEnabled provides true,
        LocalPopupGestureSettings provides popupSettings,
    ) {
        // Keep desktop widths and text wrapping; scroll tall samples without scaling their geometry.
        Column(
            modifier = modifier.fillMaxWidth().testTag("list_appearance_preview")
                .clipToBounds().verticalScroll(rememberScrollState())
                .padding(start = start, end = end),
        ) {
            AppListSectionHeader("A", heading.testTag("list_preview_section"))
            PreviewCells(first = {
                LauncherAppRow(content.ordinaryApp, {}, {}, Modifier.testTag("list_preview_first_app"),
                    onSwipeRight = { popupState.openNotificationApp(content.ordinaryApp, it) },
                    gestures = gestures, showLabel = showLabel)
            }, second = {
                LauncherAppRow(content.notificationApp, {}, {}, Modifier.testTag("list_preview_notification_app"),
                    onSwipeRight = { popupState.openNotificationApp(content.notificationApp, it) },
                    gestures = gestures, showLabel = showLabel, notifications = content.appNotifications)
            })
            if (!popupState.showNotifications) {
                val category = uiState.appCategories.firstOrNull { it.placement == CategoryPlacement.AppList }
                AppListSectionHeader(category?.let { categoryLabel(it) } ?: stringResource(R.string.app_category_pinned),
                    heading.testTag("list_preview_category"), icon = when (category?.icon) {
                        null -> CategoryIcon.Keep
                        CategoryIcon.None -> CategoryIcon.Circle
                        else -> category.icon
                    })
            }
            PreviewCells(first = {
                FolderRow(content.folder, popupState::openFolder, null, Modifier.testTag("list_preview_folder"),
                    onDrag = popupState::dragFolder, onDragEnd = popupState::finishFolderDrag,
                    gestures = gestures, showLabel = showLabel, notifications = notifications)
            })
        }
    }
}
