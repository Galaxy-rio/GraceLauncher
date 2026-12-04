@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.galaxyrio.gracelauncher.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.FontColors
import com.galaxyrio.gracelauncher.data.IconColor
import com.galaxyrio.gracelauncher.data.ListAppearance
import com.galaxyrio.gracelauncher.data.NotificationTextAppearance
import com.galaxyrio.gracelauncher.data.NotificationTextLocation
import com.galaxyrio.gracelauncher.data.ShortcutsFoldersSettings
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.components.displayColor
import org.json.JSONObject

private enum class NotificationAppearanceTab { Style, Font, Color }

private enum class NotificationTextField(val location: NotificationTextLocation, val body: Boolean) {
    ListTitle(NotificationTextLocation.AppList, false), ListBody(NotificationTextLocation.AppList, true),
    MemberTitle(NotificationTextLocation.AppsInPopups, false), MemberBody(NotificationTextLocation.AppsInPopups, true),
    PopupTitle(NotificationTextLocation.Popup, false), PopupBody(NotificationTextLocation.Popup, true);

    val label get() = if (body) R.string.notification_body_label else R.string.notification_title_label
    val defaultSize get() = if (this == PopupTitle) 16 else 14
    fun line(list: ListAppearance) = if (body) list.notificationBody else list.notificationTitle
    fun change(list: ListAppearance, update: (NotificationTextAppearance) -> NotificationTextAppearance): ListAppearance =
        if (body) list.copy(notificationBody = update(list.notificationBody)) else list.copy(notificationTitle = update(list.notificationTitle))
}

private val DraftColorSaver = Saver<IconColor?, String>(
    save = { it?.json()?.toString().orEmpty() },
    restore = { it.takeIf(String::isNotEmpty)?.let { json -> IconColor.decode(JSONObject(json)) } },
)

@Composable
internal fun NotificationAppearanceSettings(uiState: LauncherUiState, actions: LauncherActions, onBack: () -> Unit,
    onAppList: () -> Unit, onManageFonts: () -> Unit) {
    val settings = uiState.settings
    val saved = settings.listAppearance
    val enabled = LocalSettingsStorageState.current.canEdit
    var tab by rememberSaveable { mutableStateOf(NotificationAppearanceTab.Style) }
    val styleList = rememberLazyListState()
    val fontList = rememberLazyListState()
    val colorList = rememberLazyListState()
    var fontField by rememberSaveable { mutableStateOf<NotificationTextField?>(null) }
    var colorField by rememberSaveable { mutableStateOf<NotificationTextField?>(null) }
    var draftColor by rememberSaveable(stateSaver = DraftColorSaver) { mutableStateOf<IconColor?>(null) }
    var slider by remember { mutableStateOf<Pair<NotificationTextField, Int>?>(null) }

    fun save(field: NotificationTextField, update: (NotificationTextAppearance) -> NotificationTextAppearance) {
        if (enabled) actions.updateSettings { it.copy(listAppearance = field.change(it.listAppearance, update)) }
    }
    val editingOpacity = tab == NotificationAppearanceTab.Color
    fun NotificationTextAppearance.withSliderValue(field: NotificationTextField, value: Int) =
        if (editingOpacity) withOpacity(field.location, value) else withTypography(field.location) { it.copy(size = value) }

    // Only overlay the active edit. Changes from storage or the font manager remain visible in other fields.
    val preview = colorField?.let { field -> field.change(saved) { it.withColor(field.location, draftColor) } }
        ?: slider?.let { (field, value) -> field.change(saved) { it.withSliderValue(field, value) } } ?: saved
    fun changeNumber(field: NotificationTextField, value: Int, commit: Boolean) {
        if (commit) {
            save(field) { it.withSliderValue(field, value) }
            slider = null
        } else slider = field to value
    }
    fun closeColor() {
        val field = colorField ?: return
        val value = draftColor
        if (value != field.line(saved).colorAt(field.location)) save(field) { it.withColor(field.location, value) }
        colorField = null
    }
    BackHandler(colorField != null) { closeColor() }
    fontField?.let { field ->
        FontPickerDialog(settings.fontLibrary, field.line(saved).typographyAt(field.location).fontId,
            onSelect = { id -> save(field) { it.withTypography(field.location) { text -> text.copy(fontId = id) } }; fontField = null },
            onManage = { fontField = null; onManageFonts() }, onDismiss = { fontField = null },
            tag = "notification_font_picker")
    }
    ListPreviewScaffold(uiState, preview, settings.iconDesign?.design?.iconSize ?: 100, showNotifications = true,
        onBack = { if (colorField != null) closeColor() else onBack() }) {
        Box(Modifier.fillMaxSize()) {
            when (tab) {
                NotificationAppearanceTab.Style -> NotificationControls("list_notification_controls", styleList) {
                    notificationAppearanceControls(settings.shortcutsFolders, actions)
                }
                NotificationAppearanceTab.Font -> NotificationControls("notification_font_controls", fontList) {
                    for (location in listOf(NotificationTextLocation.AppList, NotificationTextLocation.Popup)) {
                        notificationHeading(location)
                        val list = location == NotificationTextLocation.AppList
                        val count = if (list) 5 else 4
                        if (list) item("app_name") {
                            SettingsActionItem(stringResource(R.string.list_app_name_heading),
                                stringResource(R.string.notification_app_name_settings), 0, count, "notification_app_name", onClick = onAppList)
                        }
                        NotificationTextField.entries.filter { it.location == location }.forEachIndexed { index, field ->
                            val first = index * 2 + if (list) 1 else 0
                            val text = field.line(preview).typographyAt(location)
                            item("font:${field.name}") {
                                SettingsActionItem(stringResource(if (field.body) R.string.notification_body_font else R.string.notification_title_font),
                                    appFontLabel(text.fontId), first, count, "notification_font:${field.name}") { fontField = field }
                            }
                            item("size:${field.name}") {
                                ListSpacingSlider(stringResource(if (field.body) R.string.notification_body_size else R.string.notification_title_size),
                                    text.size, field.defaultSize, 8..32, first + 1, count, "notification_size:${field.name}",
                                    onPreview = { changeNumber(field, it, false) }, suffix = "sp", onCommit = { changeNumber(field, it, true) })
                            }
                        }
                    }
                }
                NotificationAppearanceTab.Color -> NotificationColorsPane(preview, settings.fontColors, colorList, colorField,
                    onOpen = { field -> draftColor = field.line(saved).colorAt(field.location); colorField = field },
                    onColor = { draftColor = it }, onClose = ::closeColor, onOpacity = ::changeNumber)
            }
            if (colorField == null) SettingsModeToolbar(
                labels = listOf(stringResource(R.string.clock_tab_style), stringResource(R.string.settings_font), stringResource(R.string.icon_designer_color)),
                selectedIndex = tab.ordinal, enabled = true, tag = "notification_appearance_toolbar",
                itemTags = NotificationAppearanceTab.entries.map { "notification_tab:${it.name}" },
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = FloatingToolbarDefaults.ScreenOffset + LocalSettingsBottomInset.current),
            ) { slider = null; tab = NotificationAppearanceTab.entries[it] }
        }
    }
}

private fun LazyListScope.notificationAppearanceControls(settings: ShortcutsFoldersSettings, actions: LauncherActions) {
    fun toggle(index: Int, tag: String, title: Int, checked: Boolean, summary: Int? = null, enabled: Boolean = true,
        change: ShortcutsFoldersSettings.(Boolean) -> ShortcutsFoldersSettings) {
        item(tag) {
            SettingsToggleItem(stringResource(title), summary?.let { stringResource(it) }, checked, index, 8, tag,
                enabled = settings.enabled && enabled) { value ->
                actions.updateSettings { it.copy(shortcutsFolders = it.shortcutsFolders.change(value)) }
            }
        }
    }
    toggle(0, "popup_single_line_previews", R.string.popup_single_line_previews, settings.singleLineNotificationPreviews,
        R.string.popup_single_line_previews_summary) { copy(singleLineNotificationPreviews = it) }
    toggle(1, "popup_multiple_app_previews", R.string.popup_multiple_app_previews, settings.multipleAppNotificationPreviews,
        R.string.popup_multiple_app_previews_summary) { copy(multipleAppNotificationPreviews = it) }
    toggle(2, "notification_reduce_repeated_senders", R.string.notification_reduce_repeated_senders, settings.reduceRepeatedSenders) {
        copy(reduceRepeatedSenders = it)
    }
    toggle(3, "notification_center_icons", R.string.notification_center_icons, settings.centerNotificationIcons) {
        copy(centerNotificationIcons = it)
    }
    toggle(4, "notification_absolute_time", R.string.notification_absolute_time, settings.showAbsoluteNotificationTime) {
        copy(showAbsoluteNotificationTime = it)
    }
    toggle(5, "notification_show_popup_button", R.string.notification_show_popup_button, settings.showNotificationPopupButton) {
        copy(showNotificationPopupButton = it)
    }
    toggle(6, "notification_compact_arrow", R.string.notification_compact_arrow, settings.compactNotificationArrow,
        R.string.notification_compact_arrow_summary, enabled = settings.showNotificationPopupButton) { copy(compactNotificationArrow = it) }
    toggle(7, "notification_wider_details", R.string.notification_wider_details, settings.widerNotificationDetails,
        R.string.notification_wider_details_summary) { copy(widerNotificationDetails = it) }
}

@Composable
private fun NotificationControls(tag: String, state: LazyListState, content: LazyListScope.() -> Unit) {
    LazyColumn(Modifier.fillMaxSize().clip(settingsPreviewControlsShape()).testTag(tag),
        state = state, contentPadding = PaddingValues(bottom = 96.dp + LocalSettingsBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap), content = content)
}

private fun LazyListScope.notificationHeading(location: NotificationTextLocation) = item(location.name) {
    SettingsHeading(stringResource(when (location) {
        NotificationTextLocation.AppList -> R.string.settings_favorites_app_list
        NotificationTextLocation.AppsInPopups -> R.string.notification_apps_in_popups
        NotificationTextLocation.Popup -> R.string.notification_popup_heading
    }))
}

@Composable
private fun NotificationColorsPane(list: ListAppearance, colors: FontColors, state: LazyListState, editing: NotificationTextField?,
    onOpen: (NotificationTextField) -> Unit, onColor: (IconColor?) -> Unit, onClose: () -> Unit,
    onOpacity: (NotificationTextField, Int, Boolean) -> Unit) {
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Rect>()
    val bounds = remember(spec) { BoundsTransform { _, _ -> spec } }
    val shape = ListItemDefaults.segmentedShapes(0, 1).shape
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        AnimatedContent(editing, modifier = Modifier.fillMaxSize(),
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "notificationColor") { active ->
            val visibility = this
            val colorModifier: @Composable (NotificationTextField) -> Modifier = { field ->
                Modifier.sharedBounds(rememberSharedContentState("notification_color:${field.name}"), visibility,
                    boundsTransform = bounds, clipInOverlayDuringTransition = OverlayClip(shape))
            }
            if (active != null) {
                IconDesignerColorPicker(stringResource(active.label), active.line(list).colorAt(active.location),
                    MaterialTheme.colorScheme.primary.toArgb(), default = null,
                    onChange = { if (editing == active) onColor(it) }, onClose = { if (editing == active) onClose() },
                    modifier = Modifier.padding(bottom = 16.dp).then(colorModifier(active)), fontColors = colors,
                    inheritedFontColor = active.location.defaultColor(active.body))
            } else NotificationControls("notification_color_controls", state) {
                NotificationTextLocation.entries.forEach { location ->
                    notificationHeading(location)
                    NotificationTextField.entries.filter { it.location == location }.forEachIndexed { index, field ->
                        val line = field.line(list)
                        item("color:${field.name}") {
                            val choice = line.colorAt(location) ?: location.defaultColor(field.body)
                            SettingsActionItem(stringResource(field.label), fontColorSummary(choice), index * 2, 4,
                                "notification_color:${field.name}", enabled = editing == null, modifier = colorModifier(field), trailing = {
                                    Surface(Modifier.size(24.dp), shape = MaterialTheme.shapes.small,
                                        color = line.displayColor(location, field.body)) {}
                                }) { onOpen(field) }
                        }
                        item("opacity:${field.name}") {
                            ListSpacingSlider(stringResource(if (field.body) R.string.notification_body_opacity else R.string.notification_title_opacity),
                                line.opacityAt(location), location.defaultOpacity, 0..100, index * 2 + 1, 4,
                                "notification_opacity:${field.name}", onPreview = { onOpacity(field, it, false) },
                                suffix = "%", enabled = editing == null, onCommit = { onOpacity(field, it, true) })
                        }
                    }
                }
            }
        }
    }
}
