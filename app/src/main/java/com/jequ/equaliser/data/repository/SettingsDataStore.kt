package com.jequ.equaliser.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.audio.dsp.FftSizeOption
import com.jequ.equaliser.audio.dsp.ProcessingQuality
import com.jequ.equaliser.audio.dsp.SpectrumStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

private val Context.jequDataStore: DataStore<Preferences> by preferencesDataStore(name = "jequ_settings")

@Serializable
enum class ThemeMode(val label: String) {
  DARK("Dark Mode"),
  LIGHT("Light Mode"),
  FOLLOW_SYSTEM("Follow System"),
}

@Serializable
enum class AccentTheme(val label: String) {
  CYAN("Cyan Studio"),
  AMBER("Amber Tube"),
  EMERALD("Emerald Pro"),
  VIOLET("Violet Synth"),
}

@Serializable
data class AppSettings(
  val themeMode: ThemeMode = ThemeMode.DARK,
  val accentTheme: AccentTheme = AccentTheme.CYAN,
  val compactLayout: Boolean = false,
  val defaultEqMode: EqMode = EqMode.TEN_BAND,
  val defaultPresetName: String = "Flat",
  val autoHeadroomDefault: Boolean = true,
  val limiterDefault: Boolean = true,
  val processingQuality: ProcessingQuality = ProcessingQuality.HIGH_64,
  val saveAutomatically: Boolean = true,
  val restoreLastSettings: Boolean = true,
  val enableOnStartup: Boolean = true,
  val autoProfileSwitching: Boolean = true,
  val manualProfileDeviceKey: String = "",
  val autoFallbackSession0: Boolean = true,
  val systemWideGlobalFallback: Boolean = false,
  val externalVisualizerEnabled: Boolean = false,
  val activePresetId: Long = 1L,
  val analyzerFftSize: FftSizeOption = FftSizeOption.FFT_2048,
  val analyzerStyle: SpectrumStyle = SpectrumStyle.BARS,
  val analyzerSensitivity: Float = 1.15f,
  val analyzerDecaySpeed: Float = 0.22f,
  val analyzerPeakHold: Boolean = true,
)

class SettingsDataStore(private val context: Context) {

  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val ACCENT_THEME = stringPreferencesKey("accent_theme")
    val COMPACT_LAYOUT = booleanPreferencesKey("compact_layout")
    val DEFAULT_EQ_MODE = stringPreferencesKey("default_eq_mode")
    val DEFAULT_PRESET_NAME = stringPreferencesKey("default_preset_name")
    val AUTO_HEADROOM_DEFAULT = booleanPreferencesKey("auto_headroom_default")
    val LIMITER_DEFAULT = booleanPreferencesKey("limiter_default")
    val PROCESSING_QUALITY = stringPreferencesKey("processing_quality")
    val SAVE_AUTOMATICALLY = booleanPreferencesKey("save_automatically")
    val RESTORE_LAST_SETTINGS = booleanPreferencesKey("restore_last_settings")
    val ENABLE_ON_STARTUP = booleanPreferencesKey("enable_on_startup")
    val AUTO_PROFILE_SWITCHING = booleanPreferencesKey("auto_profile_switching")
    val MANUAL_PROFILE_KEY = stringPreferencesKey("manual_profile_key")
    val AUTO_FALLBACK_SESSION0 = booleanPreferencesKey("auto_fallback_session0")
    val GLOBAL_FALLBACK = booleanPreferencesKey("system_wide_global_fallback")
    val EXTERNAL_VISUALIZER_ENABLED = booleanPreferencesKey("external_visualizer_enabled")
    val ACTIVE_PRESET_ID = longPreferencesKey("active_preset_id")
    val LAST_DSP_CONFIG = stringPreferencesKey("last_dsp_config_json")
    val ANALYZER_FFT_SIZE = stringPreferencesKey("analyzer_fft_size")
    val ANALYZER_STYLE = stringPreferencesKey("analyzer_style")
    val ANALYZER_SENSITIVITY = floatPreferencesKey("analyzer_sensitivity")
    val ANALYZER_DECAY = floatPreferencesKey("analyzer_decay")
    val ANALYZER_PEAK_HOLD = booleanPreferencesKey("analyzer_peak_hold")
  }

  val settingsFlow: Flow<AppSettings> = context.jequDataStore.data.map { prefs ->
    AppSettings(
      themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
      accentTheme = prefs[Keys.ACCENT_THEME]?.let { runCatching { AccentTheme.valueOf(it) }.getOrNull() } ?: AccentTheme.CYAN,
      compactLayout = prefs[Keys.COMPACT_LAYOUT] ?: false,
      defaultEqMode = prefs[Keys.DEFAULT_EQ_MODE]?.let { runCatching { EqMode.valueOf(it) }.getOrNull() } ?: EqMode.TEN_BAND,
      defaultPresetName = prefs[Keys.DEFAULT_PRESET_NAME] ?: "Flat",
      autoHeadroomDefault = prefs[Keys.AUTO_HEADROOM_DEFAULT] ?: true,
      limiterDefault = prefs[Keys.LIMITER_DEFAULT] ?: true,
      processingQuality = prefs[Keys.PROCESSING_QUALITY]?.let { runCatching { ProcessingQuality.valueOf(it) }.getOrNull() } ?: ProcessingQuality.HIGH_64,
      saveAutomatically = prefs[Keys.SAVE_AUTOMATICALLY] ?: true,
      restoreLastSettings = prefs[Keys.RESTORE_LAST_SETTINGS] ?: true,
      enableOnStartup = prefs[Keys.ENABLE_ON_STARTUP] ?: true,
      autoProfileSwitching = prefs[Keys.AUTO_PROFILE_SWITCHING] ?: true,
      manualProfileDeviceKey = prefs[Keys.MANUAL_PROFILE_KEY] ?: "",
      autoFallbackSession0 = prefs[Keys.AUTO_FALLBACK_SESSION0] ?: true,
      systemWideGlobalFallback = prefs[Keys.GLOBAL_FALLBACK] ?: false,
      externalVisualizerEnabled = prefs[Keys.EXTERNAL_VISUALIZER_ENABLED] ?: false,
      activePresetId = prefs[Keys.ACTIVE_PRESET_ID] ?: 1L,
      analyzerFftSize = prefs[Keys.ANALYZER_FFT_SIZE]?.let { runCatching { FftSizeOption.valueOf(it) }.getOrNull() } ?: FftSizeOption.FFT_2048,
      analyzerStyle = prefs[Keys.ANALYZER_STYLE]?.let { runCatching { SpectrumStyle.valueOf(it) }.getOrNull() } ?: SpectrumStyle.BARS,
      analyzerSensitivity = prefs[Keys.ANALYZER_SENSITIVITY] ?: 1.15f,
      analyzerDecaySpeed = prefs[Keys.ANALYZER_DECAY] ?: 0.22f,
      analyzerPeakHold = prefs[Keys.ANALYZER_PEAK_HOLD] ?: true,
    )
  }

  suspend fun getLastDspConfig(): DspConfig? {
    val raw = context.jequDataStore.data.first()[Keys.LAST_DSP_CONFIG] ?: return null
    return BuiltInPresets.decodeConfig(raw)
  }

  suspend fun saveLastDspConfig(config: DspConfig) {
    context.jequDataStore.edit { prefs ->
      prefs[Keys.LAST_DSP_CONFIG] = BuiltInPresets.encodeConfig(config)
    }
  }

  suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
    val current = settingsFlow.first()
    val updated = transform(current)
    context.jequDataStore.edit { prefs ->
      prefs[Keys.THEME_MODE] = updated.themeMode.name
      prefs[Keys.ACCENT_THEME] = updated.accentTheme.name
      prefs[Keys.COMPACT_LAYOUT] = updated.compactLayout
      prefs[Keys.DEFAULT_EQ_MODE] = updated.defaultEqMode.name
      prefs[Keys.DEFAULT_PRESET_NAME] = updated.defaultPresetName
      prefs[Keys.AUTO_HEADROOM_DEFAULT] = updated.autoHeadroomDefault
      prefs[Keys.LIMITER_DEFAULT] = updated.limiterDefault
      prefs[Keys.PROCESSING_QUALITY] = updated.processingQuality.name
      prefs[Keys.SAVE_AUTOMATICALLY] = updated.saveAutomatically
      prefs[Keys.RESTORE_LAST_SETTINGS] = updated.restoreLastSettings
      prefs[Keys.ENABLE_ON_STARTUP] = updated.enableOnStartup
      prefs[Keys.AUTO_PROFILE_SWITCHING] = updated.autoProfileSwitching
      prefs[Keys.MANUAL_PROFILE_KEY] = updated.manualProfileDeviceKey
      prefs[Keys.AUTO_FALLBACK_SESSION0] = updated.autoFallbackSession0
      prefs[Keys.GLOBAL_FALLBACK] = updated.systemWideGlobalFallback
      prefs[Keys.EXTERNAL_VISUALIZER_ENABLED] = updated.externalVisualizerEnabled
      prefs[Keys.ACTIVE_PRESET_ID] = updated.activePresetId
      prefs[Keys.ANALYZER_FFT_SIZE] = updated.analyzerFftSize.name
      prefs[Keys.ANALYZER_STYLE] = updated.analyzerStyle.name
      prefs[Keys.ANALYZER_SENSITIVITY] = updated.analyzerSensitivity
      prefs[Keys.ANALYZER_DECAY] = updated.analyzerDecaySpeed
      prefs[Keys.ANALYZER_PEAK_HOLD] = updated.analyzerPeakHold
    }
  }
}
