package com.jequ.equaliser

import com.jequ.equaliser.audio.analyzer.AudioAnalyzerTap
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.DspFrequencyResponse
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.audio.dsp.FilterType
import com.jequ.equaliser.audio.dsp.FftSizeOption
import com.jequ.equaliser.audio.dsp.FrequencyTables
import com.jequ.equaliser.audio.engine.DspProcessorEngine
import com.jequ.equaliser.audio.filters.BiquadFilter
import com.jequ.equaliser.data.repository.AppSettings
import com.jequ.equaliser.data.repository.BackupDeviceProfileDto
import com.jequ.equaliser.data.repository.BackupPresetDto
import com.jequ.equaliser.data.repository.BuiltInPresets
import com.jequ.equaliser.data.repository.FullBackupPayload
import com.jequ.equaliser.ui.components.quantize
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class PresetsAndLogicTest {

  @Test
  fun `all 16 built-in presets exist and decode cleanly across 3, 10, and 31 bands`() {
    val builtIn = BuiltInPresets.allBuiltInPresets()
    val expectedNames = listOf(
      "Flat", "Bass Boost", "Deep Bass", "Vocal", "Treble Boost",
      "Pop", "Rock", "Jazz", "Classical", "Acoustic",
      "Dance", "Electronic", "Hip-Hop", "R&B", "Podcast", "Custom"
    )
    assertEquals(16, builtIn.size)
    assertEquals(expectedNames, builtIn.map { it.name })

    builtIn.forEach { preset ->
      val cfg = BuiltInPresets.decodeConfig(preset.configJson)
      assertEquals(3, cfg.bands3.size)
      assertEquals(10, cfg.bands10.size)
      assertEquals(31, cfg.bands31.size)
      assertEquals(10, cfg.parametricBands.size)
      assertTrue(cfg.bands31.all { it in -12f..12f })
    }
  }

  @Test
  fun `full backup JSON roundtrip preserves DSP config, settings, presets, and device profiles`() {
    val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    val active = DspConfig(
      eqMode = EqMode.THIRTY_ONE_BAND,
      bands31 = List(31) { (it % 5 - 2) * 1.5f },
      preampDb = -3.0f,
      masterVolumePercent = 77,
      bassBoostEnabled = true,
      bassBoostDb = 4.5f,
      crossfeedEnabled = true,
      crossfeedLevel = 0.4f,
    )
    val payload = FullBackupPayload(
      activeConfig = active,
      settings = AppSettings(compactLayout = true, autoProfileSwitching = false),
      userPresets = listOf(BackupPresetDto("Late Night", true, active)),
      deviceProfiles = listOf(BackupDeviceProfileDto("BLUETOOTH:sony", "Sony WH", "Bluetooth", "Late Night", active)),
    )
    val encoded = json.encodeToString(payload)
    val decoded = json.decodeFromString<FullBackupPayload>(encoded)

    assertEquals(EqMode.THIRTY_ONE_BAND, decoded.activeConfig.eqMode)
    assertEquals(-3.0f, decoded.activeConfig.preampDb, 0.001f)
    assertEquals(77, decoded.activeConfig.masterVolumePercent)
    assertTrue(decoded.settings.compactLayout)
    assertFalse(decoded.settings.autoProfileSwitching)
    assertEquals("Late Night", decoded.userPresets.first().name)
    assertEquals("Sony WH", decoded.deviceProfiles.first().deviceName)
  }

  @Test
  fun `all 6 parametric filter types produce finite analytical and PCM responses`() {
    val evalFreqs = DspFrequencyResponse.logFrequencies(64)
    FilterType.entries.forEach { type ->
      val f = BiquadFilter()
      f.configure(type, 1000.0, 6.0, 1.4, 48000.0, snapImmediately = true)
      for (hz in evalFreqs) {
        val db = f.magnitudeDbAt(hz.toDouble(), 48000.0)
        assertTrue("Magnitude must be finite for $type @ $hz Hz", db.isFinite())
      }
      var x = 0.5
      repeat(1000) { i ->
        x = f.processSampleLeft(sin(2.0 * PI * 1000.0 * i / 48000.0) * 0.4)
        assertTrue("Output sample must be finite for $type", x.isFinite())
      }
    }
  }

  @Test
  fun `step quantization matches 0_5dB standard, 0_1dB precision, and 1 percent volume`() {
    assertEquals(1.5f, quantize(1.49f, 0.5f), 0.001f)
    assertEquals(0.6f, quantize(0.5f + 0.1f, 0.1f), 0.001f)
    assertEquals(84f, quantize(85f - 1f, 1f), 0.001f)
    assertEquals(31, FrequencyTables.BANDS_31_LABELS.size)
    assertEquals(10, FrequencyTables.BANDS_10_LABELS.size)
    assertEquals(3, FrequencyTables.BANDS_3_LABELS.size)
  }

  @Test
  fun `internal analyzer tap captures DSP output and computes non-zero spectrum`() {
    val tap = AudioAnalyzerTap()
    tap.fftSizeOption = FftSizeOption.FFT_2048
    val engine = DspProcessorEngine(tap)
    val frames = 4096
    val buf = FloatArray(frames * 2) { idx ->
      val frame = idx / 2
      (sin(2.0 * PI * 1000.0 * frame / 48000.0) * 0.5).toFloat()
    }
    engine.processStereoInterleaved(buf, frames, 48000, publishMeters = true)
    tap.computeFrame()

    val frame = tap.analyzerFrame.value
    assertTrue(frame.isReceivingSignal)
    assertTrue(frame.spectrumBands.max() > 0.2f)
    assertTrue(tap.meterSnapshot.value.outputPeakLeftDb > -20f)
  }

  @Test
  fun `external visualizer waveform populates analyzer spectrum and source label when internal idle`() {
    val tap = AudioAnalyzerTap()
    tap.fftSizeOption = FftSizeOption.FFT_2048
    val waveform = ByteArray(2048) { idx ->
      val sample = sin(2.0 * PI * 440.0 * idx / 48000.0) * 0.65
      (128 + (sample * 127.0).toInt()).coerceIn(0, 255).toByte()
    }
    tap.pushExternalWaveform(waveform, 48000, "System Mix (Session 0)")
    tap.pushExternalWaveform(waveform, 48000, "System Mix (Session 0)")
    tap.computeFrame()

    val frame = tap.analyzerFrame.value
    assertTrue(frame.isReceivingSignal)
    assertEquals("System Mix (Session 0)", frame.sourceLabel)
    assertTrue(frame.spectrumBands.max() > 0.1f)
    assertTrue(tap.meterSnapshot.value.outputPeakLeftDb > -20f)
  }

  @Test
  fun `default settings enable autoFallbackSession0 and keep external visualizer opt-in`() {
    val defaults = AppSettings()
    assertTrue(defaults.autoFallbackSession0)
    assertFalse(defaults.systemWideGlobalFallback)
    assertFalse(defaults.externalVisualizerEnabled)
  }
}
