package com.example.minimalistnotebook.service

import android.content.Context

/**
 * 提醒调度器 — 基于 WorkManager 实现。
 *
 * 替代旧的 AlarmManager + BroadcastReceiver 方案。
 * WorkManager 在国产 ROM 上存活率更高，无需常驻后台。
 */
object ReminderScheduler {

    fun schedule(context: Context, hour: Int, minute: Int) {
        ReviewReminderWorker.schedule(context, hour, minute)
    }

    fun cancel(context: Context) {
        ReviewReminderWorker.cancel(context)
    }

    /** 恢复/重启时重新调度 */
    fun rescheduleIfEnabled(context: Context, hour: Int, minute: Int, enabled: Boolean) {
        if (enabled) schedule(context, hour, minute)
    }
}