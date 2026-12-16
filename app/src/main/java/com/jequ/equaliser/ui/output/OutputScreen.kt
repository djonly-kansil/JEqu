package com.jequ.equaliser.ui.output

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jequ.equaliser.platform.device.AudioOutputDevice
import com.jequ.equaliser.platform.device.OutputDeviceCategory

@Composable
fun OutputScreen(
  viewModel: OutputViewModel,
  onOpenPermissions: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val devices by viewModel.devices.collectAsStateWithLifecycle()
  val activeDevice by viewModel.activeDevice.collectAsStateWithLifecycle()
  val profiles by viewModel.deviceProfiles.collectAsStateWithLifecycle()
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val externalSessions by viewModel.externalSessions.collectAsStateWithLifecycle()
  val sessionError by viewModel.sessionError.collectAsStateWithLifecycle()

  val btPermLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) {
    viewModel.refreshDevices()
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .padding(horizontal = 12.dp, vertical = 8.dp)
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("Output & Devices", style = MaterialTheme.typography.headlineSmall)
      IconButton(onClick = viewModel::refreshDevices, modifier = Modifier.testTag("output_refresh")) {
        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh output devices")
      }
    }

    // Active Output Device Card
    activeDevice?.let { active ->
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(14.dp))
          .background(MaterialTheme.colorScheme.primaryContainer)
          .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
          .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Icon(
            imageVector = categoryIcon(active.category),
            contentDescription = active.category.label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
          )
          Column(modifier = Modifier.weight(1f)) {
            Text("ACTIVE OUTPUT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(active.name, style = MaterialTheme.typography.titleMedium)
            val rateStr = if (active.sampleRates.isNotEmpty()) {
              active.sampleRates.take(3).joinToString("/") { "${it / 1000}kHz" }
            } else "48kHz"
            Text("${active.category.label} • $rateStr", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          OutlinedButton(
            onClick = { viewModel.saveProfileForDevice(active) },
            modifier = Modifier.testTag("save_active_device_profile"),
          ) {
            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(4.dp))
            Text("Save Profile")
          }
        }
        if (active.isBluetoothPermissionMissing) {
          OutlinedButton(onClick = { btPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) }) {
            Text("Grant BLUETOOTH_CONNECT for exact device name")
          }
        }
      }
    }

    // Auto Profile Switching & Detected Devices
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Auto Profile Switching", style = MaterialTheme.typography.titleSmall)
          Text(
            "Automatically apply saved EQ profile when output route changes",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = settings.autoProfileSwitching,
          onCheckedChange = { viewModel.toggleAutoProfileSwitching() },
          modifier = Modifier.testTag("auto_profile_switch"),
        )
      }

      Text("Detected Output Hardware", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
      devices.forEach { device ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(categoryIcon(device.category), contentDescription = null, modifier = Modifier.size(20.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(device.name, style = MaterialTheme.typography.bodyMedium)
            Text(device.category.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          OutlinedButton(onClick = { viewModel.saveProfileForDevice(device) }) {
            Text("Save")
          }
        }
      }
    }

    // Saved Per-Device Profiles (Manual Selection)
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text("Saved Device Profiles (Manual Apply)", style = MaterialTheme.typography.titleSmall)
      if (profiles.isEmpty()) {
        Text(
          "No saved device profiles yet. Tap \"Save\" on any output device above to store your current EQ curve for it.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        profiles.forEach { prof ->
          val isManual = settings.manualProfileDeviceKey == prof.deviceKey
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .background(if (isManual) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
              .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(prof.deviceName, style = MaterialTheme.typography.bodyMedium)
              Text("${prof.deviceCategory} • ${prof.presetName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = { viewModel.applyDeviceProfile(prof) }) {
              Text("Apply")
            }
            IconButton(onClick = { viewModel.deleteDeviceProfile(prof.deviceKey) }) {
              Icon(Icons.Rounded.Delete, contentDescription = "Delete profile")
            }
          }
        }
      }
    }

    // System-Wide & External Integration Card
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text("System-Wide Audio Sessions", style = MaterialTheme.typography.titleSmall)
      Text(
        "Supports 31-band DynamicsProcessing + MBC + Limiter (with 10-band / Legacy EQ cascade). External apps attach via AudioEffect broadcasts, DUMP scan, or Session 0.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Auto-Fallback Session 0", style = MaterialTheme.typography.titleSmall)
          Text(
            "Automatically control global system audio when no per-app session is active",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = settings.autoFallbackSession0,
          onCheckedChange = { viewModel.toggleAutoFallbackSession0() },
          modifier = Modifier.testTag("auto_session0_switch"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Force Global Mix (Session 0)", style = MaterialTheme.typography.titleSmall)
          Text(
            "Always process global mix instead of per-app sessions (mutually exclusive)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = settings.systemWideGlobalFallback,
          onCheckedChange = { viewModel.toggleGlobalFallback() },
          modifier = Modifier.testTag("global_session_switch"),
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = viewModel::reconnectSystemSessions,
          modifier = Modifier.weight(1f).testTag("reconnect_system_eq"),
        ) {
          Text("Reconnect EQ")
        }
        OutlinedButton(onClick = viewModel::scanSessionsViaDump, modifier = Modifier.weight(1f)) {
          Text("Scan DUMP")
        }
        Button(onClick = onOpenPermissions, modifier = Modifier.weight(1f).testTag("open_permissions_from_output")) {
          Text("Izin")
        }
      }

      if (sessionError != null) {
        Text(
          text = sessionError.orEmpty(),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.error,
        )
      }

      if (externalSessions.isEmpty()) {
        Text(
          "No active external AudioEffect sessions attached.",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        externalSessions.forEach { sess ->
          val statusBadge = if (sess.effectAttached) {
            if (sess.hasControl) "Active Control" else "Attached (Standby)"
          } else {
            "Detected only"
          }
          Text(
            "• ${sess.appName} (#${sess.sessionId}, ${sess.source}) — ${sess.dspTier} [$statusBadge]",
            style = MaterialTheme.typography.labelSmall,
            color = if (sess.effectAttached && sess.hasControl) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(6.dp))
  }
}

private fun categoryIcon(category: OutputDeviceCategory): ImageVector = when (category) {
  OutputDeviceCategory.BUILT_IN_SPEAKER -> Icons.Rounded.Speaker
  OutputDeviceCategory.WIRED_HEADPHONE -> Icons.Rounded.Headphones
  OutputDeviceCategory.BLUETOOTH -> Icons.Rounded.BluetoothAudio
  OutputDeviceCategory.USB_AUDIO -> Icons.Rounded.Usb
  OutputDeviceCategory.CAR_AUDIO -> Icons.Rounded.DirectionsCar
}
