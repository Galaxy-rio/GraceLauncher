package com.galaxyrio.gracelauncher

import android.content.ComponentName
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.galaxyrio.gracelauncher.data.*
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.components.AppStack
import com.galaxyrio.gracelauncher.ui.settings.LauncherSettingsScreen
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppStackDirectionTest {
    @get:Rule val compose = createComposeRule()
    private val apps = (0..6).map { LauncherApp(ComponentName("test.stack$it", "Main"), "Stack app $it", null) }
    private val stack = LauncherFolder("stack", "Stack", apps.map { it.key }, FolderPlacement.Favorites, isAppStack = true)
    private var state by mutableStateOf(LauncherUiState(apps = apps, folders = listOf(stack)))
    private var layoutDirection by mutableStateOf(LayoutDirection.Ltr)

    @Test fun directionRoundTripsAndOldSettingsFollowTheLanguage() {
        assertNull(ListAppearance.decode(null).appStackDirection)
        assertNull(ListAppearance.decode("""{"appStackDirection":"Unknown"}""").appStackDirection)
        (AppStackDirection.entries + null).forEach { direction ->
            val original = ListAppearance(appStackDirection = direction)
            assertEquals(original, ListAppearance.decode(original.encode()))
        }
    }

    @Test fun appStackPageSavesTheChosenDirection() {
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false) {
                LauncherSettingsScreen(state, LauncherActions(updateSettings = { state = state.copy(settings = it(state.settings)) }),
                    onBack = {}, initialPage = "Themes")
            }
        }
        compose.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_app_stack_appearance"))
        compose.onNodeWithTag("settings_app_stack_appearance").performClick()
        AppStackDirection.entries.reversed().forEach { direction ->
            compose.onNodeWithTag("app_stack_direction:${direction.name}").performClick().assertIsOn()
            compose.runOnIdle { assertEquals(direction, state.settings.listAppearance.appStackDirection) }
        }
    }

    @Test fun iconsAndToggleFollowTheChoiceInBothLayoutDirections() {
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    AppStack(stack, state, onLaunch = { _, _ -> }, onDetails = {}, onEdit = {}, modifier = Modifier.width(280.dp))
                }
            }
        }
        LayoutDirection.entries.forEach { layout ->
            (AppStackDirection.entries + null).forEach { direction ->
                compose.runOnIdle {
                    layoutDirection = layout
                    state = state.copy(settings = state.settings.copy(listAppearance = ListAppearance(appStackDirection = direction)))
                }
                compose.waitForIdle()
                val rightToLeft = direction?.let { it == AppStackDirection.RightToLeft } ?: (layout == LayoutDirection.Rtl)
                val surface = bounds(hasTestTag("app_stack:stack"))
                val first = bounds(hasContentDescription("Stack app 0"))
                val second = bounds(hasContentDescription("Stack app 1"))
                val toggle = bounds(hasTestTag("app_stack_toggle:stack"))
                val case = "$layout $direction"
                assertEquals(case, rightToLeft, first.center.x > second.center.x)
                assertEquals(case, rightToLeft, second.center.x > toggle.center.x)
                val firstInset = if (rightToLeft) surface.right - first.right else first.left - surface.left
                val toggleInset = if (rightToLeft) toggle.left - surface.left else surface.right - toggle.right
                assertEquals(case, firstInset, toggleInset, 5f)
            }
        }
    }

    private fun bounds(matcher: SemanticsMatcher): Rect = compose.onNode(matcher).fetchSemanticsNode().boundsInRoot
}
