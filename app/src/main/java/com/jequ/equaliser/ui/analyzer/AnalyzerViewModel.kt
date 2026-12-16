package com.jequ.equaliser.ui.analyzer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jequ.equaliser.JEquContainer
import com.jequ.equaliser.audio.analyzer.AnalyzerFrame
import com.jequ.equaliser.audio.dsp.AnalyzerTab
import com.jequ.equaliser.audio.dsp.AudioMeterSnapshot
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.FftSizeOption
import com.jequ.equaliser.audio.dsp.SpectrumStyle
import com.jequ.equaliser.data.repository.AppSettings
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

  fun playTestNoise() {
    container.playerController.playTestSignal(TestSignalType.PINK_NOISE)
  }

  class Factory(private val container: JEquContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = AnalyzerViewModel(container) as T
  }
}
