package com.galaxyrio.gracelauncher

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.ComponentName
import android.content.Intent
import android.provider.AlarmClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.galaxyrio.gracelauncher.data.ClockTab
import com.galaxyrio.gracelauncher.platform.ClockLaunchResult
import com.galaxyrio.gracelauncher.platform.ClockLauncher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClockLauncherTest {
    /** [failingActions] limits the failure to those actions; null fails every launch. */
    private class RecordingContext(
        private val failure: Exception? = null,
        private val failingActions: Set<String>? = null,
    ) :
        ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
        val launches = mutableListOf<Intent>()

        override fun startActivity(intent: Intent) {
            launches += intent
            failure?.takeIf { failingActions == null || intent.action in failingActions }?.let { throw it }
        }
    }

    @Test fun alwaysAttemptsTheUnrestrictedStandardIntentFirst() {
        val context = RecordingContext()
        assertEquals(ClockLaunchResult.Opened, ClockLauncher.open(context) { throw AssertionError("Unexpected package lookup") })
        val intent = context.launches.single()
        assertEquals(AlarmClock.ACTION_SHOW_ALARMS, intent.action)
        assertNull(intent.component)
        assertNull(intent.`package`)
        assertNull(intent.selector)
    }

    @Test fun missingHandlerIsReportedWithoutTryingAnotherAlarmIntent() {
        val context = RecordingContext(ActivityNotFoundException("No clock handler"))
        assertEquals(ClockLaunchResult.NoHandler, ClockLauncher.open(context, tab = ClockTab.Alarms))
        assertEquals(1, context.launches.size)
    }

    @Test fun permissionFailureIsNotMisreportedAsAMissingApp() {
        val context = RecordingContext(SecurityException("Clock activity is protected"))
        assertEquals(ClockLaunchResult.Failed, ClockLauncher.open(context, tab = ClockTab.Alarms))
        assertEquals(1, context.launches.size)
    }

    @Test fun selectedClockLaunchesThatExactLauncherActivity() {
        val context = RecordingContext()
        val component = ComponentName("selected.clock", "selected.clock.Main")
        assertEquals(ClockLaunchResult.Opened, ClockLauncher.open(context, component.flattenToString()))
        val intent = context.launches.single()
        assertEquals(component, intent.component)
        assertEquals(Intent.ACTION_MAIN, intent.action)
        org.junit.Assert.assertTrue(intent.hasCategory(Intent.CATEGORY_LAUNCHER))
    }

    @Test fun removedCustomAppDoesNotSilentlyLaunchTheDefaultClock() {
        val context = RecordingContext(ActivityNotFoundException("Uninstalled"))
        assertEquals(ClockLaunchResult.NoHandler, ClockLauncher.open(context, "removed/removed.Clock"))
        assertEquals(1, context.launches.size)
        assertEquals(Intent.ACTION_MAIN, context.launches.single().action)
    }

    @Test fun timersUseTheClockHomeBeforeFallingBackToAlarms() {
        val supported = RecordingContext()
        assertEquals(ClockLaunchResult.Opened, ClockLauncher.open(supported, tab = ClockTab.Timers) {
            throw AssertionError("A working timer needs no default clock lookup")
        })
        assertEquals(listOf(AlarmClock.ACTION_SHOW_TIMERS), supported.launches.map { it.action })
        listOf(ActivityNotFoundException(), SecurityException()).forEach { failure ->
            val context = RecordingContext(failure, setOf(AlarmClock.ACTION_SHOW_TIMERS))
            assertEquals(ClockLaunchResult.Opened, ClockLauncher.open(context, tab = ClockTab.Timers) { Intent(Intent.ACTION_MAIN) })
            assertEquals(listOf(AlarmClock.ACTION_SHOW_TIMERS, Intent.ACTION_MAIN), context.launches.map { it.action })
        }
        val missing = RecordingContext(ActivityNotFoundException(), setOf(AlarmClock.ACTION_SHOW_TIMERS, Intent.ACTION_MAIN))
        assertEquals(ClockLaunchResult.Opened, ClockLauncher.open(missing, tab = ClockTab.Timers) { Intent(Intent.ACTION_MAIN) })
        assertEquals(listOf(AlarmClock.ACTION_SHOW_TIMERS, Intent.ACTION_MAIN, AlarmClock.ACTION_SHOW_ALARMS),
            missing.launches.map { it.action })
    }

    @Test fun selectedClockReceivesTheTabActionInItsOwnPackage() {
        mapOf(ClockTab.Alarms to AlarmClock.ACTION_SHOW_ALARMS, ClockTab.Timers to AlarmClock.ACTION_SHOW_TIMERS).forEach { (tab, action) ->
            val context = RecordingContext()
            assertEquals(ClockLaunchResult.Opened, ClockLauncher.open(context, "selected.clock/selected.clock.Main", tab))
            val intent = context.launches.single()
            assertEquals(action, intent.action)
            assertEquals("selected.clock", intent.`package`)
        }
    }

    @Test fun selectedClockOpensNormallyWhenItsTabIsMissingOrProtected() {
        listOf(ActivityNotFoundException(), SecurityException()).forEach { failure ->
            val context = RecordingContext(failure, setOf(AlarmClock.ACTION_SHOW_TIMERS))
            assertEquals(ClockLaunchResult.Opened,
                ClockLauncher.open(context, "selected.clock/selected.clock.Main", ClockTab.Timers))
            assertEquals(2, context.launches.size)
            assertEquals(ComponentName("selected.clock", "selected.clock.Main"), context.launches.last().component)
        }
    }

    @Test fun unavailableOrFailedLookupDoesNotBlockTheAlarmIntent() {
        val context = RecordingContext()
        assertEquals(ClockLaunchResult.Opened, ClockLauncher.open(context, tab = ClockTab.AppDefault) { null })
        assertEquals(ClockLaunchResult.Opened, ClockLauncher.open(context, tab = ClockTab.AppDefault) {
            throw SecurityException("Package query denied")
        })
        assertEquals(listOf(AlarmClock.ACTION_SHOW_ALARMS, AlarmClock.ACTION_SHOW_ALARMS), context.launches.map { it.action })
    }

    @Test fun malformedSavedChoiceFailsSafely() {
        val context = RecordingContext()
        assertEquals(ClockLaunchResult.Failed, ClockLauncher.open(context, "not-a-component"))
        assertEquals(0, context.launches.size)
    }
}
