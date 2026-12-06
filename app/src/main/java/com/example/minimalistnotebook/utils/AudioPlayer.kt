package com.example.minimalistnotebook.utils

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlinx.coroutines.*

/**
 * 网络音频播放器 v2 — 缓存版
 *
 * 策略：
 * 1. 首次播放：异步下载 → 缓存到本地 → 从本地播放
 * 2. 再次播放：直接从本地文件播放（零网络延迟）
 * 3. 一个单词多个播放请求：只发一次下载，后续等待同一个缓存就绪
 *
 * 默认使用有道词典英音 API
 */
object AudioPlayer {

    private const val TAG = "AudioPlayer"
    private const val YOUDAO_URL = "https://dict.youdao.com/dictvoice?audio=%s&type=0"

    // 音频缓存目录名
    private const val CACHE_DIR = "audio_cache"

    private var appContext: Context? = null
    private var currentPlayer: MediaPlayer? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null

    // 正在下载中的任务表：word -> Job，避免同一单词重复下载
    private val pendingDownloads = mutableMapOf<String, Job>()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // ====================== 初始化 ======================

    fun init(context: Context) {
        appContext = context.applicationContext
        audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        Log.w(TAG, "init: cache dir = ${getCacheDir()}")
    }

    // ====================== 主播放接口 ======================

    /**
     * 播放单词发音
     *
     * @param word 要播放的单词
     * @param onComplete 播放完成回调（可选，在主线程回调）
     */
    fun speak(word: String, onComplete: (() -> Unit)? = null) {
        if (word.isBlank()) return
        val normalWord = word.trim().lowercase()

        // 检查本地缓存
        val cachedFile = getCachedFile(normalWord)
        if (cachedFile?.exists() == true) {
            Log.w(TAG, "speak: playing from cache for '$normalWord'")
            playFromFile(cachedFile, onComplete)
            return
        }

        // 需要先下载
        Log.w(TAG, "speak: downloading for '$normalWord'")
        downloadAndPlay(normalWord, onComplete)
    }

    fun shutdown() {
        scope.coroutineContext.cancel()
        stop()
    }

    // ====================== 停止 ======================

    fun stop() {
        currentPlayer?.let {
            try {
                if (it.isPlaying) it.stop()
                it.release()
            } catch (e: Exception) {
                Log.w(TAG, "stop: ${e.message}")
            }
            currentPlayer = null
        }
        abandonAudioFocus()
    }

    // ====================== 缓存管理 ======================

    /**
     * 清除所有下载的音频缓存（释放磁盘空间）
     */
    fun clearCache() {
        getCacheDir()?.let { dir ->
            dir.listFiles()?.forEach { it.delete() }
            Log.w(TAG, "clearCache: cache cleared")
        }
    }

    /**
     * 获取缓存大小（字节）
     */
    fun getCacheSize(): Long {
        return getCacheDir()?.let { dir ->
            dir.listFiles()?.sumOf { it.length() } ?: 0L
        } ?: 0L
    }

    /**
     * 获取缓存文件数量
     */
    fun getCacheCount(): Int {
        return getCacheDir()?.listFiles()?.size ?: 0
    }

    // ====================== 内部实现 ======================

    /**
     * 从本地文件播放
     */
    private fun playFromFile(file: File, onComplete: (() -> Unit)?) {
        stop()

        // 请求 Audio Focus
        if (!requestAudioFocus()) {
            onComplete?.invoke()
            return
        }

        try {
            val player = MediaPlayer().apply {
                setOnPreparedListener {
                    Log.w(TAG, "local playback prepared, starting")
                    start()
                }
                setOnCompletionListener {
                    Log.w(TAG, "local playback completed")
                    cleanupPlayer(this)
                    onComplete?.invoke()
                }
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "local playback error: what=$what extra=$extra")
                    // 如果本地文件损坏，尝试重新下载
                    file.delete()
                    cleanupPlayer(this)
                    onComplete?.invoke()
                    true
                }
                setDataSource(file.absolutePath)
                prepareAsync()
            }
            currentPlayer = player
        } catch (e: Exception) {
            Log.e(TAG, "local playback failed: ${e.message}")
            // 损坏缓存，删除后重新下载
            file.delete()
            onComplete?.invoke()
        }
    }

    /**
     * 下载并播放
     */
    private fun downloadAndPlay(word: String, onComplete: (() -> Unit)?) {
        // 检查是否有相同单词已在下载
        val existingJob = pendingDownloads[word]
        if (existingJob != null) {
            // 已有下载任务，等待它完成
            scope.launch {
                existingJob.join()
                // 下载完成后，从缓存播放
                val cachedFile = getCachedFile(word)
                if (cachedFile?.exists() == true) {
                    withContext(Dispatchers.Main) {
                        playFromFile(cachedFile, onComplete)
                    }
                } else {
                    onComplete?.invoke()
                }
            }
            return
        }

        val url = YOUDAO_URL.format(URLEncoder.encode(word, "UTF-8"))

        val downloadJob = scope.launch {
            try {
                val cachedFile = downloadAudio(word, url)
                withContext(Dispatchers.Main) {
                    pendingDownloads.remove(word)
                    if (cachedFile != null && cachedFile.exists()) {
                        playFromFile(cachedFile, onComplete)
                    } else {
                        onComplete?.invoke()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "download failed for '$word': ${e.message}")
                withContext(Dispatchers.Main) {
                    pendingDownloads.remove(word)
                    onComplete?.invoke()
                }
            }
        }
        pendingDownloads[word] = downloadJob
    }

    /**
     * 下载音频文件到缓存目录
     * @return 缓存文件，下载失败返回 null
     */
    private suspend fun downloadAudio(word: String, url: String): File? {
        return withContext(Dispatchers.IO) {
            val cacheDir = getCacheDir() ?: return@withContext null
            val cacheFile = File(cacheDir, hashFileName(word))

            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 5000
            connection.readTimeout = 10000
            connection.instanceFollowRedirects = true

            try {
                connection.connect()
                val responseCode = connection.responseCode
                if (responseCode != HttpURLConnection.HTTP_OK) {
                    Log.e(TAG, "download: HTTP $responseCode for '$word'")
                    return@withContext null
                }

                val inputStream = connection.inputStream
                FileOutputStream(cacheFile).use { output ->
                    val buffer = ByteArray(8192)
                    var bytesRead: Int
                    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                    }
                }

                Log.w(TAG, "download: cached '$word' → ${cacheFile.absolutePath} (${cacheFile.length()} bytes)")
                cacheFile
            } catch (e: Exception) {
                Log.e(TAG, "download: exception for '$word': ${e.message}")
                cacheFile.delete()
                null
            } finally {
                connection.disconnect()
            }
        }
    }

    /**
     * 获取单词对应的缓存文件（可能存在也可能不存在）
     */
    private fun getCachedFile(word: String): File? {
        val cacheDir = getCacheDir() ?: return null
        val file = File(cacheDir, hashFileName(word))
        return if (file.exists()) file else null
    }

    /**
     * 安全的缓存目录（应用内部缓存，无需存储权限）
     */
    private fun getCacheDir(): File? {
        val ctx = appContext ?: return null
        val dir = File(ctx.cacheDir, CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * 单词到文件名的散列映射
     * - 使用 MD5 避免特殊字符导致的文件名问题
     * - 扩展名固定为 .mp3（有道返回的就是 MP3）
     */
    private fun hashFileName(word: String): String {
        val digest = MessageDigest.getInstance("MD5")
        val hash = digest.digest(word.toByteArray())
        return hash.joinToString("") { "%02x".format(it) } + ".mp3"
    }

    /**
     * 请求 Audio Focus（避免与音乐播放冲突）
     */
    private fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener { }
                .build()
            focusRequest = request
            val result = am.requestAudioFocus(request)
            result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            true
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        val req = focusRequest ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            am.abandonAudioFocusRequest(req)
        }
    }

    private fun cleanupPlayer(player: MediaPlayer) {
        try {
            player.release()
        } catch (_: Exception) {}
        if (currentPlayer == player) currentPlayer = null
        abandonAudioFocus()
    }
}