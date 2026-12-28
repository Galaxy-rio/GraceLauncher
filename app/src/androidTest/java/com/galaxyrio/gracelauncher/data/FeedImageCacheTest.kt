package com.galaxyrio.gracelauncher.data

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class FeedImageCacheTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = Files.createTempDirectory(target.cacheDir.toPath(), "feed-cache-test").toFile()
    private fun context() = object : ContextWrapper(target) {
        override fun getCacheDir() = directory
    }

    private val article = FeedArticle(
        id = 1L, source = "Example", title = "Test", summary = "", published = 0L,
        link = "https://example.org/1", icon = true, image = true, mediaVersion = 1L,
    )

    @After fun cleanUp() { directory.deleteRecursively() }

    @Test fun offlineReadsSeparateCoversIconsAndInlinePictures() {
        val images = listOf(false to null, true to null, false to 5L, false to 6L)
        images.forEachIndexed { i, (icon, inline) ->
            context().cachedFeedImage(article, icon, inline) { byteArrayOf(i.toByte()) }
        }
        context().pruneFeedImages(listOf(article))
        images.forEachIndexed { i, (icon, inline) ->
            val cached = context().cachedFeedImage(article, icon, inline) {
                throw AssertionError("Cache hits should not open the provider")
            }
            assertArrayEquals(byteArrayOf(i.toByte()), cached)
        }
        assertNull(context().cachedFeedImage(article.copy(id = 2), false, null) { null })
        assertNull(context().cachedFeedImage(article.copy(link = "https://example.org/2"), false, null) { null })
        val updated = article.copy(mediaVersion = 2)
        assertNull(context().cachedFeedImage(updated, false, null) { null })
        context().cachedFeedImage(updated, false, null) { byteArrayOf(42) }
        context().pruneFeedImages(listOf(updated))
        assertNull(context().cachedFeedImage(article, false, null) { null })
        assertArrayEquals(byteArrayOf(42), context().cachedFeedImage(updated, false, null) { null })
        context().pruneFeedImages(emptyList())
        assertNull(context().cachedFeedImage(updated, false, null) { null })
    }

    @Test fun failedReadsAreRetriedAndDeletionWinsAgainstLateResults() {
        val app = context()
        assertNull(app.cachedFeedImage(article, false, null) { throw SecurityException() })
        assertNull(app.cachedFeedImage(article, false, null) { ByteArray(256 * 1024 + 1) })
        assertArrayEquals(byteArrayOf(1), app.cachedFeedImage(article, false, null) {
            app.pruneFeedImages(emptyList())
            byteArrayOf(1)
        })
        assertNull(app.cachedFeedImage(article, false, null) { null })
    }

    @Test fun evictsLeastRecentlyUsedPicturesWhenOverBudget() {
        val app = context()
        val image = ByteArray(256 * 1024)
        app.cachedFeedImage(article, false, null) { image }
        val oldest = directory.walkTopDown().single { it.isFile }
        assertTrue(oldest.setLastModified(1L))
        for (id in 2L..97L) {
            app.cachedFeedImage(article.copy(id = id), false, null) { image }
        }
        assertFalse(oldest.exists())
        assertTrue(directory.walkTopDown().filter { it.isFile }.sumOf { it.length() } <= 24L * 1024 * 1024)
        assertArrayEquals(image, app.cachedFeedImage(article.copy(id = 97L), false, null) { null })
    }
}
