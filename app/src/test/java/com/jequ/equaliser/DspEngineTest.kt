package com.jequ.equaliser

import com.jequ.equaliser.audio.analyzer.FftProcessor
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.DspFrequencyResponse
import com.jequ.equaliser.audio.dsp.EqMode
import com.jequ.equaliser.audio.dsp.FilterType
import com.jequ.equaliser.audio.dsp.FrequencyTables
import com.jequ.equaliser.audio.engine.DspProcessorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class DspEngineTest {

  private fun generateSineStereo(freqHz: Double, sampleRate: Int, frames: Int, amplitude: Float = 0.25f): FloatArray {
    val buf = FloatArray(frames * 2)
    for (i in 0 until frames) {
      val s = (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude).toFloat()
      buf[i * 2] = s
      buf[i * 2 + 1] = s
    }
    return buf
  }

  private fun generatePinkNoiseStereo(frames: Int): FloatArray {
    val buf = FloatArray(frames * 2)
    val rng = Random(1234)
    var b0 = 0.0; var b1 = 0.0; var b2 = 0.0; var b3 = 0.0; var b4 = 0.0; var b5 = 0.0; var b6 = 0.0
    for (i in 0 until frames) {
      val w = rng.nextDouble() * 2.0 - 1.0
      b0 = 0.99886 * b0 + w * 0.0555179
      b1 = 0.99332 * b1 + w * 0.0750759
      b2 = 0.96900 * b2 + w * 0.1538520
      b3 = 0.86650 * b3 + w * 0.3104856
      b4 = 0.55000 * b4 + w * 0.5329522
      b5 = -0.7616 * b5 - w * 0.0168980
      val p = ((b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362) * 0.05).coerceIn(-0.9, 0.9).toFloat()
      b6 = w * 0.115926
      buf[i * 2] = p
      buf[i * 2 + 1] = p
    }
    return buf
  }

  private fun measureRmsDb(samples: FloatArray, startFrame: Int, endFrame: Int): Double {
    var sum = 0.0
    var count = 0
    for (f in startFrame until endFrame) {
      val l = samples[f * 2].toDouble()
      val r = samples[f * 2 + 1].toDouble()
      sum += 0.5 * (l * l + r * r)
      count++
    }
    val rms = sqrt(sum / count.coerceAtLeast(1)).coerceAtLeast(1e-9)
    return 20.0 * ln(rms) / ln(10.0)
  }

  @Test
  fun `10-band and 31-band and 3-band EQ boost and cut real sine PCM`() {
    val sr = 48000
    val frames = 16384

    // 10-Band: boost 1kHz (index 5) by +6 dB
    val engine10 = DspProcessorEngine()
    val b10 = MutableList(10) { 0f }.apply { this[5] = 6f }
    engine10.updateConfig(
      DspConfig(eqMode = EqMode.TEN_BAND, bands10 = b10, autoHeadroomEnabled = false, limiterEnabled = false, masterVolumePercent = 100)
    )
    val refSine = generateSineStereo(1000.0, sr, frames, amplitude = 0.2f)
    val refDb = measureRmsDb(refSine, 4096, frames)
    val proc10 = refSine.copyOf()
    engine10.processStereoInterleaved(proc10, frames, sr, publishMeters = false)
    val out10Db = measureRmsDb(proc10, 4096, frames)
    assertEquals(6.0, out10Db - refDb, 0.7)

    // 31-Band: cut 1kHz (index 17) by -6 dB
    val engine31 = DspProcessorEngine()
    val b31 = MutableList(31) { 0f }.apply { this[17] = -6f }
    engine31.updateConfig(
      DspConfig(eqMode = EqMode.THIRTY_ONE_BAND, bands31 = b31, autoHeadroomEnabled = false, limiterEnabled = false, masterVolumePercent = 100)
    )
    val proc31 = refSine.copyOf()
    engine31.processStereoInterleaved(proc31, frames, sr, publishMeters = false)
    val out31Db = measureRmsDb(proc31, 4096, frames)
    assertEquals(-6.0, out31Db - refDb, 0.7)

    // 3-Band: boost Mid/Vocal (index 1) by +6 dB
    val engine3 = DspProcessorEngine()
    engine3.updateConfig(
      DspConfig(eqMode = EqMode.THREE_BAND, bands3 = listOf(0f, 6f, 0f), autoHeadroomEnabled = false, limiterEnabled = false, masterVolumePercent = 100)
    )
    val proc3 = refSine.copyOf()
    engine3.processStereoInterleaved(proc3, frames, sr, publishMeters = false)
    val out3Db = measureRmsDb(proc3, 4096, frames)
    assertEquals(6.0, out3Db - refDb, 0.8)
  }

  @Test
  fun `pink noise stability produces zero NaN or Inf across extreme 31-band settings`() {
    val engine = DspProcessorEngine()
    val extreme31 = List(31) { if (it % 2 == 0) 12f else -12f }
    engine.updateConfig(
      DspConfig(
        eqMode = EqMode.THIRTY_ONE_BAND,
        bands31 = extreme31,
        preampDb = 6f,
        autoHeadroomEnabled = true,
        bassBoostEnabled = true,
        bassBoostDb = 12f,
        trebleBoostEnabled = true,
        trebleBoostDb = 12f,
        compressorEnabled = true,
        limiterEnabled = true,
        stereoWidthEnabled = true,
        stereoWidth = 1.8f,
        crossfeedEnabled = true,
      )
    )
    val pink = generatePinkNoiseStereo(48000)
    engine.processStereoInterleaved(pink, 48000, 48000, publishMeters = true)
    assertTrue(pink.all { it.isFinite() && it in -1.0f..1.0f })
  }

  @Test
  fun `auto headroom attenuates preamp when EQ bands boost above zero`() {
    val b10 = MutableList(10) { 0f }.apply {
      this[0] = 9f
      this[1] = 6f
    }
    val cfg = DspConfig(eqMode = EqMode.TEN_BAND, bands10 = b10, preampDb = 0f, autoHeadroomEnabled = true)
    val attenuation = DspFrequencyResponse.computeAutoHeadroomAttenuationDb(cfg, 48000.0)
    assertTrue("Expected attenuation >= 8.5 dB, was $attenuation", attenuation >= 8.5f)
  }

  @Test
  fun `limiter prevents digital clipping on hot 0dBFS input with preamp boost`() {
    val engine = DspProcessorEngine()
    engine.updateConfig(
      DspConfig(
        preampDb = 6f,
        autoHeadroomEnabled = false,
        limiterEnabled = true,
        limiterCeilingDb = -0.3f,
        masterVolumePercent = 100,
      )
    )
    val hotSine = generateSineStereo(440.0, 48000, 8192, amplitude = 0.95f)
    engine.processStereoInterleaved(hotSine, 8192, 48000, publishMeters = false)
    val maxSample = hotSine.drop(2048).maxOf { abs(it) }
    assertTrue("Limiter must keep peak <= 0.985, got $maxSample", maxSample <= 0.985f)
  }

  @Test
  fun `master output volume scales output independently of preamp`() {
    val engine = DspProcessorEngine()
    engine.updateConfig(DspConfig(masterVolumePercent = 0, autoHeadroomEnabled = false))
    val bufSilent = generateSineStereo(1000.0, 48000, 4096, 0.5f)
    engine.processStereoInterleaved(bufSilent, 4096, 48000, publishMeters = false)
    assertTrue(bufSilent.drop(2048).all { abs(it) < 0.001f })
  }

  @Test
  fun `parametric notch filter attenuates target frequency strongly`() {
    val engine = DspProcessorEngine()
    val bands = DspConfig.defaultParametricBands().toMutableList()
    bands[0] = bands[0].copy(
      frequencyHz = 1000f,
      gainDb = 0f,
      qFactor = 4.0f,
      filterType = FilterType.NOTCH,
      enabled = true,
    )
    for (i in 1 until bands.size) bands[i] = bands[i].copy(enabled = false)
    engine.updateConfig(
      DspConfig(eqMode = EqMode.PARAMETRIC, parametricBands = bands, autoHeadroomEnabled = false, limiterEnabled = false, masterVolumePercent = 100)
    )

    val sine = generateSineStereo(1000.0, 48000, 16384, 0.4f)
    val refDb = measureRmsDb(sine, 4096, 16384)
    engine.processStereoInterleaved(sine, 16384, 48000, publishMeters = false)
    val outDb = measureRmsDb(sine, 4096, 16384)
    assertTrue("Notch should attenuate 1kHz by > 18 dB, got ${refDb - outDb}", (refDb - outDb) > 18.0)
  }

  @Test
  fun `mono and balance processing behave accurately`() {
    val engine = DspProcessorEngine()
    engine.updateConfig(DspConfig(monoEnabled = true, balance = 0f, autoHeadroomEnabled = false, limiterEnabled = false, masterVolumePercent = 100))
    val stereo = FloatArray(4096 * 2) { idx -> if (idx % 2 == 0) 0.6f else 0.0f }
    engine.processStereoInterleaved(stereo, 4096, 48000, publishMeters = false)
    assertEquals(stereo[4000], stereo[4001], 0.001f)

    // Balance full right (+1.0) silences left channel
    engine.resetState()
    engine.updateConfig(DspConfig(monoEnabled = false, balance = 1.0f, autoHeadroomEnabled = false, limiterEnabled = false, masterVolumePercent = 100))
    val stereo2 = FloatArray(4096 * 2) { 0.4f }
    engine.processStereoInterleaved(stereo2, 4096, 48000, publishMeters = false)
    assertTrue(abs(stereo2[4000]) < 0.001f)
    assertTrue(abs(stereo2[4001]) > 0.35f)
  }

  @Test
  fun `FFT 2048 and 4096 detect exact 1kHz peak bin`() {
    listOf(2048, 4096).forEach { fftSize ->
      val fft = FftProcessor(fftSize)
      val sr = 48000
      val mono = FloatArray(fftSize) { i -> (sin(2.0 * PI * 1000.0 * i / sr) * 0.8).toFloat() }
      val outDb = FloatArray(fftSize / 2)
      fft.computeMagnitudeDb(mono, outDb)
      val peakBin = outDb.indices.maxByOrNull { outDb[it] } ?: 0
      val detectedHz = peakBin.toDouble() * sr / fftSize
      assertEquals(1000.0, detectedHz, 35.0)
    }
  }

  @Test
  fun `DSP processes 10 seconds of 48kHz stereo PCM well within real-time budget`() {
    val engine = DspProcessorEngine()
    engine.updateConfig(
      DspConfig(
        eqMode = EqMode.THIRTY_ONE_BAND,
        bands31 = List(31) { 3.0f },
        compressorEnabled = true,
        limiterEnabled = true,
      )
    )
    val chunk = generatePinkNoiseStereo(4096)
    val startNs = System.nanoTime()
    // 118 chunks * 4096 frames ~= 10.07 seconds of audio
    repeat(118) {
      engine.processStereoInterleaved(chunk, 4096, 48000, publishMeters = false)
    }
    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
    assertTrue("Expected < 2000ms for 10s audio on JVM, took ${elapsedMs}ms", elapsedMs < 2000.0)
    assertEquals(31, FrequencyTables.BANDS_31_FREQS.size)
  }
}
