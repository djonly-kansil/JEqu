package com.jequ.equaliser.audio.effects

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.tanh

/**
 * Downward RMS/Peak Compressor and Brickwall Soft-Knee Limiter.
 * Runs sample-by-sample with zero heap allocation on the audio thread.
 */
class DynamicsProcessor {

  private var compEnvDb = -90.0
  private var limiterGain = 1.0

  @Volatile var lastCompGainReductionDb: Float = 0f
    private set

  @Volatile var lastLimiterGainReductionDb: Float = 0f
    private set

  fun reset() {
    compEnvDb = -90.0
    limiterGain = 1.0
    lastCompGainReductionDb = 0f
    lastLimiterGainReductionDb = 0f
  }

  fun processStereoSample(
    inL: Double,
    inR: Double,
    sampleRateHz: Double,
    compEnabled: Boolean,
    compThresholdDb: Double,
    compRatio: Double,
    compAttackMs: Double,
    compReleaseMs: Double,
    compMakeupDb: Double,
    limiterEnabled: Boolean,
    limiterCeilingDb: Double,
    outPair: DoubleArray,
  ) {
    var l = inL
    var r = inR

    // 1. Compressor stage
    if (compEnabled) {
      val peak = max(abs(l), abs(r)).coerceAtLeast(1e-7)
      val peakDb = 20.0 * ln(peak) / ln(10.0)

      val attackCoeff = exp(-1.0 / max(1.0, (compAttackMs / 1000.0) * sampleRateHz))
      val releaseCoeff = exp(-1.0 / max(1.0, (compReleaseMs / 1000.0) * sampleRateHz))

      compEnvDb = if (peakDb > compEnvDb) {
        attackCoeff * compEnvDb + (1.0 - attackCoeff) * peakDb
      } else {
        releaseCoeff * compEnvDb + (1.0 - releaseCoeff) * peakDb
      }

      val overDb = compEnvDb - compThresholdDb
      val grDb = if (overDb > 0.0) {
        overDb * (1.0 - 1.0 / max(1.0, compRatio))
      } else {
        0.0
      }

      val totalGainLinear = 10.0.pow((compMakeupDb - grDb) / 20.0)
      l *= totalGainLinear
      r *= totalGainLinear
      lastCompGainReductionDb = grDb.toFloat()
    } else {
      lastCompGainReductionDb = 0f
    }

    // 2. Limiter stage (fast attack, smooth release brickwall + soft saturation safety)
    if (limiterEnabled) {
      val ceilingLinear = 10.0.pow(limiterCeilingDb.coerceIn(-6.0, 0.0) / 20.0)
      val peak = max(abs(l), abs(r))
      val targetGain = if (peak > ceilingLinear && peak > 1e-9) {
        ceilingLinear / peak
      } else {
        1.0
      }

      val limAttackCoeff = exp(-1.0 / max(1.0, 0.0005 * sampleRateHz))
      val limReleaseCoeff = exp(-1.0 / max(1.0, 0.060 * sampleRateHz))

      limiterGain = if (targetGain < limiterGain) {
        limAttackCoeff * limiterGain + (1.0 - limAttackCoeff) * targetGain
      } else {
        limReleaseCoeff * limiterGain + (1.0 - limReleaseCoeff) * targetGain
      }

      l *= limiterGain
      r *= limiterGain

      // Soft-clip safety net at ceiling so transient overshoots never hard-clip
      if (abs(l) > ceilingLinear) {
        l = ceilingLinear * tanh(l / ceilingLinear)
      }
      if (abs(r) > ceilingLinear) {
        r = ceilingLinear * tanh(r / ceilingLinear)
      }

      val limGrDb = if (limiterGain < 1.0) -20.0 * ln(limiterGain.coerceAtLeast(1e-6)) / ln(10.0) else 0.0
      lastLimiterGainReductionDb = limGrDb.toFloat()
    } else {
      lastLimiterGainReductionDb = 0f
    }

    outPair[0] = if (l.isFinite()) l else 0.0
    outPair[1] = if (r.isFinite()) r else 0.0
  }
}
