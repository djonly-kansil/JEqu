package com.jequ.equaliser.audio.filters

import com.jequ.equaliser.audio.dsp.FilterType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Double-precision Direct Form II Transposed Biquad Filter (Audio EQ Cookbook).
 * Prevents low-frequency quantization instability and guards against NaN/Inf.
 */
class BiquadFilter {
  private var b0 = 1.0
  private var b1 = 0.0
  private var b2 = 0.0
  private var a1 = 0.0
  private var a2 = 0.0

  // Smooth target interpolation for glitch-free parameter changes
  private var targetB0 = 1.0
  private var targetB1 = 0.0
  private var targetB2 = 0.0
  private var targetA1 = 0.0
  private var targetA2 = 0.0

  private var z1L = 0.0
  private var z2L = 0.0
  private var z1R = 0.0
  private var z2R = 0.0

  private var isBypass = true

  fun setBypass() {
    targetB0 = 1.0
    targetB1 = 0.0
    targetB2 = 0.0
    targetA1 = 0.0
    targetA2 = 0.0
    isBypass = true
  }

  fun configure(
    type: FilterType,
    frequencyHz: Double,
    gainDb: Double,
    qFactor: Double,
    sampleRateHz: Double,
    snapImmediately: Boolean = false,
  ) {
    val sr = max(8000.0, sampleRateHz)
    val nyquist = sr * 0.495
    val fc = frequencyHz.coerceIn(10.0, nyquist)
    val q = qFactor.coerceIn(0.1, 24.0)
    val clampedGain = gainDb.coerceIn(-24.0, 24.0)

    if ((type == FilterType.PEAK || type == FilterType.LOW_SHELF || type == FilterType.HIGH_SHELF) &&
      kotlin.math.abs(clampedGain) < 0.01
    ) {
      setBypass()
      if (snapImmediately) snapCoefficients()
      return
    }

    isBypass = false
    val w0 = 2.0 * PI * fc / sr
    val cosW0 = cos(w0)
    val sinW0 = sin(w0)
    val aAmp = 10.0.pow(clampedGain / 40.0)
    val alpha = sinW0 / (2.0 * q)

    var nb0 = 1.0
    var nb1 = 0.0
    var nb2 = 0.0
    var na0 = 1.0
    var na1 = 0.0
    var na2 = 0.0

    when (type) {
      FilterType.PEAK -> {
        nb0 = 1.0 + alpha * aAmp
        nb1 = -2.0 * cosW0
        nb2 = 1.0 - alpha * aAmp
        na0 = 1.0 + alpha / aAmp
        na1 = -2.0 * cosW0
        na2 = 1.0 - alpha / aAmp
      }
      FilterType.LOW_SHELF -> {
        val sqrtA = sqrt(aAmp)
        val shelfAlpha = sinW0 / 2.0 * sqrt((aAmp + 1.0 / aAmp) * (1.0 / min(q, 2.0) - 1.0) + 2.0)
        val twoSqrtAAlpha = 2.0 * sqrtA * (if (shelfAlpha.isFinite()) shelfAlpha else alpha)
        nb0 = aAmp * ((aAmp + 1.0) - (aAmp - 1.0) * cosW0 + twoSqrtAAlpha)
        nb1 = 2.0 * aAmp * ((aAmp - 1.0) - (aAmp + 1.0) * cosW0)
        nb2 = aAmp * ((aAmp + 1.0) - (aAmp - 1.0) * cosW0 - twoSqrtAAlpha)
        na0 = (aAmp + 1.0) + (aAmp - 1.0) * cosW0 + twoSqrtAAlpha
        na1 = -2.0 * ((aAmp - 1.0) + (aAmp + 1.0) * cosW0)
        na2 = (aAmp + 1.0) + (aAmp - 1.0) * cosW0 - twoSqrtAAlpha
      }
      FilterType.HIGH_SHELF -> {
        val sqrtA = sqrt(aAmp)
        val shelfAlpha = sinW0 / 2.0 * sqrt((aAmp + 1.0 / aAmp) * (1.0 / min(q, 2.0) - 1.0) + 2.0)
        val twoSqrtAAlpha = 2.0 * sqrtA * (if (shelfAlpha.isFinite()) shelfAlpha else alpha)
        nb0 = aAmp * ((aAmp + 1.0) + (aAmp - 1.0) * cosW0 + twoSqrtAAlpha)
        nb1 = -2.0 * aAmp * ((aAmp - 1.0) + (aAmp + 1.0) * cosW0)
        nb2 = aAmp * ((aAmp + 1.0) + (aAmp - 1.0) * cosW0 - twoSqrtAAlpha)
        na0 = (aAmp + 1.0) - (aAmp - 1.0) * cosW0 + twoSqrtAAlpha
        na1 = 2.0 * ((aAmp - 1.0) - (aAmp + 1.0) * cosW0)
        na2 = (aAmp + 1.0) - (aAmp - 1.0) * cosW0 - twoSqrtAAlpha
      }
      FilterType.LOW_PASS -> {
        nb0 = (1.0 - cosW0) / 2.0
        nb1 = 1.0 - cosW0
        nb2 = (1.0 - cosW0) / 2.0
        na0 = 1.0 + alpha
        na1 = -2.0 * cosW0
        na2 = 1.0 - alpha
      }
      FilterType.HIGH_PASS -> {
        nb0 = (1.0 + cosW0) / 2.0
        nb1 = -(1.0 + cosW0)
        nb2 = (1.0 + cosW0) / 2.0
        na0 = 1.0 + alpha
        na1 = -2.0 * cosW0
        na2 = 1.0 - alpha
      }
      FilterType.NOTCH -> {
        nb0 = 1.0
        nb1 = -2.0 * cosW0
        nb2 = 1.0
        na0 = 1.0 + alpha
        na1 = -2.0 * cosW0
        na2 = 1.0 - alpha
      }
    }

    if (kotlin.math.abs(na0) < 1e-12 || !na0.isFinite()) {
      setBypass()
      return
    }

    targetB0 = nb0 / na0
    targetB1 = nb1 / na0
    targetB2 = nb2 / na0
    targetA1 = na1 / na0
    targetA2 = na2 / na0

    if (snapImmediately) {
      snapCoefficients()
    }
  }

  fun snapCoefficients() {
    b0 = targetB0
    b1 = targetB1
    b2 = targetB2
    a1 = targetA1
    a2 = targetA2
  }

  fun resetState() {
    z1L = 0.0
    z2L = 0.0
    z1R = 0.0
    z2R = 0.0
  }

  fun processSampleLeft(input: Double): Double {
    smoothCoefficients()
    if (isBypass && kotlin.math.abs(b0 - 1.0) < 1e-6 && kotlin.math.abs(b1) < 1e-6) {
      return input
    }
    val out = b0 * input + z1L
    z1L = b1 * input - a1 * out + z2L
    z2L = b2 * input - a2 * out
    if (!out.isFinite() || !z1L.isFinite() || !z2L.isFinite()) {
      z1L = 0.0
      z2L = 0.0
      return input
    }
    return out
  }

  fun processSampleRight(input: Double): Double {
    if (isBypass && kotlin.math.abs(b0 - 1.0) < 1e-6 && kotlin.math.abs(b1) < 1e-6) {
      return input
    }
    val out = b0 * input + z1R
    z1R = b1 * input - a1 * out + z2R
    z2R = b2 * input - a2 * out
    if (!out.isFinite() || !z1R.isFinite() || !z2R.isFinite()) {
      z1R = 0.0
      z2R = 0.0
      return input
    }
    return out
  }

  private fun smoothCoefficients() {
    val coeff = 0.008
    b0 += (targetB0 - b0) * coeff
    b1 += (targetB1 - b1) * coeff
    b2 += (targetB2 - b2) * coeff
    a1 += (targetA1 - a1) * coeff
    a2 += (targetA2 - a2) * coeff
  }

  /**
   * Computes exact steady-state magnitude response in dB at [freqHz] for frequency-response plots.
   */
  fun magnitudeDbAt(freqHz: Double, sampleRateHz: Double): Double {
    val w = 2.0 * PI * freqHz / max(8000.0, sampleRateHz)
    val cosW = cos(w)
    val cos2W = cos(2.0 * w)
    val sinW = sin(w)
    val sin2W = sin(2.0 * w)

    val numRe = targetB0 + targetB1 * cosW + targetB2 * cos2W
    val numIm = -(targetB1 * sinW + targetB2 * sin2W)
    val denRe = 1.0 + targetA1 * cosW + targetA2 * cos2W
    val denIm = -(targetA1 * sinW + targetA2 * sin2W)

    val numMagSq = numRe * numRe + numIm * numIm
    val denMagSq = max(1e-18, denRe * denRe + denIm * denIm)
    val mag = sqrt(numMagSq / denMagSq).coerceAtLeast(1e-6)
    return (20.0 * ln(mag) / ln(10.0)).coerceIn(-36.0, 36.0)
  }

  companion object {
    fun computeMagnitudeDb(
      type: FilterType,
      centerFreqHz: Double,
      gainDb: Double,
      qFactor: Double,
      evalFreqHz: Double,
      sampleRateHz: Double = 48000.0,
    ): Double {
      val probe = BiquadFilter()
      probe.configure(type, centerFreqHz, gainDb, qFactor, sampleRateHz, snapImmediately = true)
      return probe.magnitudeDbAt(evalFreqHz, sampleRateHz)
    }
  }
}
