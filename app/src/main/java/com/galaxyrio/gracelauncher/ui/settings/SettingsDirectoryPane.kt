package com.galaxyrio.gracelauncher.ui.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.ui.components.LauncherIcon
import com.galaxyrio.gracelauncher.ui.components.LauncherSymbol

// A nested editor may itself host settings. It already has the outer directory beside it.
internal val LocalSettingsDetailPane = staticCompositionLocalOf { false }

internal fun initialSettingsSection(route: String): SettingsPage {
    val page = SettingsPage.valueOf(route.substringBefore('/'))
    return when (page) {
        SettingsPage.Root, SettingsPage.Changelog, SettingsPage.Licenses, SettingsPage.AppLicense -> SettingsPage.About
        SettingsPage.Homepage -> SettingsPage.HomeScreen
        SettingsPage.AppList, SettingsPage.ListAppearance, SettingsPage.Alphabet -> SettingsPage.AppListSettings
        SettingsPage.WidgetScreenEditor -> SettingsPage.WidgetScreen
        SettingsPage.FeedEditor, SettingsPage.FeedAppearance -> SettingsPage.FeedScreen
        SettingsPage.Clock, SettingsPage.ClockStyle, SettingsPage.GlancePresets, SettingsPage.GlanceColors,
        SettingsPage.Calendar, SettingsPage.CalendarSources, SettingsPage.CalendarApp, SettingsPage.TasksOrg,
        SettingsPage.TaskLists, SettingsPage.Weather, SettingsPage.WeatherApp -> SettingsPage.Glance
        SettingsPage.MediaPlayerAppearance, SettingsPage.MediaPlayerApp, SettingsPage.MediaPlayerColors,
        SettingsPage.MediaPlayerPresets -> SettingsPage.MediaPlayer
        SettingsPage.SearchScope, SettingsPage.SearchAppearance, SettingsPage.ShortcutSearch, SettingsPage.SearchFilterOrder -> SettingsPage.Search
        SettingsPage.GraceButtonAppearance, SettingsPage.GraceButtonPosition -> SettingsPage.GraceButton
        SettingsPage.PopupNotifications, SettingsPage.NotificationAppearance, SettingsPage.NotificationFonts,
        SettingsPage.NotificationColors, SettingsPage.ListPopupGestures, SettingsPage.InsidePopupGestures -> SettingsPage.ShortcutsFolders
        SettingsPage.AppStackAppearance, SettingsPage.AppStackGestures -> SettingsPage.Groups
        SettingsPage.Folders, SettingsPage.FolderEditor, SettingsPage.AppStacks -> SettingsPage.Groups
        SettingsPage.CategoryEditor -> SettingsPage.AppCategories
        SettingsPage.PrivateSpace, SettingsPage.PrivateSpaceEditor, SettingsPage.WorkProfile,
        SettingsPage.WorkProfileEditor -> SettingsPage.Profiles
        SettingsPage.IconDesigner, SettingsPage.IconPacks, SettingsPage.Fonts,
        SettingsPage.FontColors, SettingsPage.FontShadow -> SettingsPage.IconsFonts
        SettingsPage.Wallpaper, SettingsPage.WallpaperDesigner -> SettingsPage.Themes
        SettingsPage.LabAccessibility, SettingsPage.LabDismiss, SettingsPage.LabGesture,
        SettingsPage.LabGraceButton, SettingsPage.LabPopup -> SettingsPage.Advanced
        else -> page
    }
}

@Composable
internal fun SettingsCategoryIcon(entry: SettingsEntry) {
    if (entry.page == SettingsPage.GraceButton) {
        Icon(painterResource(R.drawable.ic_grace_solid), contentDescription = null,
            modifier = Modifier.size(24.dp).graphicsLayer { scaleX = 5f / 3f; scaleY = 5f / 3f })
    } else LauncherIcon(entry.icon)
}

@Composable
internal fun SettingsDirectoryPane(
    selected: SettingsPage,
    state: LazyListState,
    showHomeActions: Boolean,
    onSetDefaultHome: () -> Unit,
    onOpenHome: () -> Unit,
    navigate: (SettingsPage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sections = remember { settingsDirectory(showLanguage = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) }
    val colors = MaterialTheme.colorScheme
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val itemColors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceBright).copy(
        selectedContainerColor = colors.primary,
        selectedContentColor = colors.onPrimary,
        selectedLeadingContentColor = colors.onPrimary,
        selectedSupportingContentColor = colors.onPrimary,
    )
    Surface(modifier.fillMaxHeight().testTag("settings_root"), color = colors.surfaceContainer) {
        Column(Modifier.statusBarsPadding()) {
            Box(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 28.dp, end = 16.dp),
                contentAlignment = Alignment.CenterStart) {
                Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall)
            }
            // Selection is independent of scroll position. In particular, About is the last item.
            LazyColumn(
                modifier = Modifier.fillMaxWidth().testTag("settings_menu_list"),
                state = state,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottom + 24.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                // Keep the first key stable while Android resolves the default home app.
                item("settings_intro") {
                    Spacer(Modifier.height(4.dp))
                    if (showHomeActions) DefaultHomeBanner(onSetDefaultHome)
                }
                sections.forEach { section ->
                    item("section_${section.title}") {
                        Text(stringResource(section.title), style = MaterialTheme.typography.labelLarge, color = colors.primary,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp))
                    }
                    section.entries.forEachIndexed { index, entry ->
                        item(entry.page.name) {
                            SegmentedListItem(
                                selected = entry.page == selected, onClick = { navigate(entry.page) },
                                modifier = Modifier.testTag("settings_category_${entry.page.name.lowercase()}"),
                                shapes = ListItemDefaults.segmentedShapes(index, section.entries.size).copy(selectedShape = CircleShape),
                                colors = itemColors,
                                leadingContent = { SettingsCategoryIcon(entry) },
                                content = { Text(stringResource(entry.title)) },
                                supportingContent = if (entry.summary == R.string.settings_coming_soon)
                                    ({ Text(stringResource(R.string.settings_coming_soon)) }) else null,
                            )
                        }
                    }
                }
                if (showHomeActions) item("direct_home") {
                    Spacer(Modifier.height(16.dp))
                    SettingsActionItem(stringResource(R.string.settings_open_home), null, 0, 1,
                        "settings_open_home", leading = { LauncherIcon(LauncherSymbol.Home) }, onClick = onOpenHome)
                }
            }
        }
    }
}
