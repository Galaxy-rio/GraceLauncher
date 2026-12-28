package com.galaxyrio.gracelauncher.data

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class FeedCacheTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = Files.createTempDirectory(target.cacheDir.toPath(), "feed-snapshot").toFile()
    private val app = object : ContextWrapper(target) {
        override fun getNoBackupFilesDir() = directory
        override fun getCacheDir() = directory
        override fun getPackageManager() = throw SecurityException("Provider unavailable")
    }
    private val article = FeedArticle(7, "Source", "Title", "First", 100L, "https://example.org/a",
        icon = true, image = false, mediaVersion = 42, inlineImages = listOf(InlineImage(5, 1)))
    private val row = FeedRow(article, "First\n\nRead", "Author",
        """[{"start":7,"end":11,"url":"https://example.org/a"}]""")

    @After fun cleanUp() { directory.deleteRecursively() }

    @Test fun unavailablePluginKeepsTheSnapshotButAnEmptySyncClearsIt() = runBlocking {
        FeedCache(app).use { it.replace(listOf(row)) }
        assertNull(app.feedArticles().first())
        val cached = app.cachedFeed()!!
        assertEquals(article, cached.articles.single())
        val detail = app.readArticle(article)!!
        assertEquals("Author", detail.author)
        assertEquals(row.body, detail.body)
        assertEquals(ArticleLink(7, 11, article.link), detail.links.single())
        assertNull(app.readArticle(article.copy(link = "https://example.org/b")))
        FeedCache(app).use { it.replace(emptyList()) }
        assertNull(app.cachedFeed())
        assertNull(app.readArticle(article))
    }

    @Test fun incompleteReplacementRollsBackAndIntervalWaitsForTheNextRefresh() = runBlocking {
        FeedCache(app).use { cache ->
            cache.replace(listOf(row))
            val duplicate = row.copy(article = article.copy(title = "Updated"))
            assertTrue(runCatching { cache.replace(listOf(duplicate, duplicate)) }.isFailure)
        }
        val cached = app.cachedFeed()!!
        assertEquals(article, cached.articles.single())
        assertNull(withTimeoutOrNull(150) { app.feedArticles(15, cached.updated).first(); true })
    }
}
