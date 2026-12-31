package com.galaxyrio.gracelauncher

import com.galaxyrio.gracelauncher.data.AppCategory
import com.galaxyrio.gracelauncher.data.CustomShortcut
import com.galaxyrio.gracelauncher.data.FavoritesCategoryId
import com.galaxyrio.gracelauncher.data.GraceButtonAction
import com.galaxyrio.gracelauncher.data.GraceButtonSettings
import com.galaxyrio.gracelauncher.data.GraceButtonTarget
import com.galaxyrio.gracelauncher.data.HomeContentKey
import com.galaxyrio.gracelauncher.data.LauncherSettings
import com.galaxyrio.gracelauncher.data.ProfileSettings
import com.galaxyrio.gracelauncher.data.SearchSettings
import com.galaxyrio.gracelauncher.data.WidgetScreenKey
import com.galaxyrio.gracelauncher.data.isAppKey
import com.galaxyrio.gracelauncher.data.renamedAppKeys
import com.galaxyrio.gracelauncher.data.savedAppKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RenamedAppsTest {
    @Test fun appKeysExcludeEverythingElse() {
        assertTrue(isAppKey("a/a.Main"))
        assertTrue(isAppKey("profile:10:a/a.Main"))
        listOf(
            "folder:x", "widget:-2", "grace:clock", HomeContentKey, WidgetScreenKey,
            "shortcut:a/id%201", "profile:10:shortcut:a/id%201", "plain", "",
        ).forEach { assertFalse(it, isAppKey(it)) }
    }

    @Test fun renamedAppsFollowTheOnlyActivityLeftInTheirPackageAndProfile() {
        val installed = listOf("d/d.New", "two/two.A", "two/two.B", "profile:10:d/d.Work", "kept/kept.Main")
        val saved = listOf("d/d.Old", "two/two.Old", "profile:10:d/d.Old", "profile:11:d/d.Old", "gone/gone.Main",
            "kept/kept.Main", "folder:x", "d/d.Old")
        // Several activities, another profile, or an uninstalled package stay as they were rather than guessing.
        assertEquals(mapOf("d/d.Old" to "d/d.New", "profile:10:d/d.Old" to "profile:10:d/d.Work"), renamedAppKeys(saved, installed))
    }

    @Test fun severalMissingActivitiesNeverCompeteForOneTarget() {
        val installed = listOf("a/a.New", "profile:10:a/a.New", "b/b.New")
        val saved = listOf("a/a.One", "a/a.Two", "profile:10:a/a.One", "b/b.Old", "b/b.Old", "b/b.New")
        val expected = mapOf("profile:10:a/a.One" to "profile:10:a/a.New", "b/b.Old" to "b/b.New")
        assertEquals(expected, renamedAppKeys(saved, installed))
        assertEquals(expected, renamedAppKeys(saved.reversed(), installed))
    }

    @Test fun privateOrderNeedsAnInventoryFromTheMatchingProfile() {
        val old = "profile:15:a/a.Old"
        val target = "profile:15:a/a.New"
        val saved = LauncherSettings(privateSpace = ProfileSettings(appOrder = listOf(old))).savedAppKeys()
        assertTrue(renamedAppKeys(saved, listOf("a/a.New", "profile:10:a/a.New")).isEmpty())
        assertEquals(mapOf(old to target), renamedAppKeys(saved, listOf(target)))
    }

    @Test fun appsSavedInOnlyOneSettingAreFollowed() {
        fun key(place: String) = "$place/$place.Old"
        val settings = LauncherSettings(
            mediaAppKey = key("media"),
            clockAppKey = key("clock"),
            appCategories = listOf(AppCategory(FavoritesCategoryId, itemKeys = listOf(key("category")))),
            graceButton = GraceButtonSettings(swipeLeft = GraceButtonTarget(GraceButtonAction.App, key("button"))),
            homeGestures = GraceButtonSettings.homeDefaults().copy(doubleTap = GraceButtonTarget(GraceButtonAction.App, key("gesture"))),
            workProfile = ProfileSettings.workDefaults().copy(appOrder = listOf("profile:10:${key("work")}")),
            search = SearchSettings(recentAppKeys = listOf(key("recent")), appUseCounts = mapOf(key("used") to 3),
                customShortcuts = listOf(CustomShortcut.forApp("Name", key("custom")), CustomShortcut.forUrl("Site", "https://example.com/a"))),
        )
        val saved = settings.savedAppKeys()
        val places = listOf("media", "clock", "category", "button", "gesture", "recent", "used", "custom").map(::key) + "profile:10:${key("work")}"
        assertEquals(places.toSet(), saved.toSet())
        assertEquals(places.associateWith { it.replace(".Old", ".New") }, renamedAppKeys(saved, places.map { it.replace(".Old", ".New") }))
    }
}
