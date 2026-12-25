package com.galaxyrio.gracelauncher

import android.content.ComponentName
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.pressBack
import com.galaxyrio.gracelauncher.data.*
import com.galaxyrio.gracelauncher.ui.HeightTarget
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherScreen
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ScreenHeightNavigationTest {
    @get:Rule val compose = createComposeRule()
    private val requests = Channel<HeightTarget>(Channel.CONFLATED)
    private val app = LauncherApp(ComponentName("test.alpha", "Main"), "Alpha", null)
    private var state by mutableStateOf(LauncherUiState(
        apps = listOf(app), isLoadingApps = false,
        popups = mapOf(WidgetScreenKey to listOf(PopupItem(app.key))),
        settings = LauncherSettings(graceButton = GraceButtonSettings(tap = GraceButtonTarget(GraceButtonAction.Settings))),
    ))

    private fun show(compact: Boolean = true) {
        val edits = requests.receiveAsFlow()
        val actions = LauncherActions(updateSettings = { state = state.copy(settings = it(state.settings)) })
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false) {
                Box(if (compact) Modifier.widthIn(max = 412.dp) else Modifier) {
                    LauncherScreen(state, heightEditRequests = edits, actions = actions, onDateClick = {},
                        onClockClick = {}, onLaunchApp = { fail("Tap escaped the height editor") }, onToggleFavorite = {})
                }
            }
        }
    }

    private fun clickSetting(tag: String) {
        compose.onNodeWithTag("settings_list").performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).performClick()
    }

    @Test fun appListEditorOnlyOffersHeightWhenUnlinkedAndBackKeepsTheDrawer() {
        show()
        compose.onNodeWithTag("launcher_fab").performClick()
        clickSetting("settings_category_applistsettings")
        clickSetting("app_list_edit")
        val align = compose.onNodeWithTag("app_list_align_with_home")
        val adjust = compose.onNodeWithTag("app_list_adjust_height")
        adjust.assertIsDisplayed()
        align.assertIsOff().performClick()
        adjust.assertDoesNotExist()
        align.assertIsOn().performClick()
        adjust.assertIsDisplayed().performClick()
        compose.onNodeWithTag("app_list_editor_screen").assertDoesNotExist()
        compose.onNodeWithTag("app_list_position_handle").assertIsDisplayed()
        compose.onNodeWithTag("alphabet_rail").assertDoesNotExist()
        pressBack()
        compose.onNodeWithTag("app_list_position_handle").assertDoesNotExist()
        compose.onNodeWithTag("app_drawer").assertIsDisplayed()
    }

    @Test fun widgetEditorOpensTheGridAndFinishesInPlaceWithoutSwipeNavigation() {
        state = state.copy(settings = state.settings.copy(widgetScreen = WidgetScreenSettings(swipeToOpen = false)))
        show()
        compose.onNodeWithTag("launcher_fab").performClick()
        clickSetting("settings_category_widgetscreen")
        clickSetting("widget_screen_disable_scrolling")
        compose.onNodeWithTag("widget_screen_disable_scrolling").assertIsOn()
        compose.runOnIdle {
            assertTrue(state.settings.widgetScreen.disableScrolling)
            assertFalse(state.settings.widgetScreen.swipeToOpen)
            assertFalse(state.settings.widgetScreen.editingLocked)
            assertFalse(state.settings.homeLayout.disableScrolling)
        }
        clickSetting("widget_screen_edit")
        compose.onNodeWithTag("widget_screen_adjust_height").assertIsDisplayed().performClick()
        compose.onNodeWithTag("widget_screen_editor_screen").assertDoesNotExist()
        compose.onNodeWithTag("widget_screen_position_handle").assertIsDisplayed()
        compose.onNodeWithTag("launcher_fab").performClick()
        compose.onNodeWithTag("widget_screen_position_handle").assertDoesNotExist()
        compose.onNodeWithTag("widget_screen_grid").assertIsDisplayed()
        compose.onNodeWithTag("home_pages").performTouchInput { swipeRight() }
        compose.onNodeWithTag("home_content").assertIsDisplayed()
    }

    @Test fun standaloneHeightRequestsWorkWithPinnedScreensAndHiddenButton() {
        state = state.copy(settings = state.settings.copy(
            graceButton = GraceButtonSettings(enabled = false),
            listAppearance = ListAppearance(dualColumnHome = false, rightScreen = RightScreen.AppList)))
        requests.trySend(HeightTarget.AppList)
        show(compact = false)
        compose.onNodeWithTag("app_list_position_handle").assertIsDisplayed()
        compose.onNodeWithTag("launcher_fab").performClick()
        compose.onNodeWithTag("app_list_position_handle").assertDoesNotExist()
        compose.onNodeWithTag("launcher_fab").assertDoesNotExist()
        compose.runOnIdle {
            state = state.copy(settings = state.settings.copy(
                listAppearance = state.settings.listAppearance.copy(rightScreen = RightScreen.Widget)))
            requests.trySend(HeightTarget.WidgetScreen)
        }
        compose.onNodeWithTag("widget_screen_position_handle").assertIsDisplayed()
        compose.onNodeWithTag("launcher_fab").performClick()
        compose.onNodeWithTag("widget_screen_position_handle").assertDoesNotExist()
        compose.onNodeWithTag("widget_screen_grid").assertIsDisplayed()
    }
}
