package com.jequ.equaliser.platform.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.jequ.equaliser.audio.dsp.DspConfig
import com.jequ.equaliser.audio.dsp.DspFrequencyResponse
import com.jequ.equaliser.audio.dsp.FrequencyTables
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.ln

data class ExternalAudioSessionInfo(
  val sessionId: Int,
  val packageName: String,
  val appName: String,
  val source: String, // "Broadcast", "DUMP", "Global (Session 0)"
  val effectAttached: Boolean,
)

/**
 * Manages system-wide AudioEffect attachments across:
 * 1) OPEN/CLOSE_AUDIO_EFFECT_CONTROL_SESSION broadcasts
 * 2) Optional DUMP (dumpsys audio / media.audio_flinger) session scan
 * 3) Optional Global fallback (session 0) — strictly mutually exclusive with per-app sessions.
 *
 * Defensive against OEM/device failures: never crashes if an effect or dumpsys fails.
 */
class ExternalAudioSessionController(private val context: Context) {

  private val tag = "JEquSessionCtrl"

  private val attachedSessions = mutableMapOf<Int, AttachedSessionHolder>()
  private val discoveredPackages = mutableMapOf<Int, Pair<String, String>>() // sessionId -> (pkg, source)

  @Volatile private var latestConfig: DspConfig = DspConfig()
  @Volatile private var globalFallbackEnabled: Boolean = false

  private val _activeSessions = MutableStateFlow<List<ExternalAudioSessionInfo>>(emptyList())
  val activeSessions: StateFlow<List<ExternalAudioSessionInfo>> = _activeSessions.asStateFlow()

  private val _lastError = MutableStateFlow<String?>(null)
  val lastError: StateFlow<String?> = _lastError.asStateFlow()

  private data class AttachedSessionHolder(
    val sessionId: Int,
    val packageName: String,
    val appName: String,
    val source: String,
    val dynamicsProcessing: DynamicsProcessing?,
    val legacyEqualizer: Equalizer?,
  )

  fun setGlobalFallbackEnabled(enabled: Boolean) {
    if (globalFallbackEnabled == enabled) return
    globalFallbackEnabled = enabled
    if (enabled) {
      // Mutual exclusivity: release all per-app sessions before attaching session 0
      attachedSessions.keys.filter { it != 0 }.toList().forEach { releaseSession(it) }
      attachSession(0, context.packageName, "Global Output (Session 0)", "Global (Session 0)")
    } else {
      releaseSession(0)
      discoveredPackages.forEach { (sid, info) ->
        if (sid > 0) attachSession(sid, info.first, resolveAppName(info.first), info.second)
      }
    }
    publishSessions()
  }

  fun onSessionOpened(sessionId: Int, packageName: String, source: String = "Broadcast") {
    if (sessionId <= 0) return
    val pkg = packageName.ifBlank { "unknown.player" }
    discoveredPackages[sessionId] = pkg to source
    if (globalFallbackEnabled) {
      // Mutual exclusivity: keep record of discovered session but do not attach while Global is active
      return
    }
    attachSession(sessionId, pkg, resolveAppName(pkg), source)
    publishSessions()
  }

  fun onSessionClosed(sessionId: Int) {
    discoveredPackages.remove(sessionId)
    releaseSession(sessionId)
    publishSessions()
  }

  fun scanViaDumpIfPermitted(): Int {
    val hasDump = ContextCompat.checkSelfPermission(context, Manifest.permission.DUMP) ==
      PackageManager.PERMISSION_GRANTED
    if (!hasDump) return 0

    var foundCount = 0
    val candidates = mutableListOf<Pair<Int, String>>()

    listOf("audio", "media.audio_flinger").forEach { service ->
      runCatching {
        val process = Runtime.getRuntime().exec(arrayOf("dumpsys", service))
        BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
          val sessionRegex = Regex("sessionId[:= ]+(\\d+)", RegexOption.IGNORE_CASE)
          val pkgRegex = Regex("(?:package|pkg|opPackageName)[:= ]+([a-zA-Z0-9._]+)")
          var currentPkg = ""
          reader.lineSequence().take(1500).forEach { line ->
            pkgRegex.find(line)?.groupValues?.getOrNull(1)?.let { currentPkg = it }
            sessionRegex.find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { sid ->
              if (sid > 0) {
                val pkg = currentPkg.ifBlank { "media.session.$sid" }
                candidates += sid to pkg
              }
            }
          }
        }
        process.waitFor()
      }.onFailure { err ->
        Log.w(tag, "Safe dumpsys $service fallback: ${err.message}")
      }
    }

    candidates.distinctBy { it.first }.forEach { (sid, pkg) ->
      if (!discoveredPackages.containsKey(sid)) {
        foundCount++
        onSessionOpened(sid, pkg, source = "DUMP")
      }
    }
    return foundCount
  }

  fun applyConfig(config: DspConfig) {
    latestConfig = config
    attachedSessions.values.forEach { holder ->
      applyToHolder(holder, config)
    }
  }

  private fun attachSession(sessionId: Int, pkg: String, appName: String, source: String) {
    if (attachedSessions.containsKey(sessionId)) {
      attachedSessions[sessionId]?.let { applyToHolder(it, latestConfig) }
      return
    }

    var dp: DynamicsProcessing? = null
    var eq: Equalizer? = null
    var errorMsg: String? = null

    try {
      val cfg = DynamicsProcessing.Config.Builder(
        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
        2,
        true, 10, // preEq
        false, 0, // mbc
        false, 0, // postEq
        true,     // limiter
      ).build()
      dp = DynamicsProcessing(0, sessionId, cfg)
      applyDynamicsProcessing(dp, latestConfig)
      dp.enabled = latestConfig.masterEnabled
    } catch (t: Throwable) {
      dp?.runCatching { release() }
      dp = null
      try {
        eq = Equalizer(0, sessionId)
        applyLegacyEqualizer(eq, latestConfig)
        eq.enabled = latestConfig.masterEnabled
      } catch (t2: Throwable) {
        eq?.runCatching { release() }
        eq = null
        errorMsg = "Session $sessionId (${appName}) rejected audio effect: ${t2.javaClass.simpleName}"
        Log.w(tag, errorMsg)
      }
    }

    _lastError.value = errorMsg
    attachedSessions[sessionId] = AttachedSessionHolder(
      sessionId = sessionId,
      packageName = pkg,
      appName = appName,
      source = source,
      dynamicsProcessing = dp,
      legacyEqualizer = eq,
    )
  }

  private fun applyToHolder(holder: AttachedSessionHolder, config: DspConfig) {
    holder.dynamicsProcessing?.let { dp ->
      runCatching {
        applyDynamicsProcessing(dp, config)
        dp.enabled = config.masterEnabled
      }
    }
    holder.legacyEqualizer?.let { eq ->
      runCatching {
        applyLegacyEqualizer(eq, config)
        eq.enabled = config.masterEnabled
      }
    }
  }

  private fun applyDynamicsProcessing(dp: DynamicsProcessing, config: DspConfig) {
    val freqs = FrequencyTables.BANDS_10_FREQS
    val curve = DspFrequencyResponse.evaluateCurveDb(config, freqs, 48000.0, includePreampAndHeadroom = false)
    val preamp = (config.preampDb - DspFrequencyResponse.computeAutoHeadroomAttenuationDb(config)).coerceIn(-12f, 6f)
    dp.setInputGainAllChannelsTo(preamp)
    val preEq = dp.getPreEqByChannelIndex(0)
    for (i in freqs.indices) {
      val band = preEq.getBand(i)
      band.cutoffFrequency = freqs[i]
      band.gain = curve[i].coerceIn(-15f, 15f)
      band.isEnabled = true
      dp.setPreEqBandAllChannelsTo(i, band)
    }
    val lim = dp.getLimiterByChannelIndex(0)
    lim.isEnabled = config.limiterEnabled
    lim.threshold = config.limiterCeilingDb
    dp.setLimiterAllChannelsTo(lim)
  }

  private fun applyLegacyEqualizer(eq: Equalizer, config: DspConfig) {
    val numBands = eq.numberOfBands.toInt()
    val range = eq.bandLevelRange
    val minMb = range[0].toInt()
    val maxMb = range[1].toInt()
    for (i in 0 until numBands) {
      val centerHz = eq.getCenterFreq(i.toShort()) / 1000f
      val curve = DspFrequencyResponse.evaluateCurveDb(config, floatArrayOf(centerHz), 48000.0)
      val mb = (curve[0] * 100f).toInt().coerceIn(minMb, maxMb)
      eq.setBandLevel(i.toShort(), mb.toShort())
    }
  }

  private fun releaseSession(sessionId: Int) {
    attachedSessions.remove(sessionId)?.let { holder ->
      runCatching { holder.dynamicsProcessing?.release() }
      runCatching { holder.legacyEqualizer?.release() }
    }
  }

  fun releaseAll() {
    attachedSessions.keys.toList().forEach { releaseSession(it) }
    discoveredPackages.clear()
    publishSessions()
  }

  private fun publishSessions() {
    _activeSessions.value = attachedSessions.values.map {
      ExternalAudioSessionInfo(
        sessionId = it.sessionId,
        packageName = it.packageName,
        appName = it.appName,
        source = it.source,
        effectAttached = it.dynamicsProcessing != null || it.legacyEqualizer != null,
      )
    }
  }

  private fun resolveAppName(packageName: String): String {
    if (packageName == context.packageName) return "JEqu"
    return runCatching {
      val pm = context.packageManager
      val appInfo = pm.getApplicationInfo(packageName, 0)
      pm.getApplicationLabel(appInfo).toString()
    }.getOrElse { packageName.substringAfterLast('.') }
  }
}
