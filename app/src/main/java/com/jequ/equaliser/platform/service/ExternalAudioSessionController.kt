package com.jequ.equaliser.platform.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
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
  val source: String, // "Broadcast", "DUMP", "ControlPanel", "Auto Session 0", "Forced Session 0"
  val dspTier: String, // "31-Band DP + MBC", "10-Band DP", "Legacy EQ", "Unavailable"
  val effectAttached: Boolean,
  val hasControl: Boolean,
)

/**
 * System-Wide AudioEffect Controller:
 * 1) OPEN/CLOSE_AUDIO_EFFECT_CONTROL_SESSION broadcasts
 * 2) Optional DUMP (dumpsys audio / media.audio_flinger) session scan
 * 3) Auto-Fallback to Global Output (Session 0) when no per-app session is active
 *    (strictly mutually exclusive with per-app sessions)
 * 4) Cascading DSP tiers with high priority:
 *    - Tier 1: 31-Band DynamicsProcessing + 3-Band MBC Compressor + Limiter
 *    - Tier 2: 10-Band DynamicsProcessing + Limiter
 *    - Tier 3: Legacy Equalizer + BassBoost + LoudnessEnhancer
 */
class ExternalAudioSessionController(private val context: Context) {

  private val tag = "JEquSessionCtrl"

  private val lock = Any()
  private val attachedSessions = mutableMapOf<Int, AttachedSessionHolder>()
  private val discoveredPackages = mutableMapOf<Int, Pair<String, String>>() // sessionId -> (pkg, source)

  @Volatile private var latestConfig: DspConfig = DspConfig()
  @Volatile private var autoFallbackSession0: Boolean = true
  @Volatile private var forceGlobalSession0: Boolean = false

  private val _activeSessions = MutableStateFlow<List<ExternalAudioSessionInfo>>(emptyList())
  val activeSessions: StateFlow<List<ExternalAudioSessionInfo>> = _activeSessions.asStateFlow()

  private val _preferredVisualizerSessionId = MutableStateFlow(0)
  val preferredVisualizerSessionId: StateFlow<Int> = _preferredVisualizerSessionId.asStateFlow()

  private val _lastError = MutableStateFlow<String?>(null)
  val lastError: StateFlow<String?> = _lastError.asStateFlow()

  private data class AttachedSessionHolder(
    val sessionId: Int,
    val packageName: String,
    val appName: String,
    val source: String,
    val dspTier: String,
    val has31BandDp: Boolean,
    val hasMbc: Boolean,
    val dynamicsProcessing: DynamicsProcessing?,
    val legacyEqualizer: Equalizer?,
    val bassBoost: BassBoost?,
    val loudnessEnhancer: LoudnessEnhancer?,
    var hasControl: Boolean,
  )

  fun configureRouting(autoFallback: Boolean, forceGlobal: Boolean) {
    synchronized(lock) {
      autoFallbackSession0 = autoFallback
      forceGlobalSession0 = forceGlobal
      reconcileRoutingLocked()
    }
    publishSessions()
  }

  fun setGlobalFallbackEnabled(enabled: Boolean) {
    synchronized(lock) {
      forceGlobalSession0 = enabled
      reconcileRoutingLocked()
    }
    publishSessions()
  }

  fun ensureActiveRouting() {
    synchronized(lock) {
      reconcileRoutingLocked()
    }
    publishSessions()
  }

  fun reconnectAll() {
    synchronized(lock) {
      val prevPackages = discoveredPackages.toMap()
      attachedSessions.keys.toList().forEach { releaseSessionLocked(it) }
      discoveredPackages.clear()
      discoveredPackages.putAll(prevPackages)
      reconcileRoutingLocked()
    }
    publishSessions()
  }

  fun onSessionOpened(sessionId: Int, packageName: String, source: String = "Broadcast") {
    if (sessionId <= 0) return
    val pkg = packageName.ifBlank { "unknown.player" }
    synchronized(lock) {
      discoveredPackages[sessionId] = pkg to source
      reconcileRoutingLocked()
    }
    publishSessions()
  }

  fun onSessionClosed(sessionId: Int) {
    synchronized(lock) {
      discoveredPackages.remove(sessionId)
      releaseSessionLocked(sessionId)
      reconcileRoutingLocked()
    }
    publishSessions()
  }

  /**
   * Ensures mutual exclusivity between Global Session 0 and Per-App sessions:
   * - If forceGlobalSession0 is ON -> attach Session 0 only, release per-app sessions.
   * - Else if per-app sessions exist -> release Session 0 and attach per-app sessions.
   * - Else if autoFallbackSession0 is ON -> attach Session 0 automatically.
   * - Else -> no external session attached.
   */
  private fun reconcileRoutingLocked() {
    val hasPerApp = discoveredPackages.keys.any { it > 0 }
    val shouldUseGlobal = forceGlobalSession0 || (!hasPerApp && autoFallbackSession0)

    if (shouldUseGlobal) {
      attachedSessions.keys.filter { it != 0 }.toList().forEach { releaseSessionLocked(it) }
      val sourceLabel = if (forceGlobalSession0) "Forced Session 0" else "Auto Session 0"
      val existing0 = attachedSessions[0]
      if (existing0 == null) {
        attachSessionLocked(0, context.packageName, "System Audio (Global Mix)", sourceLabel)
      } else if (existing0.source != sourceLabel) {
        attachedSessions[0] = existing0.copy(source = sourceLabel)
        applyToHolder(attachedSessions[0]!!, latestConfig)
      }
    } else {
      releaseSessionLocked(0)
      discoveredPackages.forEach { (sid, info) ->
        if (sid > 0 && !attachedSessions.containsKey(sid)) {
          attachSessionLocked(sid, info.first, resolveAppName(info.first), info.second)
        }
      }
    }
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
          reader.lineSequence().take(1800).forEach { line ->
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

    synchronized(lock) {
      candidates.distinctBy { it.first }.forEach { (sid, pkg) ->
        if (!discoveredPackages.containsKey(sid)) {
          foundCount++
          discoveredPackages[sid] = pkg to "DUMP"
        }
      }
      reconcileRoutingLocked()
    }
    publishSessions()
    return foundCount
  }

  fun applyConfig(config: DspConfig) {
    latestConfig = config
    synchronized(lock) {
      attachedSessions.values.forEach { holder ->
        applyToHolder(holder, config)
      }
    }
  }

  private fun attachSessionLocked(sessionId: Int, pkg: String, appName: String, source: String) {
    if (attachedSessions.containsKey(sessionId)) {
      attachedSessions[sessionId]?.let { applyToHolder(it, latestConfig) }
      return
    }

    var dp: DynamicsProcessing? = null
    var eq: Equalizer? = null
    var bb: BassBoost? = null
    var le: LoudnessEnhancer? = null
    var has31 = false
    var hasMbc = false
    var tier = "Unavailable"
    var control = false
    var errorMsg: String? = null

    val priorities = listOf(100_000, 100, 0)

    // Tier 1: Full 31-Band DynamicsProcessing + 3-Band MBC + Limiter
    for (prio in priorities) {
      if (dp != null) break
      dp = tryCreateDynamicsProcessing(
        priority = prio,
        sessionId = sessionId,
        bandCount = 31,
        useMbc = true,
      )
      if (dp != null) {
        has31 = true
        hasMbc = true
        tier = "31-Band DP + MBC"
      }
    }

    // Tier 2: 10-Band DynamicsProcessing + Limiter fallback
    if (dp == null) {
      for (prio in priorities) {
        if (dp != null) break
        dp = tryCreateDynamicsProcessing(
          priority = prio,
          sessionId = sessionId,
          bandCount = 10,
          useMbc = false,
        )
        if (dp != null) {
          has31 = false
          hasMbc = false
          tier = "10-Band DP"
        }
      }
    }

    if (dp != null) {
      runCatching {
        dp.setControlStatusListener { _, controlGranted ->
          synchronized(lock) {
            attachedSessions[sessionId]?.let { holder ->
              holder.hasControl = controlGranted
              if (controlGranted) {
                applyToHolder(holder, latestConfig)
              }
            }
          }
          publishSessions()
        }
      }
      control = runCatching { dp.hasControl() }.getOrDefault(true)
      val activeHolder = AttachedSessionHolder(
        sessionId = sessionId,
        packageName = pkg,
        appName = appName,
        source = source,
        dspTier = tier,
        has31BandDp = has31,
        hasMbc = hasMbc,
        dynamicsProcessing = dp,
        legacyEqualizer = null,
        bassBoost = null,
        loudnessEnhancer = null,
        hasControl = control,
      )
      applyToHolder(activeHolder, latestConfig)
      attachedSessions[sessionId] = activeHolder
      _lastError.value = null
      return
    }

    // Tier 3: Legacy Equalizer + BassBoost + LoudnessEnhancer
    for (prio in priorities) {
      if (eq != null) break
      eq = runCatching { Equalizer(prio, sessionId) }.getOrNull()
    }
    if (eq != null) {
      tier = "Legacy EQ"
      control = runCatching { eq.hasControl() }.getOrDefault(true)
      runCatching {
        eq.setControlStatusListener { _, controlGranted ->
          synchronized(lock) {
            attachedSessions[sessionId]?.let { holder ->
              holder.hasControl = controlGranted
              if (controlGranted) applyToHolder(holder, latestConfig)
            }
          }
          publishSessions()
        }
      }
      bb = runCatching { BassBoost(100, sessionId) }.getOrNull()
      le = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
    } else {
      errorMsg = "Session $sessionId ($appName) could not attach DynamicsProcessing or Equalizer on this device"
      Log.w(tag, errorMsg)
    }

    _lastError.value = errorMsg
    val holder = AttachedSessionHolder(
      sessionId = sessionId,
      packageName = pkg,
      appName = appName,
      source = source,
      dspTier = tier,
      has31BandDp = false,
      hasMbc = false,
      dynamicsProcessing = null,
      legacyEqualizer = eq,
      bassBoost = bb,
      loudnessEnhancer = le,
      hasControl = control,
    )
    applyToHolder(holder, latestConfig)
    attachedSessions[sessionId] = holder
  }

  private fun tryCreateDynamicsProcessing(
    priority: Int,
    sessionId: Int,
    bandCount: Int,
    useMbc: Boolean,
  ): DynamicsProcessing? {
    for (channels in listOf(2, 1)) {
      val attempt = runCatching {
        val cfg = DynamicsProcessing.Config.Builder(
          DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
          channels,
          true, bandCount,
          useMbc, if (useMbc) 3 else 0,
          false, 0,
          true,
        ).build()
        DynamicsProcessing(priority, sessionId, cfg)
      }.getOrNull()
      if (attempt != null) return attempt
    }
    return null
  }

  private fun applyToHolder(holder: AttachedSessionHolder, config: DspConfig) {
    holder.dynamicsProcessing?.let { dp ->
      runCatching {
        applyDynamicsProcessing(dp, config, holder.has31BandDp, holder.hasMbc)
        dp.enabled = config.masterEnabled
      }.onFailure { err ->
        Log.w(tag, "Failed updating DynamicsProcessing on #${holder.sessionId}: ${err.message}")
      }
    }

    holder.legacyEqualizer?.let { eq ->
      runCatching {
        applyLegacyEqualizer(eq, config)
        eq.enabled = config.masterEnabled
      }
    }

    holder.bassBoost?.let { bb ->
      runCatching {
        val strength = if (config.masterEnabled && config.bassBoostEnabled) {
          ((config.bassBoostDb / 12f) * 1000f).toInt().coerceIn(0, 1000)
        } else 0
        if (bb.strengthSupported) bb.setStrength(strength.toShort())
        bb.enabled = config.masterEnabled && config.bassBoostEnabled
      }
    }

    holder.loudnessEnhancer?.let { le ->
      runCatching {
        val gainMb = if (config.masterEnabled && config.loudnessEnabled) {
          (config.loudnessLevel * 600f).toInt().coerceIn(0, 1000)
        } else 0
        le.setTargetGain(gainMb)
        le.enabled = config.masterEnabled && config.loudnessEnabled
      }
    }
  }

  private fun applyDynamicsProcessing(
    dp: DynamicsProcessing,
    config: DspConfig,
    use31Band: Boolean,
    useMbc: Boolean,
  ) {
    val freqs = if (use31Band) FrequencyTables.BANDS_31_FREQS else FrequencyTables.BANDS_10_FREQS
    val curve = DspFrequencyResponse.evaluateCurveDb(config, freqs, 48000.0, includePreampAndHeadroom = false)

    val autoHeadroom = DspFrequencyResponse.computeAutoHeadroomAttenuationDb(config)
    val volumeAttenuationDb = if (config.masterVolumePercent <= 0) {
      -60f
    } else {
      (20.0 * ln((config.masterVolumePercent.coerceIn(1, 100) / 100.0)) / ln(10.0)).toFloat()
    }
    val totalInputGain = (config.preampDb - autoHeadroom + volumeAttenuationDb).coerceIn(-60f, 6f)
    dp.setInputGainAllChannelsTo(totalInputGain)

    val preEq = dp.getPreEqByChannelIndex(0)
    preEq.isEnabled = true
    for (i in freqs.indices) {
      val band = preEq.getBand(i)
      band.cutoffFrequency = freqs[i]
      band.gain = curve[i].coerceIn(-15f, 15f)
      band.isEnabled = true
      dp.setPreEqBandAllChannelsTo(i, band)
    }

    if (useMbc) {
      val mbc = dp.getMbcByChannelIndex(0)
      mbc.isEnabled = config.compressorEnabled
      val cutoffs = floatArrayOf(250f, 3500f, 20000f)
      for (b in 0 until minOf(3, mbc.bandCount)) {
        val band = mbc.getBand(b)
        band.isEnabled = config.compressorEnabled
        band.cutoffFrequency = cutoffs[b]
        band.threshold = config.compressorThresholdDb
        band.ratio = config.compressorRatio.coerceIn(1f, 20f)
        band.attackTime = config.compressorAttackMs
        band.releaseTime = config.compressorReleaseMs
        band.postGain = config.compressorMakeupDb
        dp.setMbcBandAllChannelsTo(b, band)
      }
    }

    val lim = dp.getLimiterByChannelIndex(0)
    lim.isEnabled = config.limiterEnabled
    lim.threshold = config.limiterCeilingDb.coerceIn(-12f, 0f)
    lim.attackTime = 1f
    lim.releaseTime = 60f
    lim.ratio = 10f
    lim.postGain = 0f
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

  private fun releaseSessionLocked(sessionId: Int) {
    attachedSessions.remove(sessionId)?.let { holder ->
      runCatching { holder.dynamicsProcessing?.release() }
      runCatching { holder.legacyEqualizer?.release() }
      runCatching { holder.bassBoost?.release() }
      runCatching { holder.loudnessEnhancer?.release() }
    }
  }

  fun releaseAll() {
    synchronized(lock) {
      attachedSessions.keys.toList().forEach { releaseSessionLocked(it) }
      discoveredPackages.clear()
    }
    publishSessions()
  }

  private fun publishSessions() {
    val list = synchronized(lock) {
      attachedSessions.values.map {
        ExternalAudioSessionInfo(
          sessionId = it.sessionId,
          packageName = it.packageName,
          appName = it.appName,
          source = it.source,
          dspTier = it.dspTier,
          effectAttached = it.dynamicsProcessing != null || it.legacyEqualizer != null,
          hasControl = it.hasControl,
        )
      }
    }
    _activeSessions.value = list
    _preferredVisualizerSessionId.value =
      list.firstOrNull { it.sessionId > 0 && it.effectAttached }?.sessionId
        ?: list.firstOrNull { it.effectAttached }?.sessionId
        ?: 0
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
