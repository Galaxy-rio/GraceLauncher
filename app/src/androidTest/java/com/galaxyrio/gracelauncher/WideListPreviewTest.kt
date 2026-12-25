package com.galaxyrio.gracelauncher

import android.content.ComponentName
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.LauncherApp
import com.galaxyrio.gracelauncher.data.LauncherSettings
import com.galaxyrio.gracelauncher.data.ListAppearance
import com.galaxyrio.gracelauncher.data.RightScreen
import com.galaxyrio.gracelauncher.data.icons.renderIcon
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

class WideListPreviewTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun openPreview(list: ListAppearance = ListAppearance(), width: Dp = Dp.Infinity) {
        if (width >= 600.dp) assumeTrue(context.resources.configuration.screenWidthDp >= 600)
        fun app(label: String, icon: Int) = LauncherApp(ComponentName("fixture.${label.lowercase()}", "Main"),
            label, renderIcon(requireNotNull(context.getDrawable(icon))).asImageBitmap())
        val state = LauncherUiState(
            apps = listOf(app("Calendar", android.R.drawable.ic_menu_my_calendar),
                app("Camera", android.R.drawable.ic_menu_camera)),
            settings = LauncherSettings(listAppearance = list), isLoadingApps = false, isDefaultHome = true,
        )
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false, darkTheme = false) {
                Box(Modifier.fillMaxSize().wrapContentWidth().widthIn(max = width)) {
                    LauncherSettingsScreen(state, LauncherActions(), onBack = {})
                }
            }
        }
        compose.onNodeWithTag("settings_category_applistsettings").performClick()
        compose.onNodeWithTag("settings_list_appearance").performClick()
        compose.onNodeWithTag("list_appearance_controls").assertIsDisplayed()
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
        .assertIsDisplayed().fetchSemanticsNode().boundsInRoot

    private fun assertColumn(tag: String, column: Rect) {
        val actual = bounds(tag)
        assertEquals("$tag left", column.left, actual.left, 1f)
        assertEquals("$tag right", column.right, actual.right, 1f)
    }

    private fun capture(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir("ui-verification"), "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun assertTwoColumns(): Rect {
        val left = bounds("list_preview_first_app")
        val right = bounds("list_preview_notification_app")
        assertEquals(left.top, right.top, 1f)
        assertEquals(left.right, right.left, 1f)
        assertEquals(left.width, right.width, 1f)
        assertEquals(bounds("list_appearance_preview").center.x, right.left, 1f)
        val both = left.copy(right = right.right)
        assertColumn("list_preview_section", both)
        assertColumn("list_preview_category", both)
        return right
    }

    @Test fun drawerHeadingsSpanBothColumnsAndEachPopupStaysInItsSourceColumn() {
        openPreview()
        compose.onNodeWithTag("settings_category_applistsettings").assertIsSelected()
        val right = assertTwoColumns()
        val left = bounds("list_preview_first_app")
        assertTrue(left.width <= with(compose.density) { 380.dp.toPx() } + 1f)
        capture("list-preview-columns")
        compose.onNodeWithTag("list_preview_notification_app").performClick()
        assertColumn("shortcut_popup", right)
        capture("list-preview-wide")
        compose.onNodeWithTag("shortcut_popup").performSemanticsAction(SemanticsActions.Dismiss)
        compose.onNodeWithTag("list_preview_first_app").performClick()
        assertColumn("shortcut_popup", left)
        compose.onNodeWithTag("shortcut_popup").performSemanticsAction(SemanticsActions.Dismiss)
        compose.onNodeWithTag("list_preview_folder").performScrollTo().performClick()
        assertColumn("list_preview_folder", left)
        assertColumn("folder_popup", left)
    }

    @Test fun narrowDetailWithLargeMarginsKeepsRoomForBothColumns() {
        openPreview(ListAppearance(sidePadding = 80), 600.dp)
        val right = assertTwoColumns()
        // At 600dp the desktop can fit 156dp per column even at maximum side padding.
        assertEquals(with(compose.density) { 156.dp.toPx() }, right.width, 1f)
        compose.onNodeWithTag("list_preview_notification_app").performClick()
        assertColumn("shortcut_popup", right)
        capture("list-preview-threshold-popup")
        compose.onNodeWithTag("shortcut_popup").performSemanticsAction(SemanticsActions.Dismiss)
        compose.onNodeWithTag("list_appearance_controls").performScrollToNode(hasTestTag("list_side_padding_slider"))
        compose.onNodeWithTag("list_side_padding_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(8f) }
        val expanded = assertTwoColumns()
        assertEquals(bounds("list_appearance_preview").right, expanded.right, 1f)
        compose.onNodeWithTag("list_preview_notification_app").performClick()
        assertColumn("shortcut_popup", expanded)
    }

    @Test fun fullDrawerBesideWidgetHomeUsesWindowWidthEvenWhenDetailPaneIsNarrow() {
        openPreview(ListAppearance(dualColumnHome = false, rightScreen = RightScreen.Widget), 800.dp)
        assertTrue(bounds("list_appearance_preview").width < with(compose.density) { 600.dp.toPx() })
        val right = assertTwoColumns()
        compose.onNodeWithTag("list_preview_notification_app").performClick()
        assertColumn("shortcut_popup", right)
    }

    @Test fun pinnedDrawerAndPopupBothOccupyTheRightColumn() {
        openPreview(ListAppearance(dualColumnHome = false, rightScreen = RightScreen.AppList))
        val first = bounds("list_preview_first_app")
        assertEquals(bounds("list_appearance_preview").center.x, first.left, 1f)
        assertColumn("list_preview_notification_app", first)
        assertTrue(bounds("list_preview_notification_app").top >= first.bottom - 1f)
        compose.onNodeWithTag("list_preview_notification_app").performClick()
        assertColumn("shortcut_popup", first)
    }

    @Test fun compactPreviewKeepsSingleColumnAndCenteredPopup() {
        openPreview(width = 400.dp)
        val first = bounds("list_preview_first_app")
        assertColumn("list_preview_notification_app", first)
        assertTrue(bounds("list_preview_notification_app").top >= first.bottom - 1f)
        compose.onNodeWithTag("list_preview_notification_app").performClick()
        assertEquals(bounds("list_appearance_preview").center.x, bounds("shortcut_popup").center.x, 1f)
    }
}
