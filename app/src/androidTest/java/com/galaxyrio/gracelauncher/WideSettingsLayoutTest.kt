package com.galaxyrio.gracelauncher

import android.graphics.Bitmap
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.FeedScreenSettings
import com.galaxyrio.gracelauncher.data.MediaCoverLayout
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.settings.LauncherSettingsScreen
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class WideSettingsLayoutTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var backDispatcher: OnBackPressedDispatcher
    private lateinit var colors: ColorScheme
    private var exits = 0
    private var windowWidth by mutableStateOf(Dp.Infinity)
    private var state by mutableStateOf(LauncherUiState(isDefaultHome = true, isLoadingApps = false, itemRevision = 1))

    private fun show(maxWidth: Dp = Dp.Infinity, initialPage: String? = null, actions: LauncherActions = LauncherActions(),
        light: Boolean = false) {
        if (maxWidth >= 600.dp) assumeTrue(context.resources.configuration.screenWidthDp >= 600)
        windowWidth = maxWidth
        compose.setContent {
            val owner = requireNotNull(LocalOnBackPressedDispatcherOwner.current)
            SideEffect { backDispatcher = owner.onBackPressedDispatcher }
            GraceLauncherTheme(dynamicColor = false, darkTheme = !light, seedColor = if (light) Color(0xFF924D41) else null) {
                val scheme = MaterialTheme.colorScheme
                SideEffect { colors = scheme }
                Box(Modifier.fillMaxSize().wrapContentWidth().widthIn(max = windowWidth)) {
                    LauncherSettingsScreen(state, actions, onBack = { exits++ }, initialPage = initialPage)
                }
            }
        }
    }

    private fun list(page: String) = compose.onNode(
        hasAnyAncestor(hasTestTag(page)) and SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex),
    )

    private fun menuOffset() = list("settings_root").fetchSemanticsNode()
        .config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun checkPanes(detail: String) {
        val menu = compose.onNodeWithTag("settings_root").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val content = compose.onNodeWithTag(detail).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("The detail page must sit beside the menu", menu.right <= content.left + 1f)
    }

    private fun back() {
        compose.runOnIdle { backDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test fun opensAboutWithoutScrollingTheMenuToItsLastEntry() {
        show()
        checkPanes("settings_about")
        assertEquals(0f, menuOffset(), 0f)
        compose.onNodeWithTag("settings_category_homescreen").assertIsDisplayed().assertIsNotSelected()
        screenshot("settings-wide-start")
        list("settings_root").performScrollToNode(hasTestTag("settings_category_about"))
        compose.onNodeWithTag("settings_category_about").assertIsSelected()
    }

    private fun openExtensions() {
        list("settings_root").performScrollToKey("Extensions")
        compose.onNodeWithTag("settings_category_extensions")
            .assertTextContains(context.getString(R.string.settings_extensions)).performClick()
    }

    @Test fun feedFitsCompactSettings() = openFeed(400.dp, "compact")

    @Test fun feedFitsSplitSettings() = openFeed(600.dp, "split")

    @Test fun feedFitsWideSettings() = openFeed(Dp.Infinity, "wide")

    @Test fun feedSyncIntervalsRoundTripAndOlderSettingsUseLiveUpdates() {
        val live = FeedScreenSettings(enabled = true, directOpenOriginal = true)
        assertEquals(live, FeedScreenSettings.decode("""{"enabled":true,"directOpenOriginal":true}"""))
        assertEquals(0, FeedScreenSettings.decode("""{"syncIntervalMinutes":-1}""").syncIntervalMinutes)
        assertEquals(0, FeedScreenSettings.decode("""{"syncIntervalMinutes":61}""").syncIntervalMinutes)
        for (minutes in listOf(0, 15, 30, 60, 180, 360, 720, 1440)) {
            val settings = live.copy(syncIntervalMinutes = minutes)
            assertEquals(settings, FeedScreenSettings.decode(settings.encode()))
        }
    }

    private fun openFeed(width: Dp, label: String) {
        show(maxWidth = width, actions = LauncherActions(updateSettings = { state = state.copy(settings = it(state.settings)) }))
        list("settings_root").performScrollToKey("FeedScreen")
        compose.onNodeWithTag("settings_category_feedscreen").performClick()
        if (width >= 600.dp) checkPanes("feed_screen_settings")
        compose.onNodeWithTag("feed_screen_enabled").assertIsOff()
        compose.onNodeWithTag("feed_screen_swipe").assertIsOn()
        val feed = list("feed_screen_settings")
        feed.performScrollToNode(hasTestTag("feed_sync_frequency"))
        compose.onNodeWithTag("feed_sync_frequency").assertIsDisplayed()
            .assertTextContains(context.getString(R.string.feed_sync_live), substring = true).performClick()
        compose.onNodeWithTag("feed_sync_interval:0").assertIsSelected()
        compose.onNodeWithTag("feed_sync_interval:1440").performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(FeedScreenSettings(syncIntervalMinutes = 1440), state.settings.feedScreen) }
        checkOriginalMethod(feed)
        feed.performScrollToIndex(0)
        compose.onNodeWithTag("feed_screen_edit").performClick()
        compose.onNodeWithTag("feed_align").assertIsOff()
        compose.onNodeWithTag("feed_screen_adjust_height").assertExists()
        back()
        compose.onNodeWithTag("feed_appearance").performClick()
        compose.onNodeWithTag("feed_card:0").assertIsDisplayed()
        if (width >= 600.dp) compose.onNodeWithTag("settings_category_feedscreen").assertIsSelected()
        screenshot("feed-$label")
        compose.onNodeWithTag("feed_reader_tab").performClick()
        compose.onNodeWithTag("feed_reader_preview").assertIsDisplayed()
        screenshot("reader-$label")
    }

    private fun checkOriginalMethod(feed: SemanticsNodeInteraction) {
        fun row(tag: String): SemanticsNodeInteraction {
            feed.performScrollToNode(hasTestTag(tag))
            return compose.onNodeWithTag(tag).assertIsDisplayed()
        }
        val method = "feed_original_method"
        compose.onNodeWithTag(method).assertDoesNotExist()
        row("feed_direct_original").assertIsOff().performClick()
        row(method).assertTextContains(context.getString(R.string.feed_original_method_feed)).performClick()
        compose.onNodeWithTag("$method:feed").assertIsSelected()
        compose.onNodeWithTag("$method:browser").assertIsNotSelected().performClick()
        row(method).assertTextContains(context.getString(R.string.feed_original_method_browser))
        row("feed_direct_original").assertIsOn().performClick()
        compose.onNodeWithTag(method).assertDoesNotExist()
        compose.runOnIdle {
            val hidden = FeedScreenSettings(useBrowserForOriginal = true, syncIntervalMinutes = 1440)
            assertEquals(hidden, state.settings.feedScreen)
            assertEquals(hidden, FeedScreenSettings.decode(hidden.encode()))
        }
        row("feed_direct_original").performClick()
        row(method).assertTextContains(context.getString(R.string.feed_original_method_browser)).performClick()
        compose.onNodeWithTag("$method:browser").assertIsSelected()
        compose.onNodeWithTag("$method:feed").performClick()
        row(method).assertTextContains(context.getString(R.string.feed_original_method_feed))
    }

    @Test fun compactExtensionsReturnsToTheDirectoryOnBack() {
        show(maxWidth = 400.dp)
        openExtensions()
        compose.onNodeWithTag("extensions_settings").assertIsDisplayed()
        compose.onNodeWithTag("settings_root").assertDoesNotExist()

        back()
        compose.onNodeWithTag("extensions_settings").assertDoesNotExist()
        compose.onNodeWithTag("settings_category_extensions").assertIsDisplayed()
        assertEquals(0, exits)
    }

    @Test fun splitExtensionsReplacesAboutAndBackLeavesSettings() {
        show(maxWidth = 600.dp)
        openExtensions()
        checkPanes("extensions_settings")
        compose.onNodeWithTag("settings_about").assertDoesNotExist()
        compose.onNodeWithTag("settings_category_extensions").assertIsSelected()

        back()
        assertEquals(1, exits)
    }

    @Test fun lightSettingsUseSurfaceBrightForBothLists() = checkListColors(light = true)

    @Test fun darkSettingsUseSurfaceBrightForBothLists() = checkListColors(light = false)

    private fun checkListColors(light: Boolean) {
        show(initialPage = "AppListSettings", light = light)
        checkPanes("app_list_settings")
        val bitmap = screenshot(if (light) "settings-wide-light" else "settings-wide-dark")
        fun bounds(tag: String) = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val seam = bounds("settings_root").right.toInt()
        val inset = with(compose.density) { 6.dp.roundToPx() }
        val y = bounds("settings_category_homescreen").center.y.toInt()
        // Sample every pixel across both gutters so even a one-pixel divider is detected.
        for (x in seam - inset..seam + inset) {
            assertEquals("Background at x=$x", colors.surfaceContainer.toArgb(), bitmap.getPixel(x, y))
        }
        fun assertRow(tag: String, color: Color) {
            val row = bounds(tag)
            assertEquals(tag, color.toArgb(), bitmap.getPixel(row.right.toInt() - inset, row.center.y.toInt()))
        }
        assertRow("settings_category_homescreen", colors.surfaceBright)
        assertRow("settings_category_applistsettings", colors.primary)
        assertRow("app_list_edit", colors.surfaceBright)
    }

    @Test fun switchingSectionsReplacesTheDetailStackAndNestedBackKeepsMenuPosition() {
        show()
        compose.onNodeWithTag("settings_category_homescreen").performClick()
        checkPanes("home_screen_settings")
        compose.onNodeWithTag("settings_category_homescreen").assertIsSelected()

        list("settings_root").performScrollToNode(hasTestTag("settings_category_groups"))
        val before = menuOffset()
        val groups = compose.onNodeWithTag("settings_category_groups")
        groups.performClick()
        checkPanes("settings_groups")
        groups.assertIsSelected()
        list("settings_groups").performScrollToNode(hasTestTag("settings_open_folders"))
        compose.onNodeWithTag("settings_open_folders").performClick()
        checkPanes("settings_folders")
        groups.assertIsSelected()
        screenshot("settings-wide-groups")
        assertEquals(before, menuOffset(), 1f)

        back()
        checkPanes("settings_groups")
        assertEquals(before, menuOffset(), 1f)
        assertEquals(0, exits)
        back()
        assertEquals(1, exits)
    }

    @Test fun explicitDestinationOpensBesideTheMenuAtTheMediumWidthBreakpoint() {
        show(maxWidth = 600.dp, initialPage = "AppListSettings")
        checkPanes("app_list_settings")
        compose.onNodeWithTag("settings_about").assertDoesNotExist()
        list("settings_root").performScrollToNode(hasTestTag("settings_category_applistsettings"))
        compose.onNodeWithTag("settings_category_applistsettings").assertIsSelected()
        screenshot("settings-medium")
        compose.onNodeWithTag("settings_category_homescreen").performClick()
        checkPanes("home_screen_settings")
        back()
        assertEquals(1, exits)
    }

    @Test fun resizingKeepsCurrentDetailAndRestoresTheCompactBackStack() {
        show()
        compose.onNodeWithTag("settings_category_homescreen").performClick()
        compose.runOnIdle { windowWidth = 400.dp }
        compose.onNodeWithTag("home_screen_settings").assertIsDisplayed()
        compose.onNodeWithTag("settings_root").assertDoesNotExist()
        back()
        compose.onNodeWithTag("settings_root").assertIsDisplayed()
        compose.onNodeWithTag("settings_category_applistsettings").performClick()
        compose.runOnIdle { windowWidth = 760.dp }
        checkPanes("app_list_settings")
        compose.onNodeWithTag("settings_category_applistsettings").assertIsSelected()
        back()
        assertEquals(1, exits)
    }

    @Test fun changingSectionsKeepsADirtyEditorOpenWhenSavingFails() {
        val attempts = mutableListOf<MediaCoverLayout>()
        show(initialPage = "MediaPlayerAppearance", actions = LauncherActions(applyMediaStyle = {
            attempts += it.layout
            attempts.size > 1
        }))
        list("settings_root").performScrollToIndex(0)
        compose.onNodeWithTag("media_style_controls").performScrollToKey("media_layout")
        val mini = compose.onNodeWithTag("media_layout:Mini", useUnmergedTree = true)
        mini.performClick()
        mini.assertIsSelected()
        val target = compose.onNodeWithTag("settings_category_homescreen")
        target.performClick()
        compose.runOnIdle { assertEquals(listOf(MediaCoverLayout.Mini), attempts) }
        mini.assertIsSelected()
        target.performClick()
        checkPanes("home_screen_settings")
        assertEquals(listOf(MediaCoverLayout.Mini, MediaCoverLayout.Mini), attempts)
    }

    @Test fun changingSectionsRespectsTheEditorsDiscardDialog() {
        show(initialPage = "FontShadow")
        val soft = compose.onNodeWithTag("font_shadow_preset:Soft", useUnmergedTree = true)
        soft.performClick()
        val target = compose.onNodeWithTag("settings_category_homescreen")
        target.performClick()
        compose.onNodeWithTag("font_shadow_unsaved").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.cancel)).performClick()
        soft.assertIsSelected()
        target.performClick()
        compose.onNodeWithText(context.getString(R.string.icon_designer_discard)).performClick()
        checkPanes("home_screen_settings")
    }

    @Test fun buttonPositionPreviewKeepsBothDesktopEdgesInTheDetailPane() {
        show(initialPage = "GraceButtonPosition")
        val preview = compose.onNodeWithTag("grace_button_position_preview").fetchSemanticsNode().boundsInRoot
        for (side in listOf("Left", "Right")) {
            compose.onNodeWithTag("grace_button_alignment:$side", useUnmergedTree = true).performClick()
            val icon = compose.onNodeWithTag("grace_button_position_artwork", useUnmergedTree = true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(icon.left >= preview.left && icon.right <= preview.right)
            assertEquals(side == "Left", icon.center.x < preview.center.x)
        }
    }

    @Test fun compactSettingsStillPushTheDetailOverTheMenu() {
        show(maxWidth = 400.dp)
        compose.onNodeWithTag("settings_root").assertIsDisplayed()
        compose.onNodeWithTag("settings_about").assertDoesNotExist()
        compose.onNodeWithTag("settings_category_homescreen").performClick()
        compose.onNodeWithTag("home_screen_settings").assertIsDisplayed()
        compose.onNodeWithTag("settings_root").assertDoesNotExist()
        back()
        compose.onNodeWithTag("settings_root").assertIsDisplayed()
        assertEquals(0, exits)
    }

    private fun screenshot(name: String): Bitmap {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir("ui-verification"), "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        return bitmap
    }
}
