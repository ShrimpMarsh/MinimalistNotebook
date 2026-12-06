package com.example.minimalistnotebook.data

import com.example.minimalistnotebook.data.local.WordEntity
import org.json.JSONArray
import org.json.JSONObject

/** 用于导入/导出的可序列化词条结构（与 WordEntity 一一对应） */
data class ExportWord(
    val id: String,
    val word: String,
    val englishMeaning: String,
    val chineseMeaning: String,
    val sentence: String,
    val note: String,
    val audioUrl: String,
    val level: Int,
    val nextReviewTime: Long
)

object WordExportImport {

    fun exportToJson(words: List<WordEntity>): String {
        val arr = JSONArray()
        words.forEach { w ->
            arr.put(JSONObject().apply {
                put("id", w.id)
                put("word", w.word)
                put("englishMeaning", w.englishMeaning)
                put("chineseMeaning", w.chineseMeaning)
                put("sentence", w.sentence)
                put("note", w.note)
                put("audioUrl", w.audioUrl)
                put("level", w.level)
                put("nextReviewTime", w.nextReviewTime)
            })
        }
        return JSONObject().apply {
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("words", arr)
        }.toString(2)
    }

    data class ImportResult(
        val toInsert: List<ExportWord>,
        val duplicates: Int,
        val invalid: Int
    )

    fun parseImportJson(jsonText: String): ImportResult? {
        return try {
            val root = JSONObject(jsonText)
            val arr = root.optJSONArray("words") ?: return null
            val existingMap = mutableMapOf<String, ExportWord>() // word.lowercase -> ExportWord
            var invalid = 0

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: run { invalid++; continue }
                val word = obj.optString("word", "").trim()
                if (word.isBlank()) { invalid++; continue }
                val ew = ExportWord(
                    id = obj.optString("id", ""),
                    word = word,
                    englishMeaning = obj.optString("englishMeaning", ""),
                    chineseMeaning = obj.optString("chineseMeaning", ""),
                    sentence = obj.optString("sentence", ""),
                    note = obj.optString("note", ""),
                    audioUrl = obj.optString("audioUrl", ""),
                    level = obj.optInt("level", 0),
                    nextReviewTime = obj.optLong("nextReviewTime", 0L)
                )
                val key = word.lowercase()
                // 相同单词保留最新一条（后出现覆盖先出现）
                existingMap[key] = ew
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

    /** 将 ExportWord 转为 WordEntity，为新导入的词条生成新 ID */
    fun toEntity(ew: ExportWord): WordEntity {
        return WordEntity(
            id = ew.id.ifBlank { java.util.UUID.randomUUID().toString() },
            word = ew.word,
            englishMeaning = ew.englishMeaning,
            chineseMeaning = ew.chineseMeaning,
            sentence = ew.sentence,
            note = ew.note,
            audioUrl = ew.audioUrl,
            level = ew.level,
            nextReviewTime = ew.nextReviewTime
        )
    }
}