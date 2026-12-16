package com.jequ.equaliser.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jequ.equaliser.platform.device.PermissionGrantAction
import com.jequ.equaliser.platform.device.PermissionItemStatus
import com.jequ.equaliser.platform.device.PermissionStatusManager
import com.jequ.equaliser.ui.theme.MeterAmber
import com.jequ.equaliser.ui.theme.MeterGreen

@Composable
fun PermissionsPage(
  viewModel: SettingsViewModel,
  permissionManager: PermissionStatusManager,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  val statuses by viewModel.permissions.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val clipboard = LocalClipboardManager.current
  var copiedNotice by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) {
    viewModel.refreshPermissions()
  }

  val runtimePermLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) {
    viewModel.refreshPermissions()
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
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("permissions_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
      }
      Text("Izin & Setup System-Wide", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
      IconButton(onClick = viewModel::refreshPermissions, modifier = Modifier.testTag("permissions_refresh_button")) {
        Icon(Icons.Rounded.Refresh, contentDescription = "Cek ulang izin")
      }
    }

    Text(
      "Aplikasi tetap berjalan normal meskipun izin opsional belum diberikan. Izin berikut meningkatkan deteksi sesi audio eksternal, nama perangkat Bluetooth, dan kestabilan service.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    statuses.forEach { item ->
      PermissionItemCard(
        item = item,
        copiedNotice = copiedNotice,
        onAction = {
          when (item.action) {
            PermissionGrantAction.AUTOMATIC -> viewModel.refreshPermissions()
            PermissionGrantAction.RUNTIME_DIALOG -> {
              if (item.id == "post_notifications" && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                viewModel.refreshPermissions()
              } else {
                runtimePermLauncher.launch(item.permissionName)
              }
            }
            PermissionGrantAction.OPEN_BATTERY_SETTINGS -> {
              runCatching { context.startActivity(permissionManager.buildBatteryOptimizationIntent()) }
                .onFailure { context.startActivity(permissionManager.buildAppDetailsIntent()) }
            }
            PermissionGrantAction.OPEN_NOTIFICATION_ACCESS -> {
              runCatching { context.startActivity(permissionManager.buildNotificationListenerSettingsIntent()) }
                .onFailure { context.startActivity(permissionManager.buildAppDetailsIntent()) }
            }
            PermissionGrantAction.ADB_COMMAND -> {
              viewModel.refreshPermissions()
            }
          }
        },
        onCopyAdb = {
          item.adbCommand?.let {
            clipboard.setText(AnnotatedString(it))
            copiedNotice = true
          }
        },
      )
    }

    // OEM Guidance Card (Xiaomi, OPPO/Realme/OnePlus, Sideload Restricted Settings)
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text("Panduan Perangkat OEM", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
      Text(
        "• Xiaomi / HyperOS / MIUI: Aktifkan \"USB debugging (Security settings)\" di Opsi Developer sebelum menjalankan perintah ADB pm grant.",
        style = MaterialTheme.typography.bodySmall,
      )
      Text(
        "• OPPO / Realme / OnePlus (ColorOS): Matikan \"Disable permission monitoring\" (Pemantauan izin) di Opsi Developer agar ADB grant berhasil.",
        style = MaterialTheme.typography.bodySmall,
      )
      Text(
        "• APK Sideload (Android 13+): Jika akses Notifikasi terkunci abu-abu, buka Info Aplikasi JEqu → ikon titik tiga kanan atas → \"Izinkan setelan terbatas\" (Allow restricted settings).",
        style = MaterialTheme.typography.bodySmall,
      )
      OutlinedButton(
        onClick = { runCatching { context.startActivity(permissionManager.buildAppDetailsIntent()) } },
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text("Buka Info Aplikasi JEqu")
      }
    }
  }
}

@Composable
private fun PermissionItemCard(
  item: PermissionItemStatus,
  copiedNotice: Boolean,
  onAction: () -> Unit,
  onCopyAdb: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(MaterialTheme.colorScheme.surface)
      .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.weight(1f),
      ) {
        Icon(
          imageVector = if (item.granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
          contentDescription = null,
          tint = if (item.granted) MeterGreen else MeterAmber,
          modifier = Modifier.size(18.dp),
        )
        Text(item.title, style = MaterialTheme.typography.titleSmall)
      }
      Text(
        text = if (item.granted) "Aktif" else if (item.required) "Wajib" else "Opsional",
        style = MaterialTheme.typography.labelSmall,
        color = if (item.granted) MeterGreen else MeterAmber,
      )
    }

    Text(item.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    if (item.action == PermissionGrantAction.ADB_COMMAND && item.adbCommand != null) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.surfaceVariant)
          .padding(8.dp),
      ) {
        Text(
          text = item.adbCommand,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onCopyAdb, modifier = Modifier.weight(1f).testTag("copy_adb_dump_button")) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(Modifier.size(4.dp))
          Text(if (copiedNotice) "Tersalin" else "Salin Perintah")
        }
        Button(onClick = onAction, modifier = Modifier.weight(1f).testTag("recheck_dump_button")) {
          Text("Cek Ulang")
        }
      }
    } else if (!item.granted) {
      val buttonLabel = when (item.action) {
        PermissionGrantAction.RUNTIME_DIALOG -> "Minta Izin"
        PermissionGrantAction.OPEN_BATTERY_SETTINGS -> "Buka Pengaturan Baterai"
        PermissionGrantAction.OPEN_NOTIFICATION_ACCESS -> "Buka Akses Notifikasi"
        PermissionGrantAction.AUTOMATIC -> "Cek Ulang"
        PermissionGrantAction.ADB_COMMAND -> "Cek Ulang"
      }
      Button(onClick = onAction, modifier = Modifier.fillMaxWidth()) {
        Text(buttonLabel)
      }
    }
  }
}
