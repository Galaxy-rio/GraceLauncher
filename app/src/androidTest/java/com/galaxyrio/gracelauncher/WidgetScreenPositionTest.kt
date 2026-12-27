package com.galaxyrio.gracelauncher

import android.content.ComponentName
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.*
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.home.WidgetGridState
import com.galaxyrio.gracelauncher.ui.home.WidgetScreen
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WidgetScreenPositionTest {
    @get:Rule val compose = createComposeRule()
    private val app = LauncherApp(ComponentName("test.widget", "Main"), "Widget app", null)
    private var adjusting by mutableStateOf(false)
    private var state by mutableStateOf(LauncherUiState())
    private val writes = mutableListOf<Float>()
    private var launches = 0

    private fun show(offset: Float) {
        state = LauncherUiState(apps = listOf(app), isLoadingApps = false,
            settings = LauncherSettings(widgetScreen = WidgetScreenSettings(topOffsetDp = offset)),
            popups = mapOf(WidgetScreenKey to listOf(PopupItem(app.key, grid = WidgetGridPlacement(0, 0)))))
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false) {
                WidgetScreen(state, LauncherActions(updateSettings = { update ->
                    state = state.copy(settings = update(state.settings))
                    writes += state.settings.widgetScreen.topOffsetDp
                }), 24.dp, 16.dp, editing = false, enabled = true,
                    onEditingChange = { assertFalse(it) }, onEdit = { fail("Unexpected grid edit") },
                    onLaunchApp = { launches++ }, onAppDetails = {}, onOpenFolder = { _, _ -> },
                    editingLayout = adjusting)
            }
        }
    }

    private fun item() = compose.onNodeWithTag("widget_screen_item:${app.key}")
    private fun itemTop() = item().fetchSemanticsNode().positionInRoot.y

    @Test fun positionRoundTripsAndExistingSettingsKeepTheirOriginalGrid() {
        val original = WidgetScreenSettings(enabled = false, swipeToOpen = false, columns = 6, editingLocked = true)
        assertEquals(original, WidgetScreenSettings.decode(
            """{"enabled":false,"swipeToOpen":false,"columns":6,"editingLocked":true}"""))
        val adjusted = original.copy(topOffsetDp = 123.5f, disableScrolling = true, alignWithHome = true)
        assertEquals(adjusted, WidgetScreenSettings.decode(adjusted.encode()))
        assertEquals(original, WidgetScreenSettings.decode(original.copy(topOffsetDp = Float.NaN).encode()))
        assertEquals(0f, WidgetScreenSettings.decode("""{"topOffsetDp":-10}""").topOffsetDp, 0f)
        assertEquals(1200f, WidgetScreenSettings.decode("""{"topOffsetDp":8000}""").topOffsetDp, 0f)
    }

    @Test fun scrollLockRestoresTheSavedHeightAndKeepsTapsWorking() {
        show(96f)
        val grid = compose.onNodeWithTag("widget_screen_grid")
        val start = itemTop()
        fun lock(disabled: Boolean) = compose.runOnIdle {
            state = state.copy(settings = state.settings.copy(
                widgetScreen = state.settings.widgetScreen.copy(disableScrolling = disabled)))
        }
        grid.performTouchInput { swipeUp() }
        assertTrue(itemTop() < start)
        lock(true)
        assertEquals(start, itemTop(), 1f)
        grid.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.ScrollBy))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performTouchInput { swipeUp() }
        assertEquals(start, itemTop(), 1f)
        item().performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, launches) }
        lock(false)
        grid.performTouchInput { swipeUp() }
        assertTrue(itemTop() < start)
    }

    @Test fun shortGridScrollsThroughAddedSpaceAndAdjustmentRestoresItsSavedPosition() {
        show(96f)
        val grid = compose.onNodeWithTag("widget_screen_grid")
        val start = itemTop()
        val atTop = start - with(compose.density) { 96.dp.toPx() }
        grid.performTouchInput { swipeUp() }
        assertEquals(atTop, itemTop(), 1f)
        item().performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, launches); adjusting = true }
        compose.onNodeWithTag("widget_screen_position_handle").assertIsDisplayed()
        assertEquals(start, itemTop(), 1f)
        grid.performTouchInput { swipeUp() }
        item().performTouchInput { click() }
        assertEquals(start, itemTop(), 1f)
        compose.runOnIdle { assertEquals(1, launches); assertTrue(writes.isEmpty()) }
        compose.onNodeWithTag("widget_screen_position_handle_reset").performClick()
        assertEquals(atTop, itemTop(), 1f)
        compose.runOnIdle { assertEquals(listOf(0f), writes); adjusting = false }
        grid.performTouchInput { swipeUp() }
        assertEquals(atTop, itemTop(), 1f)
    }

    @Test fun handleMovesTheGridDuringDragAndSavesOnlyAtRelease() {
        adjusting = true
        show(0f)
        val label = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.homepage_adjust_height)
        val handle = compose.onNodeWithContentDescription(label)
        val initialTop = itemTop()
        val distance = with(compose.density) { 80.dp.toPx() }
        handle.performTouchInput { down(center); moveBy(Offset(0f, distance), 100) }
        val delta = itemTop() - initialTop
        assertTrue(delta > 0f)
        compose.runOnIdle { assertTrue(writes.isEmpty()) }
        handle.performTouchInput { up() }
        compose.runOnIdle {
            assertEquals(delta, with(compose.density) { writes.single().dp.toPx() }, 1f)
            adjusting = false
        }
        assertEquals(initialTop + delta, itemTop(), 1f)
        item().performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, launches) }
    }

    @Test fun hitTestingAndDragAutoScrollUseTheScrolledOriginAndFixedViewportEdges() {
        val grid = WidgetGridState({ _, _ -> }, {})
        val cells = List(6) { WidgetGridCell("item$it", 0, it, WidgetGridSize()) }
        grid.configure(4, 100f, 100f, Offset(16f, 220f), 500f, 20f, emptySet(), scrollableTop = 200f)
        grid.synchronize(cells)
        assertEquals(370f, grid.maxScroll, 0.01f)
        grid.scrolling.dispatchRawDelta(-160f)
        val pointer = Offset(66f, 100f)
        assertEquals(cells.first(), grid.cellAt(pointer))
        grid.startDrag(cells.first().key, pointer)
        grid.autoScroll(edge = 40f, maxStep = 10f)
        assertEquals(160f, grid.scroll, 0.01f)
        grid.drag(Offset(0f, -80f))
        grid.autoScroll(edge = 40f, maxStep = 10f)
        assertEquals(150f, grid.scroll, 0.01f)
        grid.finishDrag(cancelled = true)
        grid.scrolling.dispatchRawDelta(-1000f)
        assertEquals(370f, grid.scroll, 0.01f)
        assertEquals(cells.last(), grid.cellAt(Offset(66f, 400f)))
    }
}
