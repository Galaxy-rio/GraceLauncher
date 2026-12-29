package com.galaxyrio.gracelauncher.data

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class SearchPolicyTest {

    @Test fun onlyCopyAddressesMatchingTheSelectedFileSource() {
        val cloud = SearchFile("cloud", "token", "文件.txt", "Cloud · /docs", "text/plain", 4, 0, false)
        assertFalse(cloud.canCopy)
        assertTrue(cloud.acceptsAddress("https://files.example.org/f/123"))
        assertTrue(cloud.acceptsAddress("http://127.0.0.1:8800/dav/%E6%96%87%E4%BB%B6.txt"))
        for (bad in listOf("file:///path", "intent://server/", "/local", "https:///missing-host",
            "https://user:pass@example.org/f/123", "https://files.example.org/file?token=secret",
            "https://files.example.org/\nnew-line", "https://files.example.org/" + "x".repeat(16384))) {
            assertFalse(cloud.acceptsAddress(bad))
        }
        val local = cloud.copy(source = "files")
        assertTrue(local.acceptsAddress("/storage/emulated/0/Download/文件 1.txt"))
        assertFalse(local.acceptsAddress("Download/文件.txt"))
        assertFalse(local.acceptsAddress("//files.example.org/file"))
        assertFalse(local.acceptsAddress("https://files.example.org/file"))
    }

    @Test fun suggestionsRequireAnExplicitWebFilterOrConfirmedLocalMiss() {
        val all = SearchCategory.All
        assertFalse(allowSuggestions("grace", all, false, false))
        assertFalse(allowSuggestions("grace", all, true, true))
        assertTrue(allowSuggestions("安卓", all, true, false))
        assertTrue(allowSuggestions("grace", SearchCategory.Web, false, true))
        for (filter in SearchCategory.entries - all - SearchCategory.Web)
            assertFalse(allowSuggestions("grace", filter, true, false))
        for (text in listOf("12345678", "+86 130-1234", "hey@example.org", "Documents/a", "a.pdf", "https://example.com")) {
            assertFalse(text, allowSuggestions(text, all, true, false))
        }
        assertFalse(allowCloudLookup("10 USD to CNY"))
        assertTrue(allowCloudLookup("contract.pdf"))
    }

    @Test fun searchesOnlyTheSnapshotAndPreservesRecurringOccurrences() {
        val first = ScheduleEvent(1, "Project briefing", Instant.EPOCH, Instant.EPOCH.plusSeconds(600),
            false, "Room 109", null)
        val next = first.copy(startsAt = first.startsAt.plusSeconds(86400))
        val index = EventSearchIndex(listOf(next, first, first))
        assertEquals(listOf(first, next), index.matches(SearchQuery("109", false)))
        assertEquals(listOf(first, next), index.matches(SearchQuery("brief", false)))
        assertTrue(index.matches(SearchQuery("missing", false)).isEmpty())
    }
}
