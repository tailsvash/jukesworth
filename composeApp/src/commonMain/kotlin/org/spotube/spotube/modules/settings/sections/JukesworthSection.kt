/*
 * Jukesworth additions (personal fork of Spotube by Kingkor Roy Tirtho and Spotube Contributors).
 * Licensed under the GNU AGPL v3 or later, like the rest of the app. Made with AI help.
 */
package org.spotube.spotube.modules.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import compose.icons.FeatherIcons
import compose.icons.feathericons.Activity
import compose.icons.feathericons.FileText
import compose.icons.feathericons.Image
import compose.icons.feathericons.Music
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberDirectoryPickerLauncher
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.path
import org.spotube.millennium.composables.MillenniumButton
import org.spotube.millennium.composables.MillenniumButtonStyle
import org.spotube.millennium.composables.MillenniumDialog
import org.spotube.millennium.composables.MillenniumSlider
import org.spotube.spotube.core.ui.theming.AppTheme
import org.spotube.spotube.jukesworth.JukesBackground
import org.spotube.spotube.jukesworth.JukesConfigStore
import org.spotube.spotube.jukesworth.SourceTester
import org.spotube.spotube.jukesworth.YtDlp
import org.spotube.spotube.modules.settings.components.SettingCardItem
import org.spotube.spotube.modules.settings.components.SwitchSettingCard
import kotlin.math.roundToInt

internal fun LazyListScope.jukesworthSection() {
    item(key = "jukesworth-header") {
        Text(
            "Jukesworth",
            style = AppTheme.typography.titleMedium,
            color = AppTheme.colors.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 4.dp))
    }
    settingsSectionCard(
        items = listOf(
            { JukesBackgroundSettings() },
            { JukesPlaybackSettings() }
        ))
}

@Composable
private fun JukesBackgroundSettings() {
    val cfg by JukesConfigStore.config.collectAsState()
    val currentFile by JukesBackground.currentFile.collectAsState()
    val isFolder = JukesBackground.isFolder(cfg.backgroundPath)
    val imagePicker = rememberFilePickerLauncher(type = FileKitType.Image) { file ->
        if (file != null) JukesConfigStore.update { copy(backgroundPath = file.path, backgroundEnabled = true) }
    }
    val folderPicker = rememberDirectoryPickerLauncher { dir ->
        if (dir != null) JukesConfigStore.update { copy(backgroundPath = dir.path, backgroundEnabled = true) }
    }
    Column {
        SwitchSettingCard(
            title = "Custom background",
            subtitle = when {
                cfg.backgroundPath == null -> "No picture chosen yet"
                isFolder -> "Folder: ${cfg.backgroundPath}" + (currentFile?.let { "\nShowing: ${it.substringAfterLast('/').substringAfterLast('\\')}" } ?: "")
                else -> "Picture: ${cfg.backgroundPath}"
            },
            icon = { SettingsItemIcon(FeatherIcons.Image, "Custom background") },
            checked = cfg.backgroundEnabled,
            onCheckedChange = { on -> JukesConfigStore.update { copy(backgroundEnabled = on) } })
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MillenniumButton(onClick = { imagePicker.launch() }, style = MillenniumButtonStyle.Secondary) { Text("Choose picture") }
            MillenniumButton(onClick = { folderPicker.launch() }, style = MillenniumButtonStyle.Secondary) { Text("Choose folder") }
            if (isFolder) {
                MillenniumButton(onClick = { JukesBackground.refresh(advance = true) }, style = MillenniumButtonStyle.Quiet) { Text("Next picture") }
            }
        }
        LabeledSlider("Dim (readability): ${(cfg.dim * 100).roundToInt()}%", cfg.dim, 0f..0.95f) { v ->
            JukesConfigStore.update { copy(dim = v) }
        }
        LabeledSlider("Blur: ${cfg.blur.roundToInt()}", cfg.blur, 0f..30f) { v ->
            JukesConfigStore.update { copy(blur = v) }
        }
        if (isFolder) {
            LabeledSlider(
                if (cfg.cycleMinutes == 0) "Change picture: off" else "Change picture every ${cfg.cycleMinutes} min",
                cfg.cycleMinutes.toFloat(), 0f..60f, steps = 11) { v ->
                JukesConfigStore.update { copy(cycleMinutes = (v / 5f).roundToInt() * 5) }
            }
            SwitchSettingCard(
                title = "Shuffle folder",
                checked = cfg.shuffle,
                onCheckedChange = { on -> JukesConfigStore.update { copy(shuffle = on) } })
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onChange: (Float) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(label, style = AppTheme.typography.bodyMedium, color = AppTheme.colors.onSurface)
        MillenniumSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            label = label,
            valueRange = range,
            steps = steps,
            modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun JukesPlaybackSettings() {
    val cfg by JukesConfigStore.config.collectAsState()
    var showLog by remember { mutableStateOf(false) }
    Column {
        SwitchSettingCard(
            title = "Prefer yt-dlp engine",
            subtitle = YtDlp.path?.let { "Using $it. The built-in NewPipe engine is the backup. (Pick \"Jukesworth yt-dlp\" as the audio source in Plugins.)" }
                ?: "yt-dlp wasn't found. Install it (or put it next to the app) to use it; the built-in engine is used meanwhile.",
            icon = { SettingsItemIcon(FeatherIcons.Music, "yt-dlp") },
            checked = cfg.preferYtDlp,
            onCheckedChange = { on -> JukesConfigStore.update { copy(preferYtDlp = on) } })
        SwitchSettingCard(
            title = "Source tester",
            subtitle = "Checks each stream before it plays. A broken one falls back to the next match instead of skipping the song.",
            icon = { SettingsItemIcon(FeatherIcons.Activity, "Source tester") },
            checked = cfg.sourceTester,
            onCheckedChange = { on -> JukesConfigStore.update { copy(sourceTester = on) } })
        SettingCardItem(
            title = "Source tester log",
            subtitle = SourceTester.logFilePath ?: "Not available on this device",
            icon = { SettingsItemIcon(FeatherIcons.FileText, "Source tester log") },
            trailingContent = {
                MillenniumButton(onClick = { showLog = true }, style = MillenniumButtonStyle.Secondary) { Text("View") }
            },
            onClick = { showLog = true })
    }
    if (showLog) SourceLogDialog(onDismiss = { showLog = false })
}

@Composable
private fun SourceLogDialog(onDismiss: () -> Unit) {
    val entries by SourceTester.entries.collectAsState()
    val text = entries.joinToString("\n").ifEmpty {
        SourceTester.readLogFile().lines().filter { it.isNotBlank() }.reversed().take(300).joinToString("\n")
    }.ifEmpty { "Nothing logged yet." }
    MillenniumDialog(visible = true, onDismissRequest = onDismiss, title = "Source tester log") {
        Box(modifier = Modifier.width(640.dp).heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            SelectionContainer {
                Text(text, style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurface)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MillenniumButton(onClick = { SourceTester.clearLog() }, style = MillenniumButtonStyle.Secondary) { Text("Clear") }
            MillenniumButton(onClick = onDismiss) { Text("Close") }
        }
    }
}
