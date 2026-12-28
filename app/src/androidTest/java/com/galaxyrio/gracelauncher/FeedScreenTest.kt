package com.galaxyrio.gracelauncher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.*
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.feed.FeedCard
import com.galaxyrio.gracelauncher.ui.feed.FeedContent
import com.galaxyrio.gracelauncher.ui.feed.emphasizeWords
import com.galaxyrio.gracelauncher.ui.settings.*
import com.galaxyrio.gracelauncher.ui.theme.GraceLauncherTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class FeedScreenTest {
    @get:Rule val compose = createComposeRule()
    private var state by mutableStateOf(LauncherUiState())
    private val actions = LauncherActions(updateSettings = { state = state.copy(settings = it(state.settings)) })

    @Test fun invalidValuesAreBoundedAndWordsUseGraphemes() {
        assertEquals(FeedScreenSettings(), FeedScreenSettings.decode("bad json"))
        val restored = FeedScreenSettings.decode("""{"topOffsetDp":9000,"prefixLength":0,"coverSize":1000,
            "typography":{"Body":{"fontSize":128}},"hidden":{"Title":true,"unknown":true}}""")
        assertEquals(1200f, restored.topOffsetDp)
        assertEquals(1, restored.prefixLength)
        assertEquals(128, restored.coverSize)
        assertEquals(32, restored.text(FeedText.Body).size)
        assertEquals(setOf(FeedText.Title), restored.hidden)
        assertFalse(restored.directOpenOriginal)
        assertTrue(FeedScreenSettings.decode(restored.copy(directOpenOriginal = true).encode()).directOpenOriginal)
        assertFalse(FeedScreenSettings.decode("""{"readerImageWidth":40}""").encode().contains("readerImageWidth"))
        val words = emphasizeWords("e\u0301lan, tree! 🚀", 1)
        assertEquals(listOf("e\u0301", "t"), words.spanStyles.map { words.text.substring(it.start, it.end) })
    }

    @Test fun linksUseBodyOffsetsAndAcceptOnlyValidWebDestinations() {
        val body = "🚀\r\n\r\n查看全文"
        val ranges = articleLinks("""[
            {"start":0,"end":2,"url":"javascript:alert(1)"},
            {"start":0,"end":2,"url":"file:///tmp/doc"},
            {"start":0,"end":2,"url":"https://name@host.test"},
            {"start":0,"end":42,"url":"https://example.org"},
            {"start":6,"end":10,"url":"https://example.org/article"},
            {"start":7,"end":9,"url":"https://example.org/other"}
        ]""", body)
        assertEquals("查看全文", ranges.single().let { body.substring(it.start, it.end) })
        assertEquals("https://example.org/article", ranges.single().url)
        assertTrue(articleLinks("broken", body).isEmpty())
    }

    @Test fun alignmentOnlyHidesTheManualHeightControl() {
        compose.setContent { GraceLauncherTheme(dynamicColor = false) { FeedEditor(state, actions) {} } }
        compose.onNodeWithTag("feed_screen_adjust_height").assertExists()
        compose.onNodeWithTag("feed_align").performClick()
        compose.onNodeWithTag("feed_screen_adjust_height").assertDoesNotExist()
        compose.onNodeWithTag("feed_align").performClick()
        compose.onNodeWithTag("feed_screen_adjust_height").assertExists()
    }

    @Test fun appearanceSectionHeadingsRemainVisibleWhenTogglesAreOff() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent { GraceLauncherTheme(dynamicColor = false) { FeedAppearance(state, actions, {}, {}) } }
        val controls = compose.onNodeWithTag("feed_controls")
        fun checkHeading(label: Int, toggle: String? = null) {
            val text = hasText(context.getString(label))
            val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading) and (text or hasAnyDescendant(text))
            controls.performScrollToNode(heading)
            compose.onNode(heading).assertIsDisplayed()
            if (toggle != null) {
                controls.performScrollToNode(hasTestTag(toggle))
                compose.onNodeWithTag(toggle).assertIsOn().performClick().assertIsOff()
                controls.performScrollToNode(heading)
                compose.onNode(heading).assertIsDisplayed()
            }
        }
        checkHeading(R.string.feed_title, "feed_show_Title")
        checkHeading(R.string.feed_summary, "feed_show_Summary")
        checkHeading(R.string.feed_cover, "feed_cover")
        checkHeading(R.string.feed_source, "feed_show_Source")
        checkHeading(R.string.feed_time, "feed_show_Time")
        compose.onNodeWithTag("feed_reader_tab").performClick()
        checkHeading(R.string.feed_title, "feed_show_ReaderTitle")
        checkHeading(R.string.feed_body)
        checkHeading(R.string.feed_reading_aids)
        checkHeading(R.string.feed_images, "feed_images")
    }

    @Test fun cardOpensAReaderAndAppearanceTabsKeepIndependentValues() {
        compose.setContent { GraceLauncherTheme(dynamicColor = false) { FeedAppearance(state, actions, {}, {}) } }
        compose.onNodeWithTag("feed_card:0").performClick()
        compose.onNodeWithTag("feed_reader").assertIsDisplayed()
        compose.onNodeWithTag("feed_reader_back").performClick()
        compose.onNodeWithTag("feed_reader").assertDoesNotExist()
        fun control(tag: String) {
            compose.onNodeWithTag("feed_controls").performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).performClick()
        }
        control("feed_show_Summary")
        compose.onNodeWithTag("feed_reader_tab").performClick()
        compose.onNodeWithTag("feed_reader_preview").assertIsDisplayed()
        control("feed_bold")
        control("feed_images")
        compose.onNodeWithTag("feed_tab").performClick()
        compose.runOnIdle {
            val feed = state.settings.feedScreen
            assertTrue(FeedText.Summary in feed.hidden)
            assertTrue(feed.emphasizeWords)
            assertTrue(feed.showCover)
            assertFalse(feed.readerImages)
        }
    }

    @Test fun readerActionsAreIconOnlyAndFollowScrollDirection() {
        val article = FeedArticle(13, "Source", "Headline", "Excerpt", 1, "https://example.org/",
            icon = false, image = false, sampleBody = List(80) { "Paragraph $it" }.joinToString("\n"))
        compose.setContent { GraceLauncherTheme(dynamicColor = false) { FeedCard(article, FeedScreenSettings()) } }
        compose.onNodeWithTag("feed_card:13").performClick()
        val body = compose.onNodeWithTag("feed_reader_content")
        fun checkActions() {
            compose.onNodeWithTag("feed_reader_back").assertIsDisplayed()
            compose.onNodeWithTag("feed_reader_share").assertIsDisplayed()
            compose.onNodeWithTag("feed_reader_original").assertIsDisplayed()
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            compose.onNodeWithText(context.getString(R.string.feed_original)).assertDoesNotExist()
        }
        checkActions()
        body.performTouchInput { swipeUp() }
        compose.onNodeWithTag("feed_reader_controls").assertDoesNotExist()
        body.performTouchInput { swipeDown() }
        checkActions()
    }

    /** Run after Grace Feed's opt-in seedForLauncher fixture on a disposable emulator. */
    @Test fun signedExtensionServesCachedContentAndSharesTheMasterSwitch() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("seedFeed") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val article = runBlocking {
            withTimeout(10_000) { context.feedArticles().first()!!.first { it.source == "Feed Test" } }
        }
        val image = runBlocking {
            val content = context.readArticle(article)!!
            assertTrue(content.body.contains("断开网络后"))
            assertEquals("测试作者", content.author)
            assertEquals("https://example.invalid/story", content.links.single().url)
            assertNotNull(context.readFeedImage(article, icon = true, limit = 80))
            assertNotNull(context.readFeedImage(article, icon = false, limit = 320))
            val inline = withTimeout(10_000) { context.inlineImages(article).first().single() }
            assertEquals(1, inline.position)
            assertNotNull(context.readFeedImage(article, icon = false, limit = 320, inlineId = inline.id))
            inline
        }
        var page by mutableStateOf(0)
        compose.setContent {
            GraceLauncherTheme(dynamicColor = false) {
                when (page) {
                    0 -> ExtensionsSettings(state, actions) {}
                    1 -> FeedSettings(state, actions, {}, {})
                    else -> FeedContent(state.settings.feedScreen, enabled = true, editingLayout = false)
                }
            }
        }
        val toggle = "extension:${FeedPackage}_switch"
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(toggle).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(toggle).assertIsOff().performClick()
        compose.runOnIdle { page = 1 }
        compose.onNodeWithTag("feed_screen_enabled").assertIsOn()
        compose.onNodeWithTag("feed_direct_original").assertIsOff().performClick().assertIsOn().performClick()
        compose.runOnIdle { page = 2 }
        val card = "feed_card:${article.id}"
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(card).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(card).performClick()
        val reader = compose.onNodeWithTag("feed_reader_content").assertIsDisplayed()
        compose.onNodeWithTag("feed_reader_original").assertIsDisplayed()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("测试作者").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("feed_picture:null").fetchSemanticsNodes().isNotEmpty() }
        reader.performScrollToNode(hasTestTag("feed_picture:${image.id}"))
        compose.onNodeWithTag("feed_picture:${image.id}").assertIsDisplayed()
        reader.performScrollToNode(hasText("断开网络后", substring = true))
    }
}
