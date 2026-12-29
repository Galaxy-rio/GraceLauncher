package com.galaxyrio.gracelauncher

import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.*
import com.galaxyrio.gracelauncher.ui.*
import com.galaxyrio.gracelauncher.ui.search.AppSearchScreen
import com.galaxyrio.gracelauncher.ui.search.categories
import com.galaxyrio.gracelauncher.ui.settings.SearchSettingsScreen
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant

class GraceSearchTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val query = TextFieldState()
    private fun enter(text: String) = compose.runOnIdle { query.setTextAndPlaceCursorAtEnd(text) }

    private fun waitFor(matcher: SemanticsMatcher, timeout: Long = 8_000L) {
        compose.waitUntil(timeout) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun choose(type: String) {
        val filter = "search_filter:$type"
        compose.onNodeWithTag("search_filter_bar").performScrollToNode(hasTestTag(filter))
        compose.onNodeWithTag(filter).performClick()
    }

    @Test fun newOptionsAndOrderRoundTripWithUnknownAndDuplicateCategories() {
        val settings = SearchSettings(quickActions = false, filters = false, units = false, calendar = false,
            webSuggestions = false, files = false, currency = false, cloud = true,
            filterOrder = SearchCategory.entries.reversed(), suggestionSource = SuggestionSource.Bing)
        assertEquals(settings, SearchSettings.decode(settings.encode()))
        val parsed = SearchSettings.decode("""{"filterOrder":["Web","other","Web","All"]}""")
        assertEquals(listOf(SearchCategory.Web, SearchCategory.All), parsed.filterOrder.take(2))
        assertEquals(SearchCategory.entries.size, parsed.filterOrder.size)
        assertEquals(SearchCategory.entries.toSet(), parsed.filterOrder.toSet())
        assertFalse(parsed.internet)
        assertFalse(parsed.cloud)
        assertNull(parsed.suggestionSource.resolve(SearchEngine.Custom))
        assertEquals(SearchEngine.Bing, settings.suggestionSource.resolve(SearchEngine.Custom))
    }

    @Test fun narrowSearchLetsFiltersScrollAcrossTheSafeWidth() {
        val settings = SearchSettings(shortcuts = true, calendar = false, files = false, internet = true)
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    AppSearchScreen(LauncherUiState(settings = LauncherSettings(search = settings), isLoadingApps = false),
                        LauncherActions(), {}, {}, {}, modifier = Modifier
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).width(240.dp))
                }
            }
        }
        fun bounds(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        val safe = bounds("app_search")
        val filters = bounds("search_filter_bar")
        assertEquals(safe.left, filters.left)
        assertEquals(safe.right, filters.right)
        for (tag in listOf("app_search_query", "app_search_results")) {
            val inner = bounds(tag)
            assertEquals(16f, (inner.left - safe.left).value, 0.6f)
            assertEquals(16f, (safe.right - inner.right).value, 0.6f)
        }
        val bar = compose.onNodeWithTag("search_filter_bar")
        bar.performScrollToIndex(settings.categories(SearchAccess(), hasContacts = false, hasCalendar = false).lastIndex)
        assertEquals(16f, (safe.right - bounds("search_filter:Web").right).value, 0.6f)
        bar.performScrollToIndex(0)
        assertEquals(16f, (bounds("search_filter:All").left - safe.left).value, 0.6f)
    }

    @Test fun quickActionsFiltersAndCachedEvents() {
        val event = ScheduleEvent(11, "Product review", Instant.parse("2026-12-20T10:00:00Z"),
            Instant.parse("2026-12-20T11:00:00Z"), false, "North wing", null)
        var settings by mutableStateOf(SearchSettings())
        var opened: ScheduleEvent? = null
        val app = LauncherApp(ComponentName("fixture.app", "Test"), "example.org", null)
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false) {
                AppSearchScreen(LauncherUiState(settings = LauncherSettings(search = settings),
                    apps = listOf(app), isLoadingApps = false, events = listOf(event), scheduleStatus = ScheduleStatus.Ready),
                    LauncherActions(openEvent = { opened = it }), {}, {}, {}, queryState = query)
            }
        }
        enter("example.org")
        waitFor(hasTestTag("app:" + app.key))
        compose.onNodeWithTag("search_quick_website").assertIsSelected()
        choose("Apps")
        compose.onNodeWithTag("search_quick_website").assertDoesNotExist()
        compose.onNodeWithTag("app:" + app.key).assertIsSelected()
        choose("Tools")
        compose.onNodeWithTag("app:" + app.key).assertDoesNotExist()
        enter("07:30")
        compose.onNodeWithTag("search_quick_alarm").assertIsSelected()
        enter("15分钟")
        compose.onNodeWithTag("search_quick_timer").assertIsSelected()
        enter("mail@example.org")
        compose.onNodeWithTag("search_quick_email").assertIsSelected()
        compose.runOnIdle { settings = settings.copy(quickActions = false) }
        compose.onNodeWithTag("search_quick_email").assertDoesNotExist()
        enter("1 km to m")
        compose.onNodeWithTag("search_unit_result").assertIsSelected()
        enter("")
        compose.waitForIdle()
        enter("North wing")
        waitFor(hasText(event.title))
        compose.onNodeWithText(event.title).performClick()
        compose.runOnIdle { assertEquals(event, opened) }
        compose.runOnIdle { settings = settings.copy(filters = false, calendar = false) }
        compose.onNodeWithTag("search_filter_bar").assertDoesNotExist()
        compose.onNodeWithText(event.title).assertDoesNotExist()
    }

    @Test fun contactUsesMatchedNumberAndPreservesCountryCode() {
        val contact = SearchContact(12, Uri.EMPTY, "Example", null, listOf("+1 212 555 0101", "+86 100 002"))
        assertEquals("+1 212 555 0101", contact.displayNumber("Exam"))
        assertEquals("+86 100 002", contact.displayNumber("1000"))
        assertNotNull(contact.score(SearchQuery("1000", true)))
    }

    // Run only on a disposable device with the requested Grace Search permissions.
    private fun withPlugin(test: (SearchExtension, SearchAccess) -> Unit) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("searchPlugin") == "true")
        val preferences = LauncherPreferences(context)
        val enabled = preferences.isExtensionEnabled(SearchPackage)
        try {
            preferences.setExtensionEnabled(SearchPackage, true)
            val ext = SearchExtension(context)
            val access = runBlocking { withTimeout(8_000) { ext.access().first() } }
            test(ext, access)
        } finally {
            preferences.setExtensionEnabled(SearchPackage, enabled)
        }
    }

    @Test fun enabledFeaturesReflectPluginPermissions() = withPlugin { _, access ->
        assertTrue(access.network || access.files)
        val state = LauncherUiState(settings = LauncherSettings(search = SearchSettings(internet = true)))
        compose.setContent { GraceLauncherTheme { SearchSettingsScreen(state, LauncherActions(), {}, {}) } }
        val list = compose.onNodeWithTag("settings_list")
        fun visible(tag: String, expected: Boolean) {
            if (expected) list.performScrollToNode(hasTestTag(tag)).also { compose.onNodeWithTag(tag).assertIsDisplayed() }
            else compose.onNodeWithTag(tag).assertDoesNotExist()
        }
        visible("search_files", access.files)
        visible("search_web_suggestions", access.network)
        visible("search_currency", access.network)
        visible("search_cloud", access.cloud)
        LauncherPreferences(context).setExtensionEnabled(SearchPackage, false)
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasTestTag("search_currency") or hasTestTag("search_files")).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test fun suggestionsAndRatesThroughProvider() = withPlugin { extension, access ->
        assertTrue(access.network)
        val app = LauncherApp(ComponentName("fixture.android", "Test"), "Android", null)
        val settings = SearchSettings(internet = true, fuzzy = false)
        compose.setContent {
            GraceLauncherTheme {
                AppSearchScreen(LauncherUiState(settings = LauncherSettings(search = settings), apps = listOf(app),
                    isLoadingApps = false), LauncherActions(), {}, {}, {}, queryState = query)
            }
        }
        enter("android")
        waitFor(hasTestTag("app:" + app.key))
        compose.onNodeWithTag("app:" + app.key).assertIsSelected()
        choose("Web")
        val suggestion = SemanticsMatcher("network completion") {
            it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith("suggestion:") == true
        }
        waitFor(suggestion, 20_000)
        compose.waitForIdle()
        val first = compose.onAllNodes(suggestion)[0].fetchSemanticsNode().boundsInRoot
        val bar = compose.onNodeWithTag("app_search_query").fetchSemanticsNode().boundsInRoot
        assertTrue("First suggestion should clear the field", first.top >= bar.bottom - 1)
        compose.onNodeWithTag("search_internet_result").assertIsSelected()
        choose("All")
        compose.onAllNodes(suggestion).assertCountEquals(0)
        enter("10 USD to CNY")
        waitFor(hasTestTag("search_currency_result"), 20_000)
        enter("android launcher")
        waitFor(suggestion, 20_000)
        val rates = runBlocking { extension.rates() }
        assertTrue(rates.orEmpty().any { it.code == "CNY" })
    }

    @Test fun sharedStorageIsSearchableAcrossPackages() = withPlugin { extension, access ->
        assertTrue(access.files)
        if (Build.VERSION.SDK_INT < 29) return@withPlugin
        val resolver = context.contentResolver
        val name = "Grace_test_contract_28.txt"
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
        }))
        try {
            resolver.openOutputStream(uri)!!.use { it.write("Search fixture".toByteArray()) }
            val results = runBlocking { extension.files("test_contract", cloud = false) }
            val file = checkNotNull(results?.firstOrNull { it.name == name })
            assertTrue(file.id.isNotBlank() && !file.id.contains(name))
            assertTrue(file.canCopy)
            val address = checkNotNull(runBlocking { extension.address(file) })
            assertTrue(address.startsWith("/") && address.endsWith("/$name"))
            assertNull(runBlocking { extension.address(file.copy(source = "cloud")) })
            var dismissed = false
            compose.setContent {
                GraceLauncherTheme { AppSearchScreen(LauncherUiState(isLoadingApps = false), LauncherActions(),
                    {}, {}, { dismissed = true }, queryState = query) }
            }
            enter("test_contract")
            waitFor(hasText(name))
            choose("Apps")
            compose.onNodeWithText(name).assertDoesNotExist()
            choose("Files")
            waitFor(hasText(name))
            val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
            compose.onNodeWithContentDescription(context.getString(R.string.search_copy_address)).performClick()
            compose.waitUntil(5_000) { clipboard.primaryClip?.getItemAt(0)?.text?.toString() == address }
            compose.onNodeWithText(name).assertIsDisplayed()
            compose.runOnIdle { assertFalse(dismissed) }
        } finally {
            resolver.delete(uri, null, null)
        }
    }
}
