package com.jequ.equaliser.ui.analyzer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jequ.equaliser.JEquContainer
import com.jequ.equaliser.audio.analyzer.AnalyzerFrame
import com.jequ.equaliser.audio.analyzer.VisualizerStatus
import com.jequ.equaliser.audio.dsp.AnalyzerTab
import com.jequ.equaliser.audio.dsp.AudioMeterSnapshot
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.audio.dsp.FftSizeOption
import com.jequ.equaliser.audio.dsp.SpectrumStyle
import com.jequ.equaliser.data.database.PresetEntity
import com.jequ.equaliser.data.repository.AppSettings
import com.jequ.equaliser.data.repository.BuiltInPresets
import com.jequ.equaliser.platform.service.ExternalAudioSessionInfo
import com.jequ.equaliser.player.TestSignalType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AnalyzerViewModel(
  private val container: JEquContainer,
) : ViewModel() {

  val analyzerFrame: StateFlow<AnalyzerFrame> = container.dspEngine.analyzerTap.analyzerFrame
  val meterSnapshot: StateFlow<AudioMeterSnapshot> = container.dspEngine.analyzerTap.meterSnapshot
  val dspConfig: StateFlow<DspConfig> = container.activeDspConfig
  val activePresetName: StateFlow<String> = container.activePresetName
  val visualizerStatus: StateFlow<VisualizerStatus> = container.systemVisualizerCapture.status
  val externalSessions: StateFlow<List<ExternalAudioSessionInfo>> =
    container.externalSessionController.activeSessions
  val presets: StateFlow<List<PresetEntity>> = container.repository.presetsFlow.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = emptyList(),
  )
  val settings: StateFlow<AppSettings> = container.repository.settingsFlow.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = AppSettings(),
  )

  private val _selectedTab = MutableStateFlow(AnalyzerTab.SPECTRUM)
  val selectedTab: StateFlow<AnalyzerTab> = _selectedTab.asStateFlow()

  fun selectTab(tab: AnalyzerTab) {
    _selectedTab.value = tab
  }

  fun setSpectrumStyle(style: SpectrumStyle) {
    viewModelScope.launch {
      container.repository.updateSettings { it.copy(analyzerStyle = style) }
    }
  }

  fun setFftSize(option: FftSizeOption) {
    container.dspEngine.analyzerTap.fftSizeOption = option
    viewModelScope.launch {
      container.repository.updateSettings { it.copy(analyzerFftSize = option) }
    }
  }

  fun setSensitivity(value: Float) {
    val clamped = value.coerceIn(0.4f, 2.5f)
    container.dspEngine.analyzerTap.sensitivity = clamped
    viewModelScope.launch {
      container.repository.updateSettings { it.copy(analyzerSensitivity = clamped) }
    }
  }

  fun setDecaySpeed(value: Float) {
    val clamped = value.coerceIn(0.05f, 0.70f)
    container.dspEngine.analyzerTap.decaySpeed = clamped
    viewModelScope.launch {
      container.repository.updateSettings { it.copy(analyzerDecaySpeed = clamped) }
    }
  }

  fun togglePeakHold() {
    val next = !settings.value.analyzerPeakHold
    container.dspEngine.analyzerTap.peakHoldEnabled = next
    viewModelScope.launch {
      container.repository.updateSettings { it.copy(analyzerPeakHold = next) }
    }
  }

  fun hasRecordAudioPermission(): Boolean = container.systemVisualizerCapture.hasRecordAudioPermission()

  fun setExternalVisualizerEnabled(enabled: Boolean) {
    viewModelScope.launch {
      container.repository.updateSettings { it.copy(externalVisualizerEnabled = enabled) }
      container.systemVisualizerCapture.refresh()
      container.permissionManager.refresh()
    }
  }

  fun playTestNoise() {
    container.playerController.playTestSignal(TestSignalType.PINK_NOISE)
  }

  // Live EQ controls embedded directly inside the Analyzer
  fun toggleMasterEnabled() = container.toggleMasterEnabled()

  fun setEqMode(mode: EqMode) {
    container.applyDspConfig(dspConfig.value.copy(eqMode = mode))
  }

  fun applyPreset(preset: PresetEntity) {
    val loaded = BuiltInPresets.decodeConfig(preset.configJson)
    val current = dspConfig.value
    val merged = loaded.copy(
      masterEnabled = true,
      masterVolumePercent = current.masterVolumePercent,
      processingQuality = current.processingQuality,
    )
    container.applyDspConfig(merged, presetName = preset.name)
    viewModelScope.launch {
      container.repository.updateSettings { it.copy(activePresetId = preset.id) }
    }
  }

  fun setPreampDb(db: Float) {
    val clamped = db.coerceIn(DspConfig.PREAMP_MIN_DB, DspConfig.PREAMP_MAX_DB)
    container.applyDspConfig(dspConfig.value.copy(preampDb = clamped), presetName = "Custom")
  }

  fun setMasterVolumePercent(percent: Int) {
    val clamped = percent.coerceIn(DspConfig.VOLUME_MIN_PERCENT, DspConfig.VOLUME_MAX_PERCENT)
    container.applyDspConfig(dspConfig.value.copy(masterVolumePercent = clamped))
  }

  fun setBassBoostDb(db: Float) {
    val clamped = db.coerceIn(0f, 12f)
    container.applyDspConfig(
      dspConfig.value.copy(
        bassBoostEnabled = clamped > 0.05f,
        bassBoostDb = clamped,
      ),
      presetName = "Custom",
    )
  }

  fun setTrebleBoostDb(db: Float) {
    val clamped = db.coerceIn(0f, 12f)
    container.applyDspConfig(
      dspConfig.value.copy(
        trebleBoostEnabled = clamped > 0.05f,
        trebleBoostDb = clamped,
      ),
      presetName = "Custom",
    )
  }

  fun setBandGain(index: Int, gainDb: Float) {
    val clamped = gainDb.coerceIn(DspConfig.EQ_MIN_DB, DspConfig.EQ_MAX_DB)
    val cfg = dspConfig.value
    val updated = when (cfg.eqMode) {
      EqMode.THREE_BAND -> {
        val list = cfg.bands3.toMutableList()
        if (index in list.indices) list[index] = clamped
        cfg.copy(bands3 = list)
      }
      EqMode.TEN_BAND -> {
        val list = cfg.bands10.toMutableList()
        if (index in list.indices) list[index] = clamped
        cfg.copy(bands10 = list)
      }
      EqMode.THIRTY_ONE_BAND -> {
        val list = cfg.bands31.toMutableList()
        if (index in list.indices) list[index] = clamped
        cfg.copy(bands31 = list)
      }
      EqMode.PARAMETRIC -> {
        val list = cfg.parametricBands.toMutableList()
        if (index in list.indices) list[index] = list[index].copy(gainDb = clamped, enabled = true)
        cfg.copy(parametricBands = list)
      }
    }
    container.applyDspConfig(updated, presetName = "Custom")
  }

  class Factory(private val container: JEquContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = AnalyzerViewModel(container) as T
  }
}
