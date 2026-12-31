package com.galaxyrio.gracelauncher

import android.content.ComponentName
import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.AppCategory
import com.galaxyrio.gracelauncher.data.AppPopupEntity
import com.galaxyrio.gracelauncher.data.FavoritesCategoryId
import com.galaxyrio.gracelauncher.data.FavoritesStore
import com.galaxyrio.gracelauncher.data.FolderPlacement
import com.galaxyrio.gracelauncher.data.HomeLayout
import com.galaxyrio.gracelauncher.data.ItemIconEntity
import com.galaxyrio.gracelauncher.data.LauncherApp
import com.galaxyrio.gracelauncher.data.LauncherDatabase
import com.galaxyrio.gracelauncher.data.LauncherFolder
import com.galaxyrio.gracelauncher.data.LauncherPreferences
import com.galaxyrio.gracelauncher.data.LauncherSettingsRepository
import com.galaxyrio.gracelauncher.data.PopupItem
import com.galaxyrio.gracelauncher.data.WidgetGridPlacement
import com.galaxyrio.gracelauncher.data.WidgetScreenKey
import com.galaxyrio.gracelauncher.data.renameValue
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RenamedAppsPersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "renamed-apps-test-${UUID.randomUUID()}.db"
    private val favoritesName = "renamed-apps-favorites-${UUID.randomUUID()}"
    private val database = Room.databaseBuilder(context, LauncherDatabase::class.java, databaseName).build()
    private val renames = mapOf("old/old.Main" to "old/old.Renamed")

    @After fun cleanUp() {
        database.close()
        context.deleteDatabase(databaseName)
        context.deleteSharedPreferences(favoritesName)
        context.getSharedPreferences("launcher_appearance", Context.MODE_PRIVATE).edit()
            .remove("label:old/old.Main").remove("label:old/old.Renamed")
            .remove("category:old/old.Main").remove("category:old/old.Renamed").commit()
    }

    @Test fun renamesReplaceWholeKeysOnly() {
        assertEquals("old/old.Renamed", renameValue("old/old.Main", renames))
        assertEquals("old/old.Main2", renameValue("old/old.Main2", renames))
        val json = JSONObject().put("app", "old/old.Main").put("list", JSONArray(listOf("old/old.Main", "old/old.Mainx"))).toString()
        val renamed = JSONObject(renameValue(json, renames))
        assertEquals("old/old.Renamed", renamed.getString("app"))
        assertEquals(listOf("old/old.Renamed", "old/old.Mainx"), renamed.getJSONArray("list").let { a -> List(a.length()) { a.getString(it) } })
        // Custom search shortcuts store the key behind "app:".
        val target = JSONObject(renameValue("""{"name":"old/old.Main","target":"app:old/old.Main","other":"app:old/old.Main2"}""", renames))
        assertEquals("old/old.Main", target.getString("name"))
        assertEquals("app:old/old.Renamed", target.getString("target"))
        assertEquals("app:old/old.Main2", target.getString("other"))
        // Unrelated JSON keeps its exact text.
        val other = """{"app":"other/other.Main"}"""
        assertEquals(other, renameValue(other, renames))
    }

    @Test fun renamedAppKeepsItsPlacesEverywhere() = runBlocking {
        val repository = LauncherSettingsRepository(database)
        val items = database.itemsDao()
        repository.mutateSettings {
            it.copy(mediaAppKey = "old/old.Main", appCategories = listOf(
                AppCategory(FavoritesCategoryId, itemKeys = listOf("old/old.Main", "kept/kept.Main"))))
        }
        repository.hideApp("old/old.Main")
        repository.saveFolder(LauncherFolder("f", "Folder", listOf("kept/kept.Main", "old/old.Main"), FolderPlacement.AppList))
        items.savePopup(AppPopupEntity("old/old.Main", PopupItem.encode(listOf(PopupItem("kept/kept.Main")))))
        items.saveIcon(ItemIconEntity("old/old.Main", """{"kind":"image"}"""))
        val prefs = context.getSharedPreferences(favoritesName, Context.MODE_PRIVATE)
        val favorites = FavoritesStore(prefs)
        val apps = listOf("old/old.Main", "kept/kept.Main").map { LauncherApp(ComponentName.unflattenFromString(it)!!, it, null) }
        favorites.toggle("old/old.Main", favorites.favoritesFor(apps).filter { it == "kept/kept.Main" })
        val preferences = LauncherPreferences(context)
        preferences.rename("old/old.Main", "My app")

        repository.renameApps(renames)
        favorites.renameApps(renames)
        preferences.renameApps(renames)

        val snapshot = repository.snapshots.first()
        assertEquals("old/old.Renamed", snapshot.settings.mediaAppKey)
        assertEquals(listOf("old/old.Renamed", "kept/kept.Main"), snapshot.settings.appCategories!!.single { it.id == FavoritesCategoryId }.itemKeys)
        assertEquals(setOf("old/old.Renamed"), snapshot.hiddenAppKeys)
        assertEquals(listOf("kept/kept.Main", "old/old.Renamed"), snapshot.folders.single().appKeys)
        assertNull(items.popup("old/old.Main"))
        assertEquals(listOf("kept/kept.Main"), PopupItem.decode(items.popup("old/old.Renamed")!!.itemsJson).map { it.key })
        assertEquals(listOf("old/old.Renamed"), items.readIcons().map { it.itemKey })
        assertEquals(listOf("kept/kept.Main", "old/old.Renamed"), favorites.savedFavorites())
        assertEquals(mapOf("old/old.Renamed" to "My app"), preferences.renames().filterKeys { it.startsWith("old/") })
    }

    @Test fun existingTargetWinsWithoutLosingSharedWidgetsOrGridPlacement() = runBlocking {
        val (old, target) = renames.entries.single()
        val repository = LauncherSettingsRepository(database)
        val items = database.itemsDao()
        val preferences = LauncherPreferences(context)
        preferences.rename(old, "Old")
        preferences.rename(target, "Keep")
        preferences.categorize(old, "Old category")
        preferences.categorize(target, "Keep category")
        val icon = ItemIconEntity(target, """{"kind":"theme"}""")
        items.saveIcon(icon)
        items.saveIcon(ItemIconEntity(old, """{"kind":"image"}"""))
        val shared = PopupItem("widget:7", HomeLayout(widgetId = 7, widgetProvider = old))
        val dropped = PopupItem("widget:8", HomeLayout(widgetId = 8))
        items.savePopup(AppPopupEntity(old, PopupItem.encode(listOf(shared, dropped))))
        val existing = AppPopupEntity(target, PopupItem.encode(listOf(PopupItem("kept/kept.Main"))))
        items.savePopup(existing)
        val placed = PopupItem(target, grid = WidgetGridPlacement(2, 3))
        items.savePopup(AppPopupEntity(WidgetScreenKey, PopupItem.encode(listOf(PopupItem(old), shared, placed))))

        assertEquals(listOf(8), repository.renameApps(renames))
        preferences.renameApps(renames)

        assertNull(preferences.customLabel(old))
        assertEquals("Keep", preferences.customLabel(target))
        assertNull(preferences.categories()[old])
        assertEquals("Keep category", preferences.categories()[target])
        assertEquals(listOf(icon), items.readIcons())
        assertNull(items.popup(old))
        assertEquals(existing, items.popup(target))
        val grid = items.popup(WidgetScreenKey)!!.itemsJson
        assertEquals(2, JSONArray(grid).length())
        assertEquals(listOf(shared, placed), PopupItem.decode(grid))
    }

    @Test fun searchCountsMergeOnceAndHistoryKeepsMostRecentPosition() = runBlocking {
        val (old, target) = renames.entries.single()
        val repository = LauncherSettingsRepository(database)
        val other = "kept/kept.Main"
        repository.mutateSettings {
            it.copy(search = it.search.copy(recentAppKeys = listOf(old, other, target),
                appUseCounts = mapOf(target to 3, other to 1, old to 2)))
        }
        repeat(2) { repository.renameApps(renames) }
        val search = repository.snapshots.first().settings.search
        assertEquals(listOf(target, other), search.recentAppKeys)
        assertEquals(mapOf(target to 5, other to 1), search.appUseCounts)
    }
}
