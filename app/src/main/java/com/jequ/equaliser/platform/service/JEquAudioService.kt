package com.jequ.equaliser.platform.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jequ.equaliser.JEquApplication
import com.jequ.equaliser.MainActivity
import com.jequ.equaliser.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class JEquAudioService : Service() {

  companion object {
    const val CHANNEL_ID = "jequ_dsp_service"
    const val NOTIFICATION_ID = 1001
    const val ACTION_TOGGLE_EQ = "com.jequ.equaliser.ACTION_TOGGLE_EQ"
    const val ACTION_RESCAN_SESSIONS = "com.jequ.equaliser.ACTION_RESCAN_SESSIONS"

    fun start(context: Context) {
      val intent = Intent(context, JEquAudioService::class.java)
      runCatching {
        ContextCompat.startForegroundService(context, intent)
      }
    }
  }

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val audioEffectSessionReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
      if (intent == null) return
      val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
      val pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME).orEmpty()
      val container = (application as? JEquApplication)?.container ?: return
      when (intent.action) {
        AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
          container.externalSessionController.onSessionOpened(sessionId, pkg, source = "Broadcast")
        }
        AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
          container.externalSessionController.onSessionClosed(sessionId)
        }
      }
    }
  }

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()

    val filter = IntentFilter().apply {
      addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
      addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
    }
    ContextCompat.registerReceiver(
      this,
      audioEffectSessionReceiver,
      filter,
      ContextCompat.RECEIVER_EXPORTED,
    )

    val notification = buildNotification(isEqEnabled = true, statusDetail = "Initializing System EQ...")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }

    val container = (application as? JEquApplication)?.container
    if (container != null) {
      // Immediately scan via DUMP (if granted) and ensure auto-fallback Session 0 attaches right away
      serviceScope.launch(Dispatchers.IO) {
        container.externalSessionController.scanViaDumpIfPermitted()
        container.externalSessionController.ensureActiveRouting()
      }

      serviceScope.launch {
        combine(
          container.activeDspConfig,
          container.externalSessionController.activeSessions,
        ) { cfg, sessions -> cfg to sessions }.collectLatest { (cfg, sessions) ->
          val activeSummary = sessions.firstOrNull { it.effectAttached }?.let {
            "${it.appName} (${it.dspTier})"
          } ?: "Internal DSP Ready"
          updateNotification(cfg.masterEnabled, activeSummary)
          container.externalSessionController.applyConfig(cfg)
        }
      }
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val container = (application as? JEquApplication)?.container
    when (intent?.action) {
      ACTION_TOGGLE_EQ -> {
        container?.toggleMasterEnabled()
      }
      ACTION_RESCAN_SESSIONS -> {
        serviceScope.launch(Dispatchers.IO) {
          container?.externalSessionController?.scanViaDumpIfPermitted()
          container?.externalSessionController?.ensureActiveRouting()
        }
      }
    }
    return START_STICKY
  }

  override fun onDestroy() {
    runCatching { unregisterReceiver(audioEffectSessionReceiver) }
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun createNotificationChannel() {
    val manager = getSystemService(NotificationManager::class.java)
    val channel = NotificationChannel(
      CHANNEL_ID,
      getString(R.string.fgs_notification_channel_name),
      NotificationManager.IMPORTANCE_LOW,
    ).apply {
      description = getString(R.string.fgs_notification_channel_desc)
      setShowBadge(false)
    }
    manager.createNotificationChannel(channel)
  }

  private fun updateNotification(isEqEnabled: Boolean, statusDetail: String) {
    val manager = getSystemService(NotificationManager::class.java)
    manager.notify(NOTIFICATION_ID, buildNotification(isEqEnabled, statusDetail))
  }

  private fun buildNotification(isEqEnabled: Boolean, statusDetail: String): Notification {
    val openAppIntent = PendingIntent.getActivity(
      this,
      0,
      Intent(this, MainActivity::class.java),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val toggleIntent = PendingIntent.getService(
      this,
      1,
      Intent(this, JEquAudioService::class.java).apply { action = ACTION_TOGGLE_EQ },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val stateLabel = if (isEqEnabled) "ON" else "OFF"
    val actionTitle = if (isEqEnabled) "Turn OFF" else "Turn ON"

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_tile_eq)
      .setContentTitle("JEqu Equalizer [$stateLabel]")
      .setContentText(statusDetail)
      .setOngoing(true)
      .setSilent(true)
      .setContentIntent(openAppIntent)
      .addAction(R.drawable.ic_tile_eq, actionTitle, toggleIntent)
      .build()
  }
}
