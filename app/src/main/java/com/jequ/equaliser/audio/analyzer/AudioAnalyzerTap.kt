package com.jequ.equaliser.audio.analyzer

import com.jequ.equaliser.audio.dsp.AudioMeterSnapshot
import com.jequ.equaliser.audio.dsp.FftSizeOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max

data class AnalyzerFrame(
  val spectrumBands: FloatArray = FloatArray(48),
  val peakHoldBands: FloatArray = FloatArray(48),
  val sampleRateHz: Int = 48000,
  val isReceivingSignal: Boolean = false,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is AnalyzerFrame) return false
    return spectrumBands.contentEquals(other.spectrumBands) &&
      peakHoldBands.contentEquals(other.peakHoldBands) &&
      sampleRateHz == other.sampleRateHz &&
      isReceivingSignal == other.isReceivingSignal
  }

  override fun hashCode(): Int {
    var result = spectrumBands.contentHashCode()
    result = 31 * result + peakHoldBands.contentHashCode()
    result = 31 * result + sampleRateHz
    result = 31 * result + isReceivingSignal.hashCode()
    return result
  }
}

/**
 * Lock-free ring buffer fed directly from the internal DSP PCM output stage.
 * Produces real-time FFT spectrum frames and VU meter snapshots without touching the microphone.
 */
class AudioAnalyzerTap {
  private val ringCapacity = 8192
  private val monoRing = FloatArray(ringCapacity)
  @Volatile private var writePos = 0
  @Volatile private var sampleRateHz = 48000
  @Volatile private var lastWriteTimestampMs = 0L

  private var fft2048 = FftProcessor(2048)
  private var fft4096 = FftProcessor(4096)
  private val scratchSamples = FloatArray(4096)
  private val scratchMagDb = FloatArray(2048)

  private val bandCount = 48
  private val smoothedBands = FloatArray(bandCount)
  private val peakHoldBands = FloatArray(bandCount)
  private val peakHoldTimers = IntArray(bandCount)

  @Volatile var fftSizeOption: FftSizeOption = FftSizeOption.FFT_2048
  @Volatile var sensitivity: Float = 1.15f
  @Volatile var decaySpeed: Float = 0.22f
  @Volatile var peakHoldEnabled: Boolean = true

  private val _analyzerFrame = MutableStateFlow(AnalyzerFrame())
  val analyzerFrame: StateFlow<AnalyzerFrame> = _analyzerFrame.asStateFlow()

  private val _meterSnapshot = MutableStateFlow(AudioMeterSnapshot())
  val meterSnapshot: StateFlow<AudioMeterSnapshot> = _meterSnapshot.asStateFlow()

  fun pushSample(left: Float, right: Float, srHz: Int) {
    sampleRateHz = srHz
    val idx = writePos and (ringCapacity - 1)
    monoRing[idx] = (left + right) * 0.5f
    writePos++
  }

  fun updateMeters(snapshot: AudioMeterSnapshot) {
    lastWriteTimestampMs = System.currentTimeMillis()
    _meterSnapshot.value = snapshot
  }

  fun clearSignal() {
    monoRing.fill(0f)
    smoothedBands.fill(0f)
    peakHoldBands.fill(0f)
    _analyzerFrame.value = AnalyzerFrame(sampleRateHz = sampleRateHz, isReceivingSignal = false)
    _meterSnapshot.value = AudioMeterSnapshot(sampleRateHz = sampleRateHz)
  }

  /**
   * Called from UI/coroutined ticker (~30-45 fps) to run FFT on latest ring buffer window.
   */
  fun computeFrame() {
    val active = (System.currentTimeMillis() - lastWriteTimestampMs) < 350L
    val fft = if (fftSizeOption == FftSizeOption.FFT_4096) fft4096 else fft2048
    val n = fft.size

    if (!active) {
      var anyNonZero = false
      val decay = decaySpeed.coerceIn(0.05f, 0.8f)
      for (i in 0 until bandCount) {
        smoothedBands[i] = (smoothedBands[i] - decay * 0.25f).coerceAtLeast(0f)
        peakHoldBands[i] = (peakHoldBands[i] - decay * 0.12f).coerceAtLeast(0f)
        if (smoothedBands[i] > 0.002f || peakHoldBands[i] > 0.002f) anyNonZero = true
      }
      _analyzerFrame.value = AnalyzerFrame(
        spectrumBands = smoothedBands.copyOf(),
        peakHoldBands = peakHoldBands.copyOf(),
        sampleRateHz = sampleRateHz,
        isReceivingSignal = anyNonZero,
      )
      if (!anyNonZero) {
        _meterSnapshot.value = _meterSnapshot.value.copy(
          inputPeakLeftDb = -90f,
          inputPeakRightDb = -90f,
          outputPeakLeftDb = -90f,
          outputPeakRightDb = -90f,
          rmsLeftDb = -90f,
          rmsRightDb = -90f,
          isClipping = false,
        )
      }
      return
    }

    val end = writePos
    val start = end - n
    for (i in 0 until n) {
      scratchSamples[i] = monoRing[(start + i) and (ringCapacity - 1)]
    }
    fft.computeMagnitudeDb(scratchSamples, scratchMagDb)
    val rawBands = fft.mapToLogBands(scratchMagDb, sampleRateHz, bandCount, sensitivity)

    val decay = decaySpeed.coerceIn(0.04f, 0.75f)
    for (i in 0 until bandCount) {
      val v = rawBands[i]
      smoothedBands[i] = if (v >= smoothedBands[i]) {
        smoothedBands[i] + (v - smoothedBands[i]) * 0.72f
      } else {
        max(0f, smoothedBands[i] - decay * 0.18f)
      }

      if (peakHoldEnabled) {
        if (smoothedBands[i] >= peakHoldBands[i]) {
          peakHoldBands[i] = smoothedBands[i]
          peakHoldTimers[i] = 18
        } else if (peakHoldTimers[i] > 0) {
          peakHoldTimers[i]--
        } else {
          peakHoldBands[i] = max(smoothedBands[i], peakHoldBands[i] - decay * 0.1f)
        }
      } else {
        peakHoldBands[i] = smoothedBands[i]
      }
    }

    _analyzerFrame.value = AnalyzerFrame(
      spectrumBands = smoothedBands.copyOf(),
      peakHoldBands = peakHoldBands.copyOf(),
      sampleRateHz = sampleRateHz,
      isReceivingSignal = true,
    )
  }
}
