package com.galaxyrio.gracelauncher.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.AppStackDirection
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.components.resolvedAppStackDirection

@Composable
internal fun AppStackAppearanceSettings(uiState: LauncherUiState, actions: LauncherActions, onBack: () -> Unit) {
    SettingsScaffold(stringResource(R.string.settings_app_stack), "app_stack_appearance", onBack) { padding ->
        SettingsList(padding) {
            item { SettingsHeading(stringResource(R.string.app_stack_direction)) }
            item {
                ClockControlSegment(0, 1, "app_stack_direction_choices") {
                    ClockChoices(AppStackDirection.entries, uiState.settings.listAppearance.resolvedAppStackDirection(),
                        LocalSettingsStorageState.current.canEdit, "app_stack_direction", label = { it.label() }) { direction ->
                        actions.updateSettings { it.copy(listAppearance = it.listAppearance.copy(appStackDirection = direction)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppStackDirection.label(): String = stringResource(when (this) {
    AppStackDirection.LeftToRight -> R.string.app_stack_left_to_right
    AppStackDirection.RightToLeft -> R.string.app_stack_right_to_left
})
