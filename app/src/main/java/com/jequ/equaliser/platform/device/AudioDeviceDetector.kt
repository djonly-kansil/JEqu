package com.jequ.equaliser.platform.device

import android.Manifest
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class OutputDeviceCategory(val label: String) {
  BUILT_IN_SPEAKER("Built-in Speaker"),
  WIRED_HEADPHONE("Wired Headphone"),
  BLUETOOTH("Bluetooth"),
  USB_AUDIO("USB Audio"),
  CAR_AUDIO("Audio Mobil"),
}

data class AudioOutputDevice(
  val id: Int,
  val deviceKey: String,
  val name: String,
  val category: OutputDeviceCategory,
  val sampleRates: List<Int>,
  val isBluetoothPermissionMissing: Boolean = false,
)

class AudioDeviceDetector(private val context: Context) {
  private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
  private val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager

  private val _devices = MutableStateFlow<List<AudioOutputDevice>>(emptyList())
  val devices: StateFlow<List<AudioOutputDevice>> = _devices.asStateFlow()

  private val _activeDevice = MutableStateFlow<AudioOutputDevice?>(null)
  val activeDevice: StateFlow<AudioOutputDevice?> = _activeDevice.asStateFlow()

  private val callback = object : AudioDeviceCallback() {
    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
      refreshDevices()
    }

    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
      refreshDevices()
    }
  }

  init {
    refreshDevices()
    try {
      audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    } catch (_: Throwable) {
    }
  }

  fun refreshDevices() {
    val hasBtPerm = ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.BLUETOOTH_CONNECT,
    ) == PackageManager.PERMISSION_GRANTED

    val isCarMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_CAR

    val rawOutputs = runCatching {
      audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
    }.getOrElse { emptyList() }

    val mapped = rawOutputs.mapNotNull { info ->
      val category = classifyDevice(info, isCarMode) ?: return@mapNotNull null
      val productName = runCatching { info.productName?.toString()?.trim() }.getOrNull().orEmpty()
      val displayName = when {
        productName.isNotBlank() -> productName
        category == OutputDeviceCategory.BUILT_IN_SPEAKER -> "Device Speaker"
        category == OutputDeviceCategory.WIRED_HEADPHONE -> "Wired Headphones"
        category == OutputDeviceCategory.BLUETOOTH ->
          if (hasBtPerm) "Bluetooth Audio" else "Bluetooth (Allow Permission for Name)"
        category == OutputDeviceCategory.USB_AUDIO -> "USB DAC / Headset"
        category == OutputDeviceCategory.CAR_AUDIO -> "Car Audio System"
        else -> "Audio Output"
      }
      val safeKey = "${category.name}:${displayName.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"
      val rates = runCatching { info.sampleRates.toList() }.getOrElse { emptyList() }
      AudioOutputDevice(
        id = info.id,
        deviceKey = safeKey,
        name = displayName,
        category = category,
        sampleRates = rates,
        isBluetoothPermissionMissing = category == OutputDeviceCategory.BLUETOOTH && !hasBtPerm,
      )
    }.distinctBy { it.deviceKey }

    val finalDevices = if (mapped.isEmpty()) {
      listOf(
        AudioOutputDevice(
          id = 0,
          deviceKey = "${OutputDeviceCategory.BUILT_IN_SPEAKER.name}:device_speaker",
          name = "Device Speaker",
          category = OutputDeviceCategory.BUILT_IN_SPEAKER,
          sampleRates = listOf(48000),
        )
      )
    } else mapped

    _devices.value = finalDevices

    // Priority order for active output route selection: USB > Bluetooth > Car > Wired > Speaker
    val priority = listOf(
      OutputDeviceCategory.CAR_AUDIO,
      OutputDeviceCategory.USB_AUDIO,
      OutputDeviceCategory.BLUETOOTH,
      OutputDeviceCategory.WIRED_HEADPHONE,
      OutputDeviceCategory.BUILT_IN_SPEAKER,
    )
    val chosen = priority.firstNotNullOfOrNull { cat -> finalDevices.firstOrNull { it.category == cat } }
      ?: finalDevices.firstOrNull()
    _activeDevice.value = chosen
  }

  private fun classifyDevice(info: AudioDeviceInfo, isCarMode: Boolean): OutputDeviceCategory? {
    val nameLower = runCatching { info.productName?.toString()?.lowercase() }.getOrNull().orEmpty()
    val carHints = listOf("car", "auto", "automotive", "android auto", "uconnect", "sync", "mazda", "toyota", "honda", "hyundai", "kia")
    val looksLikeCar = isCarMode || carHints.any { nameLower.contains(it) }

    return when (info.type) {
      AudioDeviceInfo.TYPE_USB_DEVICE,
      AudioDeviceInfo.TYPE_USB_ACCESSORY,
      AudioDeviceInfo.TYPE_USB_HEADSET -> OutputDeviceCategory.USB_AUDIO

      AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
      AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
      AudioDeviceInfo.TYPE_BLE_HEADSET,
      AudioDeviceInfo.TYPE_BLE_SPEAKER,
      AudioDeviceInfo.TYPE_HEARING_AID ->
        if (looksLikeCar) OutputDeviceCategory.CAR_AUDIO else OutputDeviceCategory.BLUETOOTH

      AudioDeviceInfo.TYPE_WIRED_HEADSET,
      AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
      AudioDeviceInfo.TYPE_LINE_ANALOG,
      AudioDeviceInfo.TYPE_LINE_DIGITAL -> OutputDeviceCategory.WIRED_HEADPHONE

      AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ->
        if (isCarMode) OutputDeviceCategory.CAR_AUDIO else OutputDeviceCategory.BUILT_IN_SPEAKER

      else -> if (looksLikeCar) OutputDeviceCategory.CAR_AUDIO else null
    }
  }

  fun release() {
    runCatching { audioManager.unregisterAudioDeviceCallback(callback) }
  }
}
