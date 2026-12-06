package com.example.minimalistnotebook.utils

import android.content.Context
import android.util.Log

/**
 * TTS 引擎 — 重定向到 AudioPlayer（网络 MP3 + 本地缓存）
 *
 * 保留 TtsEngine 接口签名以兼容已有调用点。
 * 实际使用 AudioPlayer 通过网络 API 获取单词发音并缓存到本地。
 */
object TtsEngine {

    private const val TAG = "TtsEngine"

    fun init(context: Context) {
        Log.w(TAG, "init: delegating to AudioPlayer with cache")
        AudioPlayer.init(context)
    }

    fun speak(text: String) {
        AudioPlayer.speak(text)
    }

    fun shutdown() {
        AudioPlayer.shutdown()
    }
}