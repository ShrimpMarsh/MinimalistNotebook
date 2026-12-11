package com.example.minimalistnotebook.data

import com.example.minimalistnotebook.data.local.WordEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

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
    val invalidCount: Int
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
                    englishMeaning = obj.optString("englishMeaning", ""),
                    chineseMeaning = obj.optString("chineseMeaning", ""),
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

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: run { invalidCount++; continue }
                val word = obj.optString("word", "").trim()
                if (word.isBlank()) { invalidCount++; continue }
                val key = word.lowercase()
                if (key in seen) {
                    wordList.removeAll { it.word.lowercase() == key }
                }
                seen.add(key)
                // 读取 SM-2 字段，如果 JSON 中有则保留，没有则按新词处理
                val hasSm2Fields = obj.has("level") || obj.has("easinessFactor")
                val ew = ExportWord(
                    word = word,
                    englishMeaning = obj.optString("englishMeaning", ""),
                    chineseMeaning = obj.optString("chineseMeaning", ""),
                    sentence = obj.optString("sentence", ""),
                    note = obj.optString("note", ""),
                    level = if (hasSm2Fields) obj.optInt("level", 0) else 0,
                    nextReviewTime = if (hasSm2Fields) obj.optLong("nextReviewTime", 0L) else 0L,
                    easinessFactor = if (hasSm2Fields) obj.optDouble("easinessFactor", 2.5) else 2.5,
                    repetition = if (hasSm2Fields) obj.optInt("repetition", 0) else 0
                )
                wordList.add(ew)
            }

            val dupCount = wordList.count { it.word.lowercase() in existingWords }
            WordPackResult(
                packName = packName,
                words = wordList,
                totalCount = wordList.size,
                duplicateCount = dupCount,
                invalidCount = invalidCount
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
}