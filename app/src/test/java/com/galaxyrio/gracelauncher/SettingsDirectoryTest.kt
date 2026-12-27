package com.galaxyrio.gracelauncher

import com.galaxyrio.gracelauncher.ui.settings.AppearanceTab
import com.galaxyrio.gracelauncher.ui.settings.ClockEditorPage
import com.galaxyrio.gracelauncher.ui.settings.MediaAppearancePage
import com.galaxyrio.gracelauncher.ui.settings.NotificationAppearanceTab
import com.galaxyrio.gracelauncher.ui.settings.SettingsPage
import com.galaxyrio.gracelauncher.ui.settings.settingsDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsDirectoryTest {
    private val sections = settingsDirectory(showLanguage = true)
    private val entries = sections.flatMap { it.entries }

    @Test fun eachDestinationHasOnePlaceInTheDirectory() {
        val pages = entries.map { it.page }
        assertEquals(pages.distinct(), pages)
        assertEquals(sections.size, sections.distinctBy { it.title }.size)
        assertTrue(sections.all { it.entries.isNotEmpty() })
    }

    @Test fun glanceAgendaAndPlayerArePeersWithoutIndividualSourceOrEditorEntries() {
        val components = sections.single { it.title == R.string.settings_desktop_components }
        assertEquals(
            listOf(SettingsPage.Glance, SettingsPage.AgendaAppearance, SettingsPage.MediaPlayer,
                SettingsPage.Search, SettingsPage.GraceButton, SettingsPage.ShortcutsFolders),
            components.entries.map { it.page },
        )
        val nested = setOf(SettingsPage.Clock, SettingsPage.Calendar, SettingsPage.Weather, SettingsPage.TasksOrg,
            SettingsPage.GlancePresets, SettingsPage.ClockStyle, SettingsPage.GlanceColors,
            SettingsPage.MediaPlayerPresets, SettingsPage.MediaPlayerAppearance, SettingsPage.MediaPlayerColors,
            SettingsPage.NotificationAppearance, SettingsPage.NotificationFonts, SettingsPage.NotificationColors,
            SettingsPage.SearchAppearance)
        assertTrue(entries.none { it.page in nested })
    }

    @Test fun appearanceLinksUseToolbarOrderAndDistinctDestinations() {
        val presets = listOf(AppearanceTab.Presets, AppearanceTab.Style, AppearanceTab.Colors)
        assertEquals(presets, ClockEditorPage.entries.map { it.tab })
        assertEquals(presets, MediaAppearancePage.entries.map { it.tab })
        assertEquals(listOf(AppearanceTab.Style, AppearanceTab.Font, AppearanceTab.Colors),
            NotificationAppearanceTab.entries.map { it.tab })
        val links = ClockEditorPage.entries + MediaAppearancePage.entries + NotificationAppearanceTab.entries
        assertEquals(9, links.distinctBy { it.page }.size)
        assertEquals(9, links.distinctBy { it.tag }.size)
    }

    @Test fun layoutsKeepTabletAndUnfinishedScreensDiscoverable() {
        val layouts = sections.single { it.title == R.string.settings_pages_layout }
        assertTrue(layouts.entries.any { it.page == SettingsPage.TabletsFoldables })
        assertEquals(setOf(SettingsPage.StatusScreen),
            layouts.entries.filter { it.summary == R.string.settings_coming_soon }.map { it.page }.toSet())
    }

    @Test fun extensionsComeFirstInMiscWithOrWithoutAppLanguage() {
        val misc = sections.single { it.title == R.string.settings_misc }
        assertEquals(R.string.settings_extensions, misc.entries.first().title)
        assertEquals(
            listOf(SettingsPage.Extensions, SettingsPage.Advanced, SettingsPage.Backup, SettingsPage.Language, SettingsPage.About),
            misc.entries.map { it.page },
        )
        val olderMisc = settingsDirectory(showLanguage = false).single { it.title == R.string.settings_misc }
        assertEquals(
            listOf(SettingsPage.Extensions, SettingsPage.Advanced, SettingsPage.Backup, SettingsPage.About),
            olderMisc.entries.map { it.page },
        )
    }

    @Test fun olderAndroidVersionsOnlyOmitAppLanguage() {
        assertEquals(1, entries.count { it.page == SettingsPage.Language })
        assertEquals(entries.filterNot { it.page == SettingsPage.Language },
            settingsDirectory(showLanguage = false).flatMap { it.entries })
    }
}
