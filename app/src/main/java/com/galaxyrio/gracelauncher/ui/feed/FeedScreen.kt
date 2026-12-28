package com.galaxyrio.gracelauncher.ui.feed

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.FeedScreenSettings
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.components.statusBarContentFade
import com.galaxyrio.gracelauncher.ui.widgets.HomeEditHandle

@Composable
internal fun FeedScreen(
    uiState: LauncherUiState, actions: LauncherActions, topInset: Dp, bottomInset: Dp, homeContentTop: Dp,
    editingLayout: Boolean, enabled: Boolean, modifier: Modifier = Modifier,
    startMargin: Dp = 0.dp, endMargin: Dp = 0.dp,
) {
    val settings = uiState.settings.feedScreen
    var offset by remember(settings.topOffsetDp) { mutableFloatStateOf(settings.topOffsetDp) }
    fun save(value: Float) {
        actions.updateSettings { it.copy(feedScreen = it.feedScreen.copy(topOffsetDp = value)) }
    }
    BoxWithConstraints(modifier.fillMaxSize().testTag("feed_screen")) {
        val defaultTop = topInset + 12.dp
        val maxOffset = (maxHeight - bottomInset - 56.dp - defaultTop).value.coerceIn(0f, FeedScreenSettings.MaxTopOffsetDp)
        val visibleOffset = offset.coerceIn(0f, maxOffset).dp
        val top = if (settings.alignWithHome) homeContentTop else defaultTop + visibleOffset
        val button = uiState.settings.graceButton
        val bottom = if (button.isVisible(appList = false)) {
            maxHeight - button.layout.bounds(maxWidth.value, maxHeight.value, topInset.value, bottomInset.value).top.dp
        } else bottomInset
        FeedContent(
            modifier = Modifier.fillMaxSize().statusBarContentFade(minOf(defaultTop, top)),
            contentPadding = PaddingValues(start = startMargin, end = endMargin, top = top, bottom = bottom),
            settings = settings,
            enabled = enabled && !editingLayout && !uiState.isLoadingSettings && !uiState.settingsLoadFailed,
            editingLayout = editingLayout,
        )
        if (editingLayout && !settings.alignWithHome) HomeEditHandle(
            label = stringResource(R.string.homepage_adjust_height), changed = offset != 0f,
            tag = "feed_screen_position_handle",
            onReset = { offset = 0f; save(0f) },
            onDelta = { delta -> offset = (offset.coerceIn(0f, maxOffset) + delta).coerceIn(0f, maxOffset) },
            onFinished = { save(offset) },
            modifier = Modifier.padding(start = startMargin + 16.dp, end = endMargin + 16.dp)
                .offset(y = topInset + visibleOffset),
        )
    }
}
