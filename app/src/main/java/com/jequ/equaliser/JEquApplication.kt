package com.jequ.equaliser

import android.app.Application
import com.jequ.equaliser.audio.analyzer.SystemVisualizerCapture
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.engine.DspProcessorEngine
import com.jequ.equaliser.data.database.JEquDatabase
import com.jequ.equaliser.data.repository.BuiltInPresets
import com.jequ.equaliser.data.repository.JEquRepository
import com.jequ.equaliser.data.repository.SettingsDataStore
import com.jequ.equaliser.platform.device.AudioDeviceDetector
import com.jequ.equaliser.platform.device.PermissionStatusManager
import com.jequ.equaliser.platform.service.ExternalAudioSessionController
import com.jequ.equaliser.player.JEquPlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class JEquContainer(application: Application) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  val dspEngine = DspProcessorEngine()
  val database = JEquDatabase.getInstance(application)
  val settingsStore = SettingsDataStore(application)
  val repository = JEquRepository(database.jequDao(), settingsStore)
  val playerController = JEquPlayerController(application, dspEngine)
  val deviceDetector = AudioDeviceDetector(application)
  val permissionManager = PermissionStatusManager(application)
  val externalSessionController = ExternalAudioSessionController(application)
  val systemVisualizerCapture = SystemVisualizerCapture(application, dspEngine.analyzerTap)

  private val _activeDspConfig = MutableStateFlow(DspConfig())
  val activeDspConfig: StateFlow<DspConfig> = _activeDspConfig.asStateFlow()

  private val _activePresetName = MutableStateFlow("Flat")
  val activePresetName: StateFlow<String> = _activePresetName.asStateFlow()

  init {
    scope.launch {
      val initial = repository.loadInitialDspConfig()
      val settings = repository.settingsFlow.first()
      _activeDspConfig.value = initial
      _activePresetName.value = settings.defaultPresetName
      dspEngine.updateConfig(initial)
      dspEngine.analyzerTap.fftSizeOption = settings.analyzerFftSize
      dspEngine.analyzerTap.sensitivity = settings.analyzerSensitivity
      dspEngine.analyzerTap.decaySpeed = settings.analyzerDecaySpeed
      dspEngine.analyzerTap.peakHoldEnabled = settings.analyzerPeakHold
      externalSessionController.configureRouting(
        autoFallback = settings.autoFallbackSession0,
        forceGlobal = settings.systemWideGlobalFallback,
      )
      externalSessionController.applyConfig(initial)
    }

    // Keep system Visualizer capture synchronized with settings, active external session, and internal player
    scope.launch {
      combine(
        repository.settingsFlow,
        externalSessionController.preferredVisualizerSessionId,
        playerController.uiState,
      ) { settings, preferredSessionId, playerState ->
        Triple(settings.externalVisualizerEnabled, preferredSessionId, playerState.isPlaying)
      }.collect { (visEnabled, preferredSessionId, internalPlaying) ->
        systemVisualizerCapture.updateState(
          enabled = visEnabled,
          preferredSessionId = preferredSessionId,
          internalPlaying = internalPlaying,
        )
      }
    }

    // Auto profile switching when output device changes
    scope.launch {
      deviceDetector.activeDevice.collect { device ->
        if (device == null) return@collect
        val settings = repository.settingsFlow.first()
        if (settings.autoProfileSwitching) {
          val profile = repository.getDeviceProfile(device.deviceKey)
          if (profile != null) {
            val loaded = BuiltInPresets.decodeConfig(profile.configJson)
            applyDspConfig(loaded, presetName = profile.presetName)
          }
        }
      }
    }
  }

  fun applyDspConfig(newConfig: DspConfig, presetName: String? = null) {
    _activeDspConfig.value = newConfig
    if (presetName != null) {
      _activePresetName.value = presetName
    }
    dspEngine.updateConfig(newConfig)
    externalSessionController.applyConfig(newConfig)
    scope.launch {
      val settings = repository.settingsFlow.first()
      if (settings.saveAutomatically) {
        repository.persistDspConfig(newConfig)
      }
    }
  }

  fun toggleMasterEnabled() {
    val current = _activeDspConfig.value
    applyDspConfig(current.copy(masterEnabled = !current.masterEnabled))
  }
}

class JEquApplication : Application() {
  lateinit var container: JEquContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = JEquContainer(this)
  }
}
