package com.galaxyrio.gracelauncher.ui.settings

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.FeedPackage
import com.galaxyrio.gracelauncher.data.IconDesign
import com.galaxyrio.gracelauncher.data.icons.IconDominantColor
import com.galaxyrio.gracelauncher.data.launcherIconColors
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.data.LauncherExtension
import com.galaxyrio.gracelauncher.data.LauncherPreferences
import com.galaxyrio.gracelauncher.data.installedExtensions
import com.galaxyrio.gracelauncher.data.openExtensionSettings
import com.galaxyrio.gracelauncher.ui.components.LauncherIcon
import com.galaxyrio.gracelauncher.ui.components.LauncherSymbol
import com.materialkolor.PaletteStyle

@Composable
internal fun ExtensionsSettings(uiState: LauncherUiState, actions: LauncherActions, onBack: () -> Unit) {
    val context = LocalContext.current
    val installed by remember(context) { context.installedExtensions() }.collectAsStateWithLifecycle(initialValue = null)
    SettingsScaffold(stringResource(R.string.settings_extensions), "extensions_settings", onBack) { padding ->
        val extensions = installed ?: return@SettingsScaffold
        if (extensions.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).navigationBarsPadding(), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(32.dp).testTag("extensions_empty"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LauncherIcon(LauncherSymbol.Extension, Modifier.size(48.dp), MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.extensions_empty), style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center)
                    Text(stringResource(R.string.extensions_empty_hint), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        } else {
            val preferences = remember(context) { LauncherPreferences(context) }
            val defaults = IconDesign.defaults(uiState.themedIcons)
            val design = uiState.settings.iconDesign?.design?.withThemeDefaults(defaults) ?: defaults
            SettingsList(padding) {
                item { Spacer(Modifier.height(16.dp)) }
                itemsIndexed(extensions, key = { _, extension -> extension.packageName }) { index, extension ->
                    val pkg = extension.packageName
                    var enabled by remember(pkg) { mutableStateOf(preferences.isExtensionEnabled(pkg)) }
                    val checked = if (pkg == FeedPackage) uiState.settings.feedScreen.enabled else enabled
                    ExtensionItem(extension, index, extensions.size, checked,
                        design = design, paletteStyle = uiState.settings.paletteStyle,
                        onToggle = { value ->
                            if (pkg == FeedPackage) actions.updateFeed { copy(enabled = value) }
                            else {
                                preferences.setExtensionEnabled(pkg, value)
                                enabled = value
                            }
                        }, onOpen = {
                            if (!context.openExtensionSettings(extension)) {
                                Toast.makeText(context, R.string.extensions_open_error, Toast.LENGTH_SHORT).show()
                            }
                        })
                }
            }
        }
    }
}

@Composable
internal fun ExtensionItem(
    extension: LauncherExtension, index: Int, count: Int, enabled: Boolean,
    design: IconDesign = IconDesign.defaults(), paletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    onToggle: (Boolean) -> Unit, onOpen: () -> Unit,
) {
    val tag = "extension:${extension.packageName}"
    val summary = if (extension.official) null else stringResource(R.string.extensions_unofficial)
    SettingsActionItem(extension.label, summary, index, count, tag,
        leading = { ExtensionIcon(extension, design, paletteStyle, Modifier.size(40.dp).testTag("${tag}_icon")) },
        trailing = {
            val label = stringResource(R.string.extensions_enable, extension.label)
            Row(verticalAlignment = Alignment.CenterVertically) {
                VerticalDivider(Modifier.height(32.dp))
                Switch(checked = enabled, onCheckedChange = onToggle, enabled = LocalSettingsStorageState.current.canEdit,
                    modifier = Modifier.padding(start = 16.dp).testTag("${tag}_switch").semantics { contentDescription = label })
            }
        },
        onClick = onOpen,
    )
}

@Composable
private fun ExtensionIcon(
    extension: LauncherExtension, design: IconDesign, paletteStyle: PaletteStyle, modifier: Modifier,
) {
    val glyph = extension.monochrome?.takeIf { design.themeIcons }
    val circle = modifier.clip(CircleShape)
    if (glyph == null) {
        Box(circle) {
            extension.background?.let { Image(it, null, Modifier.fillMaxSize()) }
            Image(extension.icon, null, Modifier.fillMaxSize())
        }
        return
    }

    val scheme = MaterialTheme.colorScheme
    val appColors = if (design.background?.fromApp == true || design.foreground?.fromApp == true) {
        val dark = scheme.surface.luminance() < 0.5f
        remember(extension, dark, paletteStyle) {
            IconDominantColor.of((extension.background ?: extension.icon).asAndroidBitmap())?.let {
                launcherIconColors(it, dark, paletteStyle)
            }
        }
    } else null
    val background = design.background?.resolve(scheme.primaryContainer.toArgb(), appColors?.first, scheme)
        ?: scheme.primaryContainer.toArgb()
    val foreground = design.foreground?.resolve(scheme.onPrimaryContainer.toArgb(), appColors?.second, scheme)
        ?: scheme.onPrimaryContainer.toArgb()
    Image(glyph, null, circle.background(Color(background)), colorFilter = ColorFilter.tint(Color(foreground)))
}
