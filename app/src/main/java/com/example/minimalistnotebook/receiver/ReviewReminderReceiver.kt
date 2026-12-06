package com.example.minimalistnotebook.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.minimalistnotebook.data.ReminderPreferences
import com.example.minimalistnotebook.data.local.AppDatabase
import com.example.minimalistnotebook.service.NotificationHelper
import com.example.minimalistnotebook.service.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ReviewReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val hour = intent.getIntExtra(ReminderScheduler.EXTRA_HOUR, -1)
        val minute = intent.getIntExtra(ReminderScheduler.EXTRA_MINUTE, -1)

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val prefs = ReminderPreferences(appContext)
                val settings = prefs.settings.first()
                if (!settings.enabled) return@launch

                // 先把明天的准点闹钟预约好，防止今天触发后明天不再提醒
                if (hour in 0..23 && minute in 0..59) {
                    ReminderScheduler.schedule(appContext, hour, minute, forceNextDay = true)
                }

                val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
                if (settings.lastNotifyDate == today) return@launch

                val now = System.currentTimeMillis()
                val dao = AppDatabase.getDatabase(appContext).wordDao()
                val dueCount = dao.getAllWordsSync().count { it.nextReviewTime <= now }

                // 只有真正有待复习单词并弹出了通知，才标记今天已提醒
                if (dueCount > 0) {
                    NotificationHelper.showReviewNotification(appContext, dueCount)
                    prefs.setLastNotifyDate(today)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}