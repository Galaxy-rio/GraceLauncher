package com.galaxyrio.gracelauncher.data

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.net.URI

internal const val FeedPackage = "com.galaxyrio.gracelauncher.feed"
private const val Authority = "$FeedPackage.articles"
private val articles = "content://$Authority/articles".toUri()

internal data class FeedArticle(
    val id: Long,
    val source: String,
    val title: String,
    val summary: String,
    val published: Long,
    val link: String,
    val icon: Boolean,
    val image: Boolean,
    val sampleBody: String? = null,
    val mediaVersion: Long = 0L,
    val inlineImages: List<InlineImage>? = null,
) {
    val uri: Uri get() = Uri.withAppendedPath(articles, id.toString())
}

/** Only an article ID crosses the activity boundary. Grace Feed owns the URL and network access. */
internal fun Context.openOriginal(article: FeedArticle): Boolean = runCatching {
    if (article.id <= 0 || article.link.isEmpty()) return false
    startActivity(Intent().setClassName(FeedPackage, "$FeedPackage.OriginalArticleActivity")
        .putExtra("article_id", article.id))
    true
}.getOrDefault(false)

// Recheck authority ownership on each access, including after extension replacement.
@Suppress("DEPRECATION")
private fun Context.hasFeedProvider() =
    packageManager.resolveContentProvider(Authority, 0)?.packageName == FeedPackage

private inline fun <T> Context.readFeed(block: () -> T): T? = try {
    if (hasFeedProvider()) block() else null
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null // The extension can be removed or replaced while a cursor/file is open.
}

private fun Context.feedUpdates(): Flow<Unit> = callbackFlow {
    val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) { trySend(Unit) }
    }
    val registered = readFeed { contentResolver.registerContentObserver(articles, true, observer) }
    trySend(Unit)
    awaitClose { if (registered != null) contentResolver.unregisterContentObserver(observer) }
}.conflate()

/** Poll only while visible. A fixed interval never triggers the plugin's network sync. */
internal fun Context.feedArticles(intervalMinutes: Int = 0, lastSuccess: Long = 0L): Flow<List<FeedArticle>?> = flow {
    if (intervalMinutes == 0) {
        feedUpdates().collect { emit(refreshFeed()) }
    } else {
        val period = intervalMinutes * 60_000L
        val elapsed = System.currentTimeMillis() - lastSuccess
        if (elapsed in 0 until period) delay(period - elapsed)
        while (true) {
            emit(refreshFeed())
            delay(period)
        }
    }
}.flowOn(Dispatchers.IO)

private fun Context.refreshFeed(): List<FeedArticle>? {
    val rows = readFeed {
        val fields = arrayOf("_id", "source", "title", "summary", "published", "link", "icon", "image",
            "media_version", "inline_images", "body", "author", "links")
        contentResolver.query(articles, fields, null, null, null)?.use { cursor ->
            val ids = mutableSetOf<Long>()
            buildList<FeedRow> {
                repeat(100) {
                    if (!cursor.moveToNext()) return@buildList
                    val article = cursor.feedArticle()
                    // Invalid or repeated IDs make this snapshot unreliable. Keep the previous one.
                    require(article.id > 0 && ids.add(article.id))
                    add(FeedRow(article, cursor.field("body")?.take(32_000),
                        cursor.field("author").orEmpty().take(512), cursor.field("links").orEmpty().take(96_000)))
                }
            }
        }
    } ?: return null
    val index = rows.map { it.article }
    runCatching {
        FeedCache(this).use { it.replace(rows) }
        pruneFeedImages(index)
    }
    return index
}

internal data class ArticleLink(val start: Int, val end: Int, val url: String)
internal data class ArticleContent(val body: String, val author: String = "", val links: List<ArticleLink> = emptyList())

internal fun webLink(value: String?): String? {
    if (value.isNullOrBlank() || value.length > 4096) return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    if (uri.scheme?.lowercase() !in listOf("https", "http") || uri.host.isNullOrBlank() ||
        uri.rawUserInfo != null || uri.port > 65535) return null
    return value
}

/** Ranges are ordered UTF-16 indices into the original body, including paragraph breaks. */
internal fun articleLinks(json: String?, body: String): List<ArticleLink> {
    if (json.isNullOrBlank() || json.length > 96_000) return emptyList()
    val links = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
    return buildList {
        var previousEnd = 0
        repeat(minOf(links.length(), 128)) { i ->
            val item = links.optJSONObject(i) ?: return@repeat
            val start = item.optInt("start", -1)
            val end = item.optInt("end", -1)
            if (start < previousEnd || end <= start || end > body.length) return@repeat
            val url = webLink(item.optString("url")) ?: return@repeat
            add(ArticleLink(start, end, url))
            previousEnd = end
        }
    }
}

internal suspend fun Context.readArticle(article: FeedArticle): ArticleContent? = withContext(Dispatchers.IO) {
    runCatching { FeedCache(this@readArticle).use { it.content(article) } }.getOrNull() ?: readFeed {
        // Older plugins only provide body on the detail endpoint.
        contentResolver.query(article.uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.articleContent() else null
        }
    }
}

internal data class InlineImage(val id: Long, val position: Int)

/** A sync may finish caching pictures after the user has opened the article. */
internal fun Context.inlineImages(article: FeedArticle): Flow<List<InlineImage>> = feedUpdates().map {
    readFeed {
        val uri = Uri.withAppendedPath(article.uri, "images")
        contentResolver.query(uri, arrayOf("_id", "position"), null, null, null)?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow("_id")
            val position = cursor.getColumnIndexOrThrow("position")
            buildList {
                repeat(4) {
                    if (!cursor.moveToNext()) return@buildList
                    val imageId = cursor.getLong(id)
                    if (imageId > 0) add(InlineImage(imageId, cursor.getInt(position)))
                }
            }
        }?.distinctBy { it.id }
    }.orEmpty()
}.flowOn(Dispatchers.IO)

internal suspend fun Context.readFeedImage(article: FeedArticle, icon: Boolean, limit: Int, inlineId: Long? = null): ImageBitmap? =
    withContext(Dispatchers.IO) {
        val bytes = cachedFeedImage(article, icon, inlineId) {
            readFeed {
                val uri = when {
                    inlineId != null -> article.uri.buildUpon().appendPath("images").appendPath(inlineId.toString()).build()
                    else -> Uri.withAppendedPath(article.uri, if (icon) "icon" else "image")
                }
                contentResolver.openInputStream(uri)?.use { stream ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        if (output.size() + count > 256 * 1024) return@readFeed null
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
            }
        } ?: return@withContext null
        runCatching {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            if (options.outWidth !in 1..16384 || options.outHeight !in 1..16384) return@withContext null
            options.inJustDecodeBounds = false
            options.inSampleSize = 1
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > limit * 2) options.inSampleSize *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
        }.getOrNull()
    }
