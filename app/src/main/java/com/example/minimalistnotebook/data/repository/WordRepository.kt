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

    /** 中英文释义通用简写映射 */
    private val posShortMap = mapOf(
        "noun" to "n.", "n." to "n.",
        "verb" to "v.", "v." to "v.",
        "adjective" to "adj.", "adj." to "adj.",
        "adverb" to "adv.", "adv." to "adv.",
        "preposition" to "prep.", "prep." to "prep.",
        "pronoun" to "pron.", "pron." to "pron.",
        "conjunction" to "conj.", "conj." to "conj.",
        "interjection" to "interj.", "interj." to "interj.",
        "determiner" to "det.", "det." to "det.",
        "numeral" to "num.", "num." to "num.",
        "article" to "art.", "art." to "art."
    )

    /** 统一词性简写 */
    private fun normalizePos(raw: String): String {
        val lower = raw.lowercase().removeSuffix(".").trim()
        return posShortMap[lower] ?: posShortMap["$lower."] ?: "$lower."
    }

    /** 词性常用度优先级（越常用数字越小） */
    private fun posPriority(pos: String): Int = when {
        pos.startsWith("n.") -> 0
        pos.startsWith("v.") -> 1
        pos.startsWith("adj.") -> 2
        pos.startsWith("adv.") -> 3
        pos.startsWith("prep.") -> 4
        pos.startsWith("pron.") -> 5
        pos.startsWith("conj.") -> 6
        pos.startsWith("interj.") || pos.startsWith("int.") -> 7
        pos.startsWith("det.") -> 8
        pos.startsWith("num.") -> 9
        pos.startsWith("art.") -> 10
        else -> 11
    }

    /** 解析 Youdao JSON，遍历所有 entry */
    private fun parseYoudao(json: JsonObject, word: String): PartialResult {
        val result = PartialResult("youdao").also { it.status = SourceStatus.SUCCESS }
        try {
            val rawChinese = mutableListOf<String>()
            val posTags = mutableListOf<String>() // 每条释义对应的词性

            // 1) ec.word[] — 所有 entry
            if (json.has("ec")) {
                val ec = json.getAsJsonObject("ec")
                val wordArr = ec.getAsJsonArray("word")
                if (wordArr != null && wordArr.size() > 0) {
                    for (i in 0 until wordArr.size()) {
                        val wordObj = wordArr[i].asJsonObject
                        // 提取本条 entry 的词性
                        val entryPos = try {
                            wordObj.get("pos")?.asString?.trim()?.lowercase() ?: ""
                        } catch (_: Exception) { "" }
                        // 提取 usphone/ukphone 作为音标补充
                        if (result.phonetic.isBlank()) {
                            try { result.phonetic = wordObj.get("usphone")?.asString ?: "" } catch (_: Exception) {}
                        }
                        if (result.phonetic.isBlank()) {
                            try { result.phonetic = wordObj.get("ukphone")?.asString ?: "" } catch (_: Exception) {}
                        }

                        val trs = wordObj.getAsJsonArray("trs")
                        trs?.forEach { trElement ->
                            try {
                                val tr = trElement.asJsonObject
                                    .getAsJsonArray("tr")[0].asJsonObject
                                    .getAsJsonObject("l").getAsJsonArray("i")[0].asString
                                rawChinese.add(tr)
                                posTags.add(entryPos)
                            } catch (_: Exception) {}
                        }
                    }
                }
            }

            // 2) basic.explains — 有道第二套释义
            if (json.has("basic")) {
                val basic = json.getAsJsonObject("basic")
                basic.getAsJsonArray("explains")?.forEach {
                    rawChinese.add(it.asString)
                    posTags.add("") // basic 无词性标记
                }
            }

            // 分释义处理：提取词性前缀、拆分多义，绑定词性
            val posRegex = Regex("^([a-zA-Z]+\\.?)\\s+")
            for (idx in rawChinese.indices) {
                val rawText = rawChinese[idx]
                var entryPos = posTags.getOrElse(idx) { "" }
                if (entryPos.isBlank()) {
                    // 尝试从释义文本头部提取词性
                    val match = posRegex.find(rawText)
                    entryPos = match?.groupValues?.get(1)?.lowercase() ?: ""
                }

                rawText.split("；", ";").forEach { part ->
                    var trimmed = part.trim()
                    if (trimmed.isNotEmpty()) {
                        // 如果拆出来的部分没有词性前缀且原释义有，添加前缀
                        val partMatch = posRegex.find(trimmed)
                        if (partMatch == null && entryPos.isNotEmpty()) {
                            trimmed = "${normalizePos(entryPos)} $trimmed"
                        }
                        result.chineseHints.add(trimmed)
                        // 不放入 definitions，保持 definitions 只为英文释义（FreeDict）
                    }
                }
            }

            // 3) 例句（从原始 JSON 中正则提取）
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

        // 遍历所有 entries（不只是 entry[0]）
        for (entry in entries) {
            // 音标：取第一个非空音标
            if (result.phonetic.isBlank()) {
                result.phonetic = entry.phonetics?.firstOrNull { it.text?.isNotEmpty() == true }?.text ?: ""
            }
            // 音频：取第一个非空音频链接
            if (result.audioUrl.isBlank()) {
                result.audioUrl = entry.phonetics?.firstOrNull { it.audio?.isNotEmpty() == true }?.audio?.let { raw ->
                    when {
                        raw.startsWith("//") -> "https:$raw"
                        raw.startsWith("http://") -> raw.replace("http://", "https://")
                        else -> raw
                    }
                } ?: ""
            }

            // 合并所有词性的释义（跨 entry 去重）
            entry.meanings?.forEach { meaning ->
                val pos = meaning.partOfSpeech?.let { normalizePos(it) } ?: "other"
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
        }
        return result
    }
}