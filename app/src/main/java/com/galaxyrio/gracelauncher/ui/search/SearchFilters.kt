package com.galaxyrio.gracelauncher.ui.search

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.*
import com.galaxyrio.gracelauncher.ui.theme.WithoutFontShadow
import kotlinx.coroutines.delay

@Composable
internal fun rememberSearchAccess(): SearchAccess {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateAsState()
    if (state != Lifecycle.State.RESUMED) return SearchAccess()
    return remember(context) { SearchExtension(context).access() }.collectAsStateWithLifecycle(SearchAccess()).value
}

@Composable
internal fun categoryLabel(category: SearchCategory) = stringResource(when (category) {
    SearchCategory.All -> R.string.search_cat_all
    SearchCategory.Apps -> R.string.search_cat_apps
    SearchCategory.Shortcuts -> R.string.search_cat_shortcuts
    SearchCategory.Calendar -> R.string.search_cat_calendar
    SearchCategory.Contacts -> R.string.search_cat_contacts
    SearchCategory.Tools -> R.string.search_cat_tools
    SearchCategory.Files -> R.string.search_cat_files
    SearchCategory.Cloud -> R.string.search_cat_cloud
    SearchCategory.Web -> R.string.search_cat_web
})

internal fun SearchSettings.categories(access: SearchAccess, hasContacts: Boolean, hasCalendar: Boolean) =
    filterOrder.filter {
        when (it) {
            SearchCategory.All, SearchCategory.Apps -> true
            SearchCategory.Contacts -> contacts && hasContacts
            SearchCategory.Calendar -> calendar && hasCalendar
            SearchCategory.Shortcuts -> shortcuts
            SearchCategory.Tools -> calculator || units || quickActions || (access.network && currency)
            SearchCategory.Files -> files && access.files
            SearchCategory.Cloud -> cloud && access.cloud
            SearchCategory.Web -> internet
        }
    }

@Composable
internal fun SearchFilters(
    categories: List<SearchCategory>, selected: SearchCategory, modifier: Modifier,
    onSelect: (SearchCategory) -> Unit,
) = WithoutFontShadow {
    val colors = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    // Reveal a newly selected edge chip without moving the row while the user browses.
    LaunchedEffect(selected, categories) {
        val index = categories.indexOf(selected)
        if (index < 0) return@LaunchedEffect
        val layout = list.layoutInfo
        val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
        if (item == null || item.offset < 0) {
            list.animateScrollToItem(index)
        } else {
            val end = layout.viewportEndOffset - layout.afterContentPadding
            val overflow = item.offset + item.size - end
            if (overflow > 0) list.animateScrollBy(overflow.toFloat())
        }
    }
    LazyRow(modifier.fillMaxWidth().testTag("search_filter_bar"),
        state = list,
        // Only the first and last chips need an inset. Let the rest scroll to the screen edges.
        contentPadding = PaddingValues(horizontal = SearchHorizontalInset),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(categories, key = { it.name }) { category ->
            FilterChip(
                selected = selected == category,
                onClick = { onSelect(if (selected == category) SearchCategory.All else category) },
                label = { Text(categoryLabel(category), maxLines = 1) },
                shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = colors.surfaceContainerHigh, labelColor = colors.onSurface,
                    selectedContainerColor = colors.primary, selectedLabelColor = colors.onPrimary,
                ),
                border = null, modifier = Modifier.testTag("search_filter:${category.name}"),
            )
        }
    }
}

// Keys discard the old value during composition, before the replacement request even starts.
// This also prevents an outdated file or network result being launched by the keyboard.
internal data class SearchBatch<T>(val values: List<T> = emptyList(), val pending: Boolean = false, val failed: Boolean = false)

@Composable
internal fun <T> searchBatch(
    key: Any?, debounce: Long, load: suspend () -> List<T>?,
): SearchBatch<T> {
    if (key == null) return SearchBatch()
    return key(key) {
        produceState(SearchBatch<T>(pending = true)) {
            delay(debounce)
            value = load()?.let { SearchBatch(it) } ?: SearchBatch(failed = true)
        }.value
    }
}
