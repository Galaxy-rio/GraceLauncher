package com.galaxyrio.gracelauncher

import android.content.ComponentName
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.AppListLayout
import com.galaxyrio.gracelauncher.data.LauncherApp
import com.galaxyrio.gracelauncher.data.ListAppearance
import com.galaxyrio.gracelauncher.ui.components.LocalListAppearance
import com.galaxyrio.gracelauncher.ui.drawer.AppDrawerScreen
import com.galaxyrio.gracelauncher.ui.drawer.AppListModel
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppListPositionTest {
    @get:Rule val compose = createComposeRule()
    private val layout = mutableStateOf(AppListLayout())
    private val editing = mutableStateOf(true)
    private val state = LazyListState()
    private val handle = "app_list_position_handle"

    @Test fun offsetsRoundTripWithoutChangingOldLayouts() {
        val old = ListAppearance.decode("""{"appList":{"alignWithHome":true}}""").appList
        assertEquals(AppListLayout(alignWithHome = true), old)
        val custom = old.copy(topOffsetDp = -38.5f)
        assertEquals(custom, ListAppearance.decode(ListAppearance(appList = custom).encode()).appList)
        assertEquals(0f, custom.copy(topOffsetDp = Float.NaN).normalized().topOffsetDp, 0f)
        assertEquals(1200f, custom.copy(topOffsetDp = 9000f).normalized().topOffsetDp, 0f)
    }

    @Test fun dualColumnHandleMovesTheLetterAnchorAndResetsIt() {
        val apps = ('A'..'Z').flatMap { letter ->
            (1..4).map { LauncherApp(ComponentName("test.${letter.lowercaseChar()}$it", "Main"), "$letter app $it", null) }
        }
        val model = AppListModel(apps)
        show(model, dualColumn = true)
        val initial = bounds("section:A")
        assertEquals(initial.bottom, bounds(handle).center.y, 1f)
        compose.onNodeWithTag("${handle}_reset").assertDoesNotExist()
        val label = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.homepage_adjust_height)
        val control = compose.onNodeWithContentDescription(label)
        val drag = with(compose.density) { 48.dp.toPx() }
        control.performTouchInput { down(center); moveBy(Offset(0f, -drag), 100) }
        val moved = bounds("section:A")
        assertTrue(moved.top < initial.top)
        assertEquals(moved.bottom, bounds(handle).center.y, 1f)
        compose.runOnIdle { assertEquals(0f, layout.value.topOffsetDp, 0f) }
        control.performTouchInput { up() }
        compose.runOnIdle {
            assertEquals(moved.top - initial.top, with(compose.density) { layout.value.topOffsetDp.dp.toPx() }, 1f)
            editing.value = false
        }
        assertEquals(moved.top, bounds("section:A").top, 1f)
        val drawer = compose.onNodeWithTag("app_drawer")
        drawer.performTouchInput { swipeUp() }
        compose.runOnIdle { assertTrue(state.canScrollBackward) }
        drawer.performScrollToIndex(model.indexOfSection("D", dualColumn = true))
        assertEquals(moved.top, bounds("section:D").top, 1f)
        drawer.performScrollToIndex(0)
        compose.runOnIdle {
            editing.value = true
            layout.value = layout.value.copy(alignWithHome = true)
        }
        compose.onNodeWithTag(handle).assertDoesNotExist()
        assertEquals(initial.top, bounds("section:A").top, 1f)
        compose.runOnIdle { layout.value = layout.value.copy(alignWithHome = false) }
        assertEquals(moved.top, bounds("section:A").top, 1f)
        compose.onNodeWithTag("${handle}_reset").performClick()
        assertEquals(initial.top, bounds("section:A").top, 1f)
        compose.runOnIdle { assertEquals(0f, layout.value.topOffsetDp, 0f) }
    }

    @Test fun newlyLoadedAppsKeepTheFirstLetterAtTheHandle() {
        val last = LauncherApp(ComponentName("test.zen", "Main"), "Zen", null)
        val model = show(AppListModel(listOf(last)))
        val start = bounds("section:Z").top
        compose.runOnIdle {
            val apps = List(32) { LauncherApp(ComponentName("test.alpha$it", "Main"), "Alpha $it", null) }
            model.value = AppListModel(apps + last)
        }
        assertEquals(start, bounds("section:A").top, 1f)
        assertEquals(bounds("section:A").bottom, bounds(handle).center.y, 1f)
        compose.runOnIdle { assertEquals(0, state.firstVisibleItemIndex) }
    }

    @Test fun emptyListKeepsAnAccessibleResetHandle() {
        layout.value = AppListLayout(topOffsetDp = 1200f)
        show(AppListModel(emptyList()))
        compose.onNodeWithTag(handle).assertIsDisplayed()
        compose.onNodeWithTag("${handle}_reset").performClick()
        compose.onNodeWithTag("${handle}_reset").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0f, layout.value.topOffsetDp, 0f) }
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun show(initialModel: AppListModel, dualColumn: Boolean = false): MutableState<AppListModel> {
        val model = mutableStateOf(initialModel)
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalListAppearance provides ListAppearance(appList = layout.value)) {
                    AppDrawerScreen(model.value, state, selectedLetter = null, topSpace = 108.dp,
                        onLaunchApp = {}, onAppDetails = {}, onAppShortcuts = { _, _ -> },
                        wideLayout = dualColumn, dualColumn = dualColumn, editingLayout = editing.value,
                        onTopOffsetChange = { layout.value = layout.value.copy(topOffsetDp = it) })
                }
            }
        }
        return model
    }
}
