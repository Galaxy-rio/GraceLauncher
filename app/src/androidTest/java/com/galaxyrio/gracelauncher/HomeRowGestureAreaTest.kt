package com.galaxyrio.gracelauncher

import android.content.ComponentName
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.galaxyrio.gracelauncher.data.*
import com.galaxyrio.gracelauncher.data.notifications.AppNotification
import com.galaxyrio.gracelauncher.ui.components.*
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HomeRowGestureAreaTest {
    @get:Rule val compose = createComposeRule()
    private val app = LauncherApp(ComponentName("fixture.app", "Activity"), "Mail", null)
    private val tag = "app:${app.key}"
    private val notice = AppNotification("notice", app.packageName, "New", "Message", 10L, 1, true, true)
    private var density = 1f
    private var prepared = 0
    private val fired = mutableListOf<String>()
    private val gestures = AppRowGestures(
        reduceGestureArea = true,
        onPrepare = { prepared++ },
        resolveGesture = { _, _, _ -> PopupGestureAction.OpenFirstItem },
        onGesture = { _, gesture, _, note -> fired += note?.key ?: gesture.name },
    )

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false) {
                density = LocalDensity.current.density
                Box(Modifier.fillMaxSize().padding(top = 48.dp)) { content() }
            }
        }
    }

    private fun node(key: String) = compose.onNodeWithTag(key, useUnmergedTree = true)
    private fun bounds(key: String) = node(key).fetchSemanticsNode().boundsInRoot

    // Cross the boundary during the swipe. Only the starting X should matter.
    private fun swipeAt(x: Float, accepted: Boolean, key: String = tag) {
        val before = fired.size
        val preloads = prepared
        node(key).performTouchInput {
            val start = Offset(x, 2.dp.toPx())
            swipe(start, Offset(if (x < centerX) right - 4.dp.toPx() else 4.dp.toPx(), start.y), 200)
        }
        compose.runOnIdle {
            assertEquals("gesture at $x in $key", before + if (accepted) 1 else 0, fired.size)
            if (key == tag) assertEquals("preload at $x", preloads + if (accepted) 1 else 0, prepared)
        }
    }

    @Test fun nameAndGapCoverTheRowHeightAndOnlyTwelveDpBeyondTheName() {
        var usage by mutableStateOf<String?>(null)
        show { LauncherAppRow(app, {}, {}, gestures = gestures, usageText = usage) }
        val start = bounds(tag).left
        val label = bounds("$tag:label")
        val end = label.right - start
        swipeAt((bounds("$tag:icon").right + label.left) / 2 - start, true)
        swipeAt(end + 11 * density, true)
        swipeAt(end + 13 * density, false)
        compose.runOnIdle { usage = "1 h 30 min" }
        swipeAt(end + 10 * density, true)
        swipeAt(end + 18 * density, false)
    }

    @Test fun hiddenNamesAndHiddenIconsUseTheRemainingContent() {
        var hiddenIcon by mutableStateOf(false)
        show {
            val item = if (hiddenIcon) app.copy(iconDisplay = IconDisplaySettings(style = IconDisplayStyle.Hidden)) else app
            LauncherAppRow(item, {}, {}, gestures = gestures, showLabel = false)
        }
        val iconEnd = bounds("$tag:icon").right - bounds(tag).left
        swipeAt(iconEnd + 10 * density, true)
        swipeAt(iconEnd + 14 * density, false)
        compose.runOnIdle { hiddenIcon = true }
        val nameEnd = bounds("$tag:label").right - bounds(tag).left
        swipeAt(nameEnd + 10 * density, true)
        swipeAt(nameEnd + 14 * density, false)
    }

    @Test fun mirroredFolderUsesItsOwnColumnAndKeepsNotificationTargets() {
        val folder = LauncherFolder("mail", "Mail", listOf(app.key), FolderPlacement.Favorites)
        val key = "folder:${folder.id}"
        var notifications by mutableStateOf(emptyList<AppNotification>())
        show {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Row(Modifier.fillMaxWidth()) {
                    FolderRow(folder, {}, null, Modifier.weight(1f), gestures = gestures, notifications = notifications)
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        val left = bounds("$key:label").left - bounds(key).left
        swipeAt(left - 10 * density, true, key)
        swipeAt(left - 14 * density, false, key)
        compose.runOnIdle { notifications = listOf(notice) }
        swipeAt(4 * density, true, key)
        node("notification_gesture:notice").performTouchInput { swipeLeft() }
        compose.runOnIdle { assertEquals("notice", fired.last()) }
    }

    @Test fun dotOnlyNotificationsKeepTheWholeRowUntilRemoved() {
        var notifications by mutableStateOf(listOf(notice))
        show {
            val settings = ShortcutsFoldersSettings(notificationIndicators = setOf(NotificationIndicator.Dot))
            CompositionLocalProvider(LocalPopupGestureSettings provides settings) {
                LauncherAppRow(app, {}, {}, gestures = gestures, notifications = notifications)
            }
        }
        val x = bounds(tag).width * .85f
        swipeAt(x, true)
        compose.runOnIdle { notifications = emptyList() }
        swipeAt(x, false)
        swipeAt(bounds("$tag:label").right - bounds(tag).left + 10 * density, true)
    }

    @Test fun whitespaceKeepsClickLongPressAndDoubleTap() {
        var clicks = 0
        var holds = 0
        show {
            val settings = ShortcutsFoldersSettings(doubleTap = PopupGestureActions(selected = setOf(PopupGestureAction.OpenFirstItem)))
            CompositionLocalProvider(LocalPopupGestureSettings provides settings) {
                LauncherAppRow(app, { clicks++ }, { holds++ }, gestures = gestures)
            }
        }
        node(tag).performTouchInput { click(Offset(width * .85f, centerY)) }
        compose.mainClock.advanceTimeBy(500)
        node(tag).performTouchInput { longClick(Offset(width * .85f, centerY)) }
        node(tag).performTouchInput { doubleClick(Offset(width * .85f, centerY)) }
        compose.runOnIdle {
            assertEquals(1, clicks)
            assertEquals(1, holds)
            assertEquals(listOf(PopupGesture.DoubleTap.name), fired)
        }
    }
}
