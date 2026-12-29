package com.galaxyrio.gracelauncher.data

private val privateTerm = Regex("""@|[/\\]|^\s*[+()\d][()\d .:\-]*$|\.(?:[a-zA-Z]{1,8}|7z)\s*$""")

internal fun allowCloudLookup(text: String): Boolean =
    text.length >= 2 && '@' !in text && "://" !in text && !text.startsWith('/') &&
        !text.all { it.isDigit() || it in "+():- ./" } && !SearchTools.isCurrencyQuery(text)

/** Explicit web searches are allowed to include things we never auto-complete in All. */
internal fun allowSuggestions(
    text: String, category: SearchCategory, localComplete: Boolean, hasMatches: Boolean,
): Boolean {
    if (text.isBlank() || text.length > 256 || text.any(Char::isISOControl)) return false
    return when (category) {
        SearchCategory.Web -> true
        SearchCategory.All -> localComplete && !hasMatches && text.length >= 2 && !privateTerm.containsMatchIn(text)
        else -> false
    }
}

internal class EventSearchIndex(events: List<ScheduleEvent>) {
    private val entries = events.distinctBy { it.id to it.startsAt }.map {
        Triple(it, SearchName(it.title), it.location?.takeIf(String::isNotBlank)?.let(::SearchName))
    }

    fun matches(query: SearchQuery): List<ScheduleEvent> =
        entries.mapNotNull { (event, title, location) ->
            val score = title.score(query) ?: location?.score(query)?.plus(10) ?: return@mapNotNull null
            score to event
        }.sortedWith(compareBy<Pair<Int, ScheduleEvent>> { it.first }.thenBy { it.second.startsAt })
            .map { it.second }
}
