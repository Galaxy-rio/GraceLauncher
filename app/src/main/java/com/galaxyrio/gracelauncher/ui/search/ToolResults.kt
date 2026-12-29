package com.galaxyrio.gracelauncher.ui.search

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.ToolResult
import com.galaxyrio.gracelauncher.platform.SearchLauncher
import com.galaxyrio.gracelauncher.ui.components.LauncherLayout
import com.galaxyrio.gracelauncher.ui.theme.FontShadowText as Text
import com.galaxyrio.gracelauncher.ui.theme.LocalLauncherAppearance
import com.galaxyrio.gracelauncher.ui.theme.WithoutFontShadow
import java.time.LocalTime
import java.time.format.DateTimeFormatter

internal fun Context.openTool(result: ToolResult): Boolean = when (result) {
    is ToolResult.Conversion -> copyAnswer(result.values.first())
    else -> SearchLauncher.quickAction(this, result)
}

private fun Context.copyAnswer(value: String): Boolean = runCatching {
    val clipboard = getSystemService(ClipboardManager::class.java) ?: return false
    clipboard.setPrimaryClip(ClipData.newPlainText(value, value))
    if (Build.VERSION.SDK_INT < 33) {
        Toast.makeText(this, getString(R.string.search_calculator_copied, value), Toast.LENGTH_SHORT).show()
    }
    true
}.getOrDefault(false)

private data class ToolLabel(val tag: String, val icon: Int, val title: String, val detail: String?)

@Composable
private fun ToolResult.label(): ToolLabel = when (this) {
    is ToolResult.Email -> ToolLabel("search_quick_email", R.drawable.ms_send, stringResource(R.string.search_quick_email), address)
    is ToolResult.Website -> ToolLabel("search_quick_website", R.drawable.ms_language, stringResource(R.string.search_quick_website), url)
    is ToolResult.Alarm -> {
        val format = if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
        val time = LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern(format, LocalConfiguration.current.locales[0]))
        ToolLabel("search_quick_alarm", R.drawable.ms_schedule, stringResource(R.string.search_quick_alarm), time)
    }
    is ToolResult.Timer -> {
        val time = String.format(LocalConfiguration.current.locales[0], "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
        ToolLabel("search_quick_timer", R.drawable.ms_hourglass_empty, stringResource(R.string.search_quick_timer), time)
    }
    is ToolResult.Conversion -> if (date != null) {
        ToolLabel("search_currency_result", R.drawable.ms_currency_exchange, values.first(), stringResource(R.string.search_currency_date, date))
    } else ToolLabel("search_unit_result", R.drawable.ms_linear_scale, values.first(), null)
}

@Composable
internal fun ToolResultRow(result: ToolResult, first: Boolean = false, onClick: () -> Unit) {
    val appearance = LocalLauncherAppearance.current
    val row = result.label()
    val iconSize = 40.dp
    Row(Modifier.fillMaxWidth().heightIn(min = LauncherLayout.RowMinHeight).testTag(row.tag)
        .clip(LauncherLayout.RowShape).clickable(onClick = onClick)
        .semantics { selected = first }.padding(LauncherLayout.ContentInset), verticalAlignment = Alignment.CenterVertically) {
        Surface(Modifier.size(iconSize), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
            Box(contentAlignment = Alignment.Center) { Icon(painterResource(row.icon), null, Modifier.size(24.dp)) }
        }
        Spacer(Modifier.width(LauncherLayout.IconLabelGap))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(row.title, Modifier.weight(1f, fill = false), color = appearance.text,
                    style = MaterialTheme.typography.bodyLarge.copy(shadow = appearance.textShadow,
                        fontWeight = if (first) FontWeight.Bold else FontWeight.Normal),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (first) Box(Modifier.padding(start = 8.dp).size(5.dp).background(appearance.text, CircleShape)
                    .testTag("search_first_result_dot"))
            }
            if (row.detail != null) Text(row.detail, color = appearance.text.copy(alpha = .8f),
                style = MaterialTheme.typography.bodySmall.copy(shadow = appearance.textShadow),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (result is ToolResult.Conversion && result.values.size > 1) {
        val context = LocalContext.current
        LazyRow(Modifier.fillMaxWidth().testTag(row.tag + "_more"),
            contentPadding = PaddingValues(start = LauncherLayout.ContentInset + iconSize + LauncherLayout.IconLabelGap,
                end = LauncherLayout.ContentInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(result.values.drop(1), key = { it }) { answer ->
                WithoutFontShadow {
                    Surface(onClick = { context.copyAnswer(answer) }, shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Text(answer, Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
