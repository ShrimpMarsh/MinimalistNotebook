package com.example.minimalistnotebook.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.minimalistnotebook.MainActivity
import com.example.minimalistnotebook.R
import com.example.minimalistnotebook.data.ReminderPreferences
import com.example.minimalistnotebook.data.local.AppDatabase
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * WorkManager Worker — 每日复习提醒。
 *
 * 替代旧的 AlarmManager + BroadcastReceiver 方案。
 * WorkManager 能更好地兼容国产 ROM：
 * - 无需常驻后台
 * - 利用 JobScheduler / GCM fallback 保证任务最终执行
 * - 即使 App 被杀死，系统也会在时机合适时重试
 */
class ReviewReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    override suspend fun doWork(): Result {
        val prefs = ReminderPreferences(applicationContext)
        val settings = prefs.settings.first()

        // 提醒已关闭 → 不再继续调度（scheduler 已经取消了）
        if (!settings.enabled) return Result.success()

        val today = dateFormat.format(Date())
        // 今天已经通知过 → 跳过
        if (settings.lastNotifyDate == today) return Result.success()

        val now = System.currentTimeMillis()
        val dao = AppDatabase.getDatabase(applicationContext).wordDao()
        val allWords = dao.getAllWordsSync()
        val dueCount = allWords.count { it.nextReviewTime <= now }

        if (dueCount > 0) {
            showNotification(dueCount)
        }

        prefs.setLastNotifyDate(today)
        return Result.success()
    }

    private fun showNotification(count: Int) {
        val channelId = "review_reminder_channel"
        val notificationManager =
            applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Review Reminder", NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Daily fixed-time reminder for due review words"
                setShowBadge(true)
            }
            notificationManager.createNotificationChannel(channel)
        }

        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("navigate_to", "review")
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setContentTitle("Today's Review")
            .setContentText("$count word(s) waiting for review today")
            .setSmallIcon(R.drawable.ic_capsule_busy)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        notificationManager.notify(1002, notification)
    }

    companion object {
        private const val WORK_NAME = "review_reminder_daily"

        /**
         * 调度每日定时提醒。
         *
         * WorkManager 的 PeriodicWork 最小间隔是 15 分钟。
         * 我们用 flexInterval 来实现定时触发：每天在目标小时前后 30 分钟内执行。
         */
        fun schedule(context: Context, hour: Int, minute: Int) {
            val calendar = java.util.Calendar.getInstance().apply {
                set(java.util.Calendar.HOUR_OF_DAY, hour)
                set(java.util.Calendar.MINUTE, minute)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }

            // 距离下一次目标时间的延迟（毫秒）
            val now = System.currentTimeMillis()
            var delayMs = calendar.timeInMillis - now
            if (delayMs <= 0) {
                // 今天已过，算到明天
                delayMs += TimeUnit.DAYS.toMillis(1)
            }

            val request = PeriodicWorkRequestBuilder<ReviewReminderWorker>(
                1, TimeUnit.DAYS  // 周期 1 天
            ).apply {
                // 设置初始延迟，使第一次执行在目标时刻附近
                setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            }.build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,  // 新的替换旧的
                request
            )
        }

        /** 取消每日提醒 */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}