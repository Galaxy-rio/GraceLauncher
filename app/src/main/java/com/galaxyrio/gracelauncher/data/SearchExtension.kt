package com.galaxyrio.gracelauncher.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import java.net.URI
import kotlin.coroutines.resume

internal const val SearchPackage = "com.galaxyrio.gracelauncher.search"
private const val authority = "$SearchPackage.provider"
private val root = Uri.parse("content://$authority")
private val capabilityUri = root.buildUpon().appendPath("capabilities").build()

internal data class SearchAccess(
    val network: Boolean = false,
    val files: Boolean = false,
    val cloud: Boolean = false,
)

internal data class SearchFile(
    val source: String, val id: String, val name: String, val folder: String,
    val mime: String, val size: Long, val modified: Long, val directory: Boolean,
    val canCopy: Boolean = false,
) {
    fun acceptsAddress(value: String): Boolean {
        if (value.length !in 1..16384 || value.any(Char::isISOControl)) return false
        return when (source) {
            "files" -> value.startsWith('/') && !value.startsWith("//")
            "cloud" -> {
                val uri = runCatching { URI(value) }.getOrNull() ?: return false
                (uri.scheme == "https" || uri.scheme == "http") && !uri.host.isNullOrBlank() &&
                    uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null
            }
            else -> false
        }
    }
}

/** A search opt-in belongs to this installation. A newly installed fork must be enabled again. */
@Suppress("DEPRECATION")
internal fun Context.searchInstallation(): Long? = runCatching {
    if (packageManager.resolveContentProvider(authority, 0)?.packageName != SearchPackage) return null
    packageManager.getPackageInfo(SearchPackage, 0).firstInstallTime
}.getOrNull()

internal class SearchExtension(context: Context) {
    private val app = context.applicationContext
    private val preferences = LauncherPreferences(app)
    private val resolver = app.contentResolver

    // Re-query on resume (including a return from Android's special access page), live
    // permission changes, and package replacement. A disabled extension is never started.
    @OptIn(ExperimentalCoroutinesApi::class)
    fun access(): Flow<SearchAccess> = callbackFlow {
        val prefs = app.getSharedPreferences(LauncherPreferences.FILE_NAME, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key.startsWith("extension:$SearchPackage")) trySend(Unit)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.data?.schemeSpecificPart == SearchPackage) trySend(Unit)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        trySend(Unit)
        awaitClose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
            app.unregisterReceiver(receiver)
        }
    }.conflate().flatMapLatest {
        if (!preferences.isExtensionEnabled(SearchPackage)) return@flatMapLatest flowOf(SearchAccess())
        callbackFlow {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { trySend(Unit) }
            }
            runCatching { resolver.registerContentObserver(capabilityUri, false, observer) }
            trySend(Unit)
            awaitClose { resolver.unregisterContentObserver(observer) }
        }.conflate().mapLatest {
            read("capabilities", limit = 1) {
                val network = flag("network")
                SearchAccess(network, flag("files"), network && flag("cloud"))
            }?.firstOrNull() ?: SearchAccess()
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun files(query: String, cloud: Boolean): List<SearchFile>? {
        val source = if (cloud) "cloud" else "files"
        return read(source, arrayOf(query, ""), 10) {
            SearchFile(source, field("id", 1024), field("name", 512), field("folder", 512),
                field("mime", 128), getLong(getColumnIndexOrThrow("size")),
                getLong(getColumnIndexOrThrow("modified")), flag("directory"),
                canCopy = getColumnIndex("can_copy").let { it >= 0 && getInt(it) == 1 })
        }?.filter { it.id.isNotBlank() && it.name.isNotBlank() }?.distinctBy { it.id }
    }

    // Resolve only the selected token. Display folders can be shortened or include account labels.
    suspend fun address(file: SearchFile): String? {
        if (!file.canCopy) return null
        return read("address", arrayOf(file.source, file.id), limit = 2) {
            getString(getColumnIndexOrThrow("address"))
        }?.singleOrNull()?.takeIf(file::acceptsAddress)
    }

    suspend fun suggestions(query: String, engine: SearchEngine): List<String>? =
        read("suggestions", arrayOf(query, engine.id), 10) { field("text", 256).trim() }
            ?.filter { it.isNotEmpty() && !it.equals(query, true) && it.none(Char::isISOControl) }
            ?.distinctBy { it.lowercase() }?.take(5)

    // Exchange rates are a common table. No part of the user's calculation leaves the launcher.
    suspend fun rates(): List<CurrencyRate>? = read("rates", limit = 256) {
        CurrencyRate(field("code", 3), getDouble(getColumnIndexOrThrow("rate")), field("date", 10))
    }?.filter { it.rate.isFinite() && it.rate > 0 && it.code.length == 3 }

    fun open(context: Context, file: SearchFile): Boolean = runCatching {
        if (!preferences.isExtensionEnabled(SearchPackage)) return false
        context.startActivity(Intent().setClassName(SearchPackage, "$SearchPackage.OpenFileActivity")
            .putExtra("source", file.source).putExtra("id", file.id))
        true
    }.getOrDefault(false)

    // Null means unavailable. In particular a failed file query must never be treated as
    // proof of an empty local search and cause the same query to be sent to a web service.
    private suspend fun <T> read(
        path: String, args: Array<String>? = null, limit: Int, row: Cursor.() -> T,
    ): List<T>? = withContext(Dispatchers.IO) {
        if (!preferences.isExtensionEnabled(SearchPackage)) return@withContext null
        val uri = root.buildUpon().appendPath(path).build()
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            val result = try {
                resolver.query(uri, null, null, args, null, signal)?.use { cursor ->
                    buildList<T> {
                        while (size < limit && continuation.isActive && cursor.moveToNext()) add(cursor.row())
                    }
                }
            } catch (_: RuntimeException) {
                null
            }
            continuation.resume(result)
        }
    }
}

private fun Cursor.flag(column: String) = getInt(getColumnIndexOrThrow(column)) == 1
private fun Cursor.field(column: String, max: Int) = getString(getColumnIndexOrThrow(column)).orEmpty().take(max)
