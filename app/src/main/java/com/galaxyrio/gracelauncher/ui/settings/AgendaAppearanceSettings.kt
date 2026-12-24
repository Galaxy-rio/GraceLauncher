@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.galaxyrio.gracelauncher.ui.settings

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.unit.dp
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.*
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.components.LauncherLayout
import com.galaxyrio.gracelauncher.ui.overlays.PopupWidgetControls
import com.galaxyrio.gracelauncher.ui.overlays.PopupWidgetItem
import com.galaxyrio.gracelauncher.ui.overlays.panelWindowHeight
import com.galaxyrio.gracelauncher.ui.widgets.WidgetStack

private val AgendaAppearanceSaver = Saver<AgendaAppearance, String>(save = { it.encode() }, restore = { AgendaAppearance.decode(it) })
private enum class AgendaEditorPage { Overview, Hourly, Daily }
private class AgendaControl(val key: String, val content: @Composable (Int, Int) -> Unit)

@Composable
internal fun AgendaAppearanceSettings(
    uiState: LauncherUiState, actions: LauncherActions, onBack: () -> Unit, navigate: (SettingsPage) -> Unit,
) {
    val context = LocalContext.current
    var draft by rememberSaveable(stateSaver = AgendaAppearanceSaver) { mutableStateOf(uiState.settings.agendaAppearance.normalized()) }
    var baseline by rememberSaveable(stateSaver = AgendaAppearanceSaver) { mutableStateOf(draft) }
    val savedWidget = uiState.popups[AgendaWidgetKey].orEmpty().firstNotNullOfOrNull { it.widget }?.encode()
    val newWidget = uiState.popups[AgendaWidgetDraftKey].orEmpty().firstNotNullOfOrNull { it.widget }
    var baselineWidget by rememberSaveable { mutableStateOf(savedWidget) }
    var widgetJson by rememberSaveable { mutableStateOf(savedWidget) }
    var widgetEdited by rememberSaveable { mutableStateOf(false) }
    var widgetRequested by rememberSaveable { mutableStateOf(false) }
    var observedWidgetId by rememberSaveable { mutableIntStateOf(-1) }
    var editingWidget by rememberSaveable { mutableStateOf(false) }
    var choosingWidgetStack by rememberSaveable { mutableStateOf(false) }
    var resizingWidget by remember { mutableStateOf(false) }
    val navController = rememberNavController()
    val currentEntry by navController.currentBackStackEntryAsState()
    val currentPage = AgendaEditorPage.entries.firstOrNull { it.name == currentEntry?.destination?.route } ?: AgendaEditorPage.Overview
    var contentPage by rememberSaveable { mutableStateOf<AgendaDailyContentPage?>(null) }
    var hourlyField by rememberSaveable { mutableStateOf<AgendaHourWeatherField?>(null) }
    // The standalone settings activity can retain an older weather snapshot than HOME.
    // Check freshness on entry; source and location edits already trigger an immediate read.
    LifecycleResumeEffect(uiState.settings.weatherEnabled, uiState.settings.weatherLocationId, uiState.settings.weatherConnection) {
        if (uiState.settings.weatherEnabled) actions.refreshWeatherIfNeeded()
        onPauseOrDispose { }
    }
    val distance = with(LocalDensity.current) { 30.dp.roundToPx() }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(savedWidget) {
        if (!widgetEdited) { baselineWidget = savedWidget; widgetJson = savedWidget }
    }
    LaunchedEffect(newWidget?.widgetId) {
        if (newWidget != null && newWidget.widgetId != observedWidgetId) {
            observedWidgetId = newWidget.widgetId
            widgetJson = newWidget.encode()
            draft = draft.copy(widgetStackKey = null)
            widgetEdited = true
            editingWidget = false
        }
    }
    val widget = remember(widgetJson) { widgetJson?.let { HomeLayout.decode(it) }?.takeIf { it.hasWidget } }
    val widgetStack = uiState.folders.firstOrNull { it.key == draft.widgetStackKey && it.isWidgetStack }
    // The settings snapshot and widget snapshot arrive independently.
    val enabled = uiState.itemRevision > 0 && !saving && LocalSettingsStorageState.current.canEdit
    val weatherEnabled = enabled && uiState.settings.weatherEnabled
    val calendarEnabled = enabled && uiState.settings.calendarAgenda
    val tasksEnabled = enabled && uiState.settings.calendar.tasksOrg.enabled
    val haptics = uiState.settings.allowHapticFeedback
    fun hasChanges() = draft != baseline || widgetJson != baselineWidget
    fun changeWidget(layout: HomeLayout) { widgetJson = layout.encode(); widgetEdited = true }
    fun reset() {
        if (saving || !hasChanges()) return
        draft = baseline
        widgetJson = baselineWidget
        widgetEdited = false
        resizingWidget = false
        if (baselineWidget == null || baseline.widgetStackKey != null) editingWidget = false
        // Keep this temporary ID consumed across recreation. The exit transaction releases it.
        newWidget?.let { observedWidgetId = it.widgetId; widgetRequested = true }
    }
    val exit = rememberSettingsEditorExit(onBack) {
        // Removing a newly added widget can restore the original appearance
        // while leaving a temporary widget ID that still needs to be released.
        val dirty = hasChanges()
        val cleanup = AgendaWidgetDraftKey in uiState.popups || widgetRequested
        when {
            saving || (dirty && !enabled) -> false
            !dirty && !cleanup -> true
            else -> {
                saving = true
                try {
                    val saved = if (dirty) actions.applyAgendaAppearance(draft.normalized(), widget)
                        else actions.discardAgendaWidgetDraft()
                    if (saved) {
                        baseline = draft
                        baselineWidget = widgetJson
                    } else Toast.makeText(context, R.string.settings_storage_save_error, Toast.LENGTH_LONG).show()
                    saved
                } finally { saving = false }
            }
        }
    }
    val back: () -> Unit = {
        if (!saving) when {
            hourlyField != null -> hourlyField = null
            contentPage != null -> contentPage = null
            currentPage != AgendaEditorPage.Overview -> navController.popBackStack()
            editingWidget -> editingWidget = false
            else -> exit()
        }
    }
    if (choosingWidgetStack) {
        WidgetStackPickerScreen(uiState, actions, setOfNotNull(draft.widgetStackKey),
            onBack = { choosingWidgetStack = false }, onToggle = { stack ->
                draft = draft.copy(widgetStackKey = stack.key)
                widgetJson = null
                widgetEdited = true
                editingWidget = false
                choosingWidgetStack = false
            })
        return
    }
    NavHost(navController, startDestination = AgendaEditorPage.Overview.name,
        modifier = Modifier.fillMaxSize().testTag("agenda_appearance_navigation"),
        enterTransition = { settingsEnter(distance) }, exitTransition = { settingsExit(distance) },
        popEnterTransition = { settingsEnter(distance, back = true) },
        popExitTransition = { settingsExit(distance, back = true) },
    ) {
        AgendaEditorPage.entries.forEach { displayed ->
            composable(displayed.name) { entry ->
                val pageEnabled = enabled && currentEntry?.id == entry.id
                fun openPage(destination: AgendaEditorPage) {
                    if (pageEnabled && entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        navController.navigate(destination.name) { launchSingleTop = true }
                    }
                }
                val title = stringResource(when (displayed) {
                    AgendaEditorPage.Overview -> R.string.settings_agenda_panel
                    AgendaEditorPage.Hourly -> R.string.agenda_hourly_weather
                    AgendaEditorPage.Daily -> R.string.agenda_daily_content
                })
                val tag = when (displayed) {
                    AgendaEditorPage.Overview -> "agenda_appearance"
                    AgendaEditorPage.Hourly -> "agenda_hourly_weather_page"
                    AgendaEditorPage.Daily -> "agenda_daily_content_page"
                }
                SettingsPreviewScaffold(uiState, title, tag,
                    onBack = { if (currentEntry?.id == entry.id) back() }, previewEnabled = false,
                    actions = { SettingsResetAction(enabled = pageEnabled && hasChanges(), onClick = ::reset,
                        modifier = Modifier.testTag("agenda_appearance_reset")) },
                ) { padding ->
                    if (!LocalEditorContentReady.current) {
                        EditorLoadingFrames(Modifier.fillMaxSize().padding(padding))
                        return@SettingsPreviewScaffold
                    }
                    val contentModifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                        .padding(horizontal = 16.dp)
                    when (displayed) {
                        AgendaEditorPage.Overview -> LazyColumn(contentModifier.testTag("agenda_appearance_controls"),
                            userScrollEnabled = !saving && !resizingWidget,
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                            contentPadding = PaddingValues(bottom = 24.dp + LocalSettingsBottomInset.current),
                        ) {
                            item("title_heading") { SettingsHeading(stringResource(R.string.agenda_title)) }
                            clockSetting("title_choices") {
                                ClockControlSegment(0, if (draft.title == AgendaTitle.Time) 1 else 2, "agenda_title_choices") {
                                    OrderedIconChoices(tag = "agenda_title", order = AgendaTitle.entries, selected = setOf(draft.title),
                                        enabled = pageEnabled, hapticsEnabled = haptics,
                                        labelFor = { it.label() }, iconFor = { when (it) {
                                            AgendaTitle.Time -> R.drawable.ms_schedule
                                            AgendaTitle.Quote -> R.drawable.ms_format_quote
                                            AgendaTitle.Text -> R.drawable.ms_text_fields
                                        } }, onSelect = { choice, checked -> if (checked) draft = draft.copy(title = choice) })
                                }
                            }
                            if (draft.title == AgendaTitle.Text) clockSetting("title_text") {
                                ClockControlSegment(1, 2, "agenda_title_input") {
                                    OutlinedTextField(draft.titleText, { draft = draft.copy(titleText = it.take(500)) }, enabled = pageEnabled,
                                        label = { Text(stringResource(R.string.agenda_title_text)) }, maxLines = 3,
                                        modifier = Modifier.fillMaxWidth().testTag("agenda_title_text"))
                                }
                            }
                            if (draft.title == AgendaTitle.Quote) clockSetting("title_quote") {
                                ClockControlSegment(1, 2, "agenda_title_quote") {
                                    Text(stringResource(R.string.settings_coming_soon))
                                }
                            }
                            item("widget_heading") { SettingsHeading(stringResource(R.string.agenda_widget_region)) }
                            clockSetting("widget_add") {
                                SettingsActionItem(stringResource(R.string.settings_add_widget), null, 0, 2, "agenda_widget_add",
                                    enabled = pageEnabled && widget == null, leading = { SettingsIcon(R.drawable.ms_widgets) },
                                    onClick = { widgetRequested = true; actions.addAgendaWidget() })
                            }
                            clockSetting("widget_stack_add") {
                                SettingsActionItem(stringResource(R.string.widget_stack_add), widgetStack?.name, 1, 2,
                                    "agenda_widget_stack_add", enabled = pageEnabled, leading = { SettingsIcon(R.drawable.ms_steppers) },
                                    onClick = { choosingWidgetStack = true })
                            }
                            if (widgetStack != null) {
                                clockSetting("widget_stack_preview:${widgetStack.id}") {
                                    WidgetStack(widgetStack, uiState, Modifier.fillMaxWidth().padding(horizontal = 14.dp), preview = true)
                                }
                                clockSetting("widget_stack_remove") {
                                    SettingsActionItem(stringResource(R.string.widget_stack_remove), null, 0, 1,
                                        "agenda_widget_stack_remove", enabled = pageEnabled, leading = { SettingsIcon(R.drawable.ms_delete) }) {
                                        draft = draft.copy(widgetStackKey = null)
                                    }
                                }
                            } else if (widget != null) {
                                clockSetting("widget_preview:${widget.widgetId}") {
                                    Box(Modifier.fillMaxWidth()) {
                                        PopupWidgetItem(widget, editingWidget, pageEnabled, haptics,
                                            maxHeight = panelWindowHeight().value.toInt(), onChange = { layout, _ -> changeWidget(layout) },
                                            onDragStart = { editingWidget = true }, onDrag = {}, onDragEnd = {},
                                            onResizing = { resizingWidget = it },
                                            horizontalInset = LauncherLayout.AgendaContentInset)
                                    }
                                }
                                if (editingWidget) clockSetting("widget_controls") {
                                    PopupWidgetControls(widget, onChange = { layout, _ -> changeWidget(layout) }, onDone = { editingWidget = false },
                                        onDelete = { widgetJson = null; widgetEdited = true; editingWidget = false })
                                }
                                clockSetting("widget_remove") {
                                    SettingsActionItem(stringResource(R.string.widget_remove), null, 0, 1, "agenda_widget_remove",
                                        enabled = pageEnabled, leading = { SettingsIcon(R.drawable.ms_delete) }) {
                                        widgetJson = null; widgetEdited = true; editingWidget = false
                                    }
                                }
                            }
                            item("today_heading") { SettingsHeading(stringResource(R.string.agenda_today_heading)) }
                            agendaControls(buildList {
                                add(AgendaControl("hourly_weather") { index, count ->
                                    AgendaNavigationToggle(stringResource(R.string.agenda_hourly_weather), draft.showHourlyWeather, index, count,
                                        "agenda_hourly_weather", pageEnabled && weatherEnabled, R.drawable.ms_sunny,
                                        onCheckedChange = { draft = draft.copy(showHourlyWeather = it) },
                                        summary = if (uiState.settings.weatherEnabled) null else stringResource(R.string.glance_enable_weather_first),
                                        onClick = { openPage(AgendaEditorPage.Hourly) })
                                })
                                add(AgendaControl("undated_tasks") { index, count ->
                                    SettingsToggleItem(stringResource(R.string.agenda_undated_tasks),
                                        if (uiState.settings.calendar.tasksOrg.enabled) null else stringResource(R.string.glance_enable_tasks_first),
                                        draft.showUndatedTasks, index, count,
                                        "agenda_undated_tasks", enabled = pageEnabled && tasksEnabled,
                                        leading = { SettingsIcon(R.drawable.ms_check) }) { draft = draft.copy(showUndatedTasks = it) }
                                })
                            })
                            item("daily_heading") { SettingsHeading(stringResource(R.string.agenda_daily)) }
                            clockSetting("daily_content") {
                                AgendaNavigationToggle(stringResource(R.string.agenda_daily_content), draft.showDailyContent, 0, 1,
                                    "agenda_daily_content", pageEnabled, R.drawable.ms_calendar_month,
                                    onCheckedChange = { draft = draft.copy(showDailyContent = it) },
                                    onClick = { openPage(AgendaEditorPage.Daily) })
                            }
                            relatedSettings({ if (pageEnabled) navigate(it) }, SettingsPage.Calendar to R.string.settings_calendar_agenda,
                                SettingsPage.TasksOrg to R.string.settings_tasks, SettingsPage.Weather to R.string.settings_weather,
                                SettingsPage.Glance to R.string.settings_glance)
                        }
                        AgendaEditorPage.Hourly -> AgendaHourlyWeatherSettings(draft, uiState.weather.snapshot,
                            pageEnabled && weatherEnabled, haptics, hourlyField,
                            onFieldChange = { if (pageEnabled) hourlyField = it }, onChange = { if (pageEnabled) draft = it },
                            modifier = contentModifier.padding(vertical = 16.dp))
                        AgendaEditorPage.Daily -> AgendaDailyContentSettings(uiState, draft, pageEnabled,
                            weatherEnabled, calendarEnabled, tasksEnabled, haptics, contentPage,
                            onPageChange = { if (pageEnabled) contentPage = it },
                            onChange = { if (pageEnabled) draft = it }, modifier = contentModifier.padding(vertical = 16.dp))
                    }
                }
            }
        }
    }
    BackHandler(enabled = saving || contentPage != null || hourlyField != null ||
        (currentPage == AgendaEditorPage.Overview && editingWidget), onBack = back)
}

private fun LazyListScope.agendaControls(controls: List<AgendaControl>) {
    controls.forEachIndexed { index, control -> clockSetting(control.key) { control.content(index, controls.size) } }
}

@Composable
private fun AgendaNavigationToggle(title: String, checked: Boolean, index: Int, count: Int,
    tag: String, enabled: Boolean, @DrawableRes icon: Int, onCheckedChange: (Boolean) -> Unit,
    summary: String? = null, onClick: () -> Unit,
) {
    SettingsActionItem(title, summary, index, count, tag, enabled = enabled, leading = { SettingsIcon(icon) }, trailing = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VerticalDivider(Modifier.height(32.dp))
            Switch(checked, onCheckedChange, enabled = enabled,
                modifier = Modifier.padding(start = 16.dp).testTag("${tag}_switch")
                    .semantics { contentDescription = title })
        }
    }, onClick = onClick)
}

@Composable
private fun AgendaTitle.label(): String = stringResource(when (this) {
    AgendaTitle.Time -> R.string.agenda_title_time
    AgendaTitle.Quote -> R.string.agenda_title_quote
    AgendaTitle.Text -> R.string.agenda_title_text
})
