package com.example.minimalistnotebook.data

import com.example.minimalistnotebook.data.local.WordEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.min

/**
 * 导入时对 englishMeaning / chineseMeaning 做分隔符规范化：
 * 词包 JSON 可能用换行、分号或中文分号分隔多条释义，
 * App 内部统一用换行 \n 分隔。
 */
private fun normalizeMeaning(value: String): String {
    if (value.isBlank()) return ""
    // 按换行、英文分号、中文分号切分
    return value.split(Regex("[\n;；]"))
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .joinToString("\n")
}

/**
 * 用于导入/导出的可序列化词条结构。
 *
 * 导出（exportToJson）与导入（parseImportJson）共享同一结构：
 * - 字段与 WordEntity 对应，但去掉 id（导入时重新生成）和 audioUrl（自动 TTS 获取）
 * - SM-2 算法参数全部保留，用于用户备份恢复后学习进度和复习节奏完全一致
 */
data class ExportWord(
    val word: String,
    val englishMeaning: String,
    val chineseMeaning: String,
    val sentence: String,
    val note: String,
    val level: Int,
    val nextReviewTime: Long,
    val easinessFactor: Double = 2.5,
    val repetition: Int = 0
)

/** 词库包解析结果 — 带元数据，用于公开词库导入流程 */
data class WordPackResult(
    val packName: String,
    val words: List<ExportWord>,
    val totalCount: Int,
    val duplicateCount: Int,
    val invalidCount: Int,
    val invalidDetails: List<String> = emptyList(),  // Phase 3.10: 具体错误描述
    val duplicateWords: List<String> = emptyList()   // Phase 3.10: 已有的具体词
)

object WordExportImport {

    // ====================== 导出 ======================

    fun exportToJson(words: List<WordEntity>): String {
        val arr = JSONArray()
        words.forEach { w ->
            arr.put(JSONObject().apply {
                put("word", w.word)
                put("englishMeaning", w.englishMeaning)
                put("chineseMeaning", w.chineseMeaning)
                put("sentence", w.sentence)
                put("note", w.note)
                put("level", w.level)
                put("nextReviewTime", w.nextReviewTime)
                put("easinessFactor", w.easinessFactor)
                put("repetition", w.repetition)
            })
        }
        return JSONObject().apply {
            put("version", 2)
            put("exportedAt", System.currentTimeMillis())
            put("packName", "Minimalist Notebook Backup")
            put("words", arr)
        }.toString(2)
    }

    /** 导出为可分享的词包（不含 SM-2 进度数据，适合分享给其他用户） */
    fun exportAsWordPack(words: List<WordEntity>, packName: String = "My Word Pack"): String {
        val arr = JSONArray()
        words.forEach { w ->
            arr.put(JSONObject().apply {
                put("word", w.word)
                put("englishMeaning", w.englishMeaning)
                put("chineseMeaning", w.chineseMeaning)
                put("sentence", w.sentence)
                put("note", w.note)
            })
        }
        return JSONObject().apply {
            put("packName", packName)
            put("packDescription", "Exported from Minimalist Notebook")
            put("packVersion", 1)
            put("language", "en")
            put("words", arr)
        }.toString(2)
    }

    // ====================== 导入（备份恢复） ======================

    data class ImportResult(
        val toInsert: List<ExportWord>,
        val duplicates: Int,
        val invalid: Int
    )

    /** 解析备份导入 JSON（v2 格式） */
    fun parseImportJson(jsonText: String): ImportResult? {
        return try {
            val root = JSONObject(jsonText)
            val arr = root.optJSONArray("words") ?: return null
            val existingMap = mutableMapOf<String, ExportWord>()
            var invalid = 0

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: run { invalid++; continue }
                val word = obj.optString("word", "").trim()
                if (word.isBlank()) { invalid++; continue }
                val ew = ExportWord(
                    word = word,
                    englishMeaning = normalizeMeaning(obj.optString("englishMeaning", "")),
                    chineseMeaning = normalizeMeaning(obj.optString("chineseMeaning", "")),
                    sentence = obj.optString("sentence", ""),
                    note = obj.optString("note", ""),
                    level = obj.optInt("level", 0),
                    nextReviewTime = obj.optLong("nextReviewTime", 0L),
                    easinessFactor = obj.optDouble("easinessFactor", 2.5),
                    repetition = obj.optInt("repetition", 0)
                )
                // 相同单词保留最新一条
                existingMap[word.lowercase()] = ew
            }

            val duplicates = arr.length() - invalid - existingMap.size
            ImportResult(
                toInsert = existingMap.values.toList(),
                duplicates = duplicates.coerceAtLeast(0),
                invalid = invalid
            )
        } catch (_: Exception) {
            null
        }
    }

    // ====================== 词库包导入 ======================

    /** 解析词库包格式（带 packName 元数据），支持纯数组格式 */
    fun parseWordPackJson(jsonText: String, existingWords: Set<String>): WordPackResult? {
        return try {
            val root = JSONObject(jsonText)
            val packName = root.optString("packName", "Untitled Pack")
            val arr = root.optJSONArray("words")
                ?: run {
                    val directArr = try { JSONArray(jsonText) } catch (_: Exception) { null }
                    directArr
                } ?: return null

            val seen = mutableSetOf<String>()
            val wordList = mutableListOf<ExportWord>()
            var invalidCount = 0
            val invalidDetails = mutableListOf<String>()   // Phase 3.10

            for (i in 0 until arr.length()) {
                val idx = i + 1  // 1-based for user display
                val obj = arr.optJSONObject(i)
                if (obj == null) {
                    invalidCount++
                    invalidDetails.add("#$idx: not a valid object (skipped)")
                    continue
                }
                val word = obj.optString("word", "").trim()
                if (word.isBlank()) {
                    invalidCount++
                    invalidDetails.add("#$idx: missing or empty \"word\" field (skipped)")
                    continue
                }
                // Check for missing essential meaning fields
                val eng = obj.optString("englishMeaning", "").trim()
                val chn = obj.optString("chineseMeaning", "").trim()
                if (eng.isBlank() && chn.isBlank()) {
                    invalidCount++
                    invalidDetails.add("#$idx: \"$word\" has neither englishMeaning nor chineseMeaning (will import blank)")
                    // Still add — it's a soft warning, not a skip
                }
                val key = word.lowercase()
                if (key in seen) {
                    wordList.removeAll { it.word.lowercase() == key }
                }
                seen.add(key)
                // 读取 SM-2 字段，如果 JSON 中有则保留，没有则按新词处理
                val hasSm2Fields = obj.has("level") || obj.has("easinessFactor")
                val ew = ExportWord(
                    word = word,
                    englishMeaning = normalizeMeaning(if (eng.isBlank()) obj.optString("englishMeaning", "") else eng),
                    chineseMeaning = normalizeMeaning(if (chn.isBlank()) obj.optString("chineseMeaning", "") else chn),
                    sentence = obj.optString("sentence", ""),
                    note = obj.optString("note", ""),
                    level = obj.optInt("level", 0),
                    nextReviewTime = obj.optLong("nextReviewTime", 0L),
                    easinessFactor = if (hasSm2Fields) obj.optDouble("easinessFactor", 2.5) else 2.5,
                    repetition = if (hasSm2Fields) obj.optInt("repetition", 0) else 0
                )
                wordList.add(ew)
            }

            val dupWords = wordList.filter { it.word.lowercase() in existingWords }.map { it.word }
            val dupCount = dupWords.size
            WordPackResult(
                packName = packName,
                words = wordList,
                totalCount = wordList.size,
                duplicateCount = dupCount,
                duplicateWords = dupWords,
                invalidCount = invalidCount,
                invalidDetails = invalidDetails
            )
        } catch (_: Exception) {
            null
        }
    }

    // ====================== 转换 ======================

    /** 将 ExportWord 转为 WordEntity，为新导入的词条生成新 ID */
    fun toEntity(ew: ExportWord): WordEntity {
        return WordEntity(
            id = UUID.randomUUID().toString(),
            word = ew.word,
            englishMeaning = ew.englishMeaning,
            chineseMeaning = ew.chineseMeaning,
            sentence = ew.sentence,
            note = ew.note,
            audioUrl = "",
            level = ew.level,
            nextReviewTime = ew.nextReviewTime,
            easinessFactor = ew.easinessFactor,
            repetition = ew.repetition
        )
    }

    // ====================== TXT 导入 (Phase 4.7) ======================

    /**
     * 解析纯文本导入文件，每行格式：
     *   word | englishMeaning | chineseMeaning | sentence
     * 或者：
     *   word [tab] englishMeaning [tab] chineseMeaning
     * 或者（仅单个词没有释义时 fallback）：
     *   word
     *
     * 分隔符优先级： ||| > | > \t
     * 以 # 或 // 开头的行被当作注释忽略。
     */
    fun parseTxtImport(text: String): ImportResult {
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("//") }
        val existingMap = mutableMapOf<String, ExportWord>()
        var invalid = 0

        lines.forEachIndexed { idx, line ->
            val row = idx + 1
            // Split by delimiter: ||| > | > tab
            val actualParts = if (line.contains("|||")) {
                line.split("|||", limit = 4).map { it.trim() }
            } else if (line.contains("|")) {
                line.split("|").map { it.trim() }
            } else if (line.contains("\t")) {
                line.split("\t", limit = 4).map { it.trim() }
            } else {
                listOf(line)
            }
            val word = actualParts[0].trim()
            if (word.isBlank()) {
                invalid++
                return@forEachIndexed
            }
            val eng = if (actualParts.size > 1) actualParts[1] else ""
            val chn = if (actualParts.size > 2) actualParts[2] else ""
            val sentence = if (actualParts.size > 3) actualParts[3] else ""

            existingMap[word.lowercase()] = ExportWord(
                word = word,
                englishMeaning = normalizeMeaning(eng),
                chineseMeaning = normalizeMeaning(chn),
                sentence = sentence,
                note = "",
                level = 0,
                nextReviewTime = 0L,
                easinessFactor = 2.5,
                repetition = 0
            )
        }

        return ImportResult(
            toInsert = existingMap.values.toList(),
            duplicates = 0,
            invalid = invalid
        )
    }
}