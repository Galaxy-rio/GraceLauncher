package com.galaxyrio.gracelauncher

import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.AppRepository
import com.galaxyrio.gracelauncher.data.FolderPlacement
import com.galaxyrio.gracelauncher.data.GraceButtonLayout
import com.galaxyrio.gracelauncher.data.GraceButtonSettings
import com.galaxyrio.gracelauncher.data.GraceButtonVisibility
import com.galaxyrio.gracelauncher.data.ItemIcon
import com.galaxyrio.gracelauncher.data.LauncherApp
import com.galaxyrio.gracelauncher.data.LauncherFolder
import com.galaxyrio.gracelauncher.data.LauncherSettings
import com.galaxyrio.gracelauncher.data.MediaCoverLayout
import com.galaxyrio.gracelauncher.data.MediaPlayerStyle
import com.galaxyrio.gracelauncher.data.icons.GraceButtonIcon
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherScreen
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.settings.LauncherSettingsScreen
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var dispatcher: OnBackPressedDispatcher
    private var closes = 0
    private var keyboard: SoftwareKeyboardController? = null
    private lateinit var imeBottom: () -> Int
    private lateinit var imeTarget: () -> Int

    private fun showSettings(
        embedded: Boolean = true, folderId: String? = null, initialPage: String? = null,
        actions: LauncherActions = LauncherActions(),
        settings: LauncherSettings = LauncherSettings(), itemIcons: Map<String, ItemIcon> = emptyMap(),
    ) {
        val state = LauncherUiState(
            apps = listOf(LauncherApp(ComponentName("test.calendar", "Calendar"), "Calendar", null)),
            folders = listOfNotNull(folderId?.let { LauncherFolder(it, "Tools", emptyList(), FolderPlacement.Favorites) }),
            isLoadingApps = false, itemRevision = 1, graceButtonApp = GraceButtonIcon.item(context),
            settings = settings, itemIcons = itemIcons,
        )
        compose.setContent {
            val owner = requireNotNull(LocalOnBackPressedDispatcherOwner.current)
            SideEffect { dispatcher = owner.onBackPressedDispatcher }
            GraceLauncherTheme(dynamicColor = false) {
                LauncherSettingsScreen(
                    state, actions, onBack = { closes++ },
                    initialPage = initialPage, initialFolderId = folderId, handleRootBack = embedded,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test fun appListExposesOnlySettingsAndHomeRemainsSeparate() {
        val entries = context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName), 0,
        )
        assertEquals(listOf(SettingsActivity::class.java.name), entries.map { it.activityInfo.name })
        assertEquals(context.getString(R.string.grace_settings), entries.single().loadLabel(context.packageManager))
        val home = context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(context.packageName), 0,
        )
        assertEquals(listOf(MainActivity::class.java.name), home.map { it.activityInfo.name })
        val ownApps = runBlocking { AppRepository(context).loadApps() }.filter { it.packageName == context.packageName }
        assertEquals(listOf(SettingsActivity::class.java.name), ownApps.map { it.componentName.className })
        assertEquals(context.getString(R.string.grace_settings), ownApps.single().label)
    }

    @Test fun standaloneSettingsRootLeavesBackToTheSystem() {
        showSettings(embedded = false)
        compose.runOnIdle { assertFalse(dispatcher.hasEnabledCallbacks()) }
        compose.onNodeWithTag("settings_category_homescreen").performClick()
        compose.onNodeWithTag("home_screen_settings").assertIsDisplayed()
        compose.runOnIdle { assertTrue(dispatcher.hasEnabledCallbacks()) }
        completeGesture()
        compose.onNodeWithTag("settings_root").assertIsDisplayed()
        compose.runOnIdle { assertFalse(dispatcher.hasEnabledCallbacks()); assertEquals(0, closes) }
    }

    @Test fun pageTransitionsAnimateAndPredictiveCancelKeepsTheCurrentPage() {
        showSettings()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("settings_category_homescreen").performClick()
        compose.mainClock.advanceTimeBy(100)
        // Both destinations participate during the same 300 ms hierarchy transition.
        compose.onNodeWithTag("settings_root").assertExists()
        compose.onNodeWithTag("home_screen_settings").assertExists()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("settings_root").assertDoesNotExist()
        beginGesture(0.65f)
        compose.onNodeWithTag("settings_root").assertExists()
        compose.onNodeWithTag("home_screen_settings").assertExists()
        screenshot("settings-predictive-back-progress.png")
        cancelGesture()
        compose.onNodeWithTag("home_screen_settings").assertIsDisplayed()
        compose.onNodeWithTag("settings_root").assertDoesNotExist()
        completeGesture()
        compose.onNodeWithTag("settings_root").assertIsDisplayed()
        compose.onNodeWithTag("home_screen_settings").assertDoesNotExist()
        assertEquals(0, closes)
    }

    @Test fun glanceEditorsAnimateAndSupportPredictiveBack() {
        showSettings(initialPage = "Glance")
        fun check(link: String, tab: String) {
            checkEditorNavigation("settings_glance", link, "settings_clock_style_editor") {
                compose.onNodeWithTag("clock_tab:$tab").assertIsSelected()
            }
        }
        check("glance_presets", "Presets")
        check("settings_clock_style", "Style")
        check("glance_colors", "Color")
    }

    @Test fun clockPresetsShowEmptyCardsThenFillOneAtATime() {
        showSettings(initialPage = "Glance")
        val link = setting("glance_presets")
        val first = compose.onNodeWithTag("clock_layout:Sacramento")
        val firstPreview = compose.onNodeWithTag("clock_preset_preview:Sacramento", useUnmergedTree = true)
        val secondPreview = compose.onNodeWithTag("clock_preset_preview:Bokor", useUnmergedTree = true)
        compose.mainClock.autoAdvance = false
        val emptySize = try {
            link.performClick()
            compose.mainClock.advanceTimeBy(160)
            first.assertIsDisplayed()
            compose.onNodeWithTag("clock_layout:Bokor").assertIsDisplayed()
            firstPreview.assertDoesNotExist()
            secondPreview.assertDoesNotExist()
            val size = first.fetchSemanticsNode().size
            val previews = compose.onAllNodesWithTag("clock_preset_preview:Sacramento", useUnmergedTree = true)
            for (frame in 1..30) {
                compose.mainClock.advanceTimeByFrame()
                if (previews.fetchSemanticsNodes().isNotEmpty()) break
            }
            firstPreview.assertIsDisplayed()
            secondPreview.assertDoesNotExist()
            size
        } finally {
            compose.mainClock.autoAdvance = true
        }
        firstPreview.assertIsDisplayed()
        secondPreview.assertIsDisplayed()
        assertEquals(emptySize, first.fetchSemanticsNode().size)
    }

    @Test fun mediaPlayerEditorsAnimateAndSupportPredictiveBack() {
        showSettings(initialPage = "MediaPlayer")
        fun check(link: String, tab: String) {
            checkEditorNavigation("settings_media_player_page", link, "media_appearance") {
                compose.onNodeWithTag("media_tab:$tab").assertIsSelected()
                compose.onNodeWithTag("media_style_reset").assertIsDisplayed().assertIsNotEnabled()
            }
        }
        check("media_presets_link", "Presets")
        check("settings_media_appearance", "Style")
        check("media_colors_link", "Color")
    }

    @Test fun agendaPanelAnimatesAndSupportsPredictiveBack() {
        showSettings()
        checkEditorNavigation("settings_root", "settings_category_agendaappearance", "agenda_appearance") {
            compose.onNodeWithTag("agenda_appearance_reset").assertIsDisplayed().assertIsNotEnabled()
        }
    }

    @Test fun agendaSavesOnlyWhenLeavingThePanelAndNotItsChild() {
        val saved = mutableListOf<Boolean>()
        showSettings(actions = LauncherActions(applyAgendaAppearance = { style, _ ->
            saved += style.showDailyContent
            true
        }))
        setting("settings_category_agendaappearance").performClick()
        val panel = compose.onNodeWithTag("agenda_appearance")
        val controls = compose.onNodeWithTag("agenda_appearance_controls")
        controls.performScrollToNode(hasTestTag("agenda_daily_content"))
        compose.onNodeWithTag("agenda_daily_content_switch").assertIsOn().performClick().assertIsOff()
        compose.onNodeWithTag("agenda_daily_content").performClick()
        val child = compose.onNodeWithTag("agenda_daily_content_page")
        checkCancelledBack(panel, child)
        completeGesture()
        child.assertDoesNotExist()
        val root = compose.onNodeWithTag("settings_root")
        checkCancelledBack(root, panel)
        controls.performScrollToNode(hasTestTag("agenda_daily_content_switch"))
        compose.onNodeWithTag("agenda_daily_content_switch").assertIsOff()
        compose.runOnIdle { assertTrue(saved.isEmpty()) }
        completeGesture()
        root.assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(false), saved) }
    }

    @Test fun directlyOpenedMediaEditorSavesOnlyOnCommittedRootBack() {
        val saved = mutableListOf<MediaCoverLayout>()
        showSettings(initialPage = "MediaPlayerAppearance", actions = LauncherActions(applyMediaStyle = {
            saved += it.layout
            true
        }))
        compose.onNodeWithTag("media_style_controls").performScrollToKey("media_layout")
        val mini = compose.onNodeWithTag("media_layout:Mini", useUnmergedTree = true)
        mini.performClick()
        beginGesture(0.5f)
        cancelGesture()
        mini.assertIsSelected()
        compose.runOnIdle { assertEquals(0, closes); assertTrue(saved.isEmpty()) }
        completeGesture()
        compose.runOnIdle { assertEquals(1, closes); assertEquals(listOf(MediaCoverLayout.Mini), saved) }
    }

    @Test fun buttonAppearanceAnimatesAndSupportsPredictiveBack() {
        showSettings(initialPage = "GraceButton")
        checkEditorNavigation("settings_grace_button_page", "settings_grace_button_appearance", "icon_designer") {
            compose.onNodeWithTag("icon_designer_selected_app").assertIsDisplayed()
            compose.onNodeWithTag("grace_button_appearance_reset").assertIsDisplayed().assertIsNotEnabled()
        }
    }

    @Test fun mediaResetRestoresSavedLayoutWithoutLeavingOrWriting() {
        var writes = 0
        showSettings(initialPage = "MediaPlayer",
            settings = LauncherSettings(mediaStyle = MediaPlayerStyle(layout = MediaCoverLayout.Large)),
            actions = LauncherActions(applyMediaStyle = { writes++; true }))
        setting("settings_media_appearance").performClick()
        compose.onNodeWithTag("media_style_controls").performScrollToKey("media_layout")
        checkChoiceReset("media_style_reset", "media_layout:Large", "media_layout:Mini")
        compose.onNodeWithTag("media_appearance").assertIsDisplayed()
        compose.onNodeWithTag("media_tab:Style").assertIsSelected()
        compose.runOnIdle { assertEquals(0, writes) }
        completeGesture()
        compose.onNodeWithTag("settings_media_player_page").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, writes) }
    }

    @Test fun buttonResetRestoresSavedSymbolWithoutLeavingOrWriting() {
        var writes = 0
        showSettings(initialPage = "GraceButton",
            itemIcons = mapOf(GraceButtonIcon.key to ItemIcon("symbol", name = "search")),
            actions = LauncherActions(setItemIcon = { _, _ -> writes++; true }))
        setting("settings_grace_button_appearance").performClick()
        compose.onNodeWithTag("icon_designer_controls").performScrollToKey("suggestions")
        checkChoiceReset("grace_button_appearance_reset", "icon_designer_suggestion:search", "icon_designer_suggestion:default")
        compose.onNodeWithTag("icon_designer").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, writes) }
        completeGesture()
        compose.onNodeWithTag("settings_grace_button_page").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, writes) }
    }

    private fun checkChoiceReset(resetTag: String, savedTag: String, changedTag: String) {
        val reset = compose.onNodeWithTag(resetTag)
        val saved = compose.onNodeWithTag(savedTag, useUnmergedTree = true)
        val changed = compose.onNodeWithTag(changedTag, useUnmergedTree = true)
        saved.assertIsSelected()
        reset.assertIsDisplayed().assertIsNotEnabled()
        changed.assertIsNotSelected().performClick().assertIsSelected()
        saved.assertIsNotSelected()
        reset.assertIsEnabled().performClick().assertIsNotEnabled()
        saved.assertIsSelected()
        changed.assertIsNotSelected()
    }

    @Test fun mediaPlayerSavesOnceOnlyWhenBackCommits() = checkMediaBack(failFirst = false)

    @Test fun mediaPlayerRetainsDraftForRetryWhenBackSaveFails() = checkMediaBack(failFirst = true)

    private fun checkMediaBack(failFirst: Boolean) {
        val attempts = mutableListOf<MediaPlayerStyle>()
        showSettings(initialPage = "MediaPlayer", actions = LauncherActions(applyMediaStyle = { style ->
            attempts += style
            // The real repository suspends while the editor holds the gesture.
            kotlinx.coroutines.delay(50)
            !failFirst || attempts.size > 1
        }))
        setting("settings_media_appearance").performClick()
        compose.onNodeWithTag("media_style_controls").performScrollToKey("media_layout")
        checkEditedBack("settings_media_player_page", "media_appearance", "media_style_reset",
            "media_layout:Mini", attempts, failFirst)
        assertEquals(MediaCoverLayout.Mini, attempts.last().layout)
    }

    @Test fun buttonAppearanceSavesOnceOnlyWhenBackCommits() = checkButtonBack(failFirst = false)

    @Test fun buttonAppearanceRetainsDraftForRetryWhenBackSaveFails() = checkButtonBack(failFirst = true)

    private fun checkButtonBack(failFirst: Boolean) {
        val attempts = mutableListOf<Pair<String, ItemIcon?>>()
        showSettings(initialPage = "GraceButton", actions = LauncherActions(setItemIcon = { app, icon ->
            attempts += app.key to icon
            !failFirst || attempts.size > 1
        }))
        setting("settings_grace_button_appearance").performClick()
        compose.onNodeWithTag("icon_designer_controls").performScrollToKey("suggestions")
        checkEditedBack("settings_grace_button_page", "icon_designer", "grace_button_appearance_reset",
            "icon_designer_suggestion:search", attempts, failFirst)
        val (key, icon) = attempts.last()
        assertEquals(GraceButtonIcon.key, key)
        assertEquals("symbol", icon?.kind)
        assertEquals("search", icon?.name)
    }

    private fun checkEditedBack(
        parentTag: String, editorTag: String, resetTag: String, choiceTag: String,
        attempts: List<*>, failFirst: Boolean,
    ) {
        val parent = compose.onNodeWithTag(parentTag)
        val editor = compose.onNodeWithTag(editorTag)
        val reset = compose.onNodeWithTag(resetTag)
        val choice = compose.onNodeWithTag(choiceTag, useUnmergedTree = true)
        fun assertDraft() {
            parent.assertDoesNotExist()
            editor.assertIsDisplayed()
            reset.assertIsDisplayed().assertIsEnabled()
            choice.assertIsSelected()
        }
        reset.assertIsNotEnabled()
        choice.assertIsNotSelected().performClick().assertIsSelected()
        checkCancelledBack(parent, editor)
        assertDraft()
        compose.runOnIdle { assertTrue("Cancelled back must not write $choiceTag", attempts.isEmpty()) }

        completeGesture()
        if (failFirst) {
            // A suspended repository write can outlive the first idle frame of the gesture.
            compose.waitUntil(5_000) { compose.onAllNodesWithTag(parentTag).fetchSemanticsNodes().isEmpty() }
            assertDraft()
            compose.runOnIdle { assertEquals(1, attempts.size) }
            completeGesture()
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(editorTag).fetchSemanticsNodes().isEmpty() }
        parent.assertIsDisplayed()
        editor.assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(if (failFirst) 2 else 1, attempts.size)
            if (failFirst) assertEquals("Retry must submit the same draft", attempts.first(), attempts.last())
            assertEquals(0, closes)
        }
    }

    private fun setting(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("settings_list").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag).assertIsEnabled()
    }

    private fun SemanticsNodeInteraction.x() = fetchSemanticsNode().positionInRoot.x

    private fun checkEditorNavigation(parentTag: String, linkTag: String, editorTag: String, checkContent: () -> Unit) {
        val parent = compose.onNodeWithTag(parentTag)
        val editor = compose.onNodeWithTag(editorTag)
        val link = setting(linkTag)
        compose.mainClock.autoAdvance = false
        try {
            link.performClick()
            compose.mainClock.advanceTimeBy(96)
            // Coexistence alone would also pass if one page snapped into place.
            val parentX = parent.x()
            val editorX = editor.x()
            compose.mainClock.advanceTimeBy(64)
            val parentTravel = parent.x() - parentX
            val editorTravel = editor.x() - editorX
            when (linkTag) {
                "media_presets_link" -> {
                    compose.onNodeWithTag("media_preset:Default").assertIsDisplayed()
                    compose.onNodeWithTag("media_preset_preview", useUnmergedTree = true).assertDoesNotExist()
                }
                "glance_presets" -> compose.onNodeWithTag("clock_layout:Sacramento").assertIsDisplayed()
                "settings_clock_style", "glance_colors" -> {
                    compose.onNodeWithTag("clock_style_preview").assertIsDisplayed()
                    compose.onNodeWithTag("clock_style_controls").assertIsDisplayed()
                }
                "settings_media_appearance", "media_colors_link" -> {
                    compose.onNodeWithTag("media_style_preview").assertIsDisplayed()
                    compose.onNodeWithTag("media_style_controls").assertIsDisplayed()
                }
                "settings_category_agendaappearance" -> compose.onNodeWithTag("agenda_appearance_controls").assertIsDisplayed()
                "settings_grace_button_appearance" -> compose.onNodeWithTag("icon_designer_controls").assertIsDisplayed()
            }
            assertTrue("$linkTag must slide both pages in the same direction",
                abs(parentTravel) > 1f && abs(editorTravel) > 1f && parentTravel * editorTravel > 0f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        if (linkTag == "media_presets_link") {
            compose.onNodeWithTag("media_preset_preview", useUnmergedTree = true).assertIsDisplayed()
        }
        checkContent()
        checkCancelledBack(parent, editor)
        checkContent()

        completeGesture()
        parent.assertIsDisplayed()
        editor.assertDoesNotExist()
        assertEquals(0, closes)
    }

    private fun checkCancelledBack(parent: SemanticsNodeInteraction, editor: SemanticsNodeInteraction) {
        parent.assertDoesNotExist()
        val atRest = editor.assertIsDisplayed().x()
        beginGesture(0.5f)
        try {
            parent.assertIsDisplayed()
            assertTrue("Editor must follow the back gesture", abs(editor.x() - atRest) > 1f)
        } finally {
            cancelGesture()
        }
        parent.assertDoesNotExist()
        assertEquals(atRest, editor.assertIsDisplayed().x(), 1f)
    }

    @Test fun embeddedRootTracksGestureAndOnlyClosesOnCommit() {
        showSettings()
        val originalLeft = compose.onNodeWithTag("settings_navigation").fetchSemanticsNode().boundsInRoot.left
        beginGesture(0.5f)
        assertTrue(compose.onNodeWithTag("settings_root").fetchSemanticsNode().boundsInRoot.left > originalLeft)
        assertEquals(0, closes)
        cancelGesture()
        assertEquals(originalLeft, compose.onNodeWithTag("settings_root").fetchSemanticsNode().boundsInRoot.left, 1f)
        assertEquals(0, closes)
        completeGesture()
        assertEquals(1, closes)
    }

    @Test fun cancellingBackKeepsFolderDraftAndDirectEditorExitsItsOwnFlow() {
        showSettings(folderId = "direct-folder")
        compose.onNodeWithTag("folder_name").performClick()
        compose.onNodeWithTag("text_entry").performTextReplacement("Draft name")
        beginGesture(0.6f)
        cancelGesture()
        compose.onNodeWithTag("text_entry").assertTextContains("Draft name")
        compose.onNodeWithText(context.getString(R.string.cancel)).performClick()
        compose.onNodeWithTag("popup_editor_screen").assertIsDisplayed()
        assertEquals(0, closes)
        compose.onNodeWithTag("settings_back").performClick()
        compose.waitForIdle()
        assertEquals(1, closes)
    }

    @Test fun searchBackCancelKeepsQueryAndCommitReturnsToHome() {
        showLauncher(drawer = false)
        compose.onNodeWithTag("launcher_fab").performClick()
        compose.onNodeWithTag("app_search_query").performTextReplacement("cal")
        compose.runOnIdle { keyboard?.hide() }
        beginGesture(0.5f)
        cancelGesture()
        compose.onNodeWithTag("app_search_query").assertTextContains("cal")
        completeGesture()
        compose.onNodeWithTag("app_search").assertDoesNotExist()
        compose.onNodeWithTag("home_clock").assertIsDisplayed()
    }

    @Test @SdkSuppress(minSdkVersion = 34)
    fun searchBackMovesFieldResultsAndKeyboardTogetherAndRestoresHome() {
        assumeTrue("This test needs an on-screen keyboard",
            context.resources.configuration.hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_NO ||
                Settings.Secure.getInt(context.contentResolver, "show_ime_with_hard_keyboard", 0) != 0)
        compose.runOnUiThread {
            // Match the production HOME window so the test receives animated IME insets.
            compose.activity.enableEdgeToEdge()
            compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        showLauncher(drawer = false)
        fun bounds(tag: String, unmerged: Boolean = false) =
            compose.onNodeWithTag(tag, useUnmergedTree = unmerged).fetchSemanticsNode().boundsInRoot
        val clockTop = bounds("home_clock").top
        compose.onNodeWithTag("launcher_fab").performClick()
        val query = compose.onNodeWithTag("app_search_query")
        query.performTextReplacement("cal")
        compose.runOnIdle { keyboard?.show() }
        val decor = compose.activity.window.decorView
        compose.waitUntil(5_000) {
            decor.rootWindowInsets.isVisible(android.view.WindowInsets.Type.ime()) && imeBottom() == imeTarget()
        }
        val shown = imeBottom()
        assumeTrue("A floating input method has no docked height to animate", shown > 0)
        val field = bounds("app_search_query")
        val resultTag = "app:test.calendar/Calendar"
        val result = bounds(resultTag)

        beginGesture(0.5f)
        compose.waitUntil(5_000) { imeBottom() in 1 until shown }
        val movedField = bounds("app_search_query")
        assertTrue(movedField.top > field.top)
        assertEquals(field.left, movedField.left, 1f)
        assertEquals(movedField.top - field.top, bounds(resultTag).top - result.top, 1f)
        val desktopLift = clockTop - bounds("home_clock", unmerged = true).top
        assertTrue("The revealed desktop should be near its resting position",
            desktopLift > 0f && desktopLift <= with(compose.density) { 24.dp.toPx() } + 1f)
        cancelGesture()
        compose.waitUntil(5_000) { imeBottom() == shown }
        query.assertTextContains("cal").assertIsFocused()
        assertEquals(field, bounds("app_search_query"))

        completeGesture()
        compose.waitUntil(5_000) { imeBottom() == 0 }
        query.assertDoesNotExist()
        assertEquals(clockTop, bounds("home_clock").top, 1f)
    }

    @Test fun closingSearchFromScrolledDrawerKeepsTheSameRowInPlace() {
        val apps = List(50) { LauncherApp(ComponentName("fixture.app$it", "Main"), "Item %02d".format(it), null) }
        val settings = LauncherSettings(graceButton = GraceButtonSettings(layout = GraceButtonLayout(showOn = GraceButtonVisibility.Both)))
        showLauncher(drawer = true, state = LauncherUiState(apps = apps, settings = settings, isLoadingApps = false))
        val rowTag = "app:" + apps[35].key
        compose.onNodeWithTag("app_drawer").performScrollToNode(hasTestTag(rowTag))
        val row = compose.onNodeWithTag(rowTag)
        val top = row.fetchSemanticsNode().boundsInRoot.top
        compose.onNodeWithTag("launcher_fab").performClick()
        compose.onNodeWithTag("app_search_query").assertIsDisplayed()
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.onNodeWithTag("app_search").assertDoesNotExist()
        assertEquals(top, row.fetchSemanticsNode().boundsInRoot.top, 1f)
    }

    @Test fun drawerBackCancelKeepsDrawerAndCommitReturnsToHome() {
        showLauncher(drawer = true)
        compose.onNodeWithTag("home_clock").assertDoesNotExist()
        beginGesture(0.5f)
        cancelGesture()
        compose.onNodeWithTag("home_clock").assertDoesNotExist()
        completeGesture()
        compose.onNodeWithTag("home_clock").assertIsDisplayed()
    }

    @Test fun backAnimatesAppAndFolderPopupsBeforeReleasingTheDrawer() {
        val app = LauncherApp(ComponentName("test.calendar", "Calendar"), "Calendar", null)
        val folder = LauncherFolder("tools", "Tools", listOf(app.key), FolderPlacement.AppList)
        showLauncher(drawer = true, state = LauncherUiState(apps = listOf(app), folders = listOf(folder), isLoadingApps = false))

        fun checkClose(tag: String) {
            val panel = compose.onNodeWithTag(tag)
            fun progress() = panel.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
            assertEquals(1f, progress(), 0.001f)
            compose.mainClock.autoAdvance = false
            compose.runOnUiThread { dispatcher.onBackPressed() }
            compose.mainClock.advanceTimeBy(80)
            val closing = progress()
            assertTrue("Back must leave $tag visible while it shrinks", closing > 0f && closing < 1f)
            compose.runOnUiThread { dispatcher.onBackPressed() }
            compose.mainClock.autoAdvance = true
            panel.assertDoesNotExist()
            compose.onNodeWithTag("app_drawer").assertIsDisplayed()
        }

        compose.onNodeWithTag("app:${app.key}").performTouchInput { swipeRight() }
        checkClose("shortcut_popup")
        compose.onNodeWithTag("app_drawer").performScrollToNode(hasTestTag("folder:${folder.id}"))
        compose.onNodeWithTag("folder:${folder.id}").performClick()
        checkClose("folder_popup")
    }

    @OptIn(ExperimentalLayoutApi::class)
    private fun showLauncher(drawer: Boolean, state: LauncherUiState = LauncherUiState(
        apps = listOf(LauncherApp(ComponentName("test.calendar", "Calendar"), "Calendar", null)),
    )) {
        compose.setContent {
            val owner = requireNotNull(LocalOnBackPressedDispatcherOwner.current)
            val controller = LocalSoftwareKeyboardController.current
            val density = LocalDensity.current
            val ime = WindowInsets.ime
            val target = WindowInsets.imeAnimationTarget
            SideEffect {
                dispatcher = owner.onBackPressedDispatcher
                keyboard = controller
                imeBottom = { ime.getBottom(density) }
                imeTarget = { target.getBottom(density) }
            }
            GraceLauncherTheme(dynamicColor = false) {
                LauncherScreen(
                    state,
                    onDateClick = {}, onClockClick = {}, onLaunchApp = {}, onToggleFavorite = {},
                    initialDrawerOpen = drawer,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun event(progress: Float) = BackEventCompat(0f, 300f, progress, BackEventCompat.EDGE_LEFT)

    private fun beginGesture(progress: Float) {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { dispatcher.dispatchOnBackStarted(event(0f)) }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnUiThread { dispatcher.dispatchOnBackProgressed(event(progress)) }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(32)
    }

    private fun cancelGesture() {
        compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    private fun completeGesture() {
        beginGesture(0.8f)
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    private fun screenshot(name: String) {
        val directory = requireNotNull(context.getExternalFilesDir("ui-verification"))
        directory.mkdirs()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(directory, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
