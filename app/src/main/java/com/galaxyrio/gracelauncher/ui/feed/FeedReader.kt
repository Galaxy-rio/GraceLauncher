package com.galaxyrio.gracelauncher.ui.feed

import android.content.Intent
import android.icu.text.BreakIterator
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.FeedArticle
import com.galaxyrio.gracelauncher.data.FeedScreenSettings
import com.galaxyrio.gracelauncher.data.FeedText
import com.galaxyrio.gracelauncher.data.inlineImages
import com.galaxyrio.gracelauncher.data.readArticle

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
private fun BodyParagraph(text: String, settings: FeedScreenSettings) {
    val styled = remember(text, settings.emphasizeWords, settings.prefixLength) {
        if (settings.emphasizeWords) emphasizeWords(text, settings.prefixLength) else AnnotatedString(text)
    }
    Text(styled, style = settings.style(FeedText.Body, spacing = settings.lineHeight / 100f))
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
                Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(settings.readerImageWidth / 100f)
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
        SideEffect {
            window?.let {
                it.setDimAmount(0f)
                it.setWindowAnimations(0)
                val light = colors.surface.luminance() > .5f
                WindowCompat.getInsetsController(it, view).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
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
            Column(Modifier.fillMaxSize().graphicsLayer {
                alpha = ((progress.value - .18f) / .82f).coerceIn(0f, 1f)
                translationY = origin.top * (1f - progress.value)
            }.windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
                ArticleHeader(article) { closing = true }
                ArticleBody(article, settings)
            }
        }
    }
}

@Composable
private fun ArticleHeader(article: FeedArticle, onClose: () -> Unit) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose, modifier = Modifier.testTag("feed_reader_back")) {
            Icon(painterResource(R.drawable.ms_arrow_back), stringResource(R.string.settings_back))
        }
        Text(article.source, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleMedium,
            maxLines = 1, color = MaterialTheme.colorScheme.primary)
        val link = remember(article.link) { article.link.toUri() }
        if (link.scheme in listOf("https", "http") && !link.host.isNullOrBlank()) {
            IconButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, link).addCategory(Intent.CATEGORY_BROWSABLE)) }
                    .onFailure { Toast.makeText(context, R.string.feed_link_error, Toast.LENGTH_SHORT).show() }
            }) { Icon(painterResource(R.drawable.ms_outbound), stringResource(R.string.feed_original)) }
        }
    }
}

@Composable
private fun ArticleBody(article: FeedArticle, settings: FeedScreenSettings) {
    val context = LocalContext.current
    val failed = stringResource(R.string.feed_body_error)
    val empty = stringResource(R.string.feed_no_body)
    val body by produceState(article.sampleBody, article) {
        if (article.sampleBody == null) value = context.readArticle(article)?.ifBlank { empty } ?: failed
    }
    val paragraphs = remember(body) { body.orEmpty().lineSequence().filter { it.isNotBlank() }.toList() }
    val inline = if (settings.readerImages && article.sampleBody == null) {
        remember(context, article.id) { context.inlineImages(article) }.collectAsStateWithLifecycle(emptyList()).value
    } else emptyList()
    LazyColumn(Modifier.widthIn(max = 740.dp).fillMaxSize().testTag("feed_reader_content"),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (FeedText.ReaderTitle !in settings.hidden) item {
            Text(article.title, style = settings.style(FeedText.ReaderTitle, FontWeight.Bold, 1.25f))
        }
        if (article.published > 0 || article.sampleBody != null) item {
            Text(article.timestamp(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        }
        fun picture(id: Long?) = item(key = "picture:$id") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                FeedImage(article, Modifier.fillMaxWidth(settings.readerImageWidth / 100f)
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
                SelectionContainer { BodyParagraph(paragraphs[start + i], settings) }
            }
        }
        for (image in inline) {
            textUntil(image.position)
            picture(image.id)
        }
        textUntil(paragraphs.size)
    }
}
