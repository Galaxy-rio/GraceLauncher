package com.galaxyrio.gracelauncher.ui.theme

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.galaxyrio.gracelauncher.ui.components.WallpaperBlurSurface
import java.util.function.Consumer

internal enum class WallpaperBlurMode { Unavailable, Window, Regions }

internal fun wallpaperBlurMode(sdk: Int, windowEnabled: Boolean, regionsAllowed: Boolean): WallpaperBlurMode = when {
    sdk >= Build.VERSION_CODES.S && windowEnabled -> WallpaperBlurMode.Window
    sdk >= Build.VERSION_CODES.CINNAMON_BUN && regionsAllowed -> WallpaperBlurMode.Regions
    else -> WallpaperBlurMode.Unavailable
}

@Composable
private fun rememberWindowBlurEnabled(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(WindowManager::class.java) }
    var windowEnabled by remember(manager) { mutableStateOf(manager?.isCrossWindowBlurEnabled == true) }
    DisposableEffect(manager) {
        val listener = Consumer<Boolean> { windowEnabled = it }
        manager?.addCrossWindowBlurEnabledListener(context.mainExecutor, listener)
        onDispose { manager?.removeCrossWindowBlurEnabledListener(listener) }
    }
    return windowEnabled
}

/** Prefer the window even on Android 17. Some devices only expose working SurfaceView regions. */
@Composable
internal fun rememberWallpaperBlurMode(windowEnabled: Boolean = rememberWindowBlurEnabled()): WallpaperBlurMode {
    val regionsAllowed = !windowEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
        rememberRegionBlurAllowed()
    return wallpaperBlurMode(Build.VERSION.SDK_INT, windowEnabled, regionsAllowed)
}

// A false WindowManager result can also mean a temporary restriction on a capable device.
private const val DisableWindowBlurs = "disable_window_blurs"

@RequiresApi(37)
@Composable
private fun rememberRegionBlurAllowed(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) } ?: return false
    val resolver = context.contentResolver
    fun allowed(): Boolean {
        if (power.isPowerSaveMode || power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) return false
        return try {
            Settings.Global.getInt(resolver, DisableWindowBlurs, 0) == 0
        } catch (_: SecurityException) {
            // An OEM may hide the developer option from apps.
            true
        }
    }
    var enabled by remember(context) { mutableStateOf(allowed()) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { enabled = allowed() }
        }
        val thermal = PowerManager.OnThermalStatusChangedListener { enabled = allowed() }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { enabled = allowed() }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        val watchingThermal = runCatching { power.addThermalStatusListener(context.mainExecutor, thermal) }.isSuccess
        val observing = runCatching {
            resolver.registerContentObserver(Settings.Global.getUriFor(DisableWindowBlurs), false, observer)
        }.isSuccess
        onDispose {
            if (observing) resolver.unregisterContentObserver(observer)
            if (watchingThermal) power.removeThermalStatusListener(thermal)
            context.unregisterReceiver(receiver)
        }
    }
    return enabled
}

@Composable
internal fun WallpaperBlur(radius: Dp, modifier: Modifier, mode: WallpaperBlurMode = rememberWallpaperBlurMode()) {
    if (LocalView.current.isInEditMode) return
    val radiusPx = with(LocalDensity.current) { radius.roundToPx() }.coerceIn(0, 150)
    when (mode) {
        WallpaperBlurMode.Window -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val window = (LocalContext.current as? Activity)?.window ?: return
            // DecorView owns the background effect, including reattachment after returning via HOME.
            SideEffect { window.setBackgroundBlurRadius(radiusPx) }
            DisposableEffect(window) {
                onDispose { window.setBackgroundBlurRadius(0) }
            }
        }
        WallpaperBlurMode.Regions -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            // Keep the surface throughout drawer/search transitions, including the clear first frame.
            AndroidView(factory = ::WallpaperBlurSurface, modifier = modifier, update = { it.radiusPx = radiusPx })
        }
        WallpaperBlurMode.Unavailable -> Unit
    }
}
