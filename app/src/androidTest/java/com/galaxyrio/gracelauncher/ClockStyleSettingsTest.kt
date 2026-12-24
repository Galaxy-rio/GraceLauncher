package com.galaxyrio.gracelauncher

import android.graphics.Bitmap
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.ClockElement
import com.galaxyrio.gracelauncher.data.ClockFontStore
import com.galaxyrio.gracelauncher.data.ClockStyle
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.settings.LauncherSettingsScreen
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ClockStyleSettingsTest {
    @get:Rule val compose = createComposeRule()
    private var state by mutableStateOf(LauncherUiState(isLoadingApps = false))
    private lateinit var dispatcher: OnBackPressedDispatcher
    private var writes = 0
    private var failSave = false

    private fun showGlance() {
        compose.setContent {
            val owner = requireNotNull(LocalOnBackPressedDispatcherOwner.current)
            SideEffect { dispatcher = owner.onBackPressedDispatcher }
            GraceLauncherTheme(darkTheme = false, dynamicColor = false) {
                LauncherSettingsScreen(state, LauncherActions(applyClockStyle = {
                    writes++
                    if (!failSave) state = state.copy(settings = state.settings.copy(clockStyle = it))
                    !failSave
                }), onBack = {})
            }
        }
        clickSetting("settings_category_glance")
    }
    private fun show() {
        showGlance()
        openEditor()
    }
    private fun clickSetting(tag: String) {
        compose.onNodeWithTag("settings_list").performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).performClick()
    }
    private fun openEditor() {
        clickSetting("settings_clock_style")
        compose.onNodeWithTag("clock_tab:Style").assertIsSelected()
        control("clock_region_heading:Primary").performClick()
    }
    private fun control(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("clock_style_controls").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag, useUnmergedTree = true)
    }
    private fun chooseLines(stacked: Boolean) = control("clock_primary_lines:$stacked").performClick()
    private fun choosePrimary(element: ClockElement) = control("clock_region:Primary:${element.name}").performClick()
    private fun set(tag: String, value: Float) {
        control("${tag}_item")
        compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
    }
    private fun assertSliderValue(tag: String, value: Float) {
        control("${tag}_item")
        val node = compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().fetchSemanticsNode()
        assertEquals(value, node.config[SemanticsProperties.ProgressBarRangeInfo].current, 0.01f)
    }
    private fun previewText(): String = compose.onNodeWithTag("clock_style_preview_text", useUnmergedTree = true)
        .fetchSemanticsNode().config[SemanticsProperties.Text].single().text

    @Test fun glanceShortcutsShareOneDraftAndOnlySaveChangesOnExit() {
        showGlance()
        clickSetting("glance_presets")
        compose.onNodeWithTag("clock_tab:Presets").assertIsSelected()
        compose.onNodeWithTag("clock_preset_layout").assertDoesNotExist()
        compose.onNodeWithTag("clock_style_preview").assertDoesNotExist()
        compose.onNodeWithTag("clock_tab:Style").performClick()
        compose.onNodeWithTag("clock_tab:Style").assertIsSelected()
        compose.onNodeWithTag("clock_style_preview").assertIsDisplayed()
        control("clock_layout_heading").performClick()
        set("clock_region_spacing", 10f)
        compose.onNodeWithTag("clock_tab:Color").performClick()
        compose.onNodeWithTag("clock_fonts_heading").assertDoesNotExist()
        compose.onNodeWithTag("clock_style_preview").assertIsDisplayed()
        control("clock_color:HourTens").assertIsDisplayed()
        compose.onNodeWithTag("clock_tab:Style").performClick()
        compose.onNodeWithTag("clock_region_spacing_item").assertIsDisplayed()
        assertSliderValue("clock_region_spacing", 10f)
        compose.runOnIdle { assertEquals(0, writes) }
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_glance").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, writes)
            assertEquals(10, state.settings.clockStyle.resolvedRegions().regionSpacing)
        }
        clickSetting("glance_colors")
        compose.onNodeWithTag("clock_tab:Color").assertIsSelected()
        compose.onNodeWithTag("clock_fonts_heading").assertDoesNotExist()
        compose.onNodeWithTag("clock_style_preview").assertIsDisplayed()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_glance").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, writes) }
    }

    @Test fun resetRestoresTheLastSaveAcrossAllTabsWithoutWritingOrLeaving() {
        fun editHourColor(hex: String) {
            compose.onNodeWithTag("clock_tab:Color").performClick()
            control("clock_color:HourTens").performClick()
            compose.onNodeWithTag("icon_designer_color_source:Fixed", useUnmergedTree = true).performScrollTo().performClick()
            compose.onNodeWithTag("icon_designer_hex").performScrollTo().performTextReplacement(hex)
            compose.onNodeWithTag("settings_back").performClick()
            compose.onNodeWithTag("clock_tab:Color").assertIsSelected()
        }

        show()
        val reset = compose.onNodeWithTag("clock_style_reset")
        reset.assertIsNotEnabled()
        set("clock_size", 96f)
        editHourColor("2468AC")
        compose.runOnIdle { assertEquals(0, writes) }
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_glance").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, writes) }

        clickSetting("glance_presets")
        reset.assertIsNotEnabled()
        control("clock_layout:DoublePlaster").performClick()
        reset.assertIsEnabled()
        compose.onNodeWithTag("clock_tab:Style").performClick()
        control("clock_region_heading:Primary").performClick()
        control("clock_primary_lines:true").assertIsOn()
        set("clock_size", 112f)
        editHourColor("12AB34")
        reset.assertIsEnabled().performClick()
        compose.onNodeWithTag("clock_tab:Color").assertIsSelected()
        reset.assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, writes) }

        control("clock_color:HourTens").performClick()
        compose.onNodeWithTag("icon_designer_hex").performScrollTo().assertTextContains("2468AC", substring = true)
        compose.onNodeWithTag("icon_designer_hex").performTextReplacement("FEDCBA")
        reset.assertIsEnabled().performClick()
        compose.onNodeWithTag("icon_designer_hex").performScrollTo().assertTextContains("2468AC", substring = true)
        reset.assertIsNotEnabled()
        compose.onNodeWithTag("settings_back").performClick()
        // The keyboard is still animating the toolbar after text replacement.
        compose.onNodeWithTag("clock_tab:Style").performSemanticsAction(SemanticsActions.OnClick).assertIsSelected()
        control("clock_primary_lines:false").assertIsOn()
        assertSliderValue("clock_size", 96f)
        compose.onNodeWithTag("clock_tab:Presets").performClick()
        control("clock_layout:DoublePlaster").assertIsNotSelected()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_glance").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, writes) }
    }

    @Test fun predictiveBackKeepsTheDraftOnCancelAndSavesOnlyOnCommit() {
        show()
        set("clock_size", 100f)
        fun event(progress: Float) = BackEventCompat(0f, 300f, progress, BackEventCompat.EDGE_LEFT)
        fun gesture(commit: Boolean) {
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            try {
                compose.runOnUiThread { dispatcher.dispatchOnBackStarted(event(0f)) }
                compose.mainClock.advanceTimeByFrame()
                compose.runOnUiThread { dispatcher.dispatchOnBackProgressed(event(0.65f)) }
                compose.mainClock.advanceTimeBy(48)
                compose.runOnUiThread {
                    assertEquals(0, writes)
                    if (commit) dispatcher.onBackPressed() else dispatcher.dispatchOnBackCancelled()
                }
            } finally {
                compose.mainClock.autoAdvance = true
            }
            compose.waitForIdle()
        }
        gesture(commit = false)
        compose.onNodeWithTag("settings_clock_style_editor").assertIsDisplayed()
        assertSliderValue("clock_size", 100f)
        compose.runOnIdle { assertEquals(0, writes) }
        gesture(commit = true)
        compose.onNodeWithTag("settings_glance").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, writes)
            assertEquals(100, state.settings.clockStyle.resolvedRegions().face(ClockElement.Clock).size)
        }
    }

    @Test fun previewsAreLiveAndPrimaryElementsKeepIndependentValuesUntilBack() {
        show()
        assertEquals(1, previewText().lines().size)
        set("clock_weight", 600f)
        assertSliderValue("clock_weight", 600f)
        set("clock_size", 80f)
        chooseLines(true)
        assertEquals(2, previewText().lines().size)
        compose.onNodeWithTag("clock_show_colon").assertDoesNotExist()
        screenshot("clock-style-two-lines.png")
        choosePrimary(ClockElement.Weekday)
        set("clock_size", 104f)
        choosePrimary(ClockElement.Clock)
        assertEquals(2, previewText().lines().size)
        assertSliderValue("clock_size", 80f)
        assertSliderValue("clock_weight", 600f)
        chooseLines(false)
        control("clock_show_colon").performClick()
        assertTrue(previewText().contains(':'))
        compose.runOnIdle { assertEquals(0, writes); assertEquals(ClockStyle(), state.settings.clockStyle) }
        screenshot("clock-style-single-line.png")
        chooseLines(true)
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_glance").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, writes)
            val regions = state.settings.clockStyle.resolvedRegions()
            assertTrue(regions.stackedClock)
            assertEquals(600, regions.face(ClockElement.Clock).weight)
            assertEquals(80, regions.face(ClockElement.Clock).size)
            assertEquals(104, regions.face(ClockElement.Weekday).size)
            assertTrue(regions.face(ClockElement.Clock).showColon)
        }
        openEditor()
        assertEquals(2, previewText().lines().size)
        choosePrimary(ClockElement.Weekday)
        assertSliderValue("clock_size", 104f)
        choosePrimary(ClockElement.Clock)
        assertEquals(2, previewText().lines().size)
        assertSliderValue("clock_size", 80f)
        chooseLines(false)
        assertTrue(previewText().contains(':'))
    }

    @Test fun resetButtonsResetOnlyTheirOwnSliderAndBackSavesTheRemainingChanges() {
        show()
        set("clock_weight", 700f)
        set("clock_size", 96f)
        set("clock_letter_spacing", 4f)
        control("clock_size_reset").performClick().assertIsNotEnabled()
        assertSliderValue("clock_size", 72f)
        assertSliderValue("clock_weight", 700f)
        assertSliderValue("clock_letter_spacing", 4f)
        control("clock_letter_spacing_reset").performClick()
        control("clock_weight_reset").performClick()
        assertSliderValue("clock_weight", 300f)
        chooseLines(true)
        set("clock_size", 112f)
        control("clock_size_reset").performClick()
        assertSliderValue("clock_size", 72f)
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_glance").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, writes)
            val regions = state.settings.clockStyle.resolvedRegions()
            assertTrue(regions.stackedClock)
            assertEquals(72, regions.face(ClockElement.Clock).size)
        }
        openEditor()
        assertEquals(2, previewText().lines().size)
    }

    @Test fun failedBackSaveKeepsTheEditorAndCanBeRetried() {
        failSave = true
        show()
        chooseLines(true)
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_clock_style_editor").assertIsDisplayed()
        compose.runOnIdle { assertFalse(state.settings.clockStyle.resolvedRegions().stackedClock); failSave = false }
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_glance").assertIsDisplayed()
        compose.runOnIdle { assertTrue(state.settings.clockStyle.resolvedRegions().stackedClock); assertEquals(2, writes) }
    }

    @Test fun importedFontsCanBeSelectedAndReplacedWithTheDefault() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ClockFontStore(context)
        val imported = context.assets.open("fonts/noto_sans.ttf").use { store.importStream(it, "Preview font.ttf") }
        try {
            state = state.copy(settings = state.settings.copy(fontLibrary =
                state.settings.fontLibrary.copy(selected = listOf(imported.id))))
            show()
            control("clock_font_selector").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText(imported.name).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(imported.name).performClick()
            compose.onNodeWithTag("clock_font_selector").assertTextContains(imported.name)
            compose.onNodeWithTag("settings_back").performClick()
            compose.runOnIdle { assertEquals(imported.id, state.settings.clockStyle.resolvedRegions().face(ClockElement.Clock).fontId) }
            openEditor()
            control("clock_font_selector").performClick()
            compose.onNodeWithText(context.getString(R.string.font_follow_manager)).performClick()
            compose.onNodeWithTag("settings_back").performClick()
            compose.runOnIdle { assertNull(state.settings.clockStyle.resolvedRegions().face(ClockElement.Clock).fontId) }
        } finally { File(context.filesDir, "clock_fonts/${imported.id}").delete() }
    }

    private fun screenshot(name: String) {
        val directory = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("ui-verification"))
        directory.mkdirs()
        File(directory, name).outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
