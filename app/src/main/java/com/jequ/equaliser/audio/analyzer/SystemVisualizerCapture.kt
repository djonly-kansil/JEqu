package com.jequ.equaliser.audio.analyzer

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

data class VisualizerStatus(
  val isCapturing: Boolean = false,
  val attachedSessionId: Int = -1,
  val sourceLabel: String = "Off",
  val hasPermission: Boolean = false,
  val error: String? = null,
)

/**
 * Captures system-wide / external app audio waveforms via Android [Visualizer] API
 * without using a microphone, feeding them into [AudioAnalyzerTap] whenever internal
 * JEqu playback is idle and the user has enabled System Visualizer (`RECORD_AUDIO`).
 */
class SystemVisualizerCapture(
  private val context: Context,
  private val analyzerTap: AudioAnalyzerTap,
) {
  private val tag = "JEquVisualizer"
  private val lock = Any()

  private var visualizer: Visualizer? = null
  private var currentSessionId: Int = -1
  private var lastEnabled: Boolean = false
  private var lastPreferredSessionId: Int = 0
  private var lastInternalPlaying: Boolean = false
  private var silentSinceMs: Long = 0L

  private val _status = MutableStateFlow(VisualizerStatus())
  val status: StateFlow<VisualizerStatus> = _status.asStateFlow()

  fun hasRecordAudioPermission(): Boolean {
    return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED
  }

  fun updateState(
    enabled: Boolean,
    preferredSessionId: Int,
    internalPlaying: Boolean,
  ) {
    synchronized(lock) {
      lastEnabled = enabled
      lastPreferredSessionId = preferredSessionId
      lastInternalPlaying = internalPlaying
      reconcileLocked()
    }
  }

  fun refresh() {
    synchronized(lock) {
      reconcileLocked()
    }
  }

  fun release() {
    synchronized(lock) {
      releaseVisualizerLocked()
      _status.value = VisualizerStatus(hasPermission = hasRecordAudioPermission())
    }
  }

  private fun reconcileLocked() {
    val permGranted = hasRecordAudioPermission()
    if (!lastEnabled) {
      releaseVisualizerLocked()
      analyzerTap.setIdleSourceLabel("Idle")
      _status.value = VisualizerStatus(
        isCapturing = false,
        attachedSessionId = -1,
        sourceLabel = "Off",
        hasPermission = permGranted,
        error = null,
      )
      return
    }

    if (!permGranted) {
      releaseVisualizerLocked()
      _status.value = VisualizerStatus(
        isCapturing = false,
        attachedSessionId = -1,
        sourceLabel = "Permission Required",
        hasPermission = false,
        error = "RECORD_AUDIO permission required by Android Visualizer API",
      )
      return
    }

    if (lastInternalPlaying) {
      releaseVisualizerLocked()
      _status.value = VisualizerStatus(
        isCapturing = false,
        attachedSessionId = -1,
        sourceLabel = "Internal DSP Active",
        hasPermission = true,
        error = null,
      )
      return
    }

    val targetSession = lastPreferredSessionId.coerceAtLeast(0)
    if (visualizer != null && currentSessionId == targetSession) {
      return
    }

    releaseVisualizerLocked()
    if (!tryAttachLocked(targetSession) && targetSession != 0) {
      // Fallback to Session 0 output mix if per-app Visualizer fails on this device
      tryAttachLocked(0)
    }
  }

  private fun tryAttachLocked(sessionId: Int): Boolean {
    return runCatching {
      val vis = Visualizer(sessionId)
      vis.enabled = false
      val range = Visualizer.getCaptureSizeRange()
      val captureSize = range.getOrElse(1) { 1024 }.coerceIn(range[0], 1024)
      vis.captureSize = captureSize
      runCatching { vis.scalingMode = Visualizer.SCALING_MODE_AS_PLAYED }

      val label = if (sessionId == 0) {
        "System Mix (Session 0)"
      } else {
        "External Session #$sessionId"
      }
      silentSinceMs = System.currentTimeMillis()

      val rateMilliHz = (Visualizer.getMaxCaptureRate() / 2).coerceAtLeast(1000)
      val statusCode = vis.setDataCaptureListener(
        object : Visualizer.OnDataCaptureListener {
          override fun onWaveFormDataCapture(
            v: Visualizer?,
            waveform: ByteArray?,
            samplingRate: Int,
          ) {
            if (waveform == null || waveform.isEmpty()) return
            // Android Visualizer returns samplingRate in milliHertz (e.g. 48000000 -> 48000 Hz)
            val srHz = if (samplingRate > 200_000) samplingRate / 1000 else samplingRate
            analyzerTap.pushExternalWaveform(waveform, srHz, label)

            // Detect prolonged silence on per-app session and fall back to Session 0
            if (sessionId > 0) {
              var hasActivity = false
              for (b in waveform) {
                if (abs((b.toInt() and 0xFF) - 128) > 2) {
                  hasActivity = true
                  break
                }
              }
              val now = System.currentTimeMillis()
              if (hasActivity) {
                silentSinceMs = now
              } else if ((now - silentSinceMs) > 1800L) {
                synchronized(lock) {
                  if (currentSessionId == sessionId && lastEnabled && !lastInternalPlaying) {
                    releaseVisualizerLocked()
                    tryAttachLocked(0)
                  }
                }
              }
            }
          }

          override fun onFftDataCapture(
            v: Visualizer?,
            fft: ByteArray?,
            samplingRate: Int,
          ) = Unit
        },
        rateMilliHz,
        true,
        false,
      )

      if (statusCode != Visualizer.SUCCESS) {
        vis.release()
        throw IllegalStateException("Visualizer listener registration failed ($statusCode)")
      }

      vis.enabled = true
      visualizer = vis
      currentSessionId = sessionId
      analyzerTap.setIdleSourceLabel(label)
      _status.value = VisualizerStatus(
        isCapturing = true,
        attachedSessionId = sessionId,
        sourceLabel = label,
        hasPermission = true,
        error = null,
      )
      true
    }.getOrElse { err ->
      Log.w(tag, "Failed to attach Visualizer on session $sessionId: ${err.message}")
      _status.value = VisualizerStatus(
        isCapturing = false,
        attachedSessionId = -1,
        sourceLabel = "Visualizer Unavailable",
        hasPermission = true,
        error = err.message ?: "Visualizer rejected by device",
      )
      false
    }
  }

  private fun releaseVisualizerLocked() {
    visualizer?.let { vis ->
      runCatching { vis.enabled = false }
      runCatching { vis.setDataCaptureListener(null, 0, false, false) }
      runCatching { vis.release() }
    }
    visualizer = null
    currentSessionId = -1
  }
}
