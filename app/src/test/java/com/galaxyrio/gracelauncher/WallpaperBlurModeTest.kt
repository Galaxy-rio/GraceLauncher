package com.galaxyrio.gracelauncher

import com.galaxyrio.gracelauncher.ui.theme.WallpaperBlurMode
import com.galaxyrio.gracelauncher.ui.theme.wallpaperBlurMode
import org.junit.Assert.assertEquals
import org.junit.Test

class WallpaperBlurModeTest {
    @Test fun preferWindowBlurEvenAfterSurfaceRegionsBecomeAvailable() {
        for (sdk in listOf(31, 36, 37, 38)) {
            assertEquals(WallpaperBlurMode.Window, wallpaperBlurMode(sdk, windowEnabled = true, regionsAllowed = true))
            assertEquals(WallpaperBlurMode.Window, wallpaperBlurMode(sdk, windowEnabled = true, regionsAllowed = false))
        }
    }

    @Test fun onlyUseRegionsWhenAllowedOnAndroid17OrLater() {
        for (sdk in listOf(37, 38)) {
            assertEquals(WallpaperBlurMode.Regions, wallpaperBlurMode(sdk, windowEnabled = false, regionsAllowed = true))
            assertEquals(WallpaperBlurMode.Unavailable, wallpaperBlurMode(sdk, windowEnabled = false, regionsAllowed = false))
        }
        for (sdk in listOf(28, 30, 31, 36)) {
            assertEquals(WallpaperBlurMode.Unavailable, wallpaperBlurMode(sdk, windowEnabled = false, regionsAllowed = true))
        }
        assertEquals(WallpaperBlurMode.Unavailable, wallpaperBlurMode(30, windowEnabled = true, regionsAllowed = true))
    }
}
