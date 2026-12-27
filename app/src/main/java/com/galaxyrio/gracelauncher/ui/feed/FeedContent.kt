package com.galaxyrio.gracelauncher.ui.feed

import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import com.galaxyrio.gracelauncher.ui.theme.rememberAppFontFamily
import kotlinx.coroutines.flow.collectLatest

private data class Index(val extension: LauncherExtension?, val articles: List<FeedArticle>?)

@Composable
internal fun FeedContent(
    settings: FeedScreenSettings, enabled: Boolean, editingLayout: Boolean,
    modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var retry by remember { mutableIntStateOf(0) }
    // Keep the last frame during horizontal paging. Offscreen pages never start the extension.
    val index by produceState<Index?>(null, owner, enabled, settings.enabled, retry) {
        if (!enabled || !settings.enabled) return@produceState
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            context.installedExtensions().collectLatest { installed ->
                val feed = installed.firstOrNull { it.packageName == FeedPackage }
                if (feed == null) value = Index(null, null)
                else context.feedArticles().collect { value = Index(feed, it) }
            }
        }
    }
    val current = index
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxSize().testTag("feed_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), userScrollEnabled = enabled) {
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
                else -> items(current.articles, key = { it.id }) { FeedCard(it, settings, enabled) }
            }
        }
    }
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
internal fun FeedArticle.timestamp(): String {
    if (sampleBody != null) return "11:27"
    if (published <= 0) return ""
    val flags = if (DateUtils.isToday(published)) DateUtils.FORMAT_SHOW_TIME
        else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
    return DateUtils.formatDateTime(LocalContext.current, published, flags)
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
internal fun FeedCard(article: FeedArticle, settings: FeedScreenSettings, interactive: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    var bounds by remember { mutableStateOf(Rect.Zero) }
    var origin by remember(article.id) { mutableStateOf<Rect?>(null) }
    val title = FeedText.Title !in settings.hidden
    val excerpt = FeedText.Summary !in settings.hidden && article.summary.isNotBlank()
    val source = FeedText.Source !in settings.hidden
    val time = FeedText.Time !in settings.hidden && (article.published > 0 || article.sampleBody != null)
    val cover = settings.showCover && article.image
    Surface(onClick = { origin = bounds }, enabled = interactive, shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainerHigh, contentColor = colors.onSurface,
        modifier = Modifier.fillMaxWidth().testTag("feed_card:${article.id}")
            .onGloballyPositioned { bounds = it.boundsInWindow(clipBounds = false) }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (source || time) Row(verticalAlignment = Alignment.CenterVertically) {
                if (settings.sourceIcon) Spacer(Modifier.width(32.dp))
                if (source) Text(article.source, Modifier.weight(1f), color = colors.primary,
                    style = settings.style(FeedText.Source, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                else Spacer(Modifier.weight(1f))
                if (time) Text(article.timestamp(), Modifier.padding(start = 8.dp),
                    style = settings.style(FeedText.Time), color = colors.onSurfaceVariant, maxLines = 1)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (settings.sourceIcon) FeedImage(article, Modifier.size(22.dp).clip(CircleShape), interactive, icon = true)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (title || (!source && !excerpt && !time && !cover && !settings.sourceIcon))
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
