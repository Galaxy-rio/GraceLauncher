package com.galaxyrio.gracelauncher.data

import android.content.Context
import android.database.ContentObserver
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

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
) {
    val uri: Uri get() = Uri.withAppendedPath(articles, id.toString())
}

// Always check authority ownership as well as the settings activity. A different
// package could register the same authority after the extension is uninstalled.
@Suppress("DEPRECATION")
private fun Context.hasFeedProvider() =
    packageManager.resolveContentProvider(Authority, 0)?.packageName == FeedPackage && trustsExtension(FeedPackage)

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

/** The compact index excludes article bodies and binary data. A null result indicates provider failure. */
internal fun Context.feedArticles(): Flow<List<FeedArticle>?> = feedUpdates().map {
    readFeed {
        val fields = arrayOf("_id", "source", "title", "summary", "published", "link", "icon", "image")
        contentResolver.query(articles, fields, null, null, null)?.use { cursor ->
            val col = fields.map(cursor::getColumnIndexOrThrow)
            buildList {
                while (size < 100 && cursor.moveToNext()) {
                    add(FeedArticle(cursor.getLong(col[0]), cursor.getString(col[1]).orEmpty(),
                        cursor.getString(col[2]).orEmpty(), cursor.getString(col[3]).orEmpty(),
                        cursor.getLong(col[4]), cursor.getString(col[5]).orEmpty(),
                        cursor.getInt(col[6]) != 0, cursor.getInt(col[7]) != 0))
                }
            }
        }
    }
}.flowOn(Dispatchers.IO)

internal suspend fun Context.readArticle(article: FeedArticle): String? = withContext(Dispatchers.IO) {
    readFeed {
        contentResolver.query(article.uri, arrayOf("body"), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(cursor.getColumnIndexOrThrow("body")) else null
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
                while (size < 4 && cursor.moveToNext()) add(InlineImage(cursor.getLong(id), cursor.getInt(position)))
            }
        }
    }.orEmpty()
}.flowOn(Dispatchers.IO)

internal suspend fun Context.readFeedImage(article: FeedArticle, icon: Boolean, limit: Int, inlineId: Long? = null): ImageBitmap? =
    withContext(Dispatchers.IO) {
        readFeed {
            val uri = when {
                inlineId != null -> article.uri.buildUpon().appendPath("images").appendPath(inlineId.toString()).build()
                else -> Uri.withAppendedPath(article.uri, if (icon) "icon" else "image")
            }
            // Files are size-limited JPEGs sent over a pipe. Read once, without reopening the provider.
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@readFeed null
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            if (options.outWidth <= 0 || options.outHeight <= 0) return@readFeed null
            options.inJustDecodeBounds = false
            options.inSampleSize = 1
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > limit * 2) options.inSampleSize *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
        }
    }
