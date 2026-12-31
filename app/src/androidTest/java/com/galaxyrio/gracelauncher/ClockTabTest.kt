package com.galaxyrio.gracelauncher

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.galaxyrio.gracelauncher.data.ClockTab
import com.galaxyrio.gracelauncher.data.HomeLayout
import org.junit.Assert.assertEquals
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

    @Test fun missingOrUnknownChoiceOpensTheAppNormally() {
        assertEquals(ClockTab.AppDefault, HomeLayout.decode(null).clockTab)
        assertEquals(ClockTab.AppDefault, HomeLayout.decode("""{"clockTab":"Stopwatch"}""").clockTab)
    }
}
