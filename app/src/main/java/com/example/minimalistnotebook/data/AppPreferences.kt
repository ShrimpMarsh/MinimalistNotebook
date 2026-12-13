package com.example.minimalistnotebook.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first

private val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(name = "app_prefs")

/** 应用级别的用户偏好设置（非提醒相关） */
class AppPreferences(private val context: Context) {

    companion object {
        private val KEY_DAILY_NEW_WORDS = intPreferencesKey("daily_new_words")
        const val DEFAULT_DAILY_NEW_WORDS = 20
    }

    data class AppSettings(
        val dailyNewWords: Int = DEFAULT_DAILY_NEW_WORDS
    )

    val settings: Flow<AppSettings> = context.appDataStore.data.map { prefs ->
        AppSettings(
            dailyNewWords = prefs[KEY_DAILY_NEW_WORDS] ?: DEFAULT_DAILY_NEW_WORDS
        )
    }

    suspend fun setDailyNewWords(count: Int) {
        context.appDataStore.edit { it[KEY_DAILY_NEW_WORDS] = count.coerceIn(1, 100) }
    }

    /** 同步读取当前值，用于导入时没有 Flow 的情况 */
    suspend fun getDailyNewWordsSync(): Int {
        return context.appDataStore.data.first()[KEY_DAILY_NEW_WORDS] ?: DEFAULT_DAILY_NEW_WORDS
    }
}