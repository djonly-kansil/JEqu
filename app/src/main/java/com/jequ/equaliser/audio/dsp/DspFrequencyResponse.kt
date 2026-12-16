package com.jequ.equaliser.audio.dsp

import com.jequ.equaliser.audio.filters.BiquadFilter
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

/**
 * Evaluates combined frequency response across 20 Hz .. 20 kHz on a logarithmic axis
 * and computes Auto Headroom attenuation needed to keep combined peak <= 0 dB.
 */
object DspFrequencyResponse {

  fun logFrequencies(points: Int = 128, minHz: Float = 20f, maxHz: Float = 20000f): FloatArray {
    val result = FloatArray(points)
    val logMin = ln(minHz.toDouble())
    val logMax = ln(maxHz.toDouble())
    for (i in 0 until points) {
      val t = i.toDouble() / max(1, points - 1)
      result[i] = kotlin.math.exp(logMin + t * (logMax - logMin)).toFloat()
    }
    return result
  }

  fun freqToNormalizedX(freqHz: Float, minHz: Float = 20f, maxHz: Float = 20000f): Float {
    val clamped = freqHz.coerceIn(minHz, maxHz)
    val logMin = ln(minHz.toDouble())
    val logMax = ln(maxHz.toDouble())
    return ((ln(clamped.toDouble()) - logMin) / (logMax - logMin)).toFloat().coerceIn(0f, 1f)
  }

  fun normalizedXToFreq(x: Float, minHz: Float = 20f, maxHz: Float = 20000f): Float {
    val clamped = x.coerceIn(0f, 1f)
    val logMin = ln(minHz.toDouble())
    val logMax = ln(maxHz.toDouble())
    return kotlin.math.exp(logMin + clamped * (logMax - logMin)).toFloat()
  }

  /**
   * Builds the list of active BiquadFilter probes matching the current DSP config.
   */
  fun buildFilterChain(config: DspConfig, sampleRateHz: Double = 48000.0): List<BiquadFilter> {
    if (!config.masterEnabled) return emptyList()
    val filters = mutableListOf<BiquadFilter>()

    when (config.eqMode) {
      EqMode.THREE_BAND -> {
        FrequencyTables.BANDS_3_FREQS.forEachIndexed { idx, freq ->
          val gain = config.bands3.getOrElse(idx) { 0f }
          if (kotlin.math.abs(gain) >= 0.01f) {
            val type = when (idx) {
              0 -> FilterType.LOW_SHELF
              2 -> FilterType.HIGH_SHELF
              else -> FilterType.PEAK
            }
            filters += BiquadFilter().apply {
              configure(type, freq.toDouble(), gain.toDouble(), FrequencyTables.Q_3_BAND.toDouble(), sampleRateHz, true)
            }
          }
        }
      }
      EqMode.TEN_BAND -> {
        FrequencyTables.BANDS_10_FREQS.forEachIndexed { idx, freq ->
          val gain = config.bands10.getOrElse(idx) { 0f }
          if (kotlin.math.abs(gain) >= 0.01f) {
            filters += BiquadFilter().apply {
              configure(FilterType.PEAK, freq.toDouble(), gain.toDouble(), FrequencyTables.Q_10_BAND.toDouble(), sampleRateHz, true)
            }
          }
        }
      }
      EqMode.THIRTY_ONE_BAND -> {
        FrequencyTables.BANDS_31_FREQS.forEachIndexed { idx, freq ->
          val gain = config.bands31.getOrElse(idx) { 0f }
          if (kotlin.math.abs(gain) >= 0.01f) {
            filters += BiquadFilter().apply {
              configure(FilterType.PEAK, freq.toDouble(), gain.toDouble(), FrequencyTables.Q_31_BAND.toDouble(), sampleRateHz, true)
            }
          }
        }
      }
      EqMode.PARAMETRIC -> {
        config.parametricBands.take(10).forEach { band ->
          if (band.enabled) {
            filters += BiquadFilter().apply {
              configure(band.filterType, band.frequencyHz.toDouble(), band.gainDb.toDouble(), band.qFactor.toDouble(), sampleRateHz, true)
            }
          }
        }
      }
    }

    if (config.bassBoostEnabled && config.bassBoostDb > 0.01f) {
      filters += BiquadFilter().apply {
        configure(FilterType.LOW_SHELF, 90.0, config.bassBoostDb.toDouble(), 0.707, sampleRateHz, true)
      }
    }
    if (config.trebleBoostEnabled && config.trebleBoostDb > 0.01f) {
      filters += BiquadFilter().apply {
        configure(FilterType.HIGH_SHELF, 8500.0, config.trebleBoostDb.toDouble(), 0.707, sampleRateHz, true)
      }
    }
    if (config.loudnessEnabled && config.loudnessLevel > 0.01f) {
      val lowBoost = config.loudnessLevel * 6.5
      val highBoost = config.loudnessLevel * 4.0
      filters += BiquadFilter().apply {
        configure(FilterType.LOW_SHELF, 75.0, lowBoost, 0.65, sampleRateHz, true)
      }
      filters += BiquadFilter().apply {
        configure(FilterType.HIGH_SHELF, 9500.0, highBoost, 0.65, sampleRateHz, true)
      }
    }

    return filters
  }

  /**
   * Computes combined frequency response in dB at each frequency in [frequenciesHz].
   */
  fun evaluateCurveDb(
    config: DspConfig,
    frequenciesHz: FloatArray,
    sampleRateHz: Double = 48000.0,
    includePreampAndHeadroom: Boolean = false,
  ): FloatArray {
    val chain = buildFilterChain(config, sampleRateHz)
    val offsetDb = if (includePreampAndHeadroom && config.masterEnabled) {
      config.preampDb - computeAutoHeadroomAttenuationDb(config, sampleRateHz)
    } else 0f

    val out = FloatArray(frequenciesHz.size)
    for (i in frequenciesHz.indices) {
      val f = frequenciesHz[i].toDouble()
      var sumDb = offsetDb.toDouble()
      for (filter in chain) {
        sumDb += filter.magnitudeDbAt(f, sampleRateHz)
      }
      out[i] = sumDb.toFloat()
    }
    return out
  }

  /**
   * Computes the maximum positive boost across the spectrum so Auto Headroom can
   * attenuate preamp automatically to prevent clipping.
   */
  fun computeAutoHeadroomAttenuationDb(
    config: DspConfig,
    sampleRateHz: Double = 48000.0,
  ): Float {
    if (!config.masterEnabled || !config.autoHeadroomEnabled) return 0f
    val probeFreqs = logFrequencies(points = 72)
    val chain = buildFilterChain(config, sampleRateHz)
    var peakBoostDb = 0.0
    for (f in probeFreqs) {
      var sum = config.preampDb.toDouble()
      for (filter in chain) {
        sum += filter.magnitudeDbAt(f.toDouble(), sampleRateHz)
      }
      if (sum > peakBoostDb) peakBoostDb = sum
    }
    return peakBoostDb.toFloat().coerceAtLeast(0f)
  }

  fun dbToLinear(db: Double): Double = 10.0.pow(db / 20.0)
}
