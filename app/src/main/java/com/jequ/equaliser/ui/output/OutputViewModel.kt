package com.jequ.equaliser.ui.output

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jequ.equaliser.JEquContainer
import com.jequ.equaliser.data.database.DeviceProfileEntity
import com.jequ.equaliser.data.repository.AppSettings
import com.jequ.equaliser.data.repository.BuiltInPresets
import com.jequ.equaliser.platform.device.AudioOutputDevice
import com.jequ.equaliser.platform.service.ExternalAudioSessionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class OutputViewModel(
  private val container: JEquContainer,
) : ViewModel() {

  val devices: StateFlow<List<AudioOutputDevice>> = container.deviceDetector.devices
  val activeDevice: StateFlow<AudioOutputDevice?> = container.deviceDetector.activeDevice
  val deviceProfiles: StateFlow<List<DeviceProfileEntity>> =
    container.repository.deviceProfilesFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )
  val settings: StateFlow<AppSettings> = container.repository.settingsFlow.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = AppSettings(),
  )
  val externalSessions: StateFlow<List<ExternalAudioSessionInfo>> =
    container.externalSessionController.activeSessions
  val sessionError: StateFlow<String?> = container.externalSessionController.lastError

  fun refreshDevices() {
    container.deviceDetector.refreshDevices()
  }

  fun saveProfileForDevice(device: AudioOutputDevice) {
    viewModelScope.launch {
      container.repository.saveDeviceProfile(
        deviceKey = device.deviceKey,
        deviceName = device.name,
        deviceCategory = device.category.label,
        presetName = container.activePresetName.value,
        config = container.activeDspConfig.value,
      )
    }
  }

  fun applyDeviceProfile(profile: DeviceProfileEntity) {
    val cfg = BuiltInPresets.decodeConfig(profile.configJson)
    container.applyDspConfig(cfg, presetName = "${profile.presetName} (${profile.deviceName})")
    viewModelScope.launch {
      container.repository.updateSettings { it.copy(manualProfileDeviceKey = profile.deviceKey) }
    }
  }

  fun deleteDeviceProfile(deviceKey: String) {
    viewModelScope.launch {
      container.repository.deleteDeviceProfile(deviceKey)
    }
  }

  fun toggleAutoProfileSwitching() {
    viewModelScope.launch {
      container.repository.updateSettings {
        it.copy(autoProfileSwitching = !it.autoProfileSwitching)
      }
    }
  }

  fun toggleAutoFallbackSession0() {
    val next = !settings.value.autoFallbackSession0
    container.externalSessionController.configureRouting(
      autoFallback = next,
      forceGlobal = settings.value.systemWideGlobalFallback,
    )
    viewModelScope.launch {
      container.repository.updateSettings { it.copy(autoFallbackSession0 = next) }
    }
  }

  fun toggleGlobalFallback() {
    val next = !settings.value.systemWideGlobalFallback
    container.externalSessionController.configureRouting(
      autoFallback = settings.value.autoFallbackSession0,
      forceGlobal = next,
    )
    viewModelScope.launch {
      container.repository.updateSettings { it.copy(systemWideGlobalFallback = next) }
    }
  }

  fun reconnectSystemSessions() {
    viewModelScope.launch(Dispatchers.IO) {
      container.externalSessionController.scanViaDumpIfPermitted()
      container.externalSessionController.reconnectAll()
    }
  }

  fun scanSessionsViaDump() {
    viewModelScope.launch(Dispatchers.IO) {
      container.externalSessionController.scanViaDumpIfPermitted()
    }
  }

  class Factory(private val container: JEquContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = OutputViewModel(container) as T
  }
}
