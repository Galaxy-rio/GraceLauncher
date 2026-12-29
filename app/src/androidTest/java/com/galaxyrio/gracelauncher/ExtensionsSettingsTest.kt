package com.galaxyrio.gracelauncher

import android.content.ComponentName
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.FeedPackage
import com.galaxyrio.gracelauncher.data.IconDesign
import com.galaxyrio.gracelauncher.data.IconShape
import com.galaxyrio.gracelauncher.data.ItemIcon
import com.galaxyrio.gracelauncher.data.LauncherExtension
import com.galaxyrio.gracelauncher.data.LauncherPreferences
import com.galaxyrio.gracelauncher.data.SearchPackage
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.settings.ExtensionItem
import com.galaxyrio.gracelauncher.ui.settings.ExtensionsSettings
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class ExtensionsSettingsTest {
    @get:Rule val compose = createComposeRule()

    /** Install Grace Feed and Grace Search first, then pass -e extensionIcons true. */
    @Test fun installedExtensionIconsFollowThemeAndStayRound() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("extensionIcons") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val packages = listOf(FeedPackage, SearchPackage)
        if (Build.VERSION.SDK_INT >= 33) {
            for (pkg in packages) {
                val icon = context.packageManager.getApplicationIcon(pkg) as AdaptiveIconDrawable
                assertNotNull(pkg, icon.monochrome)
            }
        }
        var state by mutableStateOf(LauncherUiState())
        var dark by mutableStateOf(false)
        var themeColors = 0 to 0
        compose.setContent {
            GraceLauncherTheme(darkTheme = dark, dynamicColor = false) {
                val scheme = MaterialTheme.colorScheme
                themeColors = scheme.primaryContainer.toArgb() to scheme.onPrimaryContainer.toArgb()
                ExtensionsSettings(state, LauncherActions()) {}
            }
        }
        fun checkIcons(themed: Boolean) {
            compose.waitForIdle()
            val (background, ink) = if (themed) themeColors else
                context.getColor(R.color.launcher_icon_background) to context.getColor(R.color.launcher_icon_foreground)
            for (pkg in packages) {
                val tag = "extension:${pkg}_icon"
                compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
                val image = compose.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().asAndroidBitmap()
                val inset = image.width / 10
                val middle = image.height / 2
                for (x in listOf(inset, image.width - 1 - inset)) {
                    assertEquals(pkg, background, image.getPixel(x, middle))
                    for (y in listOf(inset, image.height - 1 - inset)) {
                        assertFalse("$pkg has a square corner", image.getPixel(x, y) == background)
                    }
                }
                val pixels = IntArray(image.width * image.height)
                image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
                assertTrue("$pkg is missing its glyph", pixels.count { it == ink } > pixels.size / 100)
            }
        }
        checkIcons(themed = false)
        compose.runOnIdle { state = state.copy(themedIcons = true) }
        checkIcons(themed = true)
        compose.runOnIdle {
            dark = true
            val square = IconDesign.defaults(themedIcons = true).copy(shape = IconShape.Square)
            state = state.copy(themedIcons = false, settings = state.settings.copy(iconDesign = ItemIcon.Theme.copy(design = square)))
        }
        checkIcons(themed = true)
    }

    @Test fun tappingTheRowOpensSettingsEvenWhenOffAndOnlyTheSwitchToggles() {
        val extension = LauncherExtension(ComponentName("test.feed", "Settings"), "Feed", ImageBitmap(12, 12))
        var opens = 0
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false) {
                var enabled by remember { mutableStateOf(false) }
                ExtensionItem(extension, 0, 1, enabled, onToggle = { enabled = it }, onOpen = { opens++ })
            }
        }
        val row = compose.onNodeWithTag("extension:test.feed")
        val toggle = compose.onNodeWithTag("extension:test.feed_switch")
        row.assertTextContains(InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.extensions_unofficial))
        row.assertTextContains("Feed").performTouchInput { click() }
        toggle.assertIsOff().performTouchInput { click() }
        toggle.assertIsOn()
        compose.runOnIdle { assertEquals(1, opens) }
        row.performTouchInput { click() }
        toggle.assertIsOn().performTouchInput { click() }
        toggle.assertIsOff()
        compose.runOnIdle { assertEquals(2, opens) }
    }

    @Test fun enablementIsOptInAndPersistedPerPackage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = LauncherPreferences(context)
        val pkg = "test.grace.extension.feed"
        try {
            assertFalse(preferences.isExtensionEnabled(pkg))
            preferences.setExtensionEnabled(pkg, true)
            assertTrue(LauncherPreferences(context).isExtensionEnabled(pkg))
            assertFalse(preferences.isExtensionEnabled("test.grace.extension.search"))
        } finally {
            preferences.setExtensionEnabled(pkg, false)
        }
        assertFalse(LauncherPreferences(context).isExtensionEnabled(pkg))
    }
}
