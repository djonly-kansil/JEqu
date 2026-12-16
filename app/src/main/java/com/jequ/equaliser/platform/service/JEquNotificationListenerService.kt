package com.jequ.equaliser.platform.service

import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Triggers audio session re-scan when active media player notifications appear or update.
 */
class JEquNotificationListenerService : NotificationListenerService() {
  override fun onNotificationPosted(sbn: StatusBarNotification?) {
    if (sbn == null) return
    val isMedia = sbn.notification.category == android.app.Notification.CATEGORY_TRANSPORT ||
      sbn.notification.extras.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION)
    if (isMedia) {
      val intent = Intent(this, JEquAudioService::class.java).apply {
        action = JEquAudioService.ACTION_RESCAN_SESSIONS
      }
      runCatching { startService(intent) }
    }
  }
}
