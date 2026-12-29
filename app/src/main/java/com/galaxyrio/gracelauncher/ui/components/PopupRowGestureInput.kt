package com.galaxyrio.gracelauncher.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.galaxyrio.gracelauncher.data.PopupGesture
import com.galaxyrio.gracelauncher.data.PopupGestureAction
import com.galaxyrio.gracelauncher.data.ShortcutsFoldersSettings
import kotlin.math.abs

/** Shared by the whole row and each notification's separate, stationary touch region. */
@Composable
internal fun Modifier.popupRowGestureInput(
    key: String,
    enabled: Boolean,
    settings: ShortcutsFoldersSettings,
    resolve: (PopupGesture) -> PopupGestureAction?,
    perform: (PopupGesture) -> Unit,
    prepare: () -> Unit = {},
    onPopupDrag: ((Boolean) -> Unit)? = null,
    onPopupDragEnd: (Boolean) -> Unit = {},
    onPull: (Float, Boolean) -> Unit = { _, _ -> },
    inSwipeArea: (Float) -> Boolean = { true },
    canStart: (Offset) -> Boolean = { true },
): Modifier {
    val currentResolve by rememberUpdatedState(resolve)
    val currentPerform by rememberUpdatedState(perform)
    val currentPrepare by rememberUpdatedState(prepare)
    val currentDrag by rememberUpdatedState(onPopupDrag)
    val currentEnd by rememberUpdatedState(onPopupDragEnd)
    val currentPull by rememberUpdatedState(onPull)
    val currentArea by rememberUpdatedState(inSwipeArea)
    val currentCanStart by rememberUpdatedState(canStart)
    val leftEnabled = enabled && resolve(PopupGesture.SwipeLeft) != null
    val rightEnabled = enabled && resolve(PopupGesture.SwipeRight) != null
    return pointerInput(key, enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (currentArea(down.position.x)) {
                currentPrepare()
            } else {
                // Let the pager and vertical list claim motion first. With both side
                // pages off an unclaimed horizontal drag must not turn into a tap.
                awaitPointerEvent(PointerEventPass.Final) // Skip DOWN.
                val slop = viewConfiguration.touchSlop
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Final).changes
                        .firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || change.isConsumed) break
                    val delta = change.position - down.position
                    if (abs(delta.x) > slop || abs(delta.y) > slop) {
                        if (abs(delta.x) > abs(delta.y)) change.consume()
                        break
                    }
                }
            }
        }
    }.pointerInput(key, enabled, leftEnabled, rightEnabled, settings) {
        if (!enabled || (!leftEnabled && !rightEnabled)) return@pointerInput
        val popup = PopupSwipeIntent(reversalSlop = 8.dp.toPx())
        var direction: PopupGesture? = null
        var action: PopupGestureAction? = null
        var travel = 0f
        fun reset() {
            popup.reset(); direction = null; action = null; travel = 0f
            currentPull(0f, false)
        }
        try {
            detectPopupDragGestures(
                extraDistance = settings.popupSwipeDistanceDp.coerceIn(0, 48).dp.toPx(),
                maxAngleDegrees = settings.popupSwipeAngleDegrees.coerceIn(10, 90),
                leftEnabled = leftEnabled, rightEnabled = rightEnabled,
                canStart = { currentArea(it.x) && currentCanStart(it) },
                onDragStart = { reset(); currentPull(0f, true) },
                onDragCancel = { if (popup.revealed) currentEnd(false); reset() },
                onDragEnd = {
                    if (popup.revealed) {
                        // A nested panel replaces this row. Keep the gesture alive until UP
                        // so reversing it can still cancel navigation.
                        if (currentDrag != null) currentEnd(popup.expanded)
                        else if (popup.expanded) direction?.let(currentPerform)
                    }
                    else if (travel >= 40.dp.toPx()) direction?.let(currentPerform)
                    reset()
                },
            ) { change, amount ->
                change.consume()
                if (direction == null) {
                    direction = if (amount < 0f) PopupGesture.SwipeLeft else PopupGesture.SwipeRight
                    action = currentResolve(requireNotNull(direction))
                }
                val sign = if (direction == PopupGesture.SwipeLeft) -1f else 1f
                if (action == PopupGestureAction.OpenPopup) {
                    popup.drag(amount * sign)?.let { currentDrag?.invoke(it) }
                } else {
                    travel = (travel + amount * sign).coerceAtLeast(0f)
                    currentPull(travel * sign, true)
                }
            }
        } finally {
            if (popup.revealed) currentEnd(false)
            reset()
        }
    }
}

internal fun resistedSignedPopupPull(distance: Float, resistance: Float): Float =
    if (distance <= 0f) resistedPopupPull(-distance, resistance) else -resistedPopupPull(distance, resistance)
