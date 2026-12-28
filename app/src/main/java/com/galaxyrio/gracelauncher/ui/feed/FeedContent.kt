@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.galaxyrio.gracelauncher.ui.feed

import android.icu.text.RelativeDateTimeFormatter
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.*
import com.galaxyrio.gracelauncher.ui.home.rememberHomeTime
import com.galaxyrio.gracelauncher.ui.theme.rememberAppFontFamily
import kotlinx.coroutines.flow.collectLatest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private data class Index(val extension: LauncherExtension?, val articles: List<FeedArticle>?, val updated: Long)

@Composable
internal fun FeedContent(
    settings: FeedScreenSettings, enabled: Boolean, editingLayout: Boolean,
    modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var retry by remember { mutableIntStateOf(0) }
    // Prepare the local index before the first swipe. Offscreen pages never start the extension.
    val index by produceState<Index?>(null, owner, enabled, editingLayout, settings.enabled, settings.syncIntervalMinutes, retry) {
        if (!settings.enabled || editingLayout) return@produceState
        if (value == null) context.cachedFeed()?.let { value = Index(null, it.articles, it.updated) }
        if (!enabled) return@produceState
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            context.installedExtensions().collectLatest { installed ->
                val feed = installed.firstOrNull { it.packageName == FeedPackage }
                val previous = value?.articles?.takeIf { it.isNotEmpty() }
                if (feed == null) value = Index(null, previous, 0L)
                else context.feedArticles(settings.syncIntervalMinutes, value?.updated ?: 0L).collect { fresh ->
                    value = if (fresh == null) Index(feed, value?.articles?.takeIf { it.isNotEmpty() }, 0L)
                        else Index(feed, fresh, if (fresh.isEmpty()) 0L else System.currentTimeMillis())
                }
            }
        }
    }
    val current = index
    val now by rememberHomeTime()
    val zone = ZoneId.systemDefault()
    val today = now.atZone(zone).toLocalDate()
    val days = remember(current?.articles, zone) {
        current?.articles.orEmpty().groupBy { article ->
            article.published.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        }
    }
    val direction = LocalLayoutDirection.current
    Box(modifier) {
        LazyColumn(Modifier.fillMaxSize().testTag("feed_list"),
            contentPadding = PaddingValues(
                start = contentPadding.calculateStartPadding(direction) + 16.dp,
                end = contentPadding.calculateEndPadding(direction) + 16.dp,
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap), userScrollEnabled = enabled) {
            when {
                editingLayout -> item { FeedCard(sampleFeedArticle(), settings, interactive = false) }
                current == null -> item { if (enabled) LinearProgressIndicator(Modifier.fillMaxWidth()) }
                current.articles.isNullOrEmpty() -> item {
                    val missing = current.extension == null
                    val failed = !missing && current.articles == null
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().testTag("feed_empty")) {
                        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (missing || failed) "Grace Feed" else stringResource(R.string.feed_empty),
                                style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(when {
                                missing -> R.string.feed_missing
                                failed -> R.string.feed_error
                                else -> R.string.feed_empty_hint
                            }), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                            if (failed) TextButton(onClick = { retry++ }, enabled = enabled) { Text(stringResource(R.string.feed_retry)) }
                            current.extension?.let { extension ->
                                FilledTonalButton(enabled = enabled, onClick = {
                                    if (!context.openExtensionSettings(extension))
                                        Toast.makeText(context, R.string.extensions_open_error, Toast.LENGTH_SHORT).show()
                                }) { Text(stringResource(R.string.feed_manage)) }
                            }
                        }
                    }
                }
                else -> days.forEach { (date, articles) ->
                    item(key = "day:$date", contentType = "date") { FeedDayHeader(date, today) }
                    itemsIndexed(articles, key = { _, article -> article.id }) { i, article ->
                        FeedCard(article, settings, enabled, i, articles.size)
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedDayHeader(date: LocalDate?, today: LocalDate) {
    val locale = LocalConfiguration.current.locales[0]
    val label = if (date == null) stringResource(R.string.feed_undated) else remember(date, today, locale) {
        val direction = when (date) {
            today -> RelativeDateTimeFormatter.Direction.THIS
            today.minusDays(1) -> RelativeDateTimeFormatter.Direction.LAST
            else -> null
        }
        if (direction == null) date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
        else RelativeDateTimeFormatter.getInstance(locale).format(direction, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
            .replaceFirstChar { it.titlecase(locale) }
    }
    val colors = MaterialTheme.colorScheme
    Text(label, Modifier.padding(top = 10.dp, bottom = 6.dp)
        .background(colors.surface.copy(alpha = .9f), CircleShape).padding(horizontal = 12.dp, vertical = 4.dp)
        .semantics { heading() }, color = colors.onSurface, style = MaterialTheme.typography.titleSmall)
}

@Composable
internal fun sampleFeedArticle(): FeedArticle {
    val summary = stringResource(R.string.feed_sample_summary)
    return FeedArticle(0, stringResource(R.string.feed_sample_source), stringResource(R.string.feed_sample_title),
        summary, 0L, "", icon = false, image = true, sampleBody = summary + "\n\n" + stringResource(R.string.feed_sample_more))
}

@Composable
internal fun FeedScreenSettings.style(field: FeedText, weight: FontWeight = FontWeight.Normal, spacing: Float = 1.4f): TextStyle {
    val type = text(field)
    return TextStyle(fontFamily = rememberAppFontFamily(type.fontId), fontWeight = weight,
        fontSize = type.size.sp, lineHeight = (type.size * spacing).sp)
}

@Composable
internal fun FeedArticle.timestamp(full: Boolean = false): String {
    if (sampleBody == null && published <= 0) return ""
    val locale = LocalConfiguration.current.locales[0]
    val zone = ZoneId.systemDefault()
    val use24 = DateFormat.is24HourFormat(LocalContext.current)
    return remember(published, sampleBody, locale, zone, use24, full) {
        val value = if (sampleBody == null) Instant.ofEpochMilli(published).atZone(zone)
            else LocalDate.now(zone).atTime(11, 27).atZone(zone)
        val time = value.format(DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a", locale))
        if (full) value.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)) + " " + time
        else time
    }
}

@Composable
internal fun FeedImage(article: FeedArticle, modifier: Modifier, active: Boolean, icon: Boolean = false,
    full: Boolean = false, inlineId: Long? = null) {
    val context = LocalContext.current
    val cached by key(article, inlineId, icon, full) {
        produceState<ImageBitmap?>(null, active) {
            if (active && value == null && article.sampleBody == null &&
                (if (icon) article.icon else article.image || inlineId != null)) {
                value = context.readFeedImage(article, icon, if (icon) 80 else if (full) 1024 else 320, inlineId)
            }
        }
    }
    val painter = when {
        icon && cached == null -> null
        article.sampleBody != null -> painterResource(R.drawable.feed_lake)
        else -> cached?.let { BitmapPainter(it) }
    }
    if (painter != null) {
        val bitmap = cached
        val sized = if (full && bitmap != null) modifier.aspectRatio(bitmap.width.toFloat() / bitmap.height) else modifier
        Image(painter, contentDescription = null, modifier = sized, contentScale = ContentScale.Crop)
    }
    else if (icon) {
        val initial = remember(article.source) {
            val name = article.source.trim().ifEmpty { "?" }
            val end = android.icu.text.BreakIterator.getCharacterInstance().apply { setText(name) }.next()
            name.substring(0, end)
        }
        Box(modifier.background(MaterialTheme.colorScheme.tertiaryContainer), contentAlignment = Alignment.Center) {
            Text(initial, color = MaterialTheme.colorScheme.onTertiaryContainer, fontSize = 12.sp, maxLines = 1)
        }
    } else if (!full) Spacer(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest))
}

@Composable
internal fun FeedCard(article: FeedArticle, settings: FeedScreenSettings, interactive: Boolean = true,
    index: Int = 0, count: Int = 1) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var origin by remember(article.id, interactive) { mutableStateOf<Rect?>(null) }
    val title = FeedText.Title !in settings.hidden
    val excerpt = FeedText.Summary !in settings.hidden && article.summary.isNotBlank()
    val source = FeedText.Source !in settings.hidden
    val time = FeedText.Time !in settings.hidden && (article.published > 0 || article.sampleBody != null)
    val cover = settings.showCover && article.image
    Surface(onClick = {
        if (settings.directOpenOriginal && article.sampleBody == null && article.link.isNotBlank()) {
            val opened = if (settings.useBrowserForOriginal) context.openWebLink(article.link)
                else context.showOriginal(article)
            if (opened) return@Surface
        }
        origin = bounds
    }, enabled = interactive, shape = ListItemDefaults.segmentedShapes(index, count).shape,
        color = colors.surfaceContainerHigh, contentColor = colors.onSurface,
        modifier = Modifier.fillMaxWidth().testTag("feed_card:${article.id}")
            .onGloballyPositioned { bounds = it.boundsInWindow(clipBounds = false) }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (settings.sourceIcon || source || time) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (settings.sourceIcon) FeedImage(article, Modifier.size(22.dp).clip(CircleShape), interactive, icon = true)
                if (source) Text(article.source, Modifier.weight(1f), color = colors.primary,
                    style = settings.style(FeedText.Source, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                else Spacer(Modifier.weight(1f))
                if (time) Text(article.timestamp(),
                    style = settings.style(FeedText.Time), color = colors.onSurfaceVariant, maxLines = 1)
            }
            val showTitle = title || (!source && !excerpt && !time && !cover && !settings.sourceIcon)
            if (showTitle || excerpt || cover) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (showTitle)
                        Text(article.title, style = settings.style(FeedText.Title, FontWeight.SemiBold, 1.28f),
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (excerpt) Text(article.summary, style = settings.style(FeedText.Summary), color = colors.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (cover) FeedImage(article, Modifier.size(settings.coverSize.dp).clip(RoundedCornerShape(18.dp)), interactive)
            }
        }
    }
    origin?.let { ArticleDialog(article, settings, it) { origin = null } }
}
