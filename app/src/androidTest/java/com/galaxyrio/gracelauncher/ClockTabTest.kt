package com.galaxyrio.gracelauncher

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.galaxyrio.gracelauncher.data.ClockTab
import com.galaxyrio.gracelauncher.data.HomeLayout
import com.galaxyrio.gracelauncher.data.LauncherSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClockTabTest {
    @Test fun choiceSurvivesStorageAndWidgetRemoval() {
        ClockTab.entries.forEach { tab ->
            val layout = HomeLayout(clockTab = tab)
            assertEquals(tab, HomeLayout.decode(layout.encode()).clockTab)
            assertEquals(tab, layout.withoutWidget().clockTab)
        }
    }

    @Test fun missingOrUnknownChoicePreservesLegacyBehaviorForEachTarget() {
        listOf(null, "{}", """{"clockTab":"Stopwatch"}""").forEach { json ->
            val layout = HomeLayout.decode(json)
            assertNull(layout.clockTab)
            assertNull(HomeLayout.decode(layout.encode()).clockTab)
            val settings = LauncherSettings(homeLayout = layout)
            assertEquals(ClockTab.Alarms, settings.effectiveClockTab)
            assertEquals(ClockTab.AppDefault, settings.copy(clockAppKey = "test.clock/Main").effectiveClockTab)
        }
    }

}
