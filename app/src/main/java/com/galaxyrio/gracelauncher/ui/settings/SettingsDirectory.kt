package com.galaxyrio.gracelauncher.ui.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.ui.components.LauncherSymbol

internal enum class SettingsPage {
    Root,
    HomeScreen, Homepage, AppListSettings, AppList, ListAppearance, Alphabet,
    WidgetScreen, WidgetScreenEditor, FeedScreen, FeedEditor, FeedAppearance, StatusScreen, TabletsFoldables, Screens,

    Glance, GlancePresets, ClockStyle, GlanceColors, Clock,
    Calendar, CalendarSources, CalendarApp, TasksOrg, TaskLists, Weather, WeatherApp, AgendaAppearance,
    MediaPlayer, MediaPlayerApp, MediaPlayerPresets, MediaPlayerAppearance, MediaPlayerColors,
    Search, SearchScope, ShortcutSearch, SearchAppearance, SearchFilterOrder,
    GraceButton, GraceButtonAppearance, GraceButtonPosition, GraceAction, GraceApp, GraceShortcut, GraceFolder,
    ShortcutsFolders, PopupNotifications, NotificationAppearance, NotificationFonts, NotificationColors,
    ListPopupGestures, InsidePopupGestures,

    AppCategories, CategoryEditor, Groups, Folders, FolderEditor, AppStacks, AppStackAppearance, AppStackGestures,
    WidgetStacks, HiddenApps, Profiles, PrivateSpace, PrivateSpaceEditor, WorkProfile, WorkProfileEditor,

    Themes, Wallpaper, WallpaperDesigner, IconsFonts, IconPacks, IconDesigner, IconDesignerApp,
    Fonts, FontColors, FontShadow, Gestures, DigitalWellbeing,
    Extensions, Advanced, LabGraceButton, LabGesture, LabPopup, LabAccessibility, LabDismiss,
    Backup, Language, About, Changelog, Licenses, AppLicense,
}

/** A toolbar and its parent menu use the same ordered entries and strings. */
internal enum class AppearanceTab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    Presets(R.string.clock_tab_presets, R.drawable.ms_widgets),
    Style(R.string.clock_tab_style, R.drawable.ms_design_services),
    Font(R.string.settings_font, R.drawable.ms_text_fields),
    Colors(R.string.settings_tab_colors, R.drawable.ms_palette),
}

internal sealed interface AppearanceLink {
    val tab: AppearanceTab
    val page: SettingsPage
    val tag: String
}

internal enum class ClockEditorPage(
    override val tab: AppearanceTab, override val page: SettingsPage, override val tag: String,
) : AppearanceLink {
    Presets(AppearanceTab.Presets, SettingsPage.GlancePresets, "glance_presets"),
    Style(AppearanceTab.Style, SettingsPage.ClockStyle, "settings_clock_style"),
    Color(AppearanceTab.Colors, SettingsPage.GlanceColors, "glance_colors"),
}

internal enum class MediaAppearancePage(
    override val tab: AppearanceTab, override val page: SettingsPage, override val tag: String,
) : AppearanceLink {
    Presets(AppearanceTab.Presets, SettingsPage.MediaPlayerPresets, "media_presets_link"),
    Style(AppearanceTab.Style, SettingsPage.MediaPlayerAppearance, "settings_media_appearance"),
    Color(AppearanceTab.Colors, SettingsPage.MediaPlayerColors, "media_colors_link"),
}

internal enum class NotificationAppearanceTab(
    override val tab: AppearanceTab, override val page: SettingsPage, override val tag: String,
) : AppearanceLink {
    Style(AppearanceTab.Style, SettingsPage.NotificationAppearance, "settings_notification_appearance"),
    Font(AppearanceTab.Font, SettingsPage.NotificationFonts, "notification_fonts_link"),
    Color(AppearanceTab.Colors, SettingsPage.NotificationColors, "notification_colors_link"),
}

/** Section titles organize the directory without introducing extra navigation destinations. */
internal data class SettingsSection(@StringRes val title: Int, val entries: List<SettingsEntry>)

internal data class SettingsEntry(
    val page: SettingsPage,
    @StringRes val title: Int,
    val icon: LauncherSymbol,
    @StringRes val summary: Int? = null,
)

internal fun settingsDirectory(showLanguage: Boolean): List<SettingsSection> = listOf(
    SettingsSection(R.string.settings_pages_layout, listOf(
        SettingsEntry(SettingsPage.HomeScreen, R.string.settings_home_screen, LauncherSymbol.Home),
        SettingsEntry(SettingsPage.AppListSettings, R.string.settings_folder_app_list, LauncherSymbol.Apps),
        SettingsEntry(SettingsPage.WidgetScreen, R.string.widget_screen_title, LauncherSymbol.Widgets),
        SettingsEntry(SettingsPage.FeedScreen, R.string.settings_feed_screen, LauncherSymbol.Category),
        SettingsEntry(SettingsPage.StatusScreen, R.string.settings_status_screen, LauncherSymbol.Notifications, R.string.settings_coming_soon),
        SettingsEntry(SettingsPage.TabletsFoldables, R.string.settings_tablets_foldables, LauncherSymbol.SplitscreenLandscape),
    )),
    SettingsSection(R.string.settings_desktop_components, listOf(
        SettingsEntry(SettingsPage.Glance, R.string.settings_glance, LauncherSymbol.Clock, R.string.settings_glance_description),
        SettingsEntry(SettingsPage.AgendaAppearance, R.string.settings_agenda_panel, LauncherSymbol.Calendar, R.string.settings_agenda_panel_description),
        SettingsEntry(SettingsPage.MediaPlayer, R.string.settings_media_player, LauncherSymbol.Music),
        SettingsEntry(SettingsPage.Search, R.string.settings_search, LauncherSymbol.Search),
        SettingsEntry(SettingsPage.GraceButton, R.string.settings_grace_button, LauncherSymbol.Star, R.string.settings_grace_button_summary),
        SettingsEntry(SettingsPage.ShortcutsFolders, R.string.popups_title, LauncherSymbol.Outbound, R.string.settings_popup_description),
    )),
    SettingsSection(R.string.settings_app_organization, listOf(
        SettingsEntry(SettingsPage.AppCategories, R.string.app_categories_title, LauncherSymbol.Category),
        SettingsEntry(SettingsPage.Groups, R.string.settings_groups, LauncherSymbol.Folder),
        SettingsEntry(SettingsPage.WidgetStacks, R.string.widget_stacks_title, LauncherSymbol.Steppers),
        SettingsEntry(SettingsPage.HiddenApps, R.string.settings_hide_apps, LauncherSymbol.VisibilityOff),
        SettingsEntry(SettingsPage.Profiles, R.string.settings_profiles, LauncherSymbol.Lock),
    )),
    SettingsSection(R.string.settings_global, listOf(
        SettingsEntry(SettingsPage.Themes, R.string.settings_theme_wallpaper, LauncherSymbol.Palette),
        SettingsEntry(SettingsPage.IconsFonts, R.string.settings_icons_fonts, LauncherSymbol.DesignServices),
        SettingsEntry(SettingsPage.Gestures, R.string.settings_gestures_haptics, LauncherSymbol.Gesture),
        SettingsEntry(SettingsPage.DigitalWellbeing, R.string.digital_wellbeing, LauncherSymbol.Hourglass),
    )),
    SettingsSection(R.string.settings_misc, buildList {
        add(SettingsEntry(SettingsPage.Extensions, R.string.settings_extensions, LauncherSymbol.Extension))
        add(SettingsEntry(SettingsPage.Advanced, R.string.settings_advanced, LauncherSymbol.Settings, R.string.settings_advanced_description))
        add(SettingsEntry(SettingsPage.Backup, R.string.settings_backup, LauncherSymbol.Cloud))
        if (showLanguage) add(SettingsEntry(SettingsPage.Language, R.string.settings_language, LauncherSymbol.Language))
        add(SettingsEntry(SettingsPage.About, R.string.settings_about, LauncherSymbol.Info))
    }),
)
