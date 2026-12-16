package com.jequ.equaliser.ui.equalizer

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jequ.equaliser.JEquContainer
import com.jequ.equaliser.audio.dsp.AudioMeterSnapshot
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.audio.dsp.FilterType
import com.jequ.equaliser.player.PlayerUiState
import com.jequ.equaliser.player.TestSignalType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class EqualizerViewModel(
  private val container: JEquContainer,
) : ViewModel() {

  val dspConfig: StateFlow<DspConfig> = container.activeDspConfig
  val activePresetName: StateFlow<String> = container.activePresetName
  val meterSnapshot: StateFlow<AudioMeterSnapshot> = container.dspEngine.analyzerTap.meterSnapshot
  val playerState: StateFlow<PlayerUiState> = container.playerController.uiState

  private val _selectedParametricIndex = MutableStateFlow(0)
  val selectedParametricIndex: StateFlow<Int> = _selectedParametricIndex.asStateFlow()

  init {
    // Keep analyzer tap ticker alive whenever meters or analyzer are active
    viewModelScope.launch {
      while (isActive) {
        container.dspEngine.analyzerTap.computeFrame()
        delay(33L)
      }
    }
  }

  private fun updateConfig(transform: (DspConfig) -> DspConfig) {
    val updated = transform(dspConfig.value)
    container.applyDspConfig(updated, presetName = "Custom")
  }

  fun toggleMasterEnabled() = container.toggleMasterEnabled()

  fun setEqMode(mode: EqMode) {
    container.applyDspConfig(dspConfig.value.copy(eqMode = mode))
  }

  fun togglePrecisionMode() {
    container.applyDspConfig(dspConfig.value.copy(precisionMode = !dspConfig.value.precisionMode))
  }

  fun setBandGain(index: Int, gainDb: Float) {
    val clamped = gainDb.coerceIn(DspConfig.EQ_MIN_DB, DspConfig.EQ_MAX_DB)
    updateConfig { cfg ->
      when (cfg.eqMode) {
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
        EqMode.PARAMETRIC -> cfg
      }
    }
  }

  fun resetActiveEqToFlat() {
    updateConfig { cfg ->
      when (cfg.eqMode) {
        EqMode.THREE_BAND -> cfg.copy(bands3 = List(3) { 0f })
        EqMode.TEN_BAND -> cfg.copy(bands10 = List(10) { 0f })
        EqMode.THIRTY_ONE_BAND -> cfg.copy(bands31 = List(31) { 0f })
        EqMode.PARAMETRIC -> cfg.copy(parametricBands = DspConfig.defaultParametricBands())
      }
    }
  }

  fun setPreampDb(valueDb: Float) {
    updateConfig { it.copy(preampDb = valueDb.coerceIn(DspConfig.PREAMP_MIN_DB, DspConfig.PREAMP_MAX_DB)) }
  }

  fun toggleAutoHeadroom() {
    updateConfig { it.copy(autoHeadroomEnabled = !it.autoHeadroomEnabled) }
  }

  fun setMasterVolumePercent(percent: Int) {
    updateConfig {
      it.copy(masterVolumePercent = percent.coerceIn(DspConfig.VOLUME_MIN_PERCENT, DspConfig.VOLUME_MAX_PERCENT))
    }
  }

  // Parametric EQ controls
  fun selectParametricBand(index: Int) {
    _selectedParametricIndex.value = index.coerceIn(0, 9)
  }

  fun updateParametricBand(
    index: Int,
    frequencyHz: Float? = null,
    gainDb: Float? = null,
    qFactor: Float? = null,
    filterType: FilterType? = null,
    enabled: Boolean? = null,
  ) {
    updateConfig { cfg ->
      val list = cfg.parametricBands.toMutableList()
      if (index !in list.indices) return@updateConfig cfg
      val cur = list[index]
      list[index] = cur.copy(
        frequencyHz = (frequencyHz ?: cur.frequencyHz).coerceIn(20f, 20000f),
        gainDb = (gainDb ?: cur.gainDb).coerceIn(DspConfig.EQ_MIN_DB, DspConfig.EQ_MAX_DB),
        qFactor = (qFactor ?: cur.qFactor).coerceIn(0.1f, 16f),
        filterType = filterType ?: cur.filterType,
        enabled = enabled ?: cur.enabled,
      )
      cfg.copy(parametricBands = list)
    }
  }

  // Additional Audio Effects
  fun toggleBassBoost() = updateConfig { it.copy(bassBoostEnabled = !it.bassBoostEnabled) }
  fun setBassBoostDb(db: Float) = updateConfig { it.copy(bassBoostDb = db.coerceIn(0f, 12f)) }

  fun toggleTrebleBoost() = updateConfig { it.copy(trebleBoostEnabled = !it.trebleBoostEnabled) }
  fun setTrebleBoostDb(db: Float) = updateConfig { it.copy(trebleBoostDb = db.coerceIn(0f, 12f)) }

  fun setBalance(bal: Float) = updateConfig { it.copy(balance = bal.coerceIn(-1f, 1f)) }
  fun toggleMono() = updateConfig { it.copy(monoEnabled = !it.monoEnabled) }

  fun toggleCompressor() = updateConfig { it.copy(compressorEnabled = !it.compressorEnabled) }
  fun setCompressorThreshold(db: Float) = updateConfig { it.copy(compressorThresholdDb = db.coerceIn(-40f, 0f)) }
  fun setCompressorRatio(ratio: Float) = updateConfig { it.copy(compressorRatio = ratio.coerceIn(1f, 20f)) }
  fun setCompressorMakeup(db: Float) = updateConfig { it.copy(compressorMakeupDb = db.coerceIn(0f, 12f)) }

  fun toggleLimiter() = updateConfig { it.copy(limiterEnabled = !it.limiterEnabled) }
  fun setLimiterCeiling(db: Float) = updateConfig { it.copy(limiterCeilingDb = db.coerceIn(-6f, 0f)) }

  fun toggleLoudness() = updateConfig { it.copy(loudnessEnabled = !it.loudnessEnabled) }
  fun setLoudnessLevel(level: Float) = updateConfig { it.copy(loudnessLevel = level.coerceIn(0f, 1f)) }

  fun toggleStereoWidth() = updateConfig { it.copy(stereoWidthEnabled = !it.stereoWidthEnabled) }
  fun setStereoWidth(width: Float) = updateConfig { it.copy(stereoWidth = width.coerceIn(0f, 2f)) }

  fun toggleCrossfeed() = updateConfig { it.copy(crossfeedEnabled = !it.crossfeedEnabled) }
  fun setCrossfeedLevel(level: Float) = updateConfig { it.copy(crossfeedLevel = level.coerceIn(0f, 1f)) }

  // Internal Player Controls
  fun togglePlayPause() = container.playerController.togglePlayPause()
  fun selectTestSignal(type: TestSignalType) = container.playerController.selectTestSignal(type)
  fun playLocalFile(uri: Uri, name: String) = container.playerController.playLocalUri(uri, name)

  class Factory(private val container: JEquContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = EqualizerViewModel(container) as T
  }
}
