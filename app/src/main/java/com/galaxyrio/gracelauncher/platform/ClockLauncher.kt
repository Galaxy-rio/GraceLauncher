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
    fun open(
        context: Context,
        appKey: String? = null,
        tab: ClockTab = ClockTab.defaultFor(appKey),
        resolveDefault: (Context) -> Intent? = ::defaultLauncherIntent,
    ): ClockLaunchResult = try {
        if (appKey == null) openSystemClock(context, tab, resolveDefault)
        else openSelectedClock(context, appKey, tab)
        ClockLaunchResult.Opened
    } catch (error: ActivityNotFoundException) {
        Log.i("ClockLauncher", "No activity handles the clock action (custom=${appKey != null})", error)
        ClockLaunchResult.NoHandler
    } catch (error: Exception) {
        // Permission/OEM failures are not evidence that no clock is installed.
        Log.e("ClockLauncher", "Unable to open the clock (custom=${appKey != null})", error)
        ClockLaunchResult.Failed
    }

    /** Only intermediate attempts use this helper; the final failure is reported to the caller. */
    private fun tryStart(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (error: ActivityNotFoundException) {
        false
    } catch (error: SecurityException) {
        false
    }

    private fun openSystemClock(context: Context, tab: ClockTab, resolveDefault: (Context) -> Intent?) {
        if (tab == ClockTab.Timers && tryStart(context, Intent(AlarmClock.ACTION_SHOW_TIMERS))) return
        if (tab != ClockTab.Alarms) {
            // A filtered or failed package query must not block the standard alarm intent.
            val main = try {
                resolveDefault(context)
            } catch (error: Exception) {
                Log.i("ClockLauncher", "Cannot resolve the default clock", error)
                null
            }
            if (main != null && tryStart(context, main)) return
        }
        context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS))
    }

    private fun defaultLauncherIntent(context: Context): Intent? {
        val manager = context.packageManager
        val alarms = Intent(AlarmClock.ACTION_SHOW_ALARMS)
        val flags = PackageManager.MATCH_DEFAULT_ONLY
        val resolved = manager.resolveActivity(alarms, flags)?.activityInfo ?: return null
        // Android may return its chooser instead of an actual alarm handler.
        if (manager.queryIntentActivities(alarms, flags).none {
                it.activityInfo?.packageName == resolved.packageName && it.activityInfo?.name == resolved.name
            }) return null
        return manager.getLaunchIntentForPackage(resolved.packageName)
    }

    private fun openSelectedClock(context: Context, appKey: String, tab: ClockTab) {
        val component = requireNotNull(ComponentName.unflattenFromString(appKey)) { "Invalid clock app component" }
        val action = when (tab) {
            ClockTab.AppDefault -> null
            ClockTab.Alarms -> AlarmClock.ACTION_SHOW_ALARMS
            ClockTab.Timers -> AlarmClock.ACTION_SHOW_TIMERS
        }
        // Otherwise launch exactly the saved activity, just like its app-list entry.
        // Do not fall back silently to another app if the user's choice was removed.
        if (action != null && tryStart(context, Intent(action).setPackage(component.packageName))) return
        context.startActivity(Intent.makeMainActivity(component))
    }
}
