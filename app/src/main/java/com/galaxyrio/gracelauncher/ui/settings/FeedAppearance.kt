@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.galaxyrio.gracelauncher.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.FeedScreenSettings
import com.galaxyrio.gracelauncher.data.FeedText
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.feed.FeedCard
import com.galaxyrio.gracelauncher.ui.feed.ReaderPreview
import com.galaxyrio.gracelauncher.ui.feed.sampleFeedArticle

private typealias FeedChange = FeedScreenSettings.() -> FeedScreenSettings

@Composable
internal fun FeedAppearance(uiState: LauncherUiState, actions: LauncherActions, onBack: () -> Unit, onManageFonts: () -> Unit) {
    var reader by rememberSaveable { mutableStateOf(false) }
    var font by rememberSaveable { mutableStateOf<FeedText?>(null) }
    val settings = uiState.settings.feedScreen
    var pending by remember { mutableStateOf<FeedChange?>(null) }
    val draft = pending?.invoke(settings) ?: settings
    val feedList = rememberLazyListState()
    val readerList = rememberLazyListState()
    val transition = updateTransition(reader, "feedAppearance")
    val opaque by transition.animateFloat({ tween(300, easing = FastOutSlowInEasing) }, "readerBackground") { if (it) 1f else 0f }
    val surface = MaterialTheme.colorScheme.surfaceContainer
    fun save(change: FeedChange) {
        actions.updateFeed(change)
        pending = null
    }
    font?.let { field ->
        FontPickerDialog(uiState.settings.fontLibrary, settings.text(field).fontId,
            onSelect = { id ->
                save { copy(typography = typography + (field to text(field).copy(fontId = id))) }
                font = null
            },
            onManage = { font = null; onManageFonts() }, onDismiss = { font = null }, tag = "feed_font_picker")
    }
    SettingsPreviewScaffold(uiState, stringResource(R.string.feed_appearance), "feed_appearance_settings", onBack,
        previewEnabled = !(transition.currentState && reader)) { padding ->
        Box(Modifier.fillMaxSize().drawBehind {
            // Continue the reader background underneath the app bar and bottom inset during the slide.
            val x = size.width * (1f - opaque) * if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
            if (opaque > 0f) drawRect(surface, topLeft = Offset(x, 0f), size = size)
        }.padding(padding).consumeWindowInsets(padding).imePadding()) {
            transition.AnimatedContent(modifier = Modifier.fillMaxSize(),
                transitionSpec = { settingsTabTransition(targetState) }) { reading ->
                val active = reading == reader
                BoxWithConstraints(Modifier.fillMaxSize().editorPaneInput(active)) {
                    val height = (maxHeight - LocalSettingsBottomInset.current).coerceAtLeast(0.dp)
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.widthIn(max = 760.dp).fillMaxWidth().heightIn(max = height * .42f)
                            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
                            val sample = sampleFeedArticle()
                            if (reading) ReaderPreview(sample, draft) else FeedCard(sample, draft, interactive = active)
                        }
                        Box(Modifier.weight(1f).fillMaxWidth().settingsPreviewScrim().padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
                            FeedControls(reading, draft, if (reading) readerList else feedList,
                                onFont = { if (active) font = it },
                                onChange = { change, commit -> if (active) {
                                    if (commit) save(change) else pending = change
                                } })
                        }
                    }
                }
            }
            SettingsModeToolbar(listOf(stringResource(R.string.feed_tab), stringResource(R.string.feed_reader)),
                if (reader) 1 else 0, true, "feed_toolbar", listOf("feed_tab", "feed_reader_tab"),
                Modifier.align(Alignment.BottomCenter).padding(bottom = FloatingToolbarDefaults.ScreenOffset + LocalSettingsBottomInset.current)) {
                pending?.let(::save)
                reader = it == 1
            }
        }
    }
}

@Composable
private fun FeedControls(
    reading: Boolean, settings: FeedScreenSettings, list: LazyListState, onFont: (FeedText) -> Unit,
    onChange: (FeedChange, Boolean) -> Unit,
) {
    val editable = LocalSettingsStorageState.current.canEdit
    LazyColumn(Modifier.fillMaxSize().clip(settingsPreviewControlsShape()).testTag("feed_controls"),
        state = list, contentPadding = PaddingValues(bottom = 112.dp + LocalSettingsBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        fun heading(label: Int) {
            item("heading_$label") { SettingsHeading(stringResource(label)) }
        }
        fun toggle(label: Int, tag: String, value: Boolean, index: Int, count: Int,
            change: FeedScreenSettings.(Boolean) -> FeedScreenSettings) {
            item(tag) {
                SettingsToggleItem(stringResource(label), null, value, index, count, tag) { checked ->
                    onChange({ change(checked) }, true)
                }
            }
        }
        fun slider(label: Int, tag: String, value: Int, default: Int, range: ClosedFloatingPointRange<Float>,
            suffix: String, index: Int, count: Int, change: FeedScreenSettings.(Int) -> FeedScreenSettings) {
            item(tag) {
                DesignerSegment(index, count, "${tag}_item") {
                    DesignerSlider(stringResource(label), value.toFloat(), default.toFloat(), range, editable, tag,
                        suffix = suffix, onFinished = { n -> onChange({ change(n.toInt()) }, true) }) { n ->
                        onChange({ change(n.toInt()) }, false)
                    }
                }
            }
        }
        fun typography(field: FeedText, index: Int, count: Int) {
            val style = settings.text(field)
            item("font_$field") {
                SettingsActionItem(stringResource(R.string.settings_font), appFontLabel(style.fontId),
                    index, count, "feed_font_$field") { onFont(field) }
            }
            slider(R.string.feed_text_size, "feed_size_$field", style.size, field.defaultSize, 10f..32f, "sp",
                index + 1, count) { size -> copy(typography = typography + (field to text(field).copy(size = size))) }
        }
        fun textGroup(field: FeedText, title: Int, showLabel: Int) {
            heading(title)
            val visible = field !in settings.hidden
            val index = if (field == FeedText.Source) 1 else 0
            val count = index + if (visible) 3 else 1
            if (field == FeedText.Source) {
                toggle(R.string.feed_icon, "feed_icon", settings.sourceIcon, 0, count) { copy(sourceIcon = it) }
            }
            toggle(showLabel, "feed_show_$field", visible, index, count) { show ->
                copy(hidden = if (show) hidden - field else hidden + field)
            }
            if (visible) typography(field, index + 1, count)
        }
        if (reading) {
            textGroup(FeedText.ReaderTitle, R.string.feed_title, R.string.feed_show_title)
            heading(R.string.feed_body)
            typography(FeedText.Body, 0, 3)
            slider(R.string.feed_spacing, "feed_spacing", settings.lineHeight, 160, 110f..220f, "%", 2, 3) { copy(lineHeight = it) }
            heading(R.string.feed_reading_aids)
            toggle(R.string.feed_bold, "feed_bold", settings.emphasizeWords, 0, if (settings.emphasizeWords) 2 else 1) {
                copy(emphasizeWords = it)
            }
            if (settings.emphasizeWords) slider(R.string.feed_bold_count, "feed_bold_count", settings.prefixLength,
                2, 1f..5f, "", 1, 2) { copy(prefixLength = it) }
            heading(R.string.feed_images)
            toggle(R.string.feed_show_images, "feed_images", settings.readerImages, 0, if (settings.readerImages) 2 else 1) {
                copy(readerImages = it)
            }
            if (settings.readerImages) slider(R.string.feed_image_width, "feed_image_width", settings.readerImageWidth,
                100, 40f..100f, "%", 1, 2) { copy(readerImageWidth = it) }
        } else {
            textGroup(FeedText.Title, R.string.feed_title, R.string.feed_show_title)
            textGroup(FeedText.Summary, R.string.feed_summary, R.string.feed_show_summary)
            heading(R.string.feed_cover)
            toggle(R.string.feed_show_cover, "feed_cover", settings.showCover, 0, if (settings.showCover) 2 else 1) { copy(showCover = it) }
            if (settings.showCover) slider(R.string.feed_cover_size, "feed_cover_size", settings.coverSize, 76,
                40f..128f, "dp", 1, 2) { copy(coverSize = it) }
            textGroup(FeedText.Source, R.string.feed_source, R.string.feed_show_source)
            textGroup(FeedText.Time, R.string.feed_time, R.string.feed_show_time)
        }
    }
}
