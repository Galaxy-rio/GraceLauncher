package com.galaxyrio.gracelauncher

import android.content.ComponentName
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.LauncherExtension
import com.galaxyrio.gracelauncher.data.LauncherPreferences
import com.galaxyrio.gracelauncher.ui.settings.ExtensionItem
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ExtensionsSettingsTest {
    @get:Rule val compose = createComposeRule()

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
