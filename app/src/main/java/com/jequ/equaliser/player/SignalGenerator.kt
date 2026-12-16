package com.jequ.equaliser.player

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.jequ.equaliser.audio.engine.DspProcessorEngine
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.random.Random

enum class TestSignalType(val label: String) {
  HARMONIC_LOOP("Studio Harmonic Loop"),
  PINK_NOISE("Pink Noise"),
  SINE_1KHZ("1 kHz Sine"),
  LOG_SWEEP("20Hz–20kHz Sweep"),
}

/**
 * Generates real PCM test audio (harmonic synth loop, pink noise, pure sine, log sweep)
 * and processes every buffer through [DspProcessorEngine] before outputting via [AudioTrack].
 */
class SignalGenerator(
  private val dspEngine: DspProcessorEngine,
) {
  private val sampleRate = 48000
  @Volatile private var running = false
  @Volatile private var currentSignal = TestSignalType.HARMONIC_LOOP
  private var workerThread: Thread? = null
  private var audioTrack: AudioTrack? = null

  val isPlaying: Boolean
    get() = running

  val signalType: TestSignalType
    get() = currentSignal

  fun start(type: TestSignalType = currentSignal) {
    currentSignal = type
    if (running) return
    running = true

    val minBuf = AudioTrack.getMinBufferSize(
      sampleRate,
      AudioFormat.CHANNEL_OUT_STEREO,
      AudioFormat.ENCODING_PCM_FLOAT,
    ).coerceAtLeast(4096)

    val track = AudioTrack.Builder()
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
          .build()
      )
      .setAudioFormat(
        AudioFormat.Builder()
          .setSampleRate(sampleRate)
          .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
          .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
          .build()
      )
      .setBufferSizeInBytes(minBuf * 2)
      .setTransferMode(AudioTrack.MODE_STREAM)
      .build()

    audioTrack = track
    try {
      track.play()
    } catch (_: IllegalStateException) {
      running = false
      track.release()
      audioTrack = null
      return
    }

    workerThread = Thread({
      val framesPerChunk = 1024
      val pcm = FloatArray(framesPerChunk * 2)

      // Pink noise Paul Kellet state
      var b0 = 0.0
      var b1 = 0.0
      var b2 = 0.0
      var b3 = 0.0
      var b4 = 0.0
      var b5 = 0.0
      var b6 = 0.0

      var phase1 = 0.0
      var phase2 = 0.0
      var phase3 = 0.0
      var phase4 = 0.0
      var phaseSub = 0.0
      var sweepSample = 0L
      val rng = Random(42)

      while (running) {
        val sig = currentSignal
        for (i in 0 until framesPerChunk) {
          val l: Double
          val r: Double
          when (sig) {
            TestSignalType.PINK_NOISE -> {
              val white = rng.nextDouble() * 2.0 - 1.0
              b0 = 0.99886 * b0 + white * 0.0555179
              b1 = 0.99332 * b1 + white * 0.0750759
              b2 = 0.96900 * b2 + white * 0.1538520
              b3 = 0.86650 * b3 + white * 0.3104856
              b4 = 0.55000 * b4 + white * 0.5329522
              b5 = -0.7616 * b5 - white * 0.0168980
              val pink = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362) * 0.045
              b6 = white * 0.115926
              val whiteR = rng.nextDouble() * 2.0 - 1.0
              l = pink.coerceIn(-0.9, 0.9)
              r = (pink * 0.85 + whiteR * 0.02).coerceIn(-0.9, 0.9)
            }
            TestSignalType.SINE_1KHZ -> {
              phase1 += 2.0 * PI * 1000.0 / sampleRate
              if (phase1 > 2.0 * PI) phase1 -= 2.0 * PI
              val s = sin(phase1) * 0.35
              l = s
              r = s
            }
            TestSignalType.LOG_SWEEP -> {
              val durationSamples = sampleRate * 8L
              val t = (sweepSample % durationSamples).toDouble() / durationSamples
              val f = 20.0 * exp(t * ln(20000.0 / 20.0))
              phase1 += 2.0 * PI * f / sampleRate
              if (phase1 > 2.0 * PI) phase1 -= 2.0 * PI
              val s = sin(phase1) * 0.32
              l = s
              r = s
              sweepSample++
            }
            TestSignalType.HARMONIC_LOOP -> {
              // Rich multi-octave warm chord + bass pulse + airy shimmer across full spectrum
              phaseSub += 2.0 * PI * 55.0 / sampleRate
              phase1 += 2.0 * PI * 220.0 / sampleRate
              phase2 += 2.0 * PI * 329.63 / sampleRate
              phase3 += 2.0 * PI * 659.25 / sampleRate
              phase4 += 2.0 * PI * 2637.02 / sampleRate
              if (phaseSub > 2.0 * PI) phaseSub -= 2.0 * PI
              if (phase1 > 2.0 * PI) phase1 -= 2.0 * PI
              if (phase2 > 2.0 * PI) phase2 -= 2.0 * PI
              if (phase3 > 2.0 * PI) phase3 -= 2.0 * PI
              if (phase4 > 2.0 * PI) phase4 -= 2.0 * PI
              val lfo = 0.65 + 0.35 * sin(sweepSample.toDouble() / sampleRate * 2.0)
              val bass = sin(phaseSub) * 0.22 + sin(phaseSub * 2.0) * 0.08
              val mid = (sin(phase1) * 0.14 + sin(phase2) * 0.11 + sin(phase3) * 0.08) * lfo
              val high = sin(phase4) * 0.05 * lfo
              l = bass + mid + high * 1.15
              r = bass + mid * 0.92 + high * 0.85
              sweepSample++
            }
          }
          pcm[i * 2] = l.toFloat()
          pcm[i * 2 + 1] = r.toFloat()
        }

        dspEngine.processStereoInterleaved(
          samples = pcm,
          frameCount = framesPerChunk,
          sampleRateHz = sampleRate,
          publishMeters = true,
        )

        if (!running) break
        val written = track.write(pcm, 0, pcm.size, AudioTrack.WRITE_BLOCKING)
        if (written < 0) break
      }
    }, "JEqu-SignalGen").apply {
      priority = Thread.MAX_PRIORITY
      start()
    }
  }

  fun setSignalType(type: TestSignalType) {
    currentSignal = type
  }

  fun stop() {
    running = false
    try {
      workerThread?.join(250)
    } catch (_: InterruptedException) {
    }
    workerThread = null
    try {
      audioTrack?.pause()
      audioTrack?.flush()
      audioTrack?.release()
    } catch (_: IllegalStateException) {
    }
    audioTrack = null
    dspEngine.analyzerTap.clearSignal()
  }
}
