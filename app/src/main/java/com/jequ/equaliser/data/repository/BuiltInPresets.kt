package com.jequ.equaliser.data.repository

import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.audio.dsp.FrequencyTables
import com.jequ.equaliser.data.database.PresetEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.ln

object BuiltInPresets {
  private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

  /**
   * Interpolates a 10-band curve smoothly onto 31-band logarithmic frequencies
   * and derives a coherent 3-band summary so switching modes keeps musical character.
   */
  private fun makePresetConfig(
    bands10: List<Float>,
    bassBoostEnabled: Boolean = false,
    bassBoostDb: Float = 0f,
    trebleBoostEnabled: Boolean = false,
    trebleBoostDb: Float = 0f,
    loudnessEnabled: Boolean = false,
  ): DspConfig {
    val bands3 = listOf(
      ((bands10[0] + bands10[1] + bands10[2]) / 3f).coerceIn(-12f, 12f),
      ((bands10[4] + bands10[5] + bands10[6]) / 3f).coerceIn(-12f, 12f),
      ((bands10[7] + bands10[8] + bands10[9]) / 3f).coerceIn(-12f, 12f),
    )

    val bands31 = FrequencyTables.BANDS_31_FREQS.map { f31 ->
      interpolate10ToFreq(bands10, f31).coerceIn(-12f, 12f)
    }

    return DspConfig(
      masterEnabled = true,
      eqMode = EqMode.TEN_BAND,
      bands3 = bands3,
      bands10 = bands10,
      bands31 = bands31,
      bassBoostEnabled = bassBoostEnabled,
      bassBoostDb = bassBoostDb,
      trebleBoostEnabled = trebleBoostEnabled,
      trebleBoostDb = trebleBoostDb,
      loudnessEnabled = loudnessEnabled,
    )
  }

  private fun interpolate10ToFreq(b10: List<Float>, freqHz: Float): Float {
    val f10 = FrequencyTables.BANDS_10_FREQS
    if (freqHz <= f10.first()) return b10.first()
    if (freqHz >= f10.last()) return b10.last()
    val lf = ln(freqHz.toDouble())
    for (i in 0 until f10.lastIndex) {
      if (freqHz >= f10[i] && freqHz <= f10[i + 1]) {
        val l0 = ln(f10[i].toDouble())
        val l1 = ln(f10[i + 1].toDouble())
        val t = ((lf - l0) / (l1 - l0)).toFloat()
        val raw = b10[i] + (b10[i + 1] - b10[i]) * t
        return (Math.round(raw * 2f) / 2f)
      }
    }
    return 0f
  }

  fun allBuiltInPresets(): List<PresetEntity> {
    val specs = listOf(
      "Flat" to makePresetConfig(listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
      "Bass Boost" to makePresetConfig(listOf(6f, 5f, 3.5f, 1.5f, 0f, 0f, 0f, 0f, 0.5f, 1f)),
      "Deep Bass" to makePresetConfig(listOf(8f, 6.5f, 4f, 1.5f, -0.5f, -0.5f, 0f, 0.5f, 1f, 1.5f)),
      "Vocal" to makePresetConfig(listOf(-2f, -1.5f, -0.5f, 1.5f, 3.5f, 4.5f, 4f, 2.5f, 1f, 0f)),
      "Treble Boost" to makePresetConfig(listOf(0f, 0f, 0f, 0f, 0.5f, 1.5f, 3f, 4.5f, 6f, 6.5f)),
      "Pop" to makePresetConfig(listOf(-1f, 1.5f, 3.5f, 3f, 1f, -0.5f, 1f, 2.5f, 3.5f, 2f)),
      "Rock" to makePresetConfig(listOf(4.5f, 3.5f, 2f, -1f, -2f, -0.5f, 2f, 3.5f, 4.5f, 4f)),
      "Jazz" to makePresetConfig(listOf(3f, 2f, 1f, 1.5f, -1f, -1f, 0f, 1.5f, 2.5f, 3f)),
      "Classical" to makePresetConfig(listOf(3.5f, 2.5f, 1.5f, 0f, -1f, -1f, 0f, 1.5f, 3f, 3.5f)),
      "Acoustic" to makePresetConfig(listOf(3.5f, 2.5f, 1.5f, 0.5f, 1.5f, 1.5f, 2.5f, 3f, 2.5f, 1.5f)),
      "Dance" to makePresetConfig(listOf(5.5f, 4.5f, 2f, 0f, 0f, -1f, 1.5f, 3.5f, 4.5f, 3.5f)),
      "Electronic" to makePresetConfig(listOf(6f, 5f, 2f, -1f, -1.5f, 0.5f, 2f, 3.5f, 5f, 5.5f)),
      "Hip-Hop" to makePresetConfig(listOf(6.5f, 5.5f, 3f, 0.5f, -1f, 0f, 1f, 2f, 3f, 2.5f)),
      "R&B" to makePresetConfig(listOf(5f, 4.5f, 2.5f, 0.5f, -1f, 1f, 2f, 2.5f, 3f, 2f)),
      "Podcast" to makePresetConfig(listOf(-4f, -3f, -1f, 2f, 4f, 4.5f, 3.5f, 2f, 0f, -1f)),
      "Custom" to makePresetConfig(listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    )

    val now = System.currentTimeMillis()
    return specs.map { (name, cfg) ->
      PresetEntity(
        name = name,
        isBuiltIn = true,
        isFavorite = name == "Flat" || name == "Bass Boost" || name == "Vocal",
        configJson = json.encodeToString(cfg),
        createdAt = now,
        updatedAt = now,
      )
    }
  }

  fun decodeConfig(rawJson: String): DspConfig = runCatching {
    json.decodeFromString<DspConfig>(rawJson)
  }.getOrElse { DspConfig() }

  fun encodeConfig(config: DspConfig): String = json.encodeToString(config)
}
