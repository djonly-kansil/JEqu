package com.jequ.equaliser.audio.effects

import com.jequ.equaliser.audio.dsp.FilterType
import com.jequ.equaliser.audio.filters.BiquadFilter
import kotlin.math.abs

/**
 * Handles Bass Boost, Treble Boost, Loudness contour, Balance L/R, Mono sum,
 * Mid/Side Stereo Width, and Headphone Crossfeed with zero heap allocations per frame.
 */
class SpatialEffectsProcessor {

  private val bassShelf = BiquadFilter()
  private val trebleShelf = BiquadFilter()
  private val loudnessLowShelf = BiquadFilter()
  private val loudnessHighShelf = BiquadFilter()
  private val crossfeedLpfL = BiquadFilter()
  private val crossfeedLpfR = BiquadFilter()

  private var lastSampleRate = 48000.0
  private var lastBassDb = Float.NaN
  private var lastBassEnabled = false
  private var lastTrebleDb = Float.NaN
  private var lastTrebleEnabled = false
  private var lastLoudnessLevel = Float.NaN
  private var lastLoudnessEnabled = false
  private var lastCrossfeedEnabled = false

  fun reset() {
    bassShelf.resetState()
    trebleShelf.resetState()
    loudnessLowShelf.resetState()
    loudnessHighShelf.resetState()
    crossfeedLpfL.resetState()
    crossfeedLpfR.resetState()
  }

  fun updateParameters(
    sampleRateHz: Double,
    bassEnabled: Boolean,
    bassDb: Float,
    trebleEnabled: Boolean,
    trebleDb: Float,
    loudnessEnabled: Boolean,
    loudnessLevel: Float,
    crossfeedEnabled: Boolean,
  ) {
    val srChanged = abs(sampleRateHz - lastSampleRate) > 1.0
    if (srChanged) {
      lastSampleRate = sampleRateHz
    }

    if (srChanged || bassEnabled != lastBassEnabled || bassDb != lastBassDb) {
      lastBassEnabled = bassEnabled
      lastBassDb = bassDb
      if (bassEnabled && bassDb > 0.01f) {
        bassShelf.configure(FilterType.LOW_SHELF, 90.0, bassDb.toDouble(), 0.707, sampleRateHz)
      } else {
        bassShelf.setBypass()
      }
    }

    if (srChanged || trebleEnabled != lastTrebleEnabled || trebleDb != lastTrebleDb) {
      lastTrebleEnabled = trebleEnabled
      lastTrebleDb = trebleDb
      if (trebleEnabled && trebleDb > 0.01f) {
        trebleShelf.configure(FilterType.HIGH_SHELF, 8500.0, trebleDb.toDouble(), 0.707, sampleRateHz)
      } else {
        trebleShelf.setBypass()
      }
    }

    if (srChanged || loudnessEnabled != lastLoudnessEnabled || loudnessLevel != lastLoudnessLevel) {
      lastLoudnessEnabled = loudnessEnabled
      lastLoudnessLevel = loudnessLevel
      if (loudnessEnabled && loudnessLevel > 0.01f) {
        loudnessLowShelf.configure(FilterType.LOW_SHELF, 75.0, loudnessLevel * 6.5, 0.65, sampleRateHz)
        loudnessHighShelf.configure(FilterType.HIGH_SHELF, 9500.0, loudnessLevel * 4.0, 0.65, sampleRateHz)
      } else {
        loudnessLowShelf.setBypass()
        loudnessHighShelf.setBypass()
      }
    }

    if (srChanged || crossfeedEnabled != lastCrossfeedEnabled) {
      lastCrossfeedEnabled = crossfeedEnabled
      if (crossfeedEnabled) {
        // Classic Bauer-inspired 700 Hz contralateral low-pass
        crossfeedLpfL.configure(FilterType.LOW_PASS, 700.0, 0.0, 0.707, sampleRateHz)
        crossfeedLpfR.configure(FilterType.LOW_PASS, 700.0, 0.0, 0.707, sampleRateHz)
      } else {
        crossfeedLpfL.setBypass()
        crossfeedLpfR.setBypass()
      }
    }
  }

  fun processToneAndSpatial(
    inL: Double,
    inR: Double,
    balance: Float,
    monoEnabled: Boolean,
    stereoWidthEnabled: Boolean,
    stereoWidth: Float,
    crossfeedEnabled: Boolean,
    crossfeedLevel: Float,
    outPair: DoubleArray,
  ) {
    // 1. Bass & Treble + Loudness shelves
    var l = bassShelf.processSampleLeft(inL)
    var r = bassShelf.processSampleRight(inR)

    l = trebleShelf.processSampleLeft(l)
    r = trebleShelf.processSampleRight(r)

    l = loudnessLowShelf.processSampleLeft(l)
    r = loudnessLowShelf.processSampleRight(r)
    l = loudnessHighShelf.processSampleLeft(l)
    r = loudnessHighShelf.processSampleRight(r)

    // 2. Crossfeed (natural headphone speaker imaging)
    if (crossfeedEnabled && crossfeedLevel > 0.01f) {
      val amount = (crossfeedLevel * 0.45).coerceIn(0.0, 0.45)
      val direct = 1.0 - amount * 0.5
      val feedFromR = crossfeedLpfR.processSampleRight(r) * amount
      val feedFromL = crossfeedLpfL.processSampleLeft(l) * amount
      val nl = l * direct + feedFromR
      val nr = r * direct + feedFromL
      l = nl
      r = nr
    }

    // 3. Mono or Stereo Width (Mid/Side matrix)
    if (monoEnabled) {
      val m = (l + r) * 0.5
      l = m
      r = m
    } else if (stereoWidthEnabled) {
      val mid = (l + r) * 0.5
      val side = (l - r) * 0.5 * stereoWidth.coerceIn(0f, 2f)
      l = mid + side
      r = mid - side
    }

    // 4. Stereo Balance (-1 left .. +1 right)
    val bal = balance.coerceIn(-1f, 1f)
    if (bal > 0.005f) {
      l *= (1.0 - bal)
    } else if (bal < -0.005f) {
      r *= (1.0 + bal)
    }

    outPair[0] = l
    outPair[1] = r
  }
}
