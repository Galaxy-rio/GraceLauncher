package com.galaxyrio.gracelauncher.data

import android.content.Context
import android.util.AtomicFile
import androidx.annotation.WorkerThread
import androidx.core.util.writeBytes
import kotlinx.coroutines.CancellationException
import java.io.File
import java.security.MessageDigest

private const val MAX_IMAGE_BYTES = 256 * 1024
private const val MAX_CACHE_BYTES = 24L * 1024 * 1024
private val imageLock = Any()
private var syncedKeys = emptySet<String>()
private var measuredDirectory: File? = null
private var estimatedSize = 0L

// Keep URLs out of filenames. A reused article ID must never reveal an earlier feed's pictures.
private fun FeedArticle.imageKey() = MessageDigest.getInstance("SHA-256")
    .digest("$id:$mediaVersion:$link".toByteArray()).toHexString()

private inline fun <T> bestEffortImage(block: () -> T): T? = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

/** The provider may no longer be installed. Consult the private disk cache before opening its pipe. */
@WorkerThread
internal fun Context.cachedFeedImage(
    article: FeedArticle,
    icon: Boolean,
    inlineId: Long?,
    load: () -> ByteArray?,
): ByteArray? {
    val key = article.imageKey()
    val file = bestEffortImage { File(cacheDir, "feed-images/$key.$icon.$inlineId") }
    val snapshot = synchronized(imageLock) {
        val cached = bestEffortImage {
            if (file == null || file.length() !in 1L..MAX_IMAGE_BYTES.toLong()) return@bestEffortImage null
            AtomicFile(file).readFully().takeIf { it.size in 1..MAX_IMAGE_BYTES }
                ?.also { file.setLastModified(System.currentTimeMillis()) }
        }
        if (cached != null) return cached
        syncedKeys
    }

    // Loading can involve a remote process. Do not block cache hits or pruning on that call.
    val bytes = bestEffortImage(load)?.takeIf { it.size in 1..MAX_IMAGE_BYTES } ?: return null
    if (file != null) bestEffortImage {
        synchronized(imageLock) {
            // A sync may have removed this article while the provider was sending the bytes.
            if (syncedKeys !== snapshot && key !in syncedKeys) return@synchronized
            val directory = checkNotNull(file.parentFile)
            directory.mkdirs()
            AtomicFile(file).writeBytes(bytes)
            // Overestimates after a duplicate write or system eviction only trigger an earlier recount.
            estimatedSize += bytes.size
            if (measuredDirectory != directory || estimatedSize > MAX_CACHE_BYTES) directory.trimFeedImages()
        }
    }
    return bytes
}

/** Only a successful sync can evict articles. An empty snapshot deliberately clears all pictures. */
@WorkerThread
internal fun Context.pruneFeedImages(articles: List<FeedArticle>) {
    val active = articles.mapTo(hashSetOf()) { it.imageKey() }
    synchronized(imageLock) {
        syncedKeys = active
        bestEffortImage { File(cacheDir, "feed-images").trimFeedImages(active) }
    }
}

private fun File.trimFeedImages(active: Set<String>? = null) {
    val files = listFiles() ?: return
    var total = 0L
    val remaining = files.filter { file ->
        val size = file.length()
        val expired = active != null && file.name.substringBefore('.') !in active
        if (expired || size !in 1L..MAX_IMAGE_BYTES.toLong() || file.extension == "bak" || file.extension == "new") {
            file.delete()
            false
        } else {
            total += size
            true
        }
    }
    if (total > MAX_CACHE_BYTES) {
        val oldest = remaining.map { it to it.lastModified() }.sortedBy { it.second }
        for ((file, _) in oldest) {
            val size = file.length()
            if (file.delete()) total -= size
            if (total <= MAX_CACHE_BYTES) break
        }
    }
    measuredDirectory = this
    estimatedSize = total
}
