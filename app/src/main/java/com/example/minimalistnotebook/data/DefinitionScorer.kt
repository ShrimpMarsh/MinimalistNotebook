package com.example.minimalistnotebook.data

/**
 * 释义排序：按词性常用度和文本质量对释义进行打分排序。
 * 纯逻辑，无 Android 依赖。
 */
object DefinitionScorer {

    /** 词性常用度优先级 */
    fun posPriority(pos: String): Int = when {
        pos.startsWith("noun") || pos.startsWith("n.") -> 0
        pos.startsWith("verb") || pos.startsWith("v.") -> 0
        pos.startsWith("adj") || pos.startsWith("adj.") -> 2
        pos.startsWith("adv") || pos.startsWith("adv.") -> 3
        pos.startsWith("prep") || pos.startsWith("prep.") -> 4
        pos.startsWith("pron") || pos.startsWith("pron.") -> 5
        pos.startsWith("conj") || pos.startsWith("conj.") -> 6
        pos.startsWith("interj") || pos.startsWith("interj.") || pos.startsWith("int.") -> 7
        pos.startsWith("det") || pos.startsWith("det.") -> 8
        pos.startsWith("num") || pos.startsWith("num.") -> 9
        pos.startsWith("art") || pos.startsWith("art.") -> 10
        else -> 11
    }

    /**
     * 对英文释义进行打分（越低越优先）
     *
     * @param rawText 含词性前缀的释义文本，如 "(n.) A cat"
     * @param pos 词性
     * @param posWeight 词性权重（英文释义为 10，中文为 30）
     */
    fun scoreDefinition(rawText: String, pos: String, posWeight: Int = 10): Int {
        val cleanDef = rawText
            .replace(Regex("^\\([a-zA-Z. ]+\\)\\s*"), "")
            .trim()

        var score = posPriority(pos) * posWeight

        // 完整句子加分
        if (cleanDef.length > 40) score -= 3
        else if (cleanDef.length > 20) score -= 1

        // 含具体例子加分
        if (cleanDef.contains("e.g.", ignoreCase = true) ||
            cleanDef.contains("such as", ignoreCase = true) ||
            cleanDef.contains("especially", ignoreCase = true)) score -= 2

        // 含同义词/别称加分
        if (cleanDef.contains("synonym", ignoreCase = true) ||
            cleanDef.contains("also called", ignoreCase = true)) score -= 1

        // 中文释义：完整句子加分
        if (posWeight >= 30) {
            if (cleanDef.length > 15) score -= 2
            if (cleanDef.contains("指") || cleanDef.contains("形容") || cleanDef.contains("比喻")) score -= 1
        }

        return score
    }

    /** 提取词性（从含词性前缀的文本中） */
    fun extractPos(rawText: String, posRegex: Regex = Regex("^\\(([a-zA-Z.]+)\\)\\s*")): String {
        val match = posRegex.find(rawText)
        return match?.groupValues?.get(1)?.lowercase() ?: "other"
    }

    /** 提取纯净释义文本（去掉词性前缀） */
    fun extractCleanDef(rawText: String): String {
        return rawText.replace(Regex("^\\([a-zA-Z. ]+\\)\\s*"), "").trim()
    }
}