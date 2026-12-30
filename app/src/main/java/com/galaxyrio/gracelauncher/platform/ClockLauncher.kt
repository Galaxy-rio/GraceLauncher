package com.galaxyrio.gracelauncher.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import android.util.Log
import com.galaxyrio.gracelauncher.data.ClockTab

internal enum class ClockLaunchResult { Opened, NoHandler, Failed }

internal object ClockLauncher {
    fun open(context: Context, appKey: String? = null, tab: ClockTab = ClockTab.AppDefault): ClockLaunchResult = try {
        startFirst(context, if (appKey == null) defaultAppIntents(context, tab) else selectedAppIntents(appKey, tab))
        ClockLaunchResult.Opened
    } catch (error: ActivityNotFoundException) {
        Log.i("ClockLauncher", "No activity handles the clock action (custom=${appKey != null})", error)
        ClockLaunchResult.NoHandler
    } catch (error: Exception) {
        // Permission/OEM failures are not evidence that no clock is installed.
        Log.e("ClockLauncher", "Unable to open the clock (custom=${appKey != null})", error)
        ClockLaunchResult.Failed
    }

    /** Tries each intent in order; the last failure is the one reported. */
    private fun startFirst(context: Context, intents: List<Intent>) {
        intents.dropLast(1).forEach { intent ->
            try {
                context.startActivity(intent)
                return
            } catch (error: Exception) {
                Log.i("ClockLauncher", "Clock cannot open ${intent.action}", error)
            }
        }
        context.startActivity(intents.last())
    }

    // Let Android honor its default app / resolver. A visibility-filtered
    // resolveActivity query must not prevent an otherwise valid launch.
    private fun defaultAppIntents(context: Context, tab: ClockTab): List<Intent> {
        val alarms = Intent(AlarmClock.ACTION_SHOW_ALARMS)
        return when (tab) {
            ClockTab.AppDefault -> listOfNotNull(defaultLauncherIntent(context), alarms)
            ClockTab.Alarms -> listOf(alarms)
            ClockTab.Timers -> listOf(Intent(AlarmClock.ACTION_SHOW_TIMERS), alarms)
        }
    }

    /** Null when nothing, or only Android's app chooser, shows alarms. */
    private fun defaultLauncherIntent(context: Context): Intent? = context.packageManager
        .resolveActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        ?.let(context.packageManager::getLaunchIntentForPackage)

    private fun selectedAppIntents(appKey: String, tab: ClockTab): List<Intent> {
        val component = requireNotNull(ComponentName.unflattenFromString(appKey)) { "Invalid clock app component" }
        val action = when (tab) {
            ClockTab.AppDefault -> null
            ClockTab.Alarms -> AlarmClock.ACTION_SHOW_ALARMS
            ClockTab.Timers -> AlarmClock.ACTION_SHOW_TIMERS
        }
        // Otherwise launch exactly the saved activity, just like its app-list entry.
        // Do not fall back silently to another app if the user's choice was removed.
        return listOfNotNull(action?.let { Intent(it).setPackage(component.packageName) }, Intent.makeMainActivity(component))
    }
}
