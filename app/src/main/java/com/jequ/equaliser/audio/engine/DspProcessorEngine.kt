package com.jequ.equaliser.audio.engine

import com.jequ.equaliser.audio.analyzer.AudioAnalyzerTap
import com.jequ.equaliser.audio.dsp.AudioMeterSnapshot
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.DspFrequencyResponse
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.audio.dsp.FilterType
import com.jequ.equaliser.audio.dsp.FrequencyTables
import com.jequ.equaliser.audio.effects.DynamicsProcessor
import com.jequ.equaliser.audio.effects.SpatialEffectsProcessor
import com.jequ.equaliser.audio.filters.BiquadFilter
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Core real-time PCM DSP Engine implementing the exact signal chain:
 * Input Meter -> Preamp + Auto Headroom -> Graphic EQ (3/10/31) or Parametric EQ (10)
 * -> Bass / Treble / Loudness -> Crossfeed / Stereo Width / Mono / Balance
 * -> Compressor -> Limiter -> Master Output Volume -> Output Meter + FFT Tap.
 */
class DspProcessorEngine(
  val analyzerTap: AudioAnalyzerTap = AudioAnalyzerTap(),
) {
  @Volatile private var config: DspConfig = DspConfig()
  @Volatile private var currentSampleRateHz: Int = 48000
  @Volatile private var cachedAutoHeadroomDb: Float = 0f

  private val bands3Filters = Array(3) { BiquadFilter() }
  private val bands10Filters = Array(10) { BiquadFilter() }
  private val bands31Filters = Array(31) { BiquadFilter() }
  private val parametricFilters = Array(10) { BiquadFilter() }

  private val spatialProcessor = SpatialEffectsProcessor()
  private val dynamicsProcessor = DynamicsProcessor()
  private val stereoScratch = DoubleArray(2)

  private var smoothedPreampGain = 1.0
  private var smoothedOutputGain = 0.85

  private val configLock = Any()
  @Volatile private var dirtyFilters = true

  fun updateConfig(newConfig: DspConfig) {
    synchronized(configLock) {
      config = newConfig
      dirtyFilters = true
    }
  }

  fun getConfig(): DspConfig = config

  fun resetState() {
    synchronized(configLock) {
      bands3Filters.forEach { it.resetState() }
      bands10Filters.forEach { it.resetState() }
      bands31Filters.forEach { it.resetState() }
      parametricFilters.forEach { it.resetState() }
      spatialProcessor.reset()
      dynamicsProcessor.reset()
      dirtyFilters = true
    }
  }

  private fun syncFiltersIfNeeded(srHz: Int) {
    if (!dirtyFilters && srHz == currentSampleRateHz) return
    val cfg: DspConfig
    synchronized(configLock) {
      cfg = config
      currentSampleRateHz = srHz
      dirtyFilters = false
    }
    val sr = srHz.toDouble()

    // 3-band
    for (i in 0 until 3) {
      val type = when (i) {
        0 -> FilterType.LOW_SHELF
        2 -> FilterType.HIGH_SHELF
        else -> FilterType.PEAK
      }
      bands3Filters[i].configure(
        type = type,
        frequencyHz = FrequencyTables.BANDS_3_FREQS[i].toDouble(),
        gainDb = cfg.bands3.getOrElse(i) { 0f }.toDouble(),
        qFactor = FrequencyTables.Q_3_BAND.toDouble(),
        sampleRateHz = sr,
      )
    }

    // 10-band
    for (i in 0 until 10) {
      bands10Filters[i].configure(
        type = FilterType.PEAK,
        frequencyHz = FrequencyTables.BANDS_10_FREQS[i].toDouble(),
        gainDb = cfg.bands10.getOrElse(i) { 0f }.toDouble(),
        qFactor = FrequencyTables.Q_10_BAND.toDouble(),
        sampleRateHz = sr,
      )
    }

    // 31-band
    for (i in 0 until 31) {
      bands31Filters[i].configure(
        type = FilterType.PEAK,
        frequencyHz = FrequencyTables.BANDS_31_FREQS[i].toDouble(),
        gainDb = cfg.bands31.getOrElse(i) { 0f }.toDouble(),
        qFactor = FrequencyTables.Q_31_BAND.toDouble(),
        sampleRateHz = sr,
      )
    }

    // Parametric (10 filters)
    for (i in 0 until 10) {
      val band = cfg.parametricBands.getOrNull(i)
      if (band != null && band.enabled) {
        parametricFilters[i].configure(
          type = band.filterType,
          frequencyHz = band.frequencyHz.toDouble(),
          gainDb = band.gainDb.toDouble(),
          qFactor = band.qFactor.toDouble(),
          sampleRateHz = sr,
        )
      } else {
        parametricFilters[i].setBypass()
      }
    }

    spatialProcessor.updateParameters(
      sampleRateHz = sr,
      bassEnabled = cfg.bassBoostEnabled,
      bassDb = cfg.bassBoostDb,
      trebleEnabled = cfg.trebleBoostEnabled,
      trebleDb = cfg.trebleBoostDb,
      loudnessEnabled = cfg.loudnessEnabled,
      loudnessLevel = cfg.loudnessLevel,
      crossfeedEnabled = cfg.crossfeedEnabled,
    )

    cachedAutoHeadroomDb = DspFrequencyResponse.computeAutoHeadroomAttenuationDb(cfg, sr)
  }

  /**
   * Processes interleaved stereo float PCM samples in-place (`frameCount * 2` floats).
   * Safe for offline unit tests (sine / pink noise verification) AND real-time AudioTrack / Media3 playback.
   */
  fun processStereoInterleaved(
    samples: FloatArray,
    frameCount: Int,
    sampleRateHz: Int,
    publishMeters: Boolean = true,
  ) {
    if (frameCount <= 0) return
    syncFiltersIfNeeded(sampleRateHz)
    val cfg = config
    val sr = sampleRateHz.toDouble()

    val effectivePreampDb = if (cfg.masterEnabled) {
      (cfg.preampDb - cachedAutoHeadroomDb).toDouble()
    } else 0.0
    val targetPreampLinear = 10.0.pow(effectivePreampDb / 20.0)
    val targetOutputLinear = (cfg.masterVolumePercent.coerceIn(0, 100) / 100.0)

    var inPeakL = 0.0
    var inPeakR = 0.0
    var outPeakL = 0.0
    var outPeakR = 0.0
    var sumSqL = 0.0
    var sumSqR = 0.0
    var clipped = false

    val eqFilters = when (cfg.eqMode) {
      EqMode.THREE_BAND -> bands3Filters
      EqMode.TEN_BAND -> bands10Filters
      EqMode.THIRTY_ONE_BAND -> bands31Filters
      EqMode.PARAMETRIC -> parametricFilters
    }

    for (frame in 0 until frameCount) {
      val idx = frame * 2
      val rawL = samples[idx].toDouble()
      val rawR = samples[idx + 1].toDouble()

      inPeakL = max(inPeakL, abs(rawL))
      inPeakR = max(inPeakR, abs(rawR))

      smoothedPreampGain += (targetPreampLinear - smoothedPreampGain) * 0.01
      smoothedOutputGain += (targetOutputLinear - smoothedOutputGain) * 0.01

      var l: Double
      var r: Double

      if (!cfg.masterEnabled) {
        l = rawL * smoothedOutputGain
        r = rawR * smoothedOutputGain
      } else {
        // 1. Preamp + Auto Headroom
        l = rawL * smoothedPreampGain
        r = rawR * smoothedPreampGain

        // 2. Graphic EQ or Parametric EQ
        for (f in eqFilters) {
          l = f.processSampleLeft(l)
          r = f.processSampleRight(r)
        }

        // 3. Bass / Treble / Loudness / Crossfeed / Stereo Width / Mono / Balance
        spatialProcessor.processToneAndSpatial(
          inL = l,
          inR = r,
          balance = cfg.balance,
          monoEnabled = cfg.monoEnabled,
          stereoWidthEnabled = cfg.stereoWidthEnabled,
          stereoWidth = cfg.stereoWidth,
          crossfeedEnabled = cfg.crossfeedEnabled,
          crossfeedLevel = cfg.crossfeedLevel,
          outPair = stereoScratch,
        )
        l = stereoScratch[0]
        r = stereoScratch[1]

        // 4. Compressor & Limiter
        dynamicsProcessor.processStereoSample(
          inL = l,
          inR = r,
          sampleRateHz = sr,
          compEnabled = cfg.compressorEnabled,
          compThresholdDb = cfg.compressorThresholdDb.toDouble(),
          compRatio = cfg.compressorRatio.toDouble(),
          compAttackMs = cfg.compressorAttackMs.toDouble(),
          compReleaseMs = cfg.compressorReleaseMs.toDouble(),
          compMakeupDb = cfg.compressorMakeupDb.toDouble(),
          limiterEnabled = cfg.limiterEnabled,
          limiterCeilingDb = cfg.limiterCeilingDb.toDouble(),
          outPair = stereoScratch,
        )
        l = stereoScratch[0]
        r = stereoScratch[1]

        // 5. Master Output Volume
        l *= smoothedOutputGain
        r *= smoothedOutputGain
      }

      if (abs(l) > 0.999 || abs(r) > 0.999) {
        clipped = true
      }
      val finalL = l.coerceIn(-1.0, 1.0).toFloat()
      val finalR = r.coerceIn(-1.0, 1.0).toFloat()

      samples[idx] = finalL
      samples[idx + 1] = finalR

      outPeakL = max(outPeakL, abs(finalL.toDouble()))
      outPeakR = max(outPeakR, abs(finalR.toDouble()))
      sumSqL += finalL * finalL
      sumSqR += finalR * finalR

      if (publishMeters) {
        analyzerTap.pushSample(finalL, finalR, sampleRateHz)
      }
    }

    if (publishMeters) {
      val rmsL = sqrt(sumSqL / frameCount)
      val rmsR = sqrt(sumSqR / frameCount)
      analyzerTap.updateMeters(
        AudioMeterSnapshot(
          inputPeakLeftDb = linearToDb(inPeakL),
          inputPeakRightDb = linearToDb(inPeakR),
          outputPeakLeftDb = linearToDb(outPeakL),
          outputPeakRightDb = linearToDb(outPeakR),
          rmsLeftDb = linearToDb(rmsL),
          rmsRightDb = linearToDb(rmsR),
          isClipping = clipped,
          autoHeadroomAttenuationDb = cachedAutoHeadroomDb,
          compressorGainReductionDb = dynamicsProcessor.lastCompGainReductionDb,
          limiterGainReductionDb = dynamicsProcessor.lastLimiterGainReductionDb,
          sampleRateHz = sampleRateHz,
        )
      )
    }
  }

  private fun linearToDb(linear: Double): Float {
    return if (linear <= 1e-5) -90f
    else (20.0 * ln(linear) / ln(10.0)).toFloat().coerceIn(-90f, 3f)
  }
}
