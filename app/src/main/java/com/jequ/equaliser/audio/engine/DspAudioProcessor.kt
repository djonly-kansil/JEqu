package com.jequ.equaliser.audio.engine

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * AndroidX Media3 AudioProcessor bridging ExoPlayer decoded PCM buffers into [DspProcessorEngine].
 * Supports 16-bit signed PCM and 32-bit float PCM, mono and stereo (and multi-channel pass-through).
 */
@UnstableApi
class DspAudioProcessor(
  private val dspEngine: DspProcessorEngine,
) : BaseAudioProcessor() {

  private var floatScratch = FloatArray(4096)

  override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
    if (inputAudioFormat.channelCount != 1 && inputAudioFormat.channelCount != 2) {
      return AudioProcessor.AudioFormat.NOT_SET
    }
    val supportedEncoding = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
      inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
    return if (supportedEncoding) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
  }

  override fun queueInput(inputBuffer: ByteBuffer) {
    val remaining = inputBuffer.remaining()
    if (remaining == 0) return

    val channels = inputAudioFormat.channelCount
    val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
    val bytesPerSample = if (isFloat) 4 else 2
    val frameCount = remaining / (channels * bytesPerSample)
    if (frameCount <= 0) return

    val requiredFloats = frameCount * 2
    if (floatScratch.size < requiredFloats) {
      floatScratch = FloatArray(requiredFloats)
    }

    inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
    if (isFloat) {
      for (f in 0 until frameCount) {
        val l = inputBuffer.getFloat()
        val r = if (channels == 2) inputBuffer.getFloat() else l
        floatScratch[f * 2] = l
        floatScratch[f * 2 + 1] = r
      }
    } else {
      for (f in 0 until frameCount) {
        val l = inputBuffer.getShort() / 32768.0f
        val r = if (channels == 2) inputBuffer.getShort() / 32768.0f else l
        floatScratch[f * 2] = l
        floatScratch[f * 2 + 1] = r
      }
    }

    dspEngine.processStereoInterleaved(
      samples = floatScratch,
      frameCount = frameCount,
      sampleRateHz = inputAudioFormat.sampleRate,
      publishMeters = true,
    )

    val outBuffer = replaceOutputBuffer(remaining)
    outBuffer.order(ByteOrder.LITTLE_ENDIAN)
    if (isFloat) {
      for (f in 0 until frameCount) {
        outBuffer.putFloat(floatScratch[f * 2])
        if (channels == 2) outBuffer.putFloat(floatScratch[f * 2 + 1])
      }
    } else {
      for (f in 0 until frameCount) {
        val lShort = (floatScratch[f * 2].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
        outBuffer.putShort(lShort)
        if (channels == 2) {
          val rShort = (floatScratch[f * 2 + 1].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
          outBuffer.putShort(rShort)
        }
      }
    }
    outBuffer.flip()
  }

  override fun onFlush() {
    dspEngine.resetState()
  }

  override fun onReset() {
    dspEngine.resetState()
  }
}
