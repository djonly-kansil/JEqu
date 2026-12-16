package com.jequ.equaliser.audio.analyzer

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin Radix-2 Cooley-Tukey FFT for real-time audio spectrum analysis (2048 & 4096 points).
 */
class FftProcessor(val size: Int) {
  init {
    require(size > 0 && (size and (size - 1)) == 0) { "FFT size must be a power of 2" }
  }

  private val halfSize = size / 2
  private val hannWindow = FloatArray(size) { i ->
    (0.5 * (1.0 - cos(2.0 * PI * i / (size - 1)))).toFloat()
  }
  private val real = DoubleArray(size)
  private val imag = DoubleArray(size)
  private val bitReversedIndices = IntArray(size).also { table ->
    val bits = Integer.numberOfTrailingZeros(size)
    for (i in 0 until size) {
      table[i] = Integer.reverse(i) ushr (32 - bits)
    }
  }

  /**
   * Computes normalized magnitude spectrum in dBFS (-90 .. 0 dB) for bins 0 until size/2.
   */
  fun computeMagnitudeDb(samples: FloatArray, outDb: FloatArray) {
    val count = minOf(samples.size, size)
    for (i in 0 until size) {
      val s = if (i < count) samples[i] * hannWindow[i] else 0f
      val rev = bitReversedIndices[i]
      real[rev] = s.toDouble()
      imag[rev] = 0.0
    }

    var len = 2
    while (len <= size) {
      val halfLen = len / 2
      val angleStep = -2.0 * PI / len
      val wStepRe = cos(angleStep)
      val wStepIm = sin(angleStep)
      var i = 0
      while (i < size) {
        var wRe = 1.0
        var wIm = 0.0
        for (j in 0 until halfLen) {
          val evenIdx = i + j
          val oddIdx = evenIdx + halfLen
          val tRe = wRe * real[oddIdx] - wIm * imag[oddIdx]
          val tIm = wRe * imag[oddIdx] + wIm * real[oddIdx]

          real[oddIdx] = real[evenIdx] - tRe
          imag[oddIdx] = imag[evenIdx] - tIm
          real[evenIdx] += tRe
          imag[evenIdx] += tIm

          val nextWRe = wRe * wStepRe - wIm * wStepIm
          wIm = wRe * wStepIm + wIm * wStepRe
          wRe = nextWRe
        }
        i += len
      }
      len = len shl 1
    }

    // Hann window coherent gain compensation = 2.0 / (size * 0.5) = 4.0 / size
    val norm = 4.0 / size
    val outCount = minOf(outDb.size, halfSize)
    for (bin in 0 until outCount) {
      val re = real[bin]
      val im = imag[bin]
      val mag = sqrt(re * re + im * im) * norm
      val db = 20.0 * ln(max(1e-5, mag)) / ln(10.0)
      outDb[bin] = db.toFloat().coerceIn(-96f, 0f)
    }
  }

  /**
   * Maps linear FFT bins into [bandCount] logarithmically spaced display bands (20 Hz .. 20 kHz).
   */
  fun mapToLogBands(
    magnitudeDb: FloatArray,
    sampleRateHz: Int,
    bandCount: Int,
    sensitivity: Float,
  ): FloatArray {
    val result = FloatArray(bandCount)
    val minHz = 20.0
    val maxHz = minOf(20000.0, sampleRateHz * 0.48)
    val logMin = ln(minHz)
    val logMax = ln(maxHz)
    val binHz = sampleRateHz.toDouble() / size

    for (b in 0 until bandCount) {
      val t0 = b.toDouble() / bandCount
      val t1 = (b + 1).toDouble() / bandCount
      val f0 = kotlin.math.exp(logMin + t0 * (logMax - logMin))
      val f1 = kotlin.math.exp(logMin + t1 * (logMax - logMin))
      val idx0 = (f0 / binHz).toInt().coerceIn(1, magnitudeDb.lastIndex)
      val idx1 = maxOf(idx0, (f1 / binHz).toInt().coerceIn(1, magnitudeDb.lastIndex))

      var maxDb = -96f
      for (k in idx0..idx1) {
        if (magnitudeDb[k] > maxDb) maxDb = magnitudeDb[k]
      }
      // Normalize -80 dB..0 dB to 0..1 scaled by sensitivity
      val normalized = ((maxDb + 80f) / 80f) * sensitivity
      result[b] = normalized.coerceIn(0f, 1f)
    }
    return result
  }
}
