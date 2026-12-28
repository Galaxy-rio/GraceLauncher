package com.galaxyrio.gracelauncher.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.content.contentValuesOf
import androidx.core.database.sqlite.transaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal data class CachedFeed(val updated: Long, val articles: List<FeedArticle>)
internal data class FeedRow(val article: FeedArticle, val body: String?, val author: String, val links: String)

/** Only the last successful local snapshot. Keep articles out of backups and out of the settings export. */
internal class FeedCache(context: Context) : SQLiteOpenHelper(
    context, File(context.noBackupFilesDir, "feed-cache.db").absolutePath, null, 1,
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE articles(
            _id INTEGER PRIMARY KEY, source TEXT, title TEXT, summary TEXT, published INTEGER, link TEXT,
            icon INTEGER, image INTEGER, media_version INTEGER, inline_images TEXT,
            body TEXT, author TEXT, links TEXT, updated INTEGER)""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS articles")
        onCreate(db)
    }

    fun index(): CachedFeed? = readableDatabase.rawQuery(
        """SELECT _id,source,title,summary,published,link,icon,image,media_version,inline_images,updated
            FROM articles ORDER BY published DESC,_id DESC LIMIT 100""", null,
    ).use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val updated = cursor.getLong(cursor.getColumnIndexOrThrow("updated"))
        CachedFeed(updated, buildList {
            do { add(cursor.feedArticle()) } while (cursor.moveToNext())
        })
    }

    fun content(article: FeedArticle): ArticleContent? = readableDatabase.rawQuery(
        "SELECT body,author,links FROM articles WHERE _id=? AND link=? AND body IS NOT NULL",
        arrayOf(article.id.toString(), article.link),
    ).use { cursor -> if (cursor.moveToFirst()) cursor.articleContent() else null }

    /** A failed read never enters this transaction. A successful empty result removes previous content. */
    fun replace(rows: List<FeedRow>) {
        val updated = System.currentTimeMillis()
        writableDatabase.transaction {
            delete("articles", null, null)
            for ((article, body, author, links) in rows) {
                insertOrThrow("articles", null, contentValuesOf(
                    "_id" to article.id, "source" to article.source, "title" to article.title,
                    "summary" to article.summary, "published" to article.published, "link" to article.link,
                    "icon" to article.icon, "image" to article.image, "media_version" to article.mediaVersion,
                    "inline_images" to article.inlineImages?.joinToString(",") { "${it.id}:${it.position}" },
                    "body" to body, "author" to author, "links" to links, "updated" to updated,
                ))
            }
        }
    }
}

internal suspend fun Context.cachedFeed(): CachedFeed? = withContext(Dispatchers.IO) {
    runCatching { FeedCache(this@cachedFeed).use { it.index() } }.getOrNull()
}

internal fun Cursor.field(name: String) = getColumnIndex(name).takeIf { it >= 0 }?.let(::getString)

internal fun Cursor.feedArticle(): FeedArticle {
    // Absent on legacy providers. An empty string on current providers means no inline photos.
    val inline = field("inline_images")?.take(256)?.split(',')?.mapNotNull {
        val id = it.substringBefore(':').toLongOrNull()?.takeIf { n -> n > 0 } ?: return@mapNotNull null
        InlineImage(id, it.substringAfter(':').toIntOrNull() ?: return@mapNotNull null)
    }?.distinctBy { it.id }?.sortedBy { it.position }?.take(4)
    return FeedArticle(
        id = getLong(getColumnIndexOrThrow("_id")),
        source = getString(getColumnIndexOrThrow("source")).orEmpty().take(256),
        title = getString(getColumnIndexOrThrow("title")).orEmpty().take(1024),
        summary = getString(getColumnIndexOrThrow("summary")).orEmpty().take(512),
        published = getLong(getColumnIndexOrThrow("published")),
        link = webLink(getString(getColumnIndexOrThrow("link"))).orEmpty(),
        icon = getInt(getColumnIndexOrThrow("icon")) != 0,
        image = getInt(getColumnIndexOrThrow("image")) != 0,
        mediaVersion = field("media_version")?.toLongOrNull() ?: 0L,
        inlineImages = inline,
    )
}

internal fun Cursor.articleContent(): ArticleContent {
    val body = field("body").orEmpty().take(32_000)
    return ArticleContent(body, field("author").orEmpty().take(512), articleLinks(field("links"), body))
}
