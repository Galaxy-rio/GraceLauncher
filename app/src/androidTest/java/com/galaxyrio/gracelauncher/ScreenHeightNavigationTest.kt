package com.galaxyrio.gracelauncher

import android.content.ComponentName
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.*
import com.galaxyrio.gracelauncher.ui.HeightTarget
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherScreen
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class ScreenHeightNavigationTest {
    @get:Rule val compose = createComposeRule()
    private val requests = Channel<HeightTarget>(Channel.CONFLATED)
    private val homeRequests = Channel<Unit>(Channel.CONFLATED)
    private val feedCard = SemanticsMatcher("feed article") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("feed_card:") == true
    }
    private val app = LauncherApp(ComponentName("test.alpha", "Main"), "Alpha", null)
    private var state by mutableStateOf(LauncherUiState(
        apps = listOf(app), isLoadingApps = false,
        popups = mapOf(WidgetScreenKey to listOf(PopupItem(app.key))),
        settings = LauncherSettings(graceButton = GraceButtonSettings(tap = GraceButtonTarget(GraceButtonAction.Settings))),
    ))

    private fun show(compact: Boolean = true, direction: LayoutDirection = LayoutDirection.Ltr, owner: LifecycleOwner? = null) {
        val edits = requests.receiveAsFlow()
        val homes = homeRequests.receiveAsFlow()
        val actions = LauncherActions(updateSettings = { state = state.copy(settings = it(state.settings)) })
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalLayoutDirection provides direction, LocalLifecycleOwner provides (owner ?: LocalLifecycleOwner.current)) {
                    Box(if (compact) Modifier.widthIn(max = 412.dp) else Modifier) {
                        LauncherScreen(state, heightEditRequests = edits, returnHomeRequests = homes, actions = actions, onDateClick = {},
                            onClockClick = {}, onLaunchApp = { fail("Tap escaped the height editor") }, onToggleFavorite = {})
                    }
                }
            }
        }
    }

    private fun clickSetting(tag: String) {
        compose.onNodeWithTag("settings_list").performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).performClick()
    }

    private fun swipePage(right: Boolean) {
        compose.onNodeWithTag("home_pages").performTouchInput {
            val start = Offset(width * .2f, height * .09f)
            val end = Offset(width * .8f, height * .09f)
            if (right) swipe(start, end, 300) else swipe(end, start, 300)
        }
    }

    private class DesktopOwner : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
    }

    private fun showFeed(): DesktopOwner {
        val owner = compose.runOnUiThread { DesktopOwner() }
        state = state.copy(settings = state.settings.copy(feedScreen = FeedScreenSettings(enabled = true)))
        show(owner = owner)
        swipePage(right = true)
        compose.onNodeWithTag("feed_screen").assertIsDisplayed()
        return owner
    }

    private fun DesktopOwner.returnFromApp(home: Boolean) {
        compose.runOnIdle { lifecycle.currentState = Lifecycle.State.CREATED }
        compose.runOnIdle {
            if (home) homeRequests.trySend(Unit)
            lifecycle.currentState = Lifecycle.State.RESUMED
        }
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
        val align = compose.onNodeWithTag("widget_screen_align_with_home")
        val adjust = compose.onNodeWithTag("widget_screen_adjust_height")
        align.assertIsOff().performClick()
        adjust.assertDoesNotExist()
        align.assertIsOn().performClick()
        adjust.assertIsDisplayed().performClick()
        compose.onNodeWithTag("widget_screen_editor_screen").assertDoesNotExist()
        compose.onNodeWithTag("widget_screen_position_handle").assertIsDisplayed()
        compose.onNodeWithTag("launcher_fab").performClick()
        compose.onNodeWithTag("widget_screen_position_handle").assertDoesNotExist()
        compose.onNodeWithTag("widget_screen_grid").assertIsDisplayed()
        compose.onNodeWithTag("home_pages").performTouchInput { swipeRight() }
        compose.onNodeWithTag("home_content").assertIsDisplayed()
    }

    @Test fun widgetAlignmentTracksHomeAndRetainsTheIndependentOffset() {
        state = state.copy(settings = state.settings.copy(
            homeLayout = HomeLayout(topOffsetDp = 30f, baselineEnabled = false),
            widgetScreen = WidgetScreenSettings(alignWithHome = true, topOffsetDp = 12f),
        ))
        show()
        val clock = compose.onNodeWithTag("home_item:${GraceWidget.ClockCalendar.key}", useUnmergedTree = true)
        val homeTop = clock.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        swipePage(right = false)
        val cell = compose.onNodeWithTag("widget_screen_item:${app.key}")
        assertEquals(homeTop, cell.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top, 2f)
        compose.runOnIdle {
            state = state.copy(settings = state.settings.copy(homeLayout = HomeLayout(baselineEnabled = false)))
        }
        assertEquals(homeTop - with(compose.density) { 30.dp.toPx() }, cell.fetchSemanticsNode().boundsInRoot.top, 2f)
        compose.runOnIdle { assertEquals(12f, state.settings.widgetScreen.topOffsetDp, 0f) }
    }

    @Test fun feedHeightEditorCanBeOpenedAndResetWithoutSwipeNavigation() {
        state = state.copy(settings = state.settings.copy(feedScreen = FeedScreenSettings(
            enabled = true, swipeToOpen = false, topOffsetDp = 48f)))
        show()
        compose.onNodeWithTag("launcher_fab").performClick()
        clickSetting("settings_category_feedscreen")
        clickSetting("feed_screen_edit")
        val align = compose.onNodeWithTag("feed_align")
        val adjust = compose.onNodeWithTag("feed_screen_adjust_height")
        align.assertIsOff().performClick()
        adjust.assertDoesNotExist()
        align.assertIsOn().performClick()
        adjust.assertIsDisplayed().performClick()
        compose.onNodeWithTag("feed_screen_position_handle").assertIsDisplayed()
        val preview = compose.onNodeWithTag("feed_card:0")
        val adjusted = preview.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        compose.onNodeWithTag("feed_screen_position_handle_reset").performClick()
        assertEquals(adjusted - with(compose.density) { 48.dp.toPx() }, preview.fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.runOnIdle { assertEquals(0f, state.settings.feedScreen.topOffsetDp, 0f) }
        compose.onNodeWithTag("launcher_fab").performClick()
        compose.onNodeWithTag("feed_screen_position_handle").assertDoesNotExist()
        compose.onNodeWithTag("feed_screen").assertIsDisplayed()
        swipePage(right = false)
        compose.onNodeWithTag("home_content").assertIsDisplayed()
        swipePage(right = true)
        compose.onNodeWithTag("home_content").assertIsDisplayed()
    }

    @Test fun compactPagesStillMoveOneFullViewportApart() {
        show()
        val pages = compose.onNodeWithTag("home_pages")
        pages.performTouchInput {
            down(Offset(width * .8f, height * .09f))
            moveTo(Offset(width * .5f, height * .09f), delayMillis = 180)
        }
        val home = compose.onNodeWithTag("home_content").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val widgets = compose.onNodeWithTag("widget_screen").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        pages.performTouchInput { up() }
        assertEquals(home.right, widgets.left, 1f)
    }

    @Test fun enablingFeedKeepsHomeInPlaceAndSeparatesBothPageDirections() {
        show()
        compose.onNodeWithTag("feed_screen").assertDoesNotExist()
        compose.runOnIdle {
            state = state.copy(settings = state.settings.copy(feedScreen = FeedScreenSettings(enabled = true)))
        }
        compose.onNodeWithTag("home_content").assertIsDisplayed()
        swipePage(right = true)
        compose.onNodeWithTag("feed_screen").assertIsDisplayed()
        pressBack()
        compose.onNodeWithTag("home_content").assertIsDisplayed()
        swipePage(right = false)
        compose.onNodeWithTag("widget_screen").assertIsDisplayed()
        compose.runOnIdle {
            state = state.copy(settings = state.settings.copy(feedScreen = FeedScreenSettings()))
        }
        compose.onNodeWithTag("widget_screen").assertIsDisplayed()
        pressBack()
        compose.onNodeWithTag("home_content").assertIsDisplayed()
    }

    @Test fun reducedGestureAreaLetsFavoriteRowWhitespacePageBothWays() {
        // Make both directions open a popup so an unavailable shortcut cannot
        // accidentally let the pager take over and give a false positive.
        val gestures = ShortcutsFoldersSettings(
            swipeLeft = PopupGestureActions(selected = setOf(PopupGestureAction.OpenPopup)))
        state = state.copy(favoriteKeys = setOf(app.key), favoriteOrder = listOf(app.key),
            settings = state.settings.copy(clockEnabled = false, calendarAgenda = false, mediaPlayer = false,
                feedScreen = FeedScreenSettings(enabled = true), shortcutsFolders = gestures))
        show()
        val row = compose.onNodeWithTag("app:${app.key}")
        val popup = compose.onNodeWithTag("shortcut_popup")
        fun swipeFromWhitespace() {
            row.assertIsDisplayed().performTouchInput {
                swipeWithVelocity(Offset(width * .62f, centerY), Offset(width * .92f, centerY),
                    endVelocity = width * 3f, durationMillis = 100)
            }
        }
        swipeFromWhitespace()
        popup.assertIsDisplayed().performSemanticsAction(SemanticsActions.Dismiss)
        compose.runOnIdle {
            state = state.copy(settings = state.settings.copy(shortcutsFolders = gestures.copy(reduceGestureArea = true)))
        }
        row.performTouchInput { swipe(Offset(28.dp.toPx(), centerY), center, 250) }
        popup.assertIsDisplayed().performSemanticsAction(SemanticsActions.Dismiss)

        swipeFromWhitespace()
        popup.assertDoesNotExist()
        compose.onNodeWithTag("feed_screen").assertIsDisplayed()
        pressBack()
        row.assertIsDisplayed().performTouchInput { swipeLeft() }
        popup.assertDoesNotExist()
        compose.onNodeWithTag("widget_screen").assertIsDisplayed()
    }

    @Test fun swipingOutsideTheReducedAreaDoesNotLaunchTheAppWhenPagingIsDisabled() {
        state = state.copy(favoriteKeys = setOf(app.key), favoriteOrder = listOf(app.key),
            settings = state.settings.copy(clockEnabled = false, calendarAgenda = false, mediaPlayer = false,
                feedScreen = FeedScreenSettings(enabled = false), widgetScreen = WidgetScreenSettings(enabled = false),
                shortcutsFolders = ShortcutsFoldersSettings(reduceGestureArea = true)))
        show()
        compose.onNodeWithTag("app:${app.key}").performTouchInput {
            swipe(center, Offset(width * .9f, centerY), 180)
        }
        compose.onNodeWithTag("shortcut_popup").assertDoesNotExist()
        compose.onNodeWithTag("home_content").assertIsDisplayed()
    }

    @Test fun backFromAnAppKeepsFeedWhileHomeAlwaysReturnsToTheDesktop() {
        val owner = showFeed()
        owner.returnFromApp(home = false)
        compose.onNodeWithTag("feed_screen").assertIsDisplayed()
        compose.runOnIdle { state = state.copy(settings = state.settings.copy(rememberScreenPosition = true)) }
        owner.returnFromApp(home = true)
        compose.onNodeWithTag("home_content").assertIsDisplayed()
        swipePage(right = true)
        compose.runOnIdle { homeRequests.trySend(Unit) }
        compose.onNodeWithTag("home_content").assertIsDisplayed()
    }

    @Test fun backFromAnArticleLinkPreservesTheReaderAndHomeDismissesIt() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("seedFeed") == "true")
        val owner = showFeed()
        val cards = compose.onAllNodes(feedCard)
        compose.waitUntil(10_000) { cards.fetchSemanticsNodes().isNotEmpty() }
        cards[0].performClick()
        val reader = compose.onNodeWithTag("feed_reader")
        reader.assertIsDisplayed()
        owner.returnFromApp(home = false)
        reader.assertIsDisplayed()
        owner.returnFromApp(home = true)
        reader.assertDoesNotExist()
        compose.onNodeWithTag("home_content").assertIsDisplayed()
        swipePage(right = true)
        reader.assertDoesNotExist()
        cards[0].assertIsDisplayed()
    }

    @Test fun visitingWidgetsKeepsTheLoadedFeedBeforeItBecomesActiveAgain() {
        showFeed()
        val content = compose.onAllNodes(feedCard or hasTestTag("feed_empty"))
        compose.waitUntil(10_000) { content.fetchSemanticsNodes().isNotEmpty() }
        swipePage(right = false)
        swipePage(right = false)
        compose.onNodeWithTag("widget_screen").assertIsDisplayed()
        swipePage(right = true)
        compose.onNodeWithTag("home_content").assertIsDisplayed()
        // The offscreen Feed is idle. A fresh composition would still be blank.
        content[0].assertExists().assertIsNotDisplayed()
        swipePage(right = true)
        content[0].assertIsDisplayed()
    }

    @Test fun disabledFeedHeightPreviewReturnsHomeAndDoesNotEnableFeed() {
        requests.trySend(HeightTarget.FeedScreen)
        show()
        compose.onNodeWithTag("feed_screen_position_handle").assertIsDisplayed()
        pressBack()
        compose.onNodeWithTag("feed_screen").assertDoesNotExist()
        compose.onNodeWithTag("home_content").assertIsDisplayed()
        compose.runOnIdle { assertFalse(state.settings.feedScreen.enabled) }
        swipePage(right = true)
        compose.onNodeWithTag("home_content").assertIsDisplayed()
        swipePage(right = false)
        compose.onNodeWithTag("widget_screen").assertIsDisplayed()
    }

    @Test fun rtlStillPlacesFeedOnThePhysicalLeftAndRespectsWidgetSwipeLock() {
        state = state.copy(settings = state.settings.copy(feedScreen = FeedScreenSettings(enabled = true),
            widgetScreen = WidgetScreenSettings(swipeToOpen = false)))
        show(direction = LayoutDirection.Rtl)
        swipePage(right = false)
        compose.onNodeWithTag("home_content").assertIsDisplayed()
        swipePage(right = true)
        compose.onNodeWithTag("feed_screen").assertIsDisplayed()
        swipePage(right = false)
        compose.onNodeWithTag("home_content").assertIsDisplayed()
    }

    @Test fun gestureAndGraceButtonCanOpenFeedWhileItsSwipeIsOff() {
        val feed = GraceButtonTarget(GraceButtonAction.FeedScreen)
        state = state.copy(settings = state.settings.copy(
            feedScreen = FeedScreenSettings(enabled = true, swipeToOpen = false),
            graceButton = GraceButtonSettings(tap = feed),
            homeGestures = GraceButtonSettings.homeDefaults().withTarget(GraceButtonGesture.DoubleTap, feed),
        ))
        show()
        swipePage(right = true)
        compose.onNodeWithTag("home_content").assertIsDisplayed()
        swipePage(right = false)
        compose.onNodeWithTag("widget_screen").assertIsDisplayed()
        pressBack()
        compose.onNodeWithTag("launcher_fab").performClick()
        compose.onNodeWithTag("feed_screen").assertIsDisplayed()
        pressBack()
        compose.onNodeWithTag("home_content").performTouchInput { doubleClick(Offset(centerX, height * .08f)) }
        compose.onNodeWithTag("feed_screen").assertIsDisplayed()
        pressBack()
        swipePage(right = true)
        compose.onNodeWithTag("home_content").assertIsDisplayed()
    }

    @Test fun gestureOnlyFeedCanSwipeBackEvenWithoutAWidgetPage() {
        state = state.copy(settings = state.settings.copy(
            feedScreen = FeedScreenSettings(enabled = true, swipeToOpen = false),
            widgetScreen = WidgetScreenSettings(enabled = false),
            graceButton = GraceButtonSettings(tap = GraceButtonTarget(GraceButtonAction.FeedScreen)),
        ))
        show()
        compose.onNodeWithTag("launcher_fab").performClick()
        compose.onNodeWithTag("feed_screen").assertIsDisplayed()
        swipePage(right = false)
        compose.onNodeWithTag("home_content").assertIsDisplayed()
        compose.onNodeWithTag("feed_screen").assertDoesNotExist()
        swipePage(right = true)
        compose.onNodeWithTag("home_content").assertIsDisplayed()
    }

    @Test fun selectingFeedFromBothGesturePickersDoesNotEnableItImplicitly() {
        show()
        compose.onNodeWithTag("launcher_fab").performClick()
        fun selectFeed(category: String, gesture: String) {
            clickSetting("settings_category_$category")
            clickSetting("grace_gesture:$gesture")
            clickSetting("grace_action:FeedScreen")
            compose.onNodeWithTag("grace_action:FeedScreen").assertIsSelected()
            repeat(2) { compose.onNodeWithTag("settings_back").performClick() }
        }
        selectFeed("gestures", "SwipeDown")
        selectFeed("gracebutton", "Tap")
        compose.runOnIdle {
            val settings = state.settings
            val feed = GraceButtonTarget(GraceButtonAction.FeedScreen)
            assertFalse(settings.feedScreen.enabled)
            assertEquals(feed, GraceButtonSettings.decode(settings.homeGestures.encode()).swipeDown)
            assertEquals(feed, GraceButtonSettings.decode(settings.graceButton.encode()).tap)
        }
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("launcher_fab").performClick()
        compose.onNodeWithTag("feed_screen_settings").assertIsDisplayed()
        compose.onNodeWithTag("feed_screen_enabled").assertIsOff()
    }

    @Test fun standaloneHeightRequestsWorkWithPinnedScreensAndHiddenButton() {
        state = state.copy(settings = state.settings.copy(
            graceButton = GraceButtonSettings(enabled = false),
            feedScreen = FeedScreenSettings(enabled = true),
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
        compose.runOnIdle { requests.trySend(HeightTarget.FeedScreen) }
        compose.onNodeWithTag("feed_screen_position_handle").assertIsDisplayed()
        compose.onNodeWithTag("widget_screen_grid").assertIsNotDisplayed()
        compose.onNodeWithTag("launcher_fab").performClick()
        compose.onNodeWithTag("feed_screen_position_handle").assertDoesNotExist()
        compose.onNodeWithTag("feed_screen").assertIsDisplayed()
        pressBack()
        compose.onNodeWithTag("home_content").assertIsDisplayed()
    }

    @Test fun feedDoesNotDuplicatePinnedWidgetsOrDisplaceThePinnedAppList() {
        assumeTrue(InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration.screenWidthDp >= 600)
        state = state.copy(settings = state.settings.copy(
            feedScreen = FeedScreenSettings(enabled = true),
            homeLayout = HomeLayout(topOffsetDp = 24f, baselineEnabled = false),
            widgetScreen = WidgetScreenSettings(alignWithHome = true),
            listAppearance = ListAppearance(dualColumnHome = false, rightScreen = RightScreen.Widget),
        ))
        show(compact = false)
        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(bounds("home_item:${GraceWidget.ClockCalendar.key}").top,
            bounds("widget_screen_item:${app.key}").top, 2f)
        swipePage(right = true)
        bounds("feed_screen")
        compose.onNodeWithTag("widget_screen").assertIsNotDisplayed()
        swipePage(right = false)
        bounds("widget_screen")
        compose.runOnIdle {
            state = state.copy(settings = state.settings.copy(
                listAppearance = state.settings.listAppearance.copy(rightScreen = RightScreen.AppList)))
        }
        val drawer = bounds("app_drawer")
        // The viewport now starts at the physical edge, underneath the alphabet touch strip.
        compose.onNodeWithTag("home_content").performTouchInput {
            swipe(Offset(52.dp.toPx(), height * .09f), Offset(width * .9f, height * .09f), 300)
        }
        assertEquals(drawer.left, bounds("feed_screen").right, 1f)
        assertEquals(drawer, bounds("app_drawer"))
        compose.onNodeWithTag("feed_screen").performTouchInput { swipeLeft() }
        bounds("home_content")
    }
}
