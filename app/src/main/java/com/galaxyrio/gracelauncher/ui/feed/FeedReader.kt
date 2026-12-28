package com.galaxyrio.gracelauncher.ui.feed

import android.content.Context
import android.content.Intent
import android.icu.text.BreakIterator
import android.os.Build
import android.view.Window
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.ArticleContent
import com.galaxyrio.gracelauncher.data.ArticleLink
import com.galaxyrio.gracelauncher.data.FeedArticle
import com.galaxyrio.gracelauncher.data.FeedScreenSettings
import com.galaxyrio.gracelauncher.data.FeedText
import com.galaxyrio.gracelauncher.data.inlineImages
import com.galaxyrio.gracelauncher.data.openOriginal
import com.galaxyrio.gracelauncher.data.readArticle
import com.galaxyrio.gracelauncher.platform.SearchLauncher

/** ICU word segmentation also handles languages without spaces. Count graphemes, not UTF-16 units. */
internal fun emphasizeWords(text: String, count: Int): AnnotatedString = buildAnnotatedString {
    append(text)
    val words = BreakIterator.getWordInstance().apply { setText(text) }
    val letters = BreakIterator.getCharacterInstance().apply { setText(text) }
    val bold = SpanStyle(fontWeight = FontWeight.Bold)
    var start = words.first()
    var end = words.next()
    while (end != BreakIterator.DONE) {
        if (Character.isLetterOrDigit(text.codePointAt(start))) {
            var limit = start
            repeat(count) { if (limit < end) limit = letters.following(limit).coerceIn(start, end) }
            if (limit > start) addStyle(bold, start, limit)
        }
        start = end
        end = words.next()
    }
}

@Composable
private fun BodyParagraph(text: String, settings: FeedScreenSettings, offset: Int = 0,
    links: List<ArticleLink> = emptyList(), article: FeedArticle? = null) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val styled = remember(text, settings.emphasizeWords, settings.prefixLength, offset, links, article, colors.primary, context) {
        val base = if (settings.emphasizeWords) emphasizeWords(text, settings.prefixLength) else AnnotatedString(text)
        if (links.isEmpty()) base else buildAnnotatedString {
            append(base)
            val style = TextLinkStyles(SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline,
                fontWeight = FontWeight.SemiBold))
            for (link in links) {
                val start = maxOf(link.start - offset, 0)
                val end = minOf(link.end - offset, text.length)
                if (end > start) addLink(LinkAnnotation.Url(link.url, style) {
                    if (article != null && link.url == article.link) context.showOriginal(article)
                    else context.openWebLink(link.url)
                }, start, end)
            }
        }
    }
    Text(styled, color = colors.onSurface, style = settings.style(FeedText.Body, spacing = settings.lineHeight / 100f))
}

@Composable
internal fun ReaderPreview(article: FeedArticle, settings: FeedScreenSettings) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth().testTag("feed_reader_preview")) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (FeedText.ReaderTitle !in settings.hidden)
                Text(article.title, style = settings.style(FeedText.ReaderTitle, FontWeight.Bold, 1.25f))
            BodyParagraph(article.summary, settings)
            if (settings.readerImages) FeedImage(article,
                Modifier.fillMaxWidth()
                    .height(100.dp).clip(RoundedCornerShape(16.dp)), active = true, full = true)
        }
    }
}

@Composable
internal fun ArticleDialog(article: FeedArticle, settings: FeedScreenSettings, origin: Rect, onClosed: () -> Unit) {
    var closing by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = { closing = true },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val window = (view.parent as? DialogWindowProvider)?.window
        val light = colors.surface.luminance() > .5f
        LaunchedEffect(window, light) {
            window?.apply {
                setDimAmount(0f)
                setWindowAnimations(0)
                immersiveReader(light)
            }
        }
        LaunchedEffect(closing) {
            progress.animateTo(if (closing) 0f else 1f, tween(if (closing) 280 else 380, easing = FastOutSlowInEasing))
            if (closing) onClosed()
        }
        // Use window coordinates so a card in a split pane can expand across both panes and the system bars.
        Box(Modifier.fillMaxSize().testTag("feed_reader").drawWithContent {
            val fraction = progress.value
            if (fraction == 1f) {
                drawRect(colors.surface)
                drawContent()
            } else {
                val bounds = lerp(origin, Rect(0f, 0f, size.width, size.height), fraction)
                val radius = CornerRadius(24.dp.toPx() * (1f - fraction))
                val clip = Path().apply { addRoundRect(RoundRect(bounds, radius)) }
                clipPath(clip) {
                    drawRect(lerp(colors.surfaceContainerHigh, colors.surface, fraction),
                        alpha = (fraction * 4).coerceAtMost(1f))
                    this@drawWithContent.drawContent()
                }
            }
        }) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
                val scroll = rememberLazyListState()
                val visible by remember { derivedStateOf { !scroll.canScrollBackward || !scroll.lastScrolledForward } }
                val top = WindowInsets.captionBar.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding()
                Box(Modifier.fillMaxSize().graphicsLayer {
                    alpha = ((progress.value - .18f) / .82f).coerceIn(0f, 1f)
                    translationY = origin.top * (1f - progress.value)
                }.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                    contentAlignment = Alignment.TopCenter) {
                    ArticleBody(article, settings, scroll, top + 80.dp)
                    ReaderControls(visible, top, article) { closing = true }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun Window.immersiveReader(light: Boolean) {
    WindowCompat.setDecorFitsSystemWindows(this, false)
    statusBarColor = android.graphics.Color.TRANSPARENT
    navigationBarColor = android.graphics.Color.TRANSPARENT
    navigationBarDividerColor = android.graphics.Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= 29) {
        isNavigationBarContrastEnforced = false
        isStatusBarContrastEnforced = false
    }
    WindowCompat.getInsetsController(this, decorView).apply {
        isAppearanceLightStatusBars = light
        isAppearanceLightNavigationBars = light
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.statusBars())
    }
}

internal fun Context.showOriginal(article: FeedArticle): Boolean = openOriginal(article).also {
    if (!it) Toast.makeText(this, R.string.feed_original_error, Toast.LENGTH_SHORT).show()
}

internal fun Context.openWebLink(url: String): Boolean = runCatching {
    startActivity(SearchLauncher.browserIntent(this, url.toUri()))
    true
}.getOrElse {
    Toast.makeText(this, R.string.feed_link_error, Toast.LENGTH_SHORT).show()
    false
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReaderControls(visible: Boolean, top: Dp, article: FeedArticle?, onBack: () -> Unit) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val colors = ButtonDefaults.filledTonalButtonColors(
        containerColor = scheme.surfaceContainerHigh, contentColor = scheme.onSurface,
    )
    AnimatedVisibility(visible, enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it }) {
        Row(Modifier.fillMaxWidth().padding(top = top + 12.dp, start = 16.dp, end = 16.dp)
            .testTag("feed_reader_controls"), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = onBack, colors = colors, shape = CircleShape, contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(48.dp).testTag("feed_reader_back")) {
                Icon(painterResource(R.drawable.ms_arrow_back), stringResource(R.string.settings_back))
            }
            Spacer(Modifier.weight(1f))
            if (article != null && article.link.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                    FilledTonalButton(onClick = { context.shareArticle(article) }, colors = colors,
                        shape = ButtonGroupDefaults.connectedLeadingButtonShapes().shape, contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(52.dp, 48.dp).testTag("feed_reader_share")) {
                        Icon(painterResource(R.drawable.feed_share), stringResource(R.string.feed_share))
                    }
                    FilledTonalButton(onClick = { context.showOriginal(article) }, colors = colors,
                        shape = ButtonGroupDefaults.connectedTrailingButtonShapes().shape, contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(52.dp, 48.dp).testTag("feed_reader_original")) {
                        Icon(painterResource(R.drawable.feed_article), stringResource(R.string.feed_original))
                    }
                }
            }
        }
    }
}

private fun Context.shareArticle(article: FeedArticle) {
    val share = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, article.title)
        .putExtra(Intent.EXTRA_TEXT, article.link)
    runCatching { startActivity(Intent.createChooser(share, null)) }
        .onFailure { Toast.makeText(this, R.string.feed_link_error, Toast.LENGTH_SHORT).show() }
}

@Composable
private fun ArticleBody(article: FeedArticle, settings: FeedScreenSettings, scroll: LazyListState, top: Dp) {
    val context = LocalContext.current
    val failed = stringResource(R.string.feed_body_error)
    val empty = stringResource(R.string.feed_no_body)
    val content by produceState(article.sampleBody?.let { ArticleContent(it) }, article.id) {
        if (article.sampleBody == null) value = context.readArticle(article) ?: ArticleContent(failed)
    }
    val body = content?.body?.ifBlank { empty }
    val paragraphs = remember(body) {
        // Keep offsets across blank lines and CRLFs so links in later paragraphs still align.
        Regex("[^\r\n]+").findAll(body.orEmpty()).filter { it.value.isNotBlank() }.map { it.range }.toList()
    }
    val inline = if (settings.readerImages && article.sampleBody == null) {
        article.inlineImages ?: remember(context, article.id) { context.inlineImages(article) }
            .collectAsStateWithLifecycle(emptyList()).value
    } else emptyList()
    val bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
    LazyColumn(Modifier.widthIn(max = 740.dp).fillMaxSize().testTag("feed_reader_content"), state = scroll,
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = top, bottom = bottom + 36.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item("headline") {
            val metadata = MaterialTheme.colorScheme.onSurfaceVariant
            val caption = MaterialTheme.typography.labelMedium
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (article.published > 0 || article.sampleBody != null)
                    Text(article.timestamp(full = true), color = metadata, style = caption)
                if (FeedText.ReaderTitle !in settings.hidden)
                    Text(article.title, color = MaterialTheme.colorScheme.onSurface,
                        style = settings.style(FeedText.ReaderTitle, FontWeight.Bold, 1.25f))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    content?.author?.takeIf { it.isNotBlank() }?.let { Text(it, color = metadata, style = caption) }
                    Text(article.source, color = metadata, style = caption)
                }
            }
        }
        fun picture(id: Long?) = item(key = "picture:$id") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                FeedImage(article, Modifier.fillMaxWidth()
                    .then(if (article.sampleBody != null) Modifier.aspectRatio(1.6f) else Modifier)
                    .clip(RoundedCornerShape(20.dp)).testTag("feed_picture:$id"), active = true, full = true, inlineId = id)
            }
        }
        if (settings.readerImages && article.image) picture(null)
        if (body == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        var next = 0
        fun textUntil(end: Int) {
            val start = next
            next = end.coerceIn(start, paragraphs.size)
            items(next - start, key = { start + it }) { i ->
                val range = paragraphs[start + i]
                SelectionContainer {
                    BodyParagraph(body.orEmpty().substring(range), settings, range.first, content?.links.orEmpty(), article)
                }
            }
        }
        for (image in inline) {
            textUntil(image.position)
            picture(image.id)
        }
        textUntil(paragraphs.size)
    }
}
