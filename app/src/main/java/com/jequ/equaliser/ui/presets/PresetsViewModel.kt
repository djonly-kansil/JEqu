package com.jequ.equaliser.ui.presets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jequ.equaliser.JEquContainer
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.data.database.PresetEntity
import com.jequ.equaliser.data.repository.BuiltInPresets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class PresetFilter(val label: String) {
  ALL("All"),
  FAVORITES("Favorites"),
  BUILT_IN("Built-in"),
  USER("User"),
}

class PresetsViewModel(
  private val container: JEquContainer,
) : ViewModel() {

  val presets: StateFlow<List<PresetEntity>> = container.repository.presetsFlow.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = emptyList(),
  )
  val activePresetName: StateFlow<String> = container.activePresetName
  val activeConfig: StateFlow<DspConfig> = container.activeDspConfig

  private val _filter = MutableStateFlow(PresetFilter.ALL)
  val filter: StateFlow<PresetFilter> = _filter.asStateFlow()

  private val _feedbackMessage = MutableStateFlow<String?>(null)
  val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

  fun setFilter(filter: PresetFilter) {
    _filter.value = filter
  }

  fun clearMessage() {
    _feedbackMessage.value = null
  }

  fun applyPreset(preset: PresetEntity) {
    val cfg = BuiltInPresets.decodeConfig(preset.configJson)
    // Preserve user's current eqMode if applying a preset while in 3/10/31-band? No, preset stores full config,
    // and BuiltInPresets pre-populates 3, 10, AND 31 band curves so all modes have matching response!
    container.applyDspConfig(cfg, presetName = preset.name)
    viewModelScope.launch {
      container.repository.updateSettings {
        it.copy(activePresetId = preset.id, defaultPresetName = preset.name)
      }
    }
    _feedbackMessage.value = "Applied \"${preset.name}\""
  }

  fun saveCurrentAsNew(name: String) {
    viewModelScope.launch {
      container.repository.saveNewPreset(name, activeConfig.value)
      container.applyDspConfig(activeConfig.value, presetName = name.trim().ifEmpty { "Custom Preset" })
      _feedbackMessage.value = "Saved preset \"$name\""
    }
  }

  fun updatePresetWithCurrentConfig(preset: PresetEntity, newName: String) {
    viewModelScope.launch {
      container.repository.updatePreset(preset, newName = newName, newConfig = activeConfig.value)
      _feedbackMessage.value = "Updated \"$newName\""
    }
  }

  fun toggleFavorite(preset: PresetEntity) {
    viewModelScope.launch {
      container.repository.toggleFavorite(preset)
    }
  }

  fun duplicatePreset(preset: PresetEntity) {
    viewModelScope.launch {
      container.repository.duplicatePreset(preset)
      _feedbackMessage.value = "Duplicated \"${preset.name}\""
    }
  }

  fun deletePreset(preset: PresetEntity) {
    viewModelScope.launch {
      container.repository.deletePreset(preset)
      _feedbackMessage.value = "Deleted \"${preset.name}\""
    }
  }

  fun resetBuiltIn(preset: PresetEntity) {
    viewModelScope.launch {
      val fresh = container.repository.resetBuiltInPreset(preset)
      if (fresh != null) {
        container.applyDspConfig(fresh, presetName = preset.name)
        _feedbackMessage.value = "Reset \"${preset.name}\" to default"
      }
    }
  }

  fun resetAllToFlat() {
    val flat = DspConfig(masterVolumePercent = activeConfig.value.masterVolumePercent)
    container.applyDspConfig(flat, presetName = "Flat")
    _feedbackMessage.value = "Reset equalizer to Flat"
  }

  fun exportPresetJson(preset: PresetEntity): String =
    container.repository.exportSinglePresetJson(preset)

  fun importPresetJson(rawJson: String) {
    viewModelScope.launch {
      val result = container.repository.importPresetJson(rawJson)
      _feedbackMessage.value = result.fold(
        onSuccess = { "Imported \"${it.name}\"" },
        onFailure = { "Import failed: invalid preset JSON" },
      )
    }
  }

  class Factory(private val container: JEquContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = PresetsViewModel(container) as T
  }
}
