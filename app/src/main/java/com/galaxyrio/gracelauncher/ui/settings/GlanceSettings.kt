package com.galaxyrio.gracelauncher.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.GraceWidget
import com.galaxyrio.gracelauncher.data.weather.WeatherStatus
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.ScheduleStatus
import com.galaxyrio.gracelauncher.ui.components.LauncherIcon
import com.galaxyrio.gracelauncher.ui.components.LauncherSymbol

@Composable
internal fun GlanceSettings(
    uiState: LauncherUiState,
    actions: LauncherActions,
    onBack: () -> Unit,
    navigate: (SettingsPage) -> Unit,
) {
    val settings = uiState.settings
    val shown = GraceWidget.ClockCalendar.enabled(settings)
    LifecycleResumeEffect(settings.weatherEnabled, settings.weatherLocationId, settings.weatherConnection) {
        if (settings.weatherEnabled) actions.refreshWeatherIfNeeded()
        onPauseOrDispose { }
    }
    SettingsScaffold(stringResource(R.string.settings_glance), "settings_glance", onBack) { padding ->
        SettingsList(padding) {
            item {
                SettingsFeatureBanner(stringResource(R.string.glance_show_on_home), shown, "glance_enabled") { value ->
                    actions.updateSettings { GraceWidget.ClockCalendar.setEnabled(it, value) }
                }
            }
            appearanceLinks(navigate, ClockEditorPage.entries)
            item { SettingsHeading(stringResource(R.string.glance_sources)) }
            item {
                SettingsActionItem(stringResource(R.string.settings_clock),
                    if (settings.clockEnabled) clockAppSummary(uiState) else stringResource(R.string.glance_off),
                    0, 4, "settings_clock", leading = { LauncherIcon(LauncherSymbol.Clock) }) {
                    navigate(SettingsPage.Clock)
                }
            }
            item {
                SettingsActionItem(stringResource(R.string.settings_calendar_agenda), glanceCalendarSummary(uiState),
                    1, 4, "calendar_agenda", leading = { LauncherIcon(LauncherSymbol.Calendar) }) {
                    navigate(SettingsPage.Calendar)
                }
            }
            item {
                SettingsActionItem(stringResource(R.string.settings_tasks), tasksStatusSummary(uiState.tasks.status),
                    2, 4, "glance_tasks", leading = { LauncherIcon(LauncherSymbol.Check) }) {
                    navigate(SettingsPage.TasksOrg)
                }
            }
            item {
                SettingsActionItem(stringResource(R.string.settings_weather), glanceWeatherSummary(uiState),
                    3, 4, "settings_weather", leading = { LauncherIcon(LauncherSymbol.Weather) }) {
                    navigate(SettingsPage.Weather)
                }
            }
            relatedSettings(navigate, SettingsPage.AgendaAppearance to R.string.settings_agenda_panel)
        }
    }
}

@Composable
private fun glanceCalendarSummary(uiState: LauncherUiState): String {
    if (!uiState.settings.calendarAgenda) return stringResource(R.string.glance_off)
    return when (uiState.scheduleStatus) {
        ScheduleStatus.PermissionRequired -> stringResource(R.string.widget_calendar_access)
        ScheduleStatus.Loading -> stringResource(R.string.calendar_sources_loading)
        ScheduleStatus.Error -> stringResource(R.string.calendar_error)
        ScheduleStatus.Ready -> {
            val ids = uiState.settings.calendar.selectedCalendarIds
            if (ids == null) stringResource(R.string.calendar_sources_visible)
            else pluralStringResource(R.plurals.calendar_sources_selected, ids.size, ids.size)
        }
    }
}

@Composable
private fun glanceWeatherSummary(uiState: LauncherUiState): String {
    if (!uiState.settings.weatherEnabled) return stringResource(R.string.glance_off)
    return when (uiState.weather.status) {
        WeatherStatus.Ready -> uiState.weather.snapshot?.location?.name ?: stringResource(R.string.glance_connected)
        WeatherStatus.NotInstalled -> stringResource(R.string.weather_settings_install)
        WeatherStatus.PermissionRequired -> stringResource(R.string.weather_settings_allow)
        WeatherStatus.Error, WeatherStatus.UnsupportedVersion -> stringResource(R.string.glance_weather_connection)
        else -> stringResource(R.string.weather_gadgetbridge_waiting)
    }
}
