package com.galaxyrio.gracelauncher.ui.settings

import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

internal class SettingsEditorExit {
    var save by mutableStateOf<(suspend () -> Boolean)?>(null)
    var requestSectionChange: ((proceed: () -> Unit) -> Unit)? = null
}

internal val LocalSettingsEditorExit = compositionLocalOf<SettingsEditorExit?> { null }

/** Editors with an explicit Save/Discard dialog decide when a directory click may proceed. */
@Composable
internal fun SettingsSectionChangeHandler(onRequest: (proceed: () -> Unit) -> Unit) {
    val owner = LocalSettingsEditorExit.current ?: return
    val request by rememberUpdatedState(onRequest)
    DisposableEffect(owner) {
        val handler: (proceed: () -> Unit) -> Unit = { proceed -> request(proceed) }
        owner.requestSectionChange = handler
        onDispose { if (owner.requestSectionChange === handler) owner.requestSectionChange = null }
    }
}

/** The app bar and a completed system back use the same save operation. Opening a
 * child destination or cancelling the gesture leaves the editable draft alone. */
@Composable
internal fun rememberSettingsEditorExit(onBack: () -> Unit, save: suspend () -> Boolean): () -> Unit {
    val owner = LocalSettingsEditorExit.current
    val scope = rememberCoroutineScope()
    val latestSave by rememberUpdatedState(save)
    val latestBack by rememberUpdatedState(onBack)
    val commit: suspend () -> Boolean = remember {
        var busy = false
        suspend {
            if (busy) false else {
                busy = true
                try { latestSave() } finally { busy = false }
            }
        }
    }
    DisposableEffect(owner) {
        owner?.save = commit
        onDispose { if (owner?.save === commit) owner.save = null }
    }
    val exit: () -> Unit = { scope.launch { if (commit()) latestBack() } }
    BackHandler(enabled = owner == null, onBack = exit)
    return exit
}

/** Feed the original gesture to NavHost, delaying only the final pop until the
 * editor has persisted its draft. A failed write reverses the same transition. */
internal class SettingsEditorBackInput : NavigationEventInput(), NavigationEventDispatcherOwner {
    override val navigationEventDispatcher = NavigationEventDispatcher().also { it.addInput(this) }

    suspend fun handle(events: Flow<BackEventCompat>, save: suspend () -> Boolean) {
        var started = false
        var commit = false
        try {
            events.collect {
                val event = it.toNavigationEvent()
                if (!started) {
                    dispatchOnBackStarted(event)
                    started = true
                }
                dispatchOnBackProgressed(event)
            }
            commit = save()
        } finally {
            if (commit) dispatchOnBackCompleted() else if (started) dispatchOnBackCancelled()
        }
    }
}
