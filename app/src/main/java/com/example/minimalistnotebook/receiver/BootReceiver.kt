package com.example.minimalistnotebook.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.minimalistnotebook.data.ReminderPreferences
import com.example.minimalistnotebook.service.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val validActions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )
        if (intent.action !in validActions) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            try {
                val prefs = ReminderPreferences(appContext)
                val settings = prefs.settings.first()
                if (settings.enabled) {
                    ReminderScheduler.schedule(appContext, settings.hour, settings.minute)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}