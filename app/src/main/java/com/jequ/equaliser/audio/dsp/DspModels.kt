package com.jequ.equaliser.audio.dsp

import kotlinx.serialization.Serializable

@Serializable
enum class EqMode(val label: String, val bandCount: Int) {
  THREE_BAND("3-Band", 3),
  TEN_BAND("10-Band", 10),
  THIRTY_ONE_BAND("31-Band", 31),
  PARAMETRIC("Parametric", 10),
}

@Serializable
enum class FilterType(val displayName: String) {
  PEAK("Peak / Bell"),
  LOW_SHELF("Low Shelf"),
  HIGH_SHELF("High Shelf"),
  HIGH_PASS("High Pass"),
  LOW_PASS("Low Pass"),
  NOTCH("Notch"),
}

@Serializable
enum class ProcessingQuality(val label: String) {
  STANDARD_32("Standard 32-bit"),
  HIGH_64("High Precision 64-bit"),
}

@Serializable
enum class FftSizeOption(val size: Int, val label: String) {
  FFT_2048(2048, "2048"),
  FFT_4096(4096, "4096"),
}

@Serializable
enum class SpectrumStyle(val label: String) {
  BARS("Bars"),
  LINE("Line"),
}

@Serializable
enum class AnalyzerTab(val label: String) {
  SPECTRUM("Spectrum"),
  RESPONSE("Frequency Response"),
  VU_METER("Stereo VU"),
}

@Serializable
data class ParametricBandConfig(
  val id: Int,
  val frequencyHz: Float,
  val gainDb: Float,
  val qFactor: Float,
  val filterType: FilterType = FilterType.PEAK,
  val enabled: Boolean = true,
)

@Serializable
data class DspConfig(
  val masterEnabled: Boolean = true,
  val eqMode: EqMode = EqMode.TEN_BAND,
  val precisionMode: Boolean = false,
  val bands3: List<Float> = List(3) { 0f },
  val bands10: List<Float> = List(10) { 0f },
  val bands31: List<Float> = List(31) { 0f },
  val parametricBands: List<ParametricBandConfig> = defaultParametricBands(),
  val preampDb: Float = 0f,
  val autoHeadroomEnabled: Boolean = true,
  val masterVolumePercent: Int = 85,
  // Additional effects — all default OFF per spec ("Fitur Advanced tidak boleh aktif otomatis")
  val bassBoostEnabled: Boolean = false,
  val bassBoostDb: Float = 0f,
  val trebleBoostEnabled: Boolean = false,
  val trebleBoostDb: Float = 0f,
  val balance: Float = 0f, // -1.0 (Left) .. 0.0 (Center) .. +1.0 (Right)
  val monoEnabled: Boolean = false,
  val compressorEnabled: Boolean = false,
  val compressorThresholdDb: Float = -14f,
  val compressorRatio: Float = 3.0f,
  val compressorAttackMs: Float = 12f,
  val compressorReleaseMs: Float = 120f,
  val compressorMakeupDb: Float = 2f,
  val limiterEnabled: Boolean = true,
  val limiterCeilingDb: Float = -0.3f,
  val loudnessEnabled: Boolean = false,
  val loudnessLevel: Float = 0.4f, // 0..1
  val stereoWidthEnabled: Boolean = false,
  val stereoWidth: Float = 1.0f, // 0..2
  val crossfeedEnabled: Boolean = false,
  val crossfeedLevel: Float = 0.35f, // 0..1
  val processingQuality: ProcessingQuality = ProcessingQuality.HIGH_64,
) {
  companion object {
    const val EQ_MIN_DB = -12f
    const val EQ_MAX_DB = 12f
    const val PREAMP_MIN_DB = -12f
    const val PREAMP_MAX_DB = 6f
    const val VOLUME_MIN_PERCENT = 0
    const val VOLUME_MAX_PERCENT = 100

    fun defaultParametricBands(): List<ParametricBandConfig> {
      val freqs = listOf(32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
      return freqs.mapIndexed { idx, freq ->
        ParametricBandConfig(
          id = idx,
          frequencyHz = freq,
          gainDb = 0f,
          qFactor = 1.41f,
          filterType = when (idx) {
            0 -> FilterType.LOW_SHELF
            9 -> FilterType.HIGH_SHELF
            else -> FilterType.PEAK
          },
          enabled = idx < 5,
        )
      }
    }
  }
}

data class AudioMeterSnapshot(
  val inputPeakLeftDb: Float = -90f,
  val inputPeakRightDb: Float = -90f,
  val outputPeakLeftDb: Float = -90f,
  val outputPeakRightDb: Float = -90f,
  val rmsLeftDb: Float = -90f,
  val rmsRightDb: Float = -90f,
  val isClipping: Boolean = false,
  val autoHeadroomAttenuationDb: Float = 0f,
  val compressorGainReductionDb: Float = 0f,
  val limiterGainReductionDb: Float = 0f,
  val sampleRateHz: Int = 48000,
)
