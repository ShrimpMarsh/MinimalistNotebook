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

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            scope.launch {
                val prefs = ReminderPreferences(context)
                val settings = prefs.settings.first()
                if (settings.enabled) {
                    ReminderScheduler.schedule(context, settings.hour, settings.minute)
                }
            }
        }
    }
}