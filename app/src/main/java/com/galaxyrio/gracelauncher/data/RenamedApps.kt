package com.galaxyrio.gracelauncher.data

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

private val NonAppPrefixes = listOf("folder:", "widget:", "grace:", "shortcut:")

/** Activity keys only: "com.example/Main", optionally behind "profile:<serial>:". */
internal fun isAppKey(key: String): Boolean {
    val component = if (key.startsWith("profile:")) key.substringAfter(':').substringAfter(':', "") else key
    return '/' in component && NonAppPrefixes.none { component.startsWith(it) } &&
        component != HomeContentKey && component != WidgetScreenKey &&
        component != AgendaWidgetKey && component != AgendaWidgetDraftKey
}

/**
 * Saved app keys whose activity is gone, mapped to the only launcher activity left in the same package and profile.
 * Require one missing and one installed activity. Several old entries cannot safely
 * donate their different icons, labels and pop-ups to the same new activity.
 */
internal fun renamedAppKeys(saved: Iterable<String>, installed: Collection<String>): Map<String, String> {
    // "profile:7:com.example/Main" -> "profile:7:com.example"
    val byPackage = installed.filter(::isAppKey).groupBy { it.substringBefore('/') }
    val present = installed.toSet()
    val missing = saved.filter { it !in present && isAppKey(it) }.distinct().groupBy { it.substringBefore('/') }
    return buildMap {
        for ((pkg, keys) in missing) {
            val old = keys.singleOrNull() ?: continue
            val new = byPackage[pkg]?.singleOrNull() ?: continue
            put(old, new)
        }
    }
}

/** Every app key saved in the settings, so an app that is only used by one of them is followed too. */
internal fun LauncherSettings.savedAppKeys(): List<String> =
    listOfNotNull(mediaAppKey, clockAppKey, weatherConnection.appKey) +
        appCategories.orEmpty().flatMap { it.itemKeys } +
        listOf(graceButton, homeGestures).flatMap { gestures ->
            GraceButtonGesture.entries.mapNotNull { gestures.target(it).itemKey }
        } +
        privateSpace.appOrder + workProfile.appOrder +
        search.recentAppKeys + search.appUseCounts.keys + search.customShortcuts.mapNotNull { it.appKey }

/** Replaces whole app keys in a stored value: the value itself, or any string inside JSON, also as an "app:" target. */
internal fun renameValue(value: String, renames: Map<String, String>): String {
    // JSON escapes '/', so look for the package part.
    if (renames.keys.none { it.substringBefore('/') in value }) return value
    renames[value]?.let { return it }
    val start = value.trimStart().firstOrNull()
    if (start != '{' && start != '[') return value
    val parsed = runCatching { JSONTokener(value).nextValue() }.getOrNull() ?: return value
    var changed = false
    fun walk(node: Any?, field: String? = null): Any? = when (node) {
        is JSONObject -> JSONObject().also { out ->
            node.keys().forEach { k ->
                val key = walk(k) as String
                if (field == "appUseCounts" && out.has(key)) {
                    // History is additive, regardless of which activity appeared first in the JSON.
                    val total = out.optInt(key).toLong() + node.optInt(k)
                    out.put(key, total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                } else if (key == k || !node.has(key) || field == "appUseCounts") {
                    out.put(key, walk(node.get(k), k))
                }
            }
        }
        is JSONArray -> JSONArray().also { out ->
            // Keep the first position (most recent for search). Other arrays, including
            // multiple custom shortcuts pointing at the same app, are not ordered app keys.
            val seen = when (field) {
                "recentApps", "appOrder", "homeOrder", "items" -> mutableSetOf<String>()
                else -> null
            }
            for (i in 0 until node.length()) {
                val entry = walk(node.get(i))
                if (entry !is String || seen == null || seen.add(entry)) out.put(entry)
            }
        }
        is String -> when (field) {
            // A user-entered name or a widget's provider is not a launcher activity reference.
            "name", "widgetLabel", "widgetProvider", "customEngineName" -> node
            else -> renames[node] ?: renames[node.removePrefix("app:")]?.let { "app:$it" } ?: node
        }.also { if (it != node) changed = true }
        else -> node
    }
    val result = walk(parsed)
    return if (changed) result.toString() else value
}
