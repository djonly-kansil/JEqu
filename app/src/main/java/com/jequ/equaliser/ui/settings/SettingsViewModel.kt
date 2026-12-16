package com.jequ.equaliser.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jequ.equaliser.JEquContainer
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.audio.dsp.ProcessingQuality
import com.jequ.equaliser.data.repository.AccentTheme
import com.jequ.equaliser.data.repository.AppSettings
import com.jequ.equaliser.data.repository.ThemeMode
import com.jequ.equaliser.platform.device.PermissionItemStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
  private val container: JEquContainer,
) : ViewModel() {

  val settings: StateFlow<AppSettings> = container.repository.settingsFlow.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = AppSettings(),
  )

  val permissions: StateFlow<List<PermissionItemStatus>> = container.permissionManager.statuses

  private val _statusMessage = MutableStateFlow<String?>(null)
  val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

  fun refreshPermissions() = container.permissionManager.refresh()

  fun clearMessage() {
    _statusMessage.value = null
  }

  fun setThemeMode(mode: ThemeMode) = update { it.copy(themeMode = mode) }
  fun setAccentTheme(accent: AccentTheme) = update { it.copy(accentTheme = accent) }
  fun toggleCompactLayout() = update { it.copy(compactLayout = !it.compactLayout) }

  fun setDefaultEqMode(mode: EqMode) = update { it.copy(defaultEqMode = mode) }
  fun setDefaultPresetName(name: String) = update { it.copy(defaultPresetName = name) }
  fun toggleAutoHeadroomDefault() = update { it.copy(autoHeadroomDefault = !it.autoHeadroomDefault) }
  fun toggleLimiterDefault() = update { it.copy(limiterDefault = !it.limiterDefault) }
  fun setProcessingQuality(quality: ProcessingQuality) {
    update { it.copy(processingQuality = quality) }
    container.applyDspConfig(container.activeDspConfig.value.copy(processingQuality = quality))
  }

  fun toggleSaveAutomatically() = update { it.copy(saveAutomatically = !it.saveAutomatically) }
  fun toggleRestoreLastSettings() = update { it.copy(restoreLastSettings = !it.restoreLastSettings) }
  fun toggleEnableOnStartup() = update { it.copy(enableOnStartup = !it.enableOnStartup) }

  suspend fun buildFullBackupJson(): String =
    container.repository.exportFullBackupJson(container.activeDspConfig.value)

  fun importFullBackupJson(rawJson: String) {
    viewModelScope.launch {
      val result = container.repository.importFullBackupJson(rawJson)
      result.fold(
        onSuccess = { restoredCfg: DspConfig ->
          container.applyDspConfig(restoredCfg)
          _statusMessage.value = "Configuration & presets restored successfully"
        },
        onFailure = {
          _statusMessage.value = "Restore failed: invalid backup JSON"
        },
      )
    }
  }

  fun setStatusMessage(msg: String) {
    _statusMessage.value = msg
  }

  private fun update(transform: (AppSettings) -> AppSettings) {
    viewModelScope.launch {
      container.repository.updateSettings(transform)
    }
  }

  class Factory(private val container: JEquContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(container) as T
  }
}
