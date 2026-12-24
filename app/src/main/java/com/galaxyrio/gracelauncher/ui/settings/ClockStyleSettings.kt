@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.galaxyrio.gracelauncher.ui.settings

import com.galaxyrio.gracelauncher.ui.theme.LocalFontShadowEnabled
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.ClockColorPart
import com.galaxyrio.gracelauncher.data.ClockAgenda
import com.galaxyrio.gracelauncher.data.ClockTasks
import com.galaxyrio.gracelauncher.data.ClockWeather
import com.galaxyrio.gracelauncher.data.ClockElement
import com.galaxyrio.gracelauncher.data.ClockRegions
import com.galaxyrio.gracelauncher.data.ClockRegion
import com.galaxyrio.gracelauncher.data.ClockFontFile
import com.galaxyrio.gracelauncher.data.ClockFontStore
import com.galaxyrio.gracelauncher.data.ClockLayout
import com.galaxyrio.gracelauncher.data.ClockStyle
import com.galaxyrio.gracelauncher.data.FontColors
import com.galaxyrio.gracelauncher.data.IconColor
import com.galaxyrio.gracelauncher.data.ScheduleEvent
import com.galaxyrio.gracelauncher.data.visibleAgendaEvents
import com.galaxyrio.gracelauncher.data.tasks.TaskItem
import com.galaxyrio.gracelauncher.data.tasks.TaskPriority
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.components.horizontalPadding
import com.galaxyrio.gracelauncher.ui.home.HomeClockHeader
import com.galaxyrio.gracelauncher.ui.theme.LocalLauncherAppearance
import com.galaxyrio.gracelauncher.ui.theme.LocalLauncherTypography
import com.galaxyrio.gracelauncher.ui.theme.LauncherAppearance
import com.galaxyrio.gracelauncher.ui.theme.rememberLauncherAppearance
import com.galaxyrio.gracelauncher.ui.theme.resolvedFontColor
import com.galaxyrio.gracelauncher.data.weather.WeatherCurrent
import com.galaxyrio.gracelauncher.data.weather.WeatherCondition
import com.galaxyrio.gracelauncher.data.weather.WeatherTemperature
import com.galaxyrio.gracelauncher.data.weather.WeatherDay
import com.galaxyrio.gracelauncher.data.weather.WeatherLocation
import com.galaxyrio.gracelauncher.data.weather.WeatherMeasure
import com.galaxyrio.gracelauncher.data.weather.WeatherSnapshot
import com.galaxyrio.gracelauncher.data.weather.WeatherWind
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance

private val ClockStyleDraftSaver = Saver<ClockStyle, String>(save = { it.encode() }, restore = { ClockStyle.decode(it) })

private enum class ClockContentPage { Agenda, Weather, Task }

private val ClockColorGroups = listOf(
    R.string.settings_clock to listOf(ClockColorPart.HourTens, ClockColorPart.HourOnes,
        ClockColorPart.MinuteTens, ClockColorPart.MinuteOnes, ClockColorPart.SecondTens, ClockColorPart.SecondOnes),
    R.string.clock_color_date_group to listOf(ClockColorPart.Weekday, ClockColorPart.Month, ClockColorPart.Day),
    R.string.settings_weather to listOf(ClockColorPart.Weather, ClockColorPart.WeatherIcon),
    R.string.clock_color_battery to listOf(ClockColorPart.Battery, ClockColorPart.BatteryIcon),
    R.string.settings_agenda to listOf(ClockColorPart.Agenda),
    R.string.settings_tasks to listOf(ClockColorPart.Task),
)

@Composable
internal fun ClockStyleSettings(
    uiState: LauncherUiState, actions: LauncherActions, onBack: () -> Unit,
    initialPage: ClockEditorPage = ClockEditorPage.Style, onManageFonts: () -> Unit,
) {
    val context = LocalContext.current
    var draft by rememberSaveable(stateSaver = ClockStyleDraftSaver) {
        mutableStateOf(uiState.settings.clockStyle.withRegions(
            uiState.settings.clockStyle.resolvedRegions(uiState.settings.calendarAboveClock)))
    }
    var baseline by rememberSaveable(stateSaver = ClockStyleDraftSaver) { mutableStateOf(draft) }
    // Keep the active controls mounted as the preview slides out to the preset grid.
    var showEditor by rememberSaveable { mutableStateOf(initialPage != ClockEditorPage.Presets) }
    var editorPage by rememberSaveable {
        mutableStateOf(if (initialPage == ClockEditorPage.Color) ClockEditorPage.Color else ClockEditorPage.Style)
    }
    val page = if (showEditor) editorPage else ClockEditorPage.Presets
    // Expansion belongs to this editor visit, not the saved widget configuration.
    var expandedGroups by rememberSaveable { mutableStateOf(emptySet<String>()) }
    val savedPreset by rememberSaveable {
        mutableStateOf(uiState.settings.clockStyle.layout.takeIf {
            uiState.settings.clockStyle.regions == null && !it.allowsCustomFont
        })
    }
    var presetLayout by rememberSaveable { mutableStateOf(savedPreset) }
    var editingColor by rememberSaveable { mutableStateOf<ClockColorPart?>(null) }
    var editingContent by rememberSaveable { mutableStateOf<ClockContentPage?>(null) }
    var editingFont by rememberSaveable { mutableStateOf<ClockElement?>(null) }
    var editingRegionFont by rememberSaveable { mutableStateOf<ClockRegion?>(null) }
    var editingShadow by rememberSaveable { mutableStateOf<ClockRegion?>(null) }
    var weatherIcons by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val enabled = !saving && LocalSettingsStorageState.current.canEdit
    val regions = draft.resolvedRegions()
    // Explicit default faces and migrated legacy slots should not make an untouched editor dirty.
    fun comparableRegions(style: ClockStyle): ClockRegions = style.resolvedRegions().let { value ->
        value.copy(primaryFaces = ClockElement.entries.associateWith(value::face))
    }
    val dirty = comparableRegions(draft) != comparableRegions(baseline) || draft.colors != baseline.colors
    fun updateRegions(transform: (ClockRegions) -> ClockRegions) {
        draft = draft.withRegions(transform(draft.resolvedRegions()))
        presetLayout = null
    }
    val exit = rememberSettingsEditorExit(onBack) {
        if (!dirty) true else if (!enabled) false else {
            val applied = draft.withRegions()
            saving = true
            try {
                actions.applyClockStyle(applied).also { saved ->
                    if (saved) baseline = applied
                    else Toast.makeText(context, R.string.settings_storage_save_error, Toast.LENGTH_LONG).show()
                }
            } finally { saving = false }
        }
    }
    val back: () -> Unit = {
        if (!saving) when {
            editingColor != null -> editingColor = null
            editingContent != null -> editingContent = null
            else -> exit()
        }
    }
    val store = remember(context) { ClockFontStore(context) }
    val fonts by produceState<List<ClockFontFile>?>(null, store) { value = store.list() }
    LaunchedEffect(fonts) {
        val available = fonts?.map { it.id }?.toSet() ?: return@LaunchedEffect
        val current = draft
        val fontIds = listOf(current, baseline).flatMap { style ->
            val regions = style.resolvedRegions()
            (listOf(style.singleLine, style.twoLines) + style.presets.values + regions.primaryFaces.values).mapNotNull { it.fontId } +
                listOfNotNull(regions.secondary.typography.fontId, regions.tertiary.typography.fontId,
                    regions.agenda.typography.fontId, regions.tasks.typography.fontId)
        }
        val missing = fontIds
            .filter { ClockFontStore.displayName(it) != null && it !in available }.toSet()
        if (missing.isNotEmpty()) {
            draft = current.withoutFonts(missing)
            baseline = baseline.withoutFonts(missing)
        }
    }
    editingFont?.let { element ->
        FontPickerDialog(uiState.settings.fontLibrary, regions.face(element).fontId,
            onSelect = { id ->
                updateRegions { current -> current.copy(primaryFaces = current.primaryFaces +
                    (element to current.face(element).copy(fontId = id))) }
                editingFont = null
            }, onManage = { editingFont = null; onManageFonts() }, onDismiss = { editingFont = null }, tag = "clock_font")
    }
    editingRegionFont?.let { region ->
        val fontId = when (region) {
            ClockRegion.Secondary -> regions.secondary.typography.fontId
            ClockRegion.Tertiary -> regions.tertiary.typography.fontId
            ClockRegion.Agenda -> regions.agenda.typography.fontId
            ClockRegion.Task -> regions.tasks.typography.fontId
            ClockRegion.Primary -> null
        }
        FontPickerDialog(uiState.settings.fontLibrary, fontId,
            onSelect = { id ->
                updateRegions { current -> when (region) {
                    ClockRegion.Secondary -> current.copy(secondary = current.secondary.copy(
                        typography = current.secondary.typography.copy(fontId = id)))
                    ClockRegion.Tertiary -> current.copy(tertiary = current.tertiary.copy(
                        typography = current.tertiary.typography.copy(fontId = id)))
                    ClockRegion.Agenda -> current.copy(agenda = current.agenda.copy(
                        typography = current.agenda.typography.copy(fontId = id)))
                    ClockRegion.Task -> current.copy(tasks = current.tasks.copy(
                        typography = current.tasks.typography.copy(fontId = id)))
                    ClockRegion.Primary -> current
                } }
                editingRegionFont = null
            }, onManage = { editingRegionFont = null; onManageFonts() }, onDismiss = { editingRegionFont = null },
            tag = "clock_${region.name.lowercase()}_font")
    }
    if (weatherIcons) SettingsSelectionDialog(stringResource(R.string.clock_weather_icons), listOf("monochrome"), "monochrome",
        "clock_weather_icons", { it }, { stringResource(R.string.clock_weather_icons_monochrome) },
        { weatherIcons = false }, { weatherIcons = false })
    BackHandler(enabled = saving || editingColor != null || editingContent != null, onBack = back)
    val heroSpec = MaterialTheme.motionScheme.slowSpatialSpec<Rect>()
    val heroBounds = remember(heroSpec) { BoundsTransform { _, _ -> heroSpec } }
    val styleListState = rememberLazyListState()
    val presetsListState = rememberLazyListState()
    val colorsListState = rememberLazyListState()
    val distance = with(LocalDensity.current) { 30.dp.roundToPx() }
    val pageTransition = updateTransition(showEditor, label = "clockEditorPage")
    val systemBarBackground = if (!pageTransition.currentState && !pageTransition.targetState) SettingsSystemBarBackground.Surface
        else SettingsSystemBarBackground.WallpaperWithBottomScrim
    ClockEditorPages(editingShadow, systemBarBackground, distance, shadowEditor = { target ->
        val primary = regions.primary ?: ClockElement.Clock
        val shadow = when (target) {
            ClockRegion.Primary -> regions.face(primary).shadow
            ClockRegion.Secondary -> regions.secondary.typography.shadow
            ClockRegion.Tertiary -> regions.tertiary.typography.shadow
            ClockRegion.Agenda -> regions.agenda.typography.shadow
            ClockRegion.Task -> regions.tasks.typography.shadow
        }
        key(target, primary) {
            FontShadowSettings(uiState, shadow.shadow, onBack = { editingShadow = null }) { value ->
                updateRegions { current -> when (target) {
                    ClockRegion.Primary -> current.copy(primaryFaces = current.primaryFaces +
                        (primary to current.face(primary).copy(shadow = shadow.copy(shadow = value))))
                    ClockRegion.Secondary -> current.copy(secondary = current.secondary.copy(
                        typography = current.secondary.typography.copy(shadow = shadow.copy(shadow = value))))
                    ClockRegion.Tertiary -> current.copy(tertiary = current.tertiary.copy(
                        typography = current.tertiary.typography.copy(shadow = shadow.copy(shadow = value))))
                    ClockRegion.Agenda -> current.copy(agenda = current.agenda.copy(
                        typography = current.agenda.typography.copy(shadow = shadow.copy(shadow = value))))
                    ClockRegion.Task -> current.copy(tasks = current.tasks.copy(
                        typography = current.tasks.typography.copy(shadow = shadow.copy(shadow = value))))
                } }
                true
            }
        }
    }) {
        SettingsPreviewScaffold(uiState, stringResource(R.string.glance_appearance), "settings_clock_style_editor",
            back,
            actions = {
                SettingsResetAction(
                    modifier = Modifier.testTag("clock_style_reset"),
                    enabled = enabled && (dirty || presetLayout != savedPreset),
                    onClick = {
                        draft = baseline
                        presetLayout = savedPreset
                    },
                )
            },
        ) { padding ->
            val contentModifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
            Box(Modifier.fillMaxSize()) {
                pageTransition.AnimatedContent(
                    modifier = Modifier.fillMaxSize().clipToBounds(),
                    transitionSpec = { settingsTabTransition(forward = targetState) },
                ) { editor ->
                    if (!editor) {
                        val layouts = remember { ClockLayout.entries.filter { !it.allowsCustomFont } }
                        val loaded = rememberLoadedPresets(layouts.size, !pageTransition.currentState && !showEditor)
                        val hasPreview by remember { derivedStateOf { loaded.intValue > 0 } }
                        val presetContent = if (hasPreview) rememberClockPresetPreviewContent() else null
                        val presetAppearance = rememberLauncherAppearance(uiState.textMode, uiState.themedIcons,
                            uiState.settings.iconDesign?.design?.iconSize ?: 100)
                        LazyColumn(
                            Modifier.editorPaneInput(!showEditor).background(MaterialTheme.colorScheme.surfaceContainer).then(contentModifier)
                                .padding(start = 16.dp, top = 16.dp, end = 16.dp)
                                .testTag("clock_style_controls").selectableGroup(),
                            state = presetsListState,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 96.dp + LocalSettingsBottomInset.current),
                            userScrollEnabled = !saving && !showEditor,
                        ) {
                            clockPresetRows(draft, layouts, loaded,
                                presetContent, presetAppearance, enabled, selectedLayout = presetLayout) { layout ->
                                draft = draft.selectPreset(layout)
                                presetLayout = layout
                            }
                        }
                    } else if (!LocalEditorContentReady.current || !pageTransition.currentState) {
                        EditorLoadingFrames(contentModifier, previewHeight = if (regions.stackedClock) 232.dp else 168.dp)
                    } else LookaheadScope {
                        Column(contentModifier) {
                            ClockStylePreview(draft, uiState, this@LookaheadScope, heroBounds, Modifier.padding(top = 8.dp))
                            val controlsModifier = Modifier.weight(1f).fillMaxWidth()
                                .animateBounds(this@LookaheadScope, boundsTransform = heroBounds)
                                .settingsPreviewScrim()
                                .padding(start = 16.dp, top = 16.dp, end = 16.dp)
                                .clip(settingsPreviewControlsShape())
                            // Tabs and their content pickers move below the same live preview.
                            AnimatedContent(editorPage to editingContent, modifier = controlsModifier,
                                transitionSpec = {
                                    if (targetState.first != initialState.first) {
                                        settingsTabTransition(forward = targetState.first.ordinal > initialState.first.ordinal)
                                    } else clockDetailTransition(distance, back = targetState.second == null)
                                },
                                label = "clockEditorControls",
                            ) { (controlsPage, activeContent) ->
                                val active = controlsPage == page && activeContent == editingContent
                                val controlsEnabled = enabled && active
                                val paneModifier = Modifier.fillMaxSize().editorPaneInput(active)
                                if (controlsPage == ClockEditorPage.Color) {
                                    ClockColorsPane(draft.colors, uiState.settings.fontColors, editingColor, colorsListState,
                                        enabled, onOpenColor = { editingColor = it },
                                        onChange = { part, color -> draft = draft.copy(colors =
                                            if (color == null) draft.colors - part else draft.colors + (part to color)) },
                                        onCloseColor = { editingColor = null }, modifier = paneModifier)
                                } else if (activeContent != null) key(activeContent) {
                                    when (activeContent) {
                                        ClockContentPage.Agenda -> ClockContentPicker(
                                            stringResource(R.string.clock_agenda_contents), regions.agenda.order, regions.agenda.selected,
                                            enabled, uiState.settings.allowHapticFeedback, "clock_agenda_field", label = { it.label() },
                                            onSelect = { field, checked -> if (controlsEnabled) updateRegions { current ->
                                                current.copy(agenda = current.agenda.copy(selected = if (checked)
                                                    current.agenda.selected + field else current.agenda.selected - field))
                                            } },
                                            onReorder = { order -> if (controlsEnabled) updateRegions { current ->
                                                current.copy(agenda = current.agenda.copy(order = order))
                                            } },
                                            onClose = { editingContent = null }, modifier = paneModifier.padding(bottom = 16.dp),
                                            rightAligned = regions.agenda.rightAligned,
                                            onAlignedReorder = { order, rightAligned -> if (controlsEnabled) updateRegions { current ->
                                                current.copy(agenda = current.agenda.copy(order = order, rightAligned = rightAligned))
                                            } },
                                            onReset = { if (controlsEnabled) updateRegions { current ->
                                                val defaults = ClockAgenda()
                                                current.copy(agenda = current.agenda.copy(order = defaults.order,
                                                    selected = defaults.selected, rightAligned = defaults.rightAligned))
                                            } },
                                        )
                                        ClockContentPage.Weather -> ClockContentPicker(
                                            stringResource(R.string.clock_weather_contents), regions.weather.order, regions.weather.selected,
                                            enabled, uiState.settings.allowHapticFeedback, "clock_weather_field", label = { it.label() },
                                            onSelect = { field, checked -> if (controlsEnabled) updateRegions { current ->
                                                current.copy(weather = current.weather.copy(selected = if (checked)
                                                    current.weather.selected + field else current.weather.selected - field))
                                            } },
                                            onReorder = { order -> if (controlsEnabled) updateRegions { current ->
                                                current.copy(weather = current.weather.copy(order = order))
                                            } },
                                            onClose = { editingContent = null }, modifier = paneModifier.padding(bottom = 16.dp),
                                            labelShown = { field ->
                                                if (field.supportsLabel) field in regions.weather.labeledFields else null
                                            },
                                            onLabelChange = { field, shown -> if (controlsEnabled) updateRegions { current ->
                                                current.copy(weather = current.weather.copy(labeledFields = if (shown)
                                                    current.weather.labeledFields + field else current.weather.labeledFields - field))
                                            } },
                                            onReset = { if (controlsEnabled) updateRegions { current ->
                                                current.copy(weather = ClockWeather())
                                            } },
                                        )
                                        ClockContentPage.Task -> ClockContentPicker(
                                            stringResource(R.string.clock_task_contents), regions.tasks.order, regions.tasks.selected,
                                            enabled, uiState.settings.allowHapticFeedback, "clock_task_field", label = { it.label() },
                                            onSelect = { field, checked -> if (controlsEnabled) updateRegions { current ->
                                                current.copy(tasks = current.tasks.copy(selected = if (checked)
                                                    current.tasks.selected + field else current.tasks.selected - field))
                                            } },
                                            onReorder = { order -> if (controlsEnabled) updateRegions { current ->
                                                current.copy(tasks = current.tasks.copy(order = order))
                                            } },
                                            onClose = { editingContent = null }, modifier = paneModifier.padding(bottom = 16.dp),
                                            rightAligned = regions.tasks.rightAligned,
                                            onAlignedReorder = { order, rightAligned -> if (controlsEnabled) updateRegions { current ->
                                                current.copy(tasks = current.tasks.copy(order = order, rightAligned = rightAligned))
                                            } },
                                            onReset = { if (controlsEnabled) updateRegions { current ->
                                                val defaults = ClockTasks()
                                                current.copy(tasks = current.tasks.copy(order = defaults.order,
                                                    selected = defaults.selected, rightAligned = defaults.rightAligned))
                                            } },
                                        )
                                    }
                                } else LazyColumn(
                                    paneModifier.testTag("clock_style_controls"),
                                    state = styleListState,
                                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                                    contentPadding = PaddingValues(bottom = 96.dp + LocalSettingsBottomInset.current),
                                    userScrollEnabled = !saving && active,
                                ) {
                                    clockRegionSettings(regions, enabled, uiState.settings.allowHapticFeedback,
                                        expandedGroups = expandedGroups,
                                        onToggleGroup = { group ->
                                            expandedGroups = if (group in expandedGroups) expandedGroups - group else expandedGroups + group
                                        },
                                        onChange = ::updateRegions, onFont = { editingFont = it }, onWeatherIcons = { weatherIcons = true },
                                        onWeatherContent = { editingContent = ClockContentPage.Weather },
                                        onAgendaContent = { editingContent = ClockContentPage.Agenda },
                                        onTaskContent = { editingContent = ClockContentPage.Task },
                                        onRegionFont = { editingRegionFont = it }, onShadow = { editingShadow = it })
                                }
                            }
                        }
                    }
                }
                Box(contentModifier) {
                    val toolbarVisible = editingColor == null && editingContent == null
                    AnimatedVisibility(toolbarVisible, modifier = Modifier.align(Alignment.BottomCenter).editorPaneInput(toolbarVisible),
                        enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
                        SettingsModeToolbar(
                            ClockEditorPage.entries.map { stringResource(it.tab.label) },
                            page.ordinal, enabled, "clock_style_toolbar",
                            ClockEditorPage.entries.map { "clock_tab:${it.name}" },
                            Modifier.padding(bottom = FloatingToolbarDefaults.ScreenOffset + LocalSettingsBottomInset.current),
                        ) { index ->
                            if (toolbarVisible) {
                                val next = ClockEditorPage.entries[index]
                                showEditor = next != ClockEditorPage.Presets
                                if (showEditor) editorPage = next
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun <S> AnimatedContentTransitionScope<S>.clockDetailTransition(distance: Int, back: Boolean) =
    (settingsEnter(distance, back) togetherWith settingsExit(distance, back)).using(null)

/** The shadow editor has its own preview and app bar, so it takes over the whole screen. */
@Composable
private fun ClockEditorPages(
    editingShadow: ClockRegion?,
    systemBarBackground: SettingsSystemBarBackground,
    distance: Int,
    shadowEditor: @Composable (ClockRegion) -> Unit,
    editor: @Composable () -> Unit,
) {
    val reportSystemBarBackground = LocalSettingsSystemBarBackground.current
    CompositionLocalProvider(LocalSettingsSystemBarBackground provides { reportSystemBarBackground(systemBarBackground) }) {
        AnimatedContent(editingShadow, modifier = Modifier.fillMaxSize(),
            transitionSpec = { clockDetailTransition(distance, back = targetState == null) },
            label = "clockShadowEditor",
        ) { target ->
            Box(Modifier.fillMaxSize().editorPaneInput(target == editingShadow)) {
                if (target == null) editor() else shadowEditor(target)
            }
        }
    }
}

/** Each color row expands into the picker within the controls pane, retaining the list position. */
@Composable
private fun ClockColorsPane(
    colors: Map<ClockColorPart, IconColor>,
    fontColors: FontColors,
    editingColor: ClockColorPart?,
    listState: LazyListState,
    enabled: Boolean,
    onOpenColor: (ClockColorPart) -> Unit,
    onChange: (ClockColorPart, IconColor?) -> Unit,
    onCloseColor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val heroSpec = MaterialTheme.motionScheme.slowSpatialSpec<Rect>()
    val heroBounds = remember(heroSpec) { BoundsTransform { _, _ -> heroSpec } }
    val shape = ListItemDefaults.segmentedShapes(0, 1).shape
    SharedTransitionLayout(modifier) {
        AnimatedContent(editingColor, modifier = Modifier.fillMaxSize(),
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
            label = "clockColorHero",
        ) { activeColor ->
            val visibility = this
            val active = activeColor == editingColor
            val contentEnabled = enabled && active
            val colorModifier: @Composable (ClockColorPart) -> Modifier = { part ->
                Modifier.sharedBounds(rememberSharedContentState("clock_color:${part.name}"), visibility,
                    boundsTransform = heroBounds, clipInOverlayDuringTransition = OverlayClip(shape))
            }
            if (activeColor != null) {
                IconDesignerColorPicker(activeColor.label(), colors[activeColor],
                    MaterialTheme.colorScheme.primary.toArgb(), null,
                    onChange = { color -> if (contentEnabled) onChange(activeColor, color) },
                    onClose = { if (activeColor == editingColor) onCloseColor() },
                    modifier = Modifier.editorPaneInput(active).padding(bottom = 16.dp).then(colorModifier(activeColor)),
                    fallback = resolvedFontColor(onWallpaper = true).toArgb(), fontColors = fontColors)
            } else LazyColumn(
                Modifier.fillMaxSize().editorPaneInput(active).testTag("clock_style_controls"), state = listState,
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                contentPadding = PaddingValues(bottom = 96.dp + LocalSettingsBottomInset.current),
                userScrollEnabled = contentEnabled,
            ) {
                ClockColorGroups.forEach { (title, parts) ->
                    item("clock_color_heading:${parts.first().name}") { SettingsHeading(stringResource(title)) }
                    itemsIndexed(parts, key = { _, part -> part.name }) { index, part ->
                        SettingsActionItem(part.label(), fontColorSummary(colors[part], onWallpaper = true),
                            index, parts.size, "clock_color:${part.name}", enabled = enabled,
                            modifier = colorModifier(part),
                            trailing = {
                                Surface(Modifier.size(28.dp), shape = CircleShape,
                                    color = resolvedFontColor(colors[part], onWallpaper = true)) {}
                            }) { if (contentEnabled) onOpenColor(part) }
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.clockSetting(key: String, content: @Composable () -> Unit) {
    item(key = key) {
        // Retain item identity and animate the rows when a preset adds/removes controls.
        Box(Modifier.animateItem(
            fadeInSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            fadeOutSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        )) { content() }
    }
}

private fun LazyListScope.clockPresetRows(style: ClockStyle, layouts: List<ClockLayout>,
    loaded: IntState, content: ClockPresetPreviewContent?, appearance: LauncherAppearance, enabled: Boolean,
    selectedLayout: ClockLayout?, onSelect: (ClockLayout) -> Unit) {
    itemsIndexed(layouts.chunked(2), key = { _, row -> "clock_preset_row:${row.first().name}" }) { index, row ->
        Row(Modifier.fillMaxWidth().animateItem(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEachIndexed { column, layout ->
                key(layout) {
                    val ready by remember(loaded, index, column) { derivedStateOf { index * 2 + column < loaded.intValue } }
                    ClockLayoutOption(layout, style, content.takeIf { ready }, appearance,
                        selected = layout == selectedLayout, enabled = enabled,
                        modifier = Modifier.weight(1f), onSelect = onSelect)
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ClockLayoutOption(layout: ClockLayout, style: ClockStyle, content: ClockPresetPreviewContent?,
    appearance: LauncherAppearance, selected: Boolean, enabled: Boolean, modifier: Modifier,
    onSelect: (ClockLayout) -> Unit) {
    val label = layout.label()
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val interactions = remember { MutableInteractionSource() }
    val scale = remember { Animatable(1f) }
    val pressSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val releaseSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val outlineWidth by animateDpAsState(
        if (selected) 3.dp else 1.dp,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "clockCardOutlineWidth",
    )
    LaunchedEffect(interactions, pressSpec, releaseSpec) {
        interactions.interactions.filterIsInstance<PressInteraction>().collectLatest { interaction ->
            when (interaction) {
                is PressInteraction.Press -> scale.animateTo(0.9f, pressSpec)
                is PressInteraction.Release -> {
                    // A quick tap must still visibly compress before springing back.
                    if (scale.value > 0.94f) scale.animateTo(0.9f, pressSpec)
                    scale.animateTo(1f, releaseSpec)
                }
                is PressInteraction.Cancel -> scale.animateTo(1f, pressSpec)
            }
        }
    }
    Box(
        modifier.fillMaxWidth().aspectRatio(1.25f).testTag("clock_layout:${layout.name}")
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .clip(shape)
            .background(colors.surface)
            .border(outlineWidth, colors.primary, shape)
            .selectable(selected, enabled = content != null && enabled && LocalSettingsStorageState.current.canEdit,
                interactionSource = interactions, indication = ripple(),
                role = Role.RadioButton, onClick = { onSelect(layout) })
            .semantics { contentDescription = label },
    ) {
        if (content != null) {
            ClockPresetPreview(remember(layout, style) { style.selectPreset(layout) }, content, appearance,
                Modifier.fillMaxSize().padding(16.dp).testTag("clock_preset_preview:${layout.name}"))
        }
    }
}

@Composable
private fun ClockStylePreview(
    style: ClockStyle,
    uiState: LauncherUiState,
    lookaheadScope: LookaheadScope,
    boundsTransform: BoundsTransform,
    modifier: Modifier = Modifier,
) {
    val maximumPreviewHeight = (LocalConfiguration.current.screenHeightDp.dp * .45f).coerceIn(168.dp, 320.dp)
    val minimumPreviewHeight = minOf(maximumPreviewHeight,
        if (style.resolvedRegions().let { it.primary == ClockElement.Clock && it.stackedClock }) 232.dp else 168.dp)
    val settings = uiState.settings
    val appearance = rememberLauncherAppearance(uiState.textMode, uiState.themedIcons, settings.iconDesign?.design?.iconSize ?: 100)
    val now by produceState(Instant.now()) {
        while (true) { value = Instant.now(); delay(60_000 - System.currentTimeMillis() % 60_000) }
    }
    val events = visibleAgendaEvents(uiState.events, now, 0,
        deprioritizeAllDay = settings.calendar.deprioritizeAllDay).ifEmpty {
        val sampleEvent = ScheduleEvent(
            id = -1L, title = stringResource(R.string.clock_agenda_preview_title),
            startsAt = now.plusSeconds(3600), endsAt = now.plusSeconds(7200), isAllDay = false,
            location = stringResource(R.string.clock_agenda_preview_location),
            calendarColor = MaterialTheme.colorScheme.primary.toArgb(),
            calendarName = stringResource(R.string.clock_agenda_preview_calendar),
        )
        List(9) { index -> sampleEvent.copy(
            id = -(index + 1L),
            title = if (index == 0) sampleEvent.title else stringResource(R.string.clock_agenda_preview_event, index + 1),
            startsAt = sampleEvent.startsAt.plusSeconds(index * 7200L),
            endsAt = sampleEvent.endsAt.plusSeconds(index * 7200L),
        ) }
    }
    val zone = ZoneId.systemDefault()
    val tasks = uiState.tasks.tasks.ifEmpty {
        val sampleTask = TaskItem(
            id = -1L, title = stringResource(R.string.clock_task_preview_title),
            dueAt = now.plusSeconds(3600), startsAt = now.minusSeconds(3600),
            notes = stringResource(R.string.clock_task_preview_notes), priority = TaskPriority.Medium,
            listName = stringResource(R.string.clock_task_preview_list), listColor = MaterialTheme.colorScheme.primary.toArgb(),
        )
        List(9) { index -> sampleTask.copy(id = -(index + 1L),
            title = if (index == 0) sampleTask.title else stringResource(R.string.clock_task_preview_task, index + 1),
            dueAt = now.plusSeconds(3600 + index * 7200L)) }
    }
    val weatherSnapshot = uiState.weather.snapshot ?: WeatherSnapshot(
        location = WeatherLocation("preview", stringResource(R.string.clock_weather_preview_location), zone),
        current = WeatherCurrent(
            WeatherTemperature(22.0, "c"), WeatherCondition.Clear, true, stringResource(R.string.weather_clear),
            feelsLike = WeatherTemperature(23.0, "c"), humidity = WeatherMeasure(60.0, "percent"),
            wind = WeatherWind(90.0, WeatherMeasure(8.0, "kph")), airQuality = WeatherMeasure(35.0, "aqi"),
            uv = WeatherMeasure(3.0, "uvi"),
        ),
        hourly = emptyList(),
        daily = listOf(WeatherDay(now.atZone(zone).toLocalDate(), WeatherTemperature(25.0, "c"),
            WeatherTemperature(17.0, "c"), WeatherCondition.Clear, null)),
        updatedAt = now, attribution = "",
    )
    Box(modifier.fillMaxWidth().testTag("clock_style_preview")
        .animateBounds(
            lookaheadScope = lookaheadScope,
            modifier = Modifier.heightIn(min = minimumPreviewHeight, max = maximumPreviewHeight),
            boundsTransform = boundsTransform,
        ).clipToBounds(), contentAlignment = Alignment.CenterStart) {
        CompositionLocalProvider(LocalFontShadowEnabled provides true, LocalLauncherAppearance provides appearance) {
            MaterialTheme(typography = LocalLauncherTypography.current) {
                Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    HomeClockHeader(
                        now = now, event = events.firstOrNull(), onDateClick = {}, onClockClick = {}, agendaEvents = events,
                        tasks = tasks, showTasks = true,
                        taskPreferences = settings.calendar.tasksOrg,
                        taskDaysAhead = settings.calendar.daysAhead,
                        showBattery = true, clockStyle = style,
                        showClock = true, showCalendar = true,
                        calendarAboveClock = settings.calendarAboveClock,
                        deprioritizeAllDay = settings.calendar.deprioritizeAllDay,
                        weather = weatherSnapshot.current,
                        weatherSnapshot = weatherSnapshot,
                        modifier = Modifier.fillMaxWidth().padding(
                            horizontal = settings.listAppearance.horizontalPadding, vertical = 12.dp),
                        interactive = false, clockTag = "clock_style_preview_text", dateTag = "clock_style_preview_date",
                    )
                }
            }
        }
    }
}

@Composable
internal fun ClockSlider(
    title: String, value: Int, default: Int, range: IntRange, step: Int,
    index: Int, count: Int, tag: String, enabled: Boolean, valueLabel: String? = null,
    discrete: Boolean = false, containerColor: Color = MaterialTheme.colorScheme.surfaceBright, onChange: (Int) -> Unit,
) {
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = ListItemDefaults.segmentedColors(containerColor = containerColor),
        modifier = Modifier.testTag("${tag}_item"),
        content = {
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(title, Modifier.weight(1f))
                    if (valueLabel != null) Text(valueLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Slider(value = value.toFloat(), onValueChange = {
                        onChange((range.first + ((it - range.first) / step).roundToInt() * step).coerceIn(range))
                    }, valueRange = range.first.toFloat()..range.last.toFloat(),
                        steps = if (discrete || step > 1) ((range.last - range.first) / step - 1).coerceAtLeast(0) else 0,
                        enabled = enabled, modifier = Modifier.weight(1f).testTag(tag).semantics {
                            contentDescription = title
                            if (valueLabel != null) stateDescription = valueLabel
                        })
                    IconButton(onClick = { onChange(default) }, enabled = enabled && value != default,
                        modifier = Modifier.size(48.dp).clip(CircleShape).testTag("${tag}_reset")) {
                        Icon(painterResource(R.drawable.ms_restart_alt), stringResource(R.string.clock_reset_value, title))
                    }
                }
            }
        },
    )
}

@Composable
internal fun ClockLayout.label(): String = stringResource(when (this) {
    ClockLayout.SingleLine -> R.string.clock_single_line
    ClockLayout.TwoLines -> R.string.clock_two_lines
    ClockLayout.Week -> R.string.clock_week
    ClockLayout.Sacramento -> R.string.clock_sacramento
    ClockLayout.Bokor -> R.string.clock_bokor
    ClockLayout.Plaster -> R.string.clock_plaster
    ClockLayout.DoublePlaster -> R.string.clock_double_plaster
    ClockLayout.Monoton -> R.string.clock_monoton
    ClockLayout.Lucky -> R.string.clock_lucky
    ClockLayout.SacramentoWeek -> R.string.clock_sacramento_week
})

@Composable
private fun ClockColorPart.label(): String = stringResource(when (this) {
    ClockColorPart.HourTens -> R.string.clock_color_hour_tens
    ClockColorPart.HourOnes -> R.string.clock_color_hour_ones
    ClockColorPart.MinuteTens -> R.string.clock_color_minute_tens
    ClockColorPart.MinuteOnes -> R.string.clock_color_minute_ones
    ClockColorPart.SecondTens -> R.string.clock_color_second_tens
    ClockColorPart.SecondOnes -> R.string.clock_color_second_ones
    ClockColorPart.Weekday -> R.string.clock_color_weekday
    ClockColorPart.Month -> R.string.clock_color_month
    ClockColorPart.Day -> R.string.clock_color_day
    ClockColorPart.Battery -> R.string.clock_color_battery_percentage
    ClockColorPart.Weather -> R.string.clock_color_weather
    ClockColorPart.Agenda -> R.string.clock_color_agenda
    ClockColorPart.Task -> R.string.clock_color_task
    ClockColorPart.WeatherIcon -> R.string.clock_color_weather_icons
    ClockColorPart.BatteryIcon -> R.string.clock_color_battery_icons
})
