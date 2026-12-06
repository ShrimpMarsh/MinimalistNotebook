package com.example.minimalistnotebook.data.repository

import android.util.Log
import com.example.minimalistnotebook.data.remote.FreeDictEntry
import com.example.minimalistnotebook.data.remote.NetworkClient
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.TimeUnit

data class FetchedWordData(
    val word: String,
    val phonetic: String,
    val definitions: List<String>,
    val chineseHint: String,
    val audioUrl: String = "",
    val exampleSentence: String = "",
    /** 每个数据源的查询状态, key 为源名称 */
    val sourceDetails: Map<String, SourceDetail> = emptyMap()
)

/** 单个数据源的查询结果详情 */
data class SourceDetail(
    val source: String,
    val status: SourceStatus,
    val hasPhonetic: Boolean = false,
    val definitionCount: Int = 0,
    val hasExample: Boolean = false
)

enum class SourceStatus { SUCCESS, EMPTY, TIMEOUT, ERROR }

/** 单一来源的部分查询结果 */
private class PartialResult(
    val source: String,
    var status: SourceStatus = SourceStatus.EMPTY,
    var phonetic: String = "",
    val definitions: MutableList<String> = mutableListOf(),
    val chineseHints: MutableList<String> = mutableListOf(),
    var audioUrl: String = "",
    var exampleSentence: String = ""
)

class WordRepository {

    companion object {
        private const val TIMEOUT_MS = 8000L
    }

    suspend fun fetchWordInfo(searchWord: String): Result<FetchedWordData> = withContext(Dispatchers.IO) {
        // 并行执行两个 API 请求，避免一个卡死拖慢另一个
        val freeDeferred = async { fetchFreeDictionary(searchWord) }
        val youdaoDeferred = async { fetchYoudao(searchWord) }
        val freeDict = freeDeferred.await()
        val youdao = youdaoDeferred.await()

        val finalPhonetic = freeDict.phonetic.ifBlank { youdao.phonetic }
        val finalDefs = (freeDict.definitions + youdao.definitions).ifEmpty {
            listOf("(No dictionary definition found)")
        }
        val finalChinese = (freeDict.chineseHints + youdao.chineseHints)
            .distinct().take(4)
            .mapIndexed { i, s -> "${i + 1}. $s" }
            .joinToString("\n")
            .let { if (it.isBlank() && freeDict.definitions.isEmpty() && youdao.definitions.isEmpty()) "" else it }
        val finalAudio = freeDict.audioUrl.ifBlank { youdao.audioUrl }
        val finalExample = freeDict.exampleSentence.ifBlank { youdao.exampleSentence }

        // 构建每个源的统计详情
        val sourceDetails = mapOf(
            "youdao" to SourceDetail(
                source = "有道词典",
                status = youdao.status,
                hasPhonetic = youdao.phonetic.isNotBlank(),
                definitionCount = youdao.definitions.size + youdao.chineseHints.size,
                hasExample = youdao.exampleSentence.isNotBlank()
            ),
            "freedict" to SourceDetail(
                source = "Free Dictionary",
                status = freeDict.status,
                hasPhonetic = freeDict.phonetic.isNotBlank(),
                definitionCount = freeDict.definitions.size,
                hasExample = freeDict.exampleSentence.isNotBlank()
            )
        )

        val allEmpty = finalDefs.size == 1 && finalDefs[0] == "(No dictionary definition found)" && finalChinese.isBlank()
        val isFallback = finalDefs.size == 1 && finalDefs[0] == "(No dictionary definition found)"
        val hasAnyDefinition = finalDefs.any { it != "(No dictionary definition found)" } || finalChinese.isNotBlank()

        // 即使双源都失效也返回 Success，让 UI 层决定如何展示兜底提示
        Result.success(
            FetchedWordData(
                word = searchWord,
                phonetic = finalPhonetic,
                definitions = finalDefs,
                chineseHint = finalChinese,
                audioUrl = finalAudio,
                exampleSentence = finalExample,
                sourceDetails = sourceDetails
            )
        )
    }

    // ============== 有道 ==============

    private suspend fun fetchYoudao(word: String): PartialResult {
        return try {
            val jsonStr = withTimeout(TIMEOUT_MS) {
                NetworkClient.requestYoudao(word)
            }
            if (jsonStr == null) {
                Log.w("WordRepo", "Youdao returned null for '$word'")
                return PartialResult("youdao").also { it.status = SourceStatus.EMPTY }
            }
            Log.w("WordRepo", "Youdao raw response: ${jsonStr.take(120)}")
            val json = NetworkClient.parseYoudaoJson(jsonStr)
            if (json == null) {
                Log.w("WordRepo", "Youdao parse returned null for '$word'")
                return PartialResult("youdao").also { it.status = SourceStatus.EMPTY }
            }
            val result = parseYoudao(json, word)
            Log.w("WordRepo", "Youdao parse result: defs=${result.definitions.size}, hints=${result.chineseHints.size}, status=${result.status}")
            if (result.definitions.isEmpty() && result.chineseHints.isEmpty()) {
                result.status = SourceStatus.EMPTY
            }
            result
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Log.w("WordRepo", "Youdao TIMEOUT for '$word'")
            PartialResult("youdao").also { it.status = SourceStatus.TIMEOUT }
        } catch (e: Exception) {
            Log.w("WordRepo", "Youdao ERROR for '$word': ${e::class.simpleName}: ${e.message}")
            PartialResult("youdao").also { it.status = SourceStatus.ERROR }
        }
    }

    private fun parseYoudao(json: JsonObject, word: String): PartialResult {
        val result = PartialResult("youdao").also { it.status = SourceStatus.SUCCESS }
        try {
            // 中文释义
            val rawChinese = mutableListOf<String>()
            if (json.has("ec")) {
                val ec = json.getAsJsonObject("ec")
                val wordArr = ec.getAsJsonArray("word")
                if (wordArr != null && wordArr.size() > 0) {
                    val trs = wordArr[0].asJsonObject.getAsJsonArray("trs")
                    trs?.forEach { trElement ->
                        try {
                            val tr = trElement.asJsonObject
                                .getAsJsonArray("tr")[0].asJsonObject
                                .getAsJsonObject("l").getAsJsonArray("i")[0].asString
                            rawChinese.add(tr)
                        } catch (_: Exception) {}
                    }
                }
            } else if (json.has("basic")) {
                val basic = json.getAsJsonObject("basic")
                basic.getAsJsonArray("explains")?.forEach {
                    rawChinese.add(it.asString)
                }
            }

            val posRegex = Regex("^[a-zA-Z]+\\.\\s*")
            rawChinese.forEach { rawText ->
                val posPrefix = posRegex.find(rawText)?.value ?: ""
                rawText.split("；", ";").forEachIndexed { index, part ->
                    var trimmed = part.trim()
                    if (trimmed.isNotEmpty()) {
                        if (index > 0 && posPrefix.isNotEmpty() && !posRegex.containsMatchIn(trimmed)) {
                            trimmed = "$posPrefix$trimmed"
                        }
                        result.chineseHints.add(trimmed)
                    }
                }
            }
            result.chineseHints.distinct()

            // 例句（从原始 JSON 中正则提取）
            val rawJsonStr = json.toString()
            val exampleRegex = Regex("\"eng\"\\s*:\\s*\"([^\"]*?)\"")
            for (match in exampleRegex.findAll(rawJsonStr)) {
                val clean = match.groupValues[1].replace(Regex("<[^>]*>"), "")
                if (clean.contains(word, ignoreCase = true)) {
                    result.exampleSentence = clean
                    break
                }
            }
        } catch (_: Exception) {}
        return result
    }

    // ============== Free Dictionary ==============

    private suspend fun fetchFreeDictionary(word: String): PartialResult {
        return try {
            val jsonStr = withTimeout(TIMEOUT_MS) {
                NetworkClient.requestFreeDictionary(word)
            }
            if (jsonStr == null) {
                Log.w("WordRepo", "FreeDict returned null for '$word'")
                return PartialResult("freedict").also { it.status = SourceStatus.EMPTY }
            }
            Log.w("WordRepo", "FreeDict raw response: ${jsonStr.take(120)}")
            val entries = NetworkClient.parseFreeDictJson(jsonStr)
            if (entries == null || entries.isEmpty()) {
                Log.w("WordRepo", "FreeDict parse returned null/empty for '$word'")
                return PartialResult("freedict").also { it.status = SourceStatus.EMPTY }
            }
            val result = parseFreeDictionary(entries)
            Log.w("WordRepo", "FreeDict parse result: defs=${result.definitions.size}, phonetic='${result.phonetic}', status=${result.status}")
            if (result.definitions.isEmpty()) {
                result.status = SourceStatus.EMPTY
            }
            result
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Log.w("WordRepo", "FreeDict TIMEOUT for '$word'")
            PartialResult("freedict").also { it.status = SourceStatus.TIMEOUT }
        } catch (e: Exception) {
            Log.w("WordRepo", "FreeDict ERROR for '$word': ${e::class.simpleName}: ${e.message}")
            PartialResult("freedict").also { it.status = SourceStatus.ERROR }
        }
    }

    private fun parseFreeDictionary(entries: List<FreeDictEntry>): PartialResult {
        val result = PartialResult("freedict").also { it.status = SourceStatus.SUCCESS }
        if (entries.isEmpty()) return result

        val entry = entries[0]
        result.phonetic = entry.phonetics?.firstOrNull { it.text?.isNotEmpty() == true }?.text ?: ""
        result.audioUrl = entry.phonetics?.firstOrNull { it.audio?.isNotEmpty() == true }?.audio?.let { raw ->
            when {
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("http://") -> raw.replace("http://", "https://")
                else -> raw
            }
        } ?: ""

        // 合并所有词性的释义（去重）
        entry.meanings?.forEach { meaning ->
            val pos = meaning.partOfSpeech ?: "unknown"
            meaning.definitions?.forEach { def ->
                if (!def.definition.isNullOrBlank()) {
                    val text = "($pos) ${def.definition}"
                    if (text !in result.definitions) result.definitions.add(text)
                }
                if (result.exampleSentence.isEmpty() && !def.example.isNullOrBlank()) {
                    result.exampleSentence = def.example!!
                }
            }
        }
        return result
    }
}