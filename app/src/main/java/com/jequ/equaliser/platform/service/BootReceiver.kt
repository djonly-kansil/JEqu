package com.jequ.equaliser.platform.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jequ.equaliser.JEquApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
      intent.action == Intent.ACTION_LOCKED_BOOT_COMPLETED
    ) {
      val app = context.applicationContext as? JEquApplication ?: return
      val pending = goAsync()
      CoroutineScope(Dispatchers.IO).launch {
        try {
          val settings = app.container.repository.settingsFlow.first()
          if (settings.enableOnStartup) {
            JEquAudioService.start(context)
          }
        } finally {
          pending.finish()
        }
      }
    }
  }
}
