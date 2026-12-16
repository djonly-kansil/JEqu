package com.jequ.equaliser.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.jequ.equaliser.audio.engine.DspAudioProcessor
import com.jequ.equaliser.audio.engine.DspProcessorEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class PlaybackSource {
  TEST_SIGNAL,
  LOCAL_FILE,
}

data class PlayerUiState(
  val isPlaying: Boolean = false,
  val source: PlaybackSource = PlaybackSource.TEST_SIGNAL,
  val testSignalType: TestSignalType = TestSignalType.HARMONIC_LOOP,
  val trackTitle: String = "Studio Harmonic Loop (Internal DSP)",
  val audioSessionId: Int = 0,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
)

/**
 * Coordinates Media3 [ExoPlayer] (using custom [DspAudioProcessor]) and built-in [SignalGenerator]
 * so all internal playback passes directly through [DspProcessorEngine].
 */
@OptIn(UnstableApi::class)
class JEquPlayerController(
  private val context: Context,
  private val dspEngine: DspProcessorEngine,
) {
  private val signalGenerator = SignalGenerator(dspEngine)
  private var exoPlayer: ExoPlayer? = null
  private val mainHandler = Handler(Looper.getMainLooper())

  private val _uiState = MutableStateFlow(PlayerUiState())
  val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

  private val progressTicker = object : Runnable {
    override fun run() {
      val player = exoPlayer
      if (player != null && _uiState.value.source == PlaybackSource.LOCAL_FILE && player.isPlaying) {
        _uiState.update {
          it.copy(
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.coerceAtLeast(0L),
          )
        }
        mainHandler.postDelayed(this, 300L)
      }
    }
  }

  private fun ensureExoPlayer(): ExoPlayer {
    exoPlayer?.let { return it }

    val renderersFactory = object : DefaultRenderersFactory(context) {
      override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
      ): AudioSink {
        return DefaultAudioSink.Builder(context)
          .setEnableFloatOutput(true)
          .setAudioProcessors(arrayOf(DspAudioProcessor(dspEngine)))
          .build()
      }
    }

    val player = ExoPlayer.Builder(context, renderersFactory).build()
    player.repeatMode = Player.REPEAT_MODE_ONE
    player.addListener(object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (_uiState.value.source == PlaybackSource.LOCAL_FILE) {
          _uiState.update {
            it.copy(
              isPlaying = isPlaying,
              audioSessionId = player.audioSessionId,
              durationMs = player.duration.coerceAtLeast(0L),
            )
          }
          if (isPlaying) {
            mainHandler.post(progressTicker)
          } else {
            mainHandler.removeCallbacks(progressTicker)
            dspEngine.analyzerTap.clearSignal()
          }
        }
      }

      override fun onAudioSessionIdChanged(audioSessionId: Int) {
        _uiState.update { it.copy(audioSessionId = audioSessionId) }
      }
    })
    exoPlayer = player
    return player
  }

  fun playTestSignal(type: TestSignalType = _uiState.value.testSignalType) {
    exoPlayer?.pause()
    signalGenerator.start(type)
    _uiState.update {
      it.copy(
        isPlaying = true,
        source = PlaybackSource.TEST_SIGNAL,
        testSignalType = type,
        trackTitle = "${type.label} (Internal DSP)",
        positionMs = 0L,
        durationMs = 0L,
      )
    }
  }

  fun selectTestSignal(type: TestSignalType) {
    signalGenerator.setSignalType(type)
    _uiState.update {
      it.copy(
        testSignalType = type,
        trackTitle = if (it.source == PlaybackSource.TEST_SIGNAL) "${type.label} (Internal DSP)" else it.trackTitle,
      )
    }
    if (_uiState.value.source == PlaybackSource.TEST_SIGNAL && !_uiState.value.isPlaying) {
      playTestSignal(type)
    }
  }

  fun playLocalUri(uri: Uri, displayName: String) {
    signalGenerator.stop()
    val player = ensureExoPlayer()
    player.setMediaItem(MediaItem.fromUri(uri))
    player.prepare()
    player.play()
    _uiState.update {
      it.copy(
        isPlaying = true,
        source = PlaybackSource.LOCAL_FILE,
        trackTitle = displayName,
        audioSessionId = player.audioSessionId,
      )
    }
  }

  fun togglePlayPause() {
    val state = _uiState.value
    if (state.source == PlaybackSource.TEST_SIGNAL) {
      if (state.isPlaying) {
        signalGenerator.stop()
        _uiState.update { it.copy(isPlaying = false) }
      } else {
        playTestSignal(state.testSignalType)
      }
    } else {
      val player = ensureExoPlayer()
      if (player.isPlaying) {
        player.pause()
      } else {
        player.play()
      }
    }
  }

  fun seekTo(positionMs: Long) {
    if (_uiState.value.source == PlaybackSource.LOCAL_FILE) {
      exoPlayer?.seekTo(positionMs)
      _uiState.update { it.copy(positionMs = positionMs) }
    }
  }

  fun release() {
    mainHandler.removeCallbacks(progressTicker)
    signalGenerator.stop()
    exoPlayer?.release()
    exoPlayer = null
  }
}
