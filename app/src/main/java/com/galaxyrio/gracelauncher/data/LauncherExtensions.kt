package com.galaxyrio.gracelauncher.data

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import com.galaxyrio.gracelauncher.data.icons.renderIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

internal data class LauncherExtension(
    val settings: ComponentName,
    val label: String,
    val icon: ImageBitmap,
    val official: Boolean = false,
) {
    val packageName: String get() = settings.packageName
}

/** Each official APK exports one settings activity with this action and CATEGORY_DEFAULT.
 * Discovery reads only package metadata, including for extensions without a launcher icon. */
private const val SettingsAction = "com.galaxyrio.gracelauncher.action.EXTENSION_SETTINGS"

private fun Context.queryExtensions(): List<LauncherExtension> {
    val pm = packageManager
    @Suppress("DEPRECATION")
    val candidates = pm.queryIntentActivities(Intent(SettingsAction), PackageManager.MATCH_DEFAULT_ONLY)
    return candidates.mapNotNull { match ->
        val activity = match.activityInfo ?: return@mapNotNull null
        val pkg = activity.packageName
        if (!activity.exported || pkg == packageName) return@mapNotNull null
        if (activity.permission != null && checkSelfPermission(activity.permission) != PackageManager.PERMISSION_GRANTED)
            return@mapNotNull null
        val app = activity.applicationInfo
        LauncherExtension(
            settings = ComponentName(pkg, activity.name),
            label = runCatching { app.loadLabel(pm).toString().trim() }.getOrNull().orEmpty().ifEmpty { pkg },
            icon = runCatching { renderIcon(app.loadIcon(pm)) }.getOrElse { renderIcon(pm.defaultActivityIcon) }.asImageBitmap(),
            official = (pkg == FeedPackage || pkg == SearchPackage) &&
                pm.checkSignatures(packageName, pkg) == PackageManager.SIGNATURE_MATCH,
        )
    }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
}

/** Listen only while the extensions page is visible, including during split-screen installs. */
internal fun Context.installedExtensions(): Flow<List<LauncherExtension>> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { trySend(Unit) }
    }
    val filter = IntentFilter().apply {
        addAction(Intent.ACTION_PACKAGE_ADDED)
        addAction(Intent.ACTION_PACKAGE_CHANGED)
        addAction(Intent.ACTION_PACKAGE_REMOVED)
        addDataScheme("package")
    }
    ContextCompat.registerReceiver(this@installedExtensions, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    trySend(Unit)
    awaitClose { unregisterReceiver(receiver) }
}.conflate().map { queryExtensions() }.flowOn(Dispatchers.IO)

internal fun Context.openExtensionSettings(extension: LauncherExtension): Boolean = runCatching {
    startActivity(Intent(SettingsAction).setComponent(extension.settings))
    true
}.getOrDefault(false)
