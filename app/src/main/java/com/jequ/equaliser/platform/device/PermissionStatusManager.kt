package com.jequ.equaliser.platform.device

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.jequ.equaliser.platform.service.JEquNotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PermissionGrantAction {
  AUTOMATIC,
  RUNTIME_DIALOG,
  OPEN_BATTERY_SETTINGS,
  OPEN_NOTIFICATION_ACCESS,
  ADB_COMMAND,
}

data class PermissionItemStatus(
  val id: String,
  val title: String,
  val permissionName: String,
  val granted: Boolean,
  val required: Boolean,
  val reason: String,
  val action: PermissionGrantAction,
  val adbCommand: String? = null,
)

class PermissionStatusManager(private val context: Context) {

  companion object {
    const val ADB_DUMP_COMMAND = "adb shell pm grant com.jequ.equaliser android.permission.DUMP"
  }

  private val _statuses = MutableStateFlow<List<PermissionItemStatus>>(emptyList())
  val statuses: StateFlow<List<PermissionItemStatus>> = _statuses.asStateFlow()

  init {
    refresh()
  }

  fun hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

  fun isPostNotificationsGranted(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      hasPermission(Manifest.permission.POST_NOTIFICATIONS)
    } else true

  fun isBluetoothConnectGranted(): Boolean = hasPermission(Manifest.permission.BLUETOOTH_CONNECT)

  fun isRecordAudioGranted(): Boolean = hasPermission(Manifest.permission.RECORD_AUDIO)

  fun isDumpGranted(): Boolean = hasPermission(Manifest.permission.DUMP)

  fun isBatteryOptimizationIgnored(): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
  }

  fun isNotificationListenerEnabled(): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
      ?: return false
    val cn = ComponentName(context, JEquNotificationListenerService::class.java)
    return flat.split(":").any {
      ComponentName.unflattenFromString(it) == cn || it.contains(cn.flattenToShortString())
    }
  }

  fun refresh() {
    _statuses.value = listOf(
      PermissionItemStatus(
        id = "modify_audio",
        title = "Modify Audio Settings",
        permissionName = "android.permission.MODIFY_AUDIO_SETTINGS",
        granted = hasPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS),
        required = true,
        reason = "Diperlukan untuk mengonfigurasi efek audio & routing perangkat keluaran.",
        action = PermissionGrantAction.AUTOMATIC,
      ),
      PermissionItemStatus(
        id = "fgs_special",
        title = "Foreground Service (Special Use)",
        permissionName = "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
        granted = true,
        required = true,
        reason = "Menjaga service equalizer tetap berjalan stabil dengan notifikasi ON/OFF.",
        action = PermissionGrantAction.AUTOMATIC,
      ),
      PermissionItemStatus(
        id = "post_notifications",
        title = "Notifikasi Kontrol EQ",
        permissionName = Manifest.permission.POST_NOTIFICATIONS,
        granted = isPostNotificationsGranted(),
        required = false,
        reason = "Menampilkan notifikasi aktif dengan tombol cepat ON/OFF dan status preset.",
        action = PermissionGrantAction.RUNTIME_DIALOG,
      ),
      PermissionItemStatus(
        id = "bluetooth_connect",
        title = "Bluetooth Connect",
        permissionName = Manifest.permission.BLUETOOTH_CONNECT,
        granted = isBluetoothConnectGranted(),
        required = false,
        reason = "Mendeteksi nama perangkat Bluetooth (headphone/audio mobil) untuk profil otomatis.",
        action = PermissionGrantAction.RUNTIME_DIALOG,
      ),
      PermissionItemStatus(
        id = "record_audio",
        title = "Visualizer Sesi Eksternal",
        permissionName = Manifest.permission.RECORD_AUDIO,
        granted = isRecordAudioGranted(),
        required = false,
        reason = "Hanya diminta jika Visualizer sesi eksternal diaktifkan; analyzer internal DSP tidak memerlukan izin mikrofon.",
        action = PermissionGrantAction.RUNTIME_DIALOG,
      ),
      PermissionItemStatus(
        id = "battery_opt",
        title = "Abaikan Optimasi Baterai",
        permissionName = Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        granted = isBatteryOptimizationIgnored(),
        required = false,
        reason = "Mencegah sistem mematikan foreground service equalizer saat layar mati.",
        action = PermissionGrantAction.OPEN_BATTERY_SETTINGS,
      ),
      PermissionItemStatus(
        id = "notification_listener",
        title = "Akses Notifikasi Pemutar Media",
        permissionName = "BIND_NOTIFICATION_LISTENER_SERVICE",
        granted = isNotificationListenerEnabled(),
        required = false,
        reason = "Memicu scan ulang sesi audio otomatis saat aplikasi pemutar musik berganti.",
        action = PermissionGrantAction.OPEN_NOTIFICATION_ACCESS,
      ),
      PermissionItemStatus(
        id = "dump_adb",
        title = "Deteksi Sesi Lanjutan (DUMP via ADB)",
        permissionName = Manifest.permission.DUMP,
        granted = isDumpGranted(),
        required = false,
        reason = "Membaca dumpsys audio / media.audio_flinger untuk aplikasi musik yang tidak mengirim broadcast OPEN_AUDIO_EFFECT_CONTROL_SESSION.",
        action = PermissionGrantAction.ADB_COMMAND,
        adbCommand = ADB_DUMP_COMMAND,
      ),
    )
  }

  fun buildBatteryOptimizationIntent(): Intent {
    return Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
      data = Uri.parse("package:${context.packageName}")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  fun buildNotificationListenerSettingsIntent(): Intent {
    return Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  fun buildAppDetailsIntent(): Intent {
    return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.parse("package:${context.packageName}")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }
}
