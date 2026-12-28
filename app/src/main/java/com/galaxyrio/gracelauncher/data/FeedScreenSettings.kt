package com.galaxyrio.gracelauncher.data

import org.json.JSONObject

enum class FeedText(val defaultSize: Int) {
    Title(17), Summary(14), Source(13), Time(12), ReaderTitle(26), Body(18)
}

/** Feed display and local sync preferences. Grace Feed manages accounts and fetches subscriptions. */
data class FeedScreenSettings(
    val enabled: Boolean = false,
    val swipeToOpen: Boolean = true,
    val directOpenOriginal: Boolean = false,
    val useBrowserForOriginal: Boolean = false,
    val syncIntervalMinutes: Int = 0,
    val alignWithHome: Boolean = false,
    val topOffsetDp: Float = 0f,
    val hidden: Set<FeedText> = emptySet(),
    val typography: Map<FeedText, ListTextAppearance> = emptyMap(),
    val sourceIcon: Boolean = true,
    val showCover: Boolean = true,
    val coverSize: Int = 76,
    val readerImages: Boolean = true,
    val lineHeight: Int = 160,
    val emphasizeWords: Boolean = false,
    val prefixLength: Int = 2,
) {
    fun text(field: FeedText) = typography[field] ?: ListTextAppearance(size = field.defaultSize)

    internal fun withoutFonts(ids: Set<String>) = copy(typography = typography.mapValues { it.value.withoutFonts(ids) })

    fun encode(): String = JSONObject().apply {
        put("enabled", enabled)
        put("swipeToOpen", swipeToOpen)
        put("directOpenOriginal", directOpenOriginal)
        put("useBrowserForOriginal", useBrowserForOriginal)
        put("syncIntervalMinutes", normalizedInterval(syncIntervalMinutes))
        put("alignWithHome", alignWithHome)
        put("topOffsetDp", normalizedOffset(topOffsetDp))
        put("hidden", JSONObject().apply { hidden.forEach { put(it.name, true) } })
        put("typography", JSONObject().apply { typography.forEach { (field, style) -> put(field.name, style.normalized().json()) } })
        put("sourceIcon", sourceIcon)
        put("showCover", showCover)
        put("coverSize", coverSize)
        put("readerImages", readerImages)
        put("lineHeight", lineHeight)
        put("emphasizeWords", emphasizeWords)
        put("prefixLength", prefixLength)
    }.toString()

    companion object {
        // Zero follows Grace Feed's local change notifications.
        internal val SyncIntervalOptions = listOf(0, 15, 30, 60, 180, 360, 720, 1440)
        private fun normalizedInterval(minutes: Int) = if (minutes in SyncIntervalOptions) minutes else 0

        internal const val MaxTopOffsetDp = 1200f
        private fun normalizedOffset(value: Float) = if (value.isFinite()) value.coerceIn(0f, MaxTopOffsetDp) else 0f

        fun decode(json: String?): FeedScreenSettings = runCatching {
            val data = JSONObject(json ?: "{}")
            val hidden = data.optJSONObject("hidden")
            val styles = data.optJSONObject("typography")
            FeedScreenSettings(
                enabled = data.optBoolean("enabled", false),
                swipeToOpen = data.optBoolean("swipeToOpen", true),
                directOpenOriginal = data.optBoolean("directOpenOriginal", false),
                useBrowserForOriginal = data.optBoolean("useBrowserForOriginal", false),
                syncIntervalMinutes = normalizedInterval(data.optInt("syncIntervalMinutes", 0)),
                alignWithHome = data.optBoolean("alignWithHome", false),
                topOffsetDp = normalizedOffset(data.optDouble("topOffsetDp", 0.0).toFloat()),
                hidden = FeedText.entries.filterTo(mutableSetOf()) { hidden?.optBoolean(it.name) == true },
                typography = buildMap {
                    FeedText.entries.forEach { field ->
                        styles?.optJSONObject(field.name)?.let { put(field, ListTextAppearance.decode(it, field.defaultSize)) }
                    }
                },
                sourceIcon = data.optBoolean("sourceIcon", true),
                showCover = data.optBoolean("showCover", true),
                coverSize = data.optInt("coverSize", 76).coerceIn(40, 128),
                readerImages = data.optBoolean("readerImages", true),
                lineHeight = data.optInt("lineHeight", 160).coerceIn(110, 220),
                emphasizeWords = data.optBoolean("emphasizeWords"),
                prefixLength = data.optInt("prefixLength", 2).coerceIn(1, 5),
            )
        }.getOrDefault(FeedScreenSettings())
    }
}
