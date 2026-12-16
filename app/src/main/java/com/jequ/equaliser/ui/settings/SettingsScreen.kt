package com.jequ.equaliser.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.audio.dsp.ProcessingQuality
import com.jequ.equaliser.data.repository.AccentTheme
import com.jequ.equaliser.data.repository.ThemeMode
import com.jequ.equaliser.platform.device.PermissionStatusManager
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
  viewModel: SettingsViewModel,
  permissionManager: PermissionStatusManager,
  showPermissionsPage: Boolean,
  onShowPermissionsChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (showPermissionsPage) {
    PermissionsPage(
      viewModel = viewModel,
      permissionManager = permissionManager,
      onBack = { onShowPermissionsChange(false) },
      modifier = modifier,
    )
    return
  }

  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
  val permissions by viewModel.permissions.collectAsStateWithLifecycle()
  val grantedCount = permissions.count { it.granted }

  val context = LocalContext.current
  val clipboard = LocalClipboardManager.current
  val scope = rememberCoroutineScope()

  val exportBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/json"),
  ) { uri ->
    if (uri != null) {
      scope.launch {
        val json = viewModel.buildFullBackupJson()
        runCatching {
          context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
        }.onSuccess {
          viewModel.setStatusMessage("Exported full configuration & presets")
        }.onFailure {
          viewModel.setStatusMessage("Export failed")
        }
      }
    }
  }

  val importBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      val raw = runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
      }.getOrNull()
      if (!raw.isNullOrBlank()) {
        viewModel.importFullBackupJson(raw)
      }
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(horizontal = 12.dp, vertical = 8.dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Text("Settings", style = MaterialTheme.typography.headlineSmall)

    if (statusMessage != null) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(MaterialTheme.colorScheme.primaryContainer)
          .padding(10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(statusMessage.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        Text("OK", style = MaterialTheme.typography.labelSmall, modifier = Modifier.clickable { viewModel.clearMessage() })
      }
    }

    // Permissions & System-Wide Setup Entry
    SettingsGroupCard(title = "System-Wide & Izin") {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Izin & ADB Setup", style = MaterialTheme.typography.titleSmall)
          Text(
            "$grantedCount / ${permissions.size} izin aktif (termasuk DUMP, Bluetooth, Notifikasi)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Button(
          onClick = { onShowPermissionsChange(true) },
          modifier = Modifier.testTag("settings_open_permissions"),
        ) {
          Text("Kelola")
        }
      }
    }

    // 1. Appearance
    SettingsGroupCard(title = "Appearance") {
      Text("Theme", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        ThemeMode.entries.forEach { mode ->
          FilterChip(
            selected = settings.themeMode == mode,
            onClick = { viewModel.setThemeMode(mode) },
            label = { Text(mode.label) },
          )
        }
      }

      Text("Accent Color", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        AccentTheme.entries.forEach { accent ->
          FilterChip(
            selected = settings.accentTheme == accent,
            onClick = { viewModel.setAccentTheme(accent) },
            label = { Text(accent.label) },
          )
        }
      }

      ToggleSettingRow(
        title = "Compact Layout",
        subtitle = "Tighter vertical density for smaller portrait displays",
        checked = settings.compactLayout,
        onToggle = viewModel::toggleCompactLayout,
      )
    }

    // 2. Audio Defaults
    SettingsGroupCard(title = "Audio") {
      Text("Default EQ Mode", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        EqMode.entries.forEach { mode ->
          FilterChip(
            selected = settings.defaultEqMode == mode,
            onClick = { viewModel.setDefaultEqMode(mode) },
            label = { Text(mode.label) },
          )
        }
      }

      Text("Processing Quality", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ProcessingQuality.entries.forEach { q ->
          FilterChip(
            selected = settings.processingQuality == q,
            onClick = { viewModel.setProcessingQuality(q) },
            label = { Text(q.label) },
          )
        }
      }

      ToggleSettingRow(
        title = "Default Auto Headroom",
        subtitle = "Automatically reduce preamp to preserve digital headroom",
        checked = settings.autoHeadroomDefault,
        onToggle = viewModel::toggleAutoHeadroomDefault,
      )
      ToggleSettingRow(
        title = "Default Limiter",
        subtitle = "Prevent clipping at -0.3 dBFS ceiling",
        checked = settings.limiterDefault,
        onToggle = viewModel::toggleLimiterDefault,
      )
    }

    // 3. Behavior
    SettingsGroupCard(title = "Behavior") {
      ToggleSettingRow(
        title = "Save Automatically",
        subtitle = "Persist slider & effect tweaks immediately",
        checked = settings.saveAutomatically,
        onToggle = viewModel::toggleSaveAutomatically,
      )
      ToggleSettingRow(
        title = "Restore Last Settings",
        subtitle = "Load last active DSP curve on launch",
        checked = settings.restoreLastSettings,
        onToggle = viewModel::toggleRestoreLastSettings,
      )
      ToggleSettingRow(
        title = "Enable on Startup",
        subtitle = "Start JEqu background service after device reboot",
        checked = settings.enableOnStartup,
        onToggle = viewModel::toggleEnableOnStartup,
      )
    }

    // 4. Data & Backup
    SettingsGroupCard(title = "Data & Backup") {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
          onClick = {
            scope.launch {
              val json = viewModel.buildFullBackupJson()
              clipboard.setText(AnnotatedString(json))
            }
            exportBackupLauncher.launch("jequ_backup.json")
          },
          modifier = Modifier.weight(1f).testTag("settings_export_config"),
        ) {
          Text("Export Config")
        }
        OutlinedButton(
          onClick = {
            importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
          },
          modifier = Modifier.weight(1f).testTag("settings_import_config"),
        ) {
          Text("Import Config")
        }
      }
    }

    Spacer(modifier = Modifier.height(8.dp))
  }
}

@Composable
private fun SettingsGroupCard(
  title: String,
  content: @Composable () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(MaterialTheme.colorScheme.surface)
      .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    content()
  }
}

@Composable
private fun ToggleSettingRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onToggle: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyMedium)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(checked = checked, onCheckedChange = { onToggle() })
  }
}
