package com.example.minimalistnotebook.data.remote

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.util.concurrent.TimeUnit

object NetworkClient {

    private const val FREE_DICT_URL = "https://api.dictionaryapi.dev/api/v2/entries/en/"
    private const val YOUDAO_URL = "https://dict.youdao.com/jsonapi"

    private val gson = com.google.gson.Gson()

    // 普通 OkHttpClient（用于有道）
    private val defaultClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    // 带浏览器 UA 的 OkHttpClient（用于 Free Dictionary，绕过 Cloudflare）
    private val browserClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .addInterceptor(Interceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36")
                    .header("Accept", "application/json, text/plain, */*")
                    .header("Accept-Language", "en-US,en;q=0.9,zh-CN;q=0.8,zh;q=0.7")
                    .build()
                chain.proceed(request)
            })
            .build()
    }

    /**
     * 手动请求 Free Dictionary API，返回原始 JSON 字符串
     * 完全绕过 Retrofit，避免 R8 混淆破坏类型信息
     */
    suspend fun requestFreeDictionary(word: String): String? {
        return try {
            val request = okhttp3.Request.Builder()
                .url("$FREE_DICT_URL$word")
                .get()
                .build()
            val response: Response = browserClient.newCall(request).execute()
            if (response.isSuccessful) {
                response.body()?.string()
            } else {
                android.util.Log.w("NetworkClient", "FreeDict HTTP ${response.code()} for '$word'")
                null
            }
        } catch (e: Exception) {
            android.util.Log.w("NetworkClient", "FreeDict request error: ${e::class.simpleName}: ${e.message}")
            null
        }
    }

    /**
     * 手动请求有道 API，返回原始 JSON 字符串
     */
    suspend fun requestYoudao(word: String): String? {
        return try {
            val request = okhttp3.Request.Builder()
                .url("$YOUDAO_URL?q=$word")
                .get()
                .build()
            val response: Response = defaultClient.newCall(request).execute()
            if (response.isSuccessful) {
                response.body()?.string()
            } else {
                android.util.Log.w("NetworkClient", "Youdao HTTP ${response.code()} for '$word'")
                null
            }
        } catch (e: Exception) {
            android.util.Log.w("NetworkClient", "Youdao request error: ${e::class.simpleName}: ${e.message}")
            null
        }
    }

    /**
     * 将 JSON 字符串解析为 FreeDictEntry 列表（使用 TypeToken 保证泛型安全）
     */
    fun parseFreeDictJson(json: String?): List<FreeDictEntry>? {
        if (json.isNullOrBlank()) return null
        return try {
            val type = object : com.google.gson.reflect.TypeToken<List<FreeDictEntry>>() {}.type
            gson.fromJson<List<FreeDictEntry>>(json, type)
        } catch (e: Exception) {
            android.util.Log.w("NetworkClient", "FreeDict parse error: ${e.message}")
            null
        }
    }

    /**
     * 将 JSON 字符串解析为 Gson JsonObject
     */
    fun parseYoudaoJson(json: String?): com.google.gson.JsonObject? {
        if (json.isNullOrBlank()) return null
        return try {
            gson.fromJson(json, com.google.gson.JsonObject::class.java)
        } catch (e: Exception) {
            android.util.Log.w("NetworkClient", "Youdao parse error: ${e.message}")
            null
        }
    }
}