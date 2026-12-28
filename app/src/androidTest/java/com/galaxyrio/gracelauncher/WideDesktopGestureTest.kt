package com.galaxyrio.gracelauncher

import android.content.ComponentName
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.FeedScreenSettings
import com.galaxyrio.gracelauncher.data.GraceButtonAction
import com.galaxyrio.gracelauncher.data.GraceButtonSettings
import com.galaxyrio.gracelauncher.data.GraceButtonTarget
import com.galaxyrio.gracelauncher.data.HomeLayout
import com.galaxyrio.gracelauncher.data.LauncherApp
import com.galaxyrio.gracelauncher.data.LauncherSettings
import com.galaxyrio.gracelauncher.data.ListAppearance
import com.galaxyrio.gracelauncher.data.RightScreen
import com.galaxyrio.gracelauncher.ui.LauncherScreen
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class WideDesktopGestureTest {
    @get:Rule val compose = createComposeRule()
    private val apps = List(80) { LauncherApp(ComponentName("fixture.wide.app$it", "Main"), "App $it", null) }
    private val pages get() = compose.onNodeWithTag("home_pages")
    // Outside both alphabet touch targets, inside the default 72dp (or larger) margins.
    private val edge get() = with(compose.density) { 52.dp.toPx() }

    private fun showDesktop(pinned: Boolean = false, locked: Boolean = false) {
        val config = InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration
        assumeTrue(config.screenWidthDp >= 600 && config.screenHeightDp >= 360)
        val keys = apps.map { it.key }
        val state = LauncherUiState(
            apps = apps, isLoadingApps = false, favoriteKeys = keys.toSet(), favoriteOrder = keys,
            settings = LauncherSettings(clockEnabled = false, calendarAgenda = false, mediaPlayer = false,
                listAppearance = ListAppearance(dualColumnHome = !pinned, rightScreen = RightScreen.AppList),
                homeLayout = HomeLayout(disableScrolling = locked),
                homeGestures = GraceButtonSettings(
                    swipeUp = GraceButtonTarget(GraceButtonAction.AppList),
                    swipeDown = GraceButtonTarget(GraceButtonAction.FeedScreen)),
                feedScreen = FeedScreenSettings(enabled = true)),
        )
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false) {
                LauncherScreen(state, onDateClick = {}, onClockClick = {}, onLaunchApp = {}, onToggleFavorite = {})
            }
        }
    }

    private fun offset(tag: String = "home_content") = compose.onNodeWithTag(tag).fetchSemanticsNode()
        .config[SemanticsProperties.VerticalScrollAxisRange].value()

    @Test fun bothMarginsScrollTheSameFavorites() {
        showDesktop()
        val initial = offset()
        pages.performTouchInput { swipe(Offset(edge, height * .7f), Offset(edge, height * .4f), 450) }
        val scrolled = offset()
        assertTrue("Left margin should scroll up", scrolled > initial)
        pages.performTouchInput { swipe(Offset(width - edge, height * .4f), Offset(width - edge, height * .6f), 450) }
        assertTrue("Right margin should scroll down", offset() < scrolled)
    }

    @Test fun marginsTriggerConfiguredHomeGesturesEvenWhenScrollingIsLocked() {
        showDesktop(locked = true)
        pages.performTouchInput { swipe(Offset(edge, height * .7f), Offset(edge, height * .3f), 450) }
        compose.onNodeWithTag("app_drawer").assertIsDisplayed()
        val drawerStart = offset("app_drawer")
        compose.onNodeWithTag("app_drawer").performTouchInput {
            swipe(Offset(edge, height * .7f), Offset(edge, height * .4f), 450)
        }
        assertTrue(offset("app_drawer") > drawerStart)
        compose.onNodeWithTag("alphabet_home").performClick()
        pages.performTouchInput { swipe(Offset(width - edge, height * .3f), Offset(width - edge, height * .7f), 450) }
        compose.onNodeWithTag("feed_screen").assertIsDisplayed()
    }

    @Test fun pinnedDrawerMarginScrollsTheDrawerButPagesOnlyTheHomeSide() {
        showDesktop(pinned = true)
        val initial = offset("app_drawer")
        pages.performTouchInput { swipe(Offset(width - edge, height * .7f), Offset(width - edge, height * .4f), 450) }
        val scrolled = offset("app_drawer")
        assertTrue(scrolled > initial)
        assertEquals(0f, offset(), 1f)
        pages.performTouchInput { swipe(Offset(width - edge, centerY), Offset(width * .5f, centerY), 300) }
        compose.onNodeWithTag("widget_screen").assertIsDisplayed()
        assertEquals(scrolled, offset("app_drawer"), 1f)
    }

    @Test fun horizontalSwipesCrossTheOldClipBoundaryAndReachBothPages() {
        showDesktop()
        fun iconBounds() = compose.onNode(
            hasTestTag("app:${apps.first().key}:icon") and hasAnyAncestor(hasTestTag("home_content")),
            useUnmergedTree = true,
        ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val before = iconBounds()
        val leftMargin = compose.onNodeWithTag("home_item:${apps.first().key}", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        pages.performTouchInput {
            down(Offset(width - edge, centerY))
            moveBy(Offset(-edge, 0f), delayMillis = 80)
        }
        val during = iconBounds()
        assertTrue("The icon should enter the left margin", during.left < leftMargin)
        assertEquals("The icon should still be fully visible", before.width, during.width, 1f)
        val viewport = pages.fetchSemanticsNode().boundsInRoot
        val margin = leftMargin - viewport.left
        val nearEdge = viewport.left + with(compose.density) { 4.dp.toPx() }
        pages.performTouchInput { moveBy(Offset(nearEdge - during.left, 0f), delayMillis = 120) }
        val atEdge = iconBounds()
        assertEquals(nearEdge, atEdge.left, 1f)
        assertEquals(before.width, atEdge.width, 1f)
        val homeEnd = compose.onNodeWithTag("home_item:${apps[1].key}", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.right
        val widgetStart = compose.onNodeWithTag("widget_screen_grid", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        assertEquals("Home and Widgets should share one margin", margin, widgetStart - homeEnd, 1f)
        pages.performTouchInput {
            moveTo(Offset(width * .15f, centerY), delayMillis = 200)
            up()
        }
        compose.onNodeWithTag("widget_screen").assertIsDisplayed()
        // Return by one page without dragging through Home into the opposite page.
        val pageDistance = viewport.width - margin
        pages.performTouchInput {
            swipe(Offset(edge, centerY), Offset(edge + pageDistance * .7f, centerY), 300)
        }
        compose.onNodeWithTag("home_content").assertIsDisplayed()
        pages.performTouchInput {
            down(Offset(edge, centerY))
            moveTo(Offset(centerX, centerY), delayMillis = 180)
        }
        val feedEnd = compose.onNodeWithTag("feed_screen").fetchSemanticsNode().boundsInRoot.right
        val homeStart = compose.onNodeWithTag("home_item:${apps.first().key}", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        // The trailing margin of Feed ends exactly at the first Home column.
        assertEquals(feedEnd, homeStart, 1f)
        pages.performTouchInput {
            moveTo(Offset(width * .85f, centerY), delayMillis = 120)
            up()
        }
        compose.onNodeWithTag("feed_screen").assertIsDisplayed()
        pages.performTouchInput {
            swipe(Offset(width - edge, centerY), Offset(width - edge - pageDistance * .7f, centerY), 300)
        }
        compose.onNodeWithTag("home_content").assertIsDisplayed()
    }
}
