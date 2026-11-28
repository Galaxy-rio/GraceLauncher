package com.galaxyrio.gracelauncher.data

import org.json.JSONArray
import org.json.JSONObject

enum class SearchEngine(val id: String, val urlTemplate: String? = null) {
    Google("google", "https://www.google.com/search?q={query}"),
    Bing("bing", "https://www.bing.com/search?q={query}"),
    Sogou("sogou", "https://www.sogou.com/web?query={query}"),
    DuckDuckGo("duckduckgo", "https://duckduckgo.com/?q={query}"),
    Qwant("qwant", "https://www.qwant.com/?q={query}"),
    Startpage("startpage", "https://www.startpage.com/sp/search?query={query}"),
    Custom("custom"),
}

data class SearchSettings(
    val enabled: Boolean = true,
    val suggestions: Boolean = true,
    val contacts: Boolean = false,
    val fuzzy: Boolean = true,
    val internet: Boolean = false,
    val hiddenApps: Boolean = true,
    val shortcuts: Boolean = true,
    val recentAppKeys: List<String> = emptyList(),
    val appUseCounts: Map<String, Int> = emptyMap(),
    val customShortcuts: List<CustomShortcut> = emptyList(),
    val engine: SearchEngine = SearchEngine.Google,
    val customEngineName: String = "",
    val customEngineUrl: String = "",
) {
    fun recordApp(key: String): SearchSettings {
        val keys = (listOf(key) + recentAppKeys).distinct().take(20)
        val counts = (appUseCounts + (key to ((appUseCounts[key] ?: 0) + 1)))
            .entries.sortedByDescending { it.value }.take(100).associate { it.key to it.value }
        return copy(recentAppKeys = keys, appUseCounts = counts)
    }

    fun encode(): String {
        val counts = JSONObject()
        appUseCounts.forEach { (key, count) -> counts.put(key, count) }
        val custom = JSONArray()
        customShortcuts.forEach { custom.put(JSONObject().put("name", it.name).put("target", it.target)) }
        return JSONObject().put("enabled", enabled).put("suggestions", suggestions)
            .put("contacts", contacts).put("fuzzy", fuzzy).put("internet", internet).put("hiddenApps", hiddenApps)
            .put("shortcuts", shortcuts)
            .put("recentApps", JSONArray(recentAppKeys.distinct().take(20)))
            .put("appUseCounts", counts).put("customShortcuts", custom)
            .put("engine", engine.id).put("customEngineName", customEngineName).put("customEngineUrl", customEngineUrl).toString()
    }

    companion object {
        fun decode(value: String?): SearchSettings = runCatching {
            if (value == null) return SearchSettings()
            val json = JSONObject(value)
            val recent = json.optJSONArray("recentApps") ?: JSONArray()
            val countsJson = json.optJSONObject("appUseCounts")
            val counts = buildMap<String, Int> {
                countsJson?.keys()?.forEach { key -> countsJson.optInt(key, 0).takeIf { it > 0 }?.let { put(key, it) } }
            }
            val customJson = json.optJSONArray("customShortcuts") ?: JSONArray()
            val custom = (0 until customJson.length()).mapNotNull { index ->
                val item = customJson.optJSONObject(index) ?: return@mapNotNull null
                val name = item.optString("name").trim()
                val target = item.optString("target").trim()
                if (name.isEmpty() || target.isEmpty()) null else CustomShortcut(name, target)
            }
            SearchSettings(
                enabled = json.optBoolean("enabled", true), suggestions = json.optBoolean("suggestions", true),
                contacts = json.optBoolean("contacts", false), fuzzy = json.optBoolean("fuzzy", true),
                internet = json.optBoolean("internet", false), hiddenApps = json.optBoolean("hiddenApps", true),
                shortcuts = json.optBoolean("shortcuts", true),
                recentAppKeys = (0 until recent.length()).mapNotNull { (recent.opt(it) as? String)?.takeIf(String::isNotBlank) }.distinct().take(20),
                appUseCounts = counts, customShortcuts = custom,
                engine = SearchEngine.entries.firstOrNull { it.id == json.optString("engine") } ?: SearchEngine.Google,
                customEngineName = json.optString("customEngineName", ""),
                customEngineUrl = json.optString("customEngineUrl", ""),
            )
        }.getOrDefault(SearchSettings())
    }
}
