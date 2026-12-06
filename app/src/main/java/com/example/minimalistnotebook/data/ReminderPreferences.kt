package com.example.minimalistnotebook.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "reminder_prefs")

class ReminderPreferences(private val context: Context) {

    companion object {
        private val KEY_ENABLED = booleanPreferencesKey("reminder_enabled")
        private val KEY_HOUR = intPreferencesKey("reminder_hour")
        private val KEY_MINUTE = intPreferencesKey("reminder_minute")
        private val KEY_LAST_NOTIFY_DATE = stringPreferencesKey("last_notify_date") // yyyy-MM-dd
        private val KEY_LAST_BACKUP_DATE = stringPreferencesKey("last_backup_date") // yyyy-MM-dd
        private val KEY_LAST_BACKUP_DISMISS_DATE = stringPreferencesKey("last_backup_dismiss_date") // yyyy-MM-dd
        private val KEY_FIRST_LAUNCH_TIME = longPreferencesKey("first_launch_time") // System.currentTimeMillis()
        private val KEY_BACKUP_REMINDER_ENABLED = booleanPreferencesKey("backup_reminder_enabled")

        const val DEFAULT_HOUR = 20
        const val DEFAULT_MINUTE = 0
    }

    data class ReminderSettings(
        val enabled: Boolean = false,
        val hour: Int = DEFAULT_HOUR,
        val minute: Int = DEFAULT_MINUTE,
        val lastNotifyDate: String = "",
        val lastBackupDate: String = "",
        val lastBackupDismissDate: String = "",
        val firstLaunchTime: Long = 0L,
        val backupReminderEnabled: Boolean = true
    )

    val settings: Flow<ReminderSettings> = context.dataStore.data.map { prefs ->
        ReminderSettings(
            enabled = prefs[KEY_ENABLED] ?: false,
            hour = prefs[KEY_HOUR] ?: DEFAULT_HOUR,
            minute = prefs[KEY_MINUTE] ?: DEFAULT_MINUTE,
            lastNotifyDate = prefs[KEY_LAST_NOTIFY_DATE] ?: "",
            lastBackupDate = prefs[KEY_LAST_BACKUP_DATE] ?: "",
            lastBackupDismissDate = prefs[KEY_LAST_BACKUP_DISMISS_DATE] ?: "",
            firstLaunchTime = prefs[KEY_FIRST_LAUNCH_TIME] ?: 0L,
            backupReminderEnabled = prefs[KEY_BACKUP_REMINDER_ENABLED] ?: true
        )
    }

    suspend fun setEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_ENABLED] = enabled }
    }

    suspend fun setTime(hour: Int, minute: Int) {
        context.dataStore.edit {
            it[KEY_HOUR] = hour
            it[KEY_MINUTE] = minute
        }
    }

    suspend fun setLastNotifyDate(date: String) {
        context.dataStore.edit { it[KEY_LAST_NOTIFY_DATE] = date }
    }

    suspend fun setLastBackupDate(date: String) {
        context.dataStore.edit { it[KEY_LAST_BACKUP_DATE] = date }
    }

    suspend fun setLastBackupDismissDate(date: String) {
        context.dataStore.edit { it[KEY_LAST_BACKUP_DISMISS_DATE] = date }
    }

    suspend fun setFirstLaunchTime(time: Long) {
        context.dataStore.edit { it[KEY_FIRST_LAUNCH_TIME] = time }
    }

    suspend fun setBackupReminderEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_BACKUP_REMINDER_ENABLED] = enabled }
    }
}