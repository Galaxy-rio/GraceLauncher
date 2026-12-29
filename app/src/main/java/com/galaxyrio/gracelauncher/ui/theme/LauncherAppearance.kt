package com.galaxyrio.gracelauncher.ui.theme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.galaxyrio.gracelauncher.data.IconDisplaySettings
import com.galaxyrio.gracelauncher.data.IconDesign
import com.galaxyrio.gracelauncher.data.LauncherApp
import com.galaxyrio.gracelauncher.data.WallpaperTextMode
import com.galaxyrio.gracelauncher.data.IconColor
import com.materialkolor.palettes.TonalPalette

data class LauncherAppearance(val darkText: Boolean = false, val themedIcons: Boolean = false, val iconSize: Int = 100,
    val iconDisplay: IconDisplaySettings = IconDisplaySettings(), val textColor: Color? = null,
    val textShadow: Shadow = Shadow.None) {
    val text: Color get() = textColor ?: if (darkText) Color(0xFF202025) else Color(0xFFFAF9FE)
}

val LocalLauncherAppearance = staticCompositionLocalOf { LauncherAppearance() }

/** The settings preview, app list and search resolve the same saved overlay color. */
internal fun LauncherAppearance.wallpaperTint(primary: Color, choice: IconColor? = null,
    colorScheme: androidx.compose.material3.ColorScheme? = null): Color {
    // Adjust primary's tone, not a black scrim. Dark text gets a matching light tint.
    // Change tone within the already selected theme palette; do not generate a
    // second Tonal Spot scheme that discards the user's chosen style/chroma.
    val automatic = Color(TonalPalette.fromInt(primary.toArgb()).tone(if (darkText) 95 else 10))
    return choice?.resolve(primary.toArgb(), colorScheme = colorScheme)?.let(::Color) ?: automatic
}

/** One resolver for every row: a per-app override wins, else the shared setting. */
fun LauncherApp.effectiveDisplay(appearance: LauncherAppearance): IconDisplaySettings =
    iconDisplay ?: appearance.iconDisplay

@Composable
@Suppress("UNUSED_PARAMETER") // Retain the legacy call signature while font colors replace wallpaper text modes.
fun rememberLauncherAppearance(mode: WallpaperTextMode, themedIcons: Boolean, iconSize: Int = 100,
    iconDisplay: IconDisplaySettings = IconDisplaySettings()): LauncherAppearance {
    val text = resolvedFontColor(onWallpaper = true)
    return LauncherAppearance(
        darkText = text.luminance() < 0.5f,
        themedIcons = themedIcons,
        iconSize = iconSize.coerceIn(IconDesign.IconSizeRange),
        iconDisplay = iconDisplay,
        textColor = text,
        textShadow = resolvedFontShadow().shadow,
    )
}

data class LauncherBatteryState(
    val percent: Int,
    val isCharging: Boolean,
    val isLow: Boolean = false,
    val isPowerSave: Boolean = false,
)

/** Read level and charging status together so a plug change updates the icon at the same level. */
@Composable
fun rememberBatteryState(): LauncherBatteryState? {
    val context = LocalContext.current
    var battery by remember(context) { mutableStateOf<LauncherBatteryState?>(null) }
    DisposableEffect(context) {
        val power = context.getSystemService(PowerManager::class.java)
        // Power saver changes arrive on their own broadcast, so keep the last battery update around.
        var lastBattery: Intent? = null
        fun update(received: Intent?) {
            if (received?.action == Intent.ACTION_BATTERY_CHANGED) lastBattery = received
            val intent = lastBattery ?: return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            battery = if (level >= 0 && scale > 0) LauncherBatteryState(
                percent = (100L * level / scale).coerceIn(0L, 100L).toInt(),
                isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    (status == BatteryManager.BATTERY_STATUS_FULL && plugged),
                isLow = intent.getBooleanExtra(BatteryManager.EXTRA_BATTERY_LOW, false),
                isPowerSave = power?.isPowerSaveMode == true,
            ) else null
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                update(intent)
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply { addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) }
        update(ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED))
        onDispose { context.unregisterReceiver(receiver) }
    }
    return battery
}
