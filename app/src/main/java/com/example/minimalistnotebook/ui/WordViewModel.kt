package com.example.minimalistnotebook.ui

import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.minimalistnotebook.data.ExportWord
import com.example.minimalistnotebook.data.WordExportImport
import com.example.minimalistnotebook.data.WordPackResult
import com.example.minimalistnotebook.data.local.WordDao
import com.example.minimalistnotebook.data.local.WordEntity
import com.example.minimalistnotebook.data.repository.SourceDetail
import com.example.minimalistnotebook.data.repository.SourceStatus
import com.example.minimalistnotebook.data.repository.WordRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** 单条分组释义 */
data class GroupedDef(
    val pos: String,              // 词性简写: noun, verb, adj, adv, prep, etc.
    val englishDef: String,       // 英文释义（不含词性前缀）
    val rawText: String,          // 完整原始文本（含词性前缀，供 UI 展示）
    val source: String = "freedict", // 来源: freedict / youdao
    /** 排序分数：越高越常用/优先 */
    val rankScore: Int = 0
)

sealed class SearchState {
    object Idle : SearchState()
    object Loading : SearchState()
    data class Success(
        val word: String,
        val phonetic: String,
        val definitions: List<String>,
        /** 按词性分组的释义（Phase 1 新增） */
        val groupedDefs: List<GroupedDef> = emptyList(),
        val chineseHint: String,
        val sentence: String,
        val audioUrl: String,
        val sourceDetails: Map<String, SourceDetail> = emptyMap(),
        val isFallbackAllEmpty: Boolean = false
    ) : SearchState()
    data class Error(val message: String) : SearchState()
}

enum class QuestionType(val id: String) {
    CHOICE("T1"),
    REVERSE_CHOICE("T2"),
    SPELLING("T3"),
    FILL_BLANK("T4")
}

data class ReviewUiState(
    val isFinished: Boolean = false,
    val currentWord: WordEntity? = null,
    val questionType: QuestionType = QuestionType.CHOICE,
    val choiceOptions: List<String> = emptyList(),
    val isRevealed: Boolean = false,
    val isShake: Boolean = false,
    val isRetry: Boolean = false,
    val showMyAnswerWasCorrect: Boolean = false,
    val newWordWarning: Boolean = false,
    // Phase 3.3: 进度与统计
    val totalWords: Int = 0,
    val completedWords: Int = 0,
    val correctCount: Int = 0,
    val wrongCount: Int = 0
)

/** 单个复习任务的状态机 */
private data class ReviewTaskState(
    val word: WordEntity,
    val type: QuestionType,
    val options: List<String>,
    val retryCount: Int = 0,       // 已重试次数 (0=首次, 1=第一次重试, 2=第二次重试)
    val failedType: QuestionType? = null,  // 首次答错的题型
    val isCorrectOnRetry: Boolean? = null  // null=尚未回答; true=最近一次重试答对; false=最近一次重试答错
)

/** 手动录入表单状态 — 与 SearchState 解耦 */
data class WordFormState(
    val word: String = "",
    val phonetic: String = "",
    val englishMeaning: String = "",
    val chineseHint: String = "",
    val sentence: String = "",
    val note: String = "",
    val audioUrl: String = "",
    val candidateDefs: List<String> = emptyList(),
    /** Phase 1: 按词性分组的候选释义 */
    val candidateGroupedDefs: List<GroupedDef> = emptyList()
) {
    fun hasContent(): Boolean = word.isNotBlank()
    fun isValid(): Boolean = word.isNotBlank()
}

class WordViewModel(private val wordDao: WordDao) : ViewModel() {

    private val repository = WordRepository()

    // ========== 搜索状态 ==========
    private val _searchState = MutableStateFlow<SearchState>(SearchState.Idle)
    val searchState: StateFlow<SearchState> = _searchState.asStateFlow()

    // ========== 表单状态 ==========
    private val _formState = MutableStateFlow(WordFormState())
    val formState: StateFlow<WordFormState> = _formState.asStateFlow()

    val allWords: StateFlow<List<WordEntity>> = wordDao.getAllWords()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val fallbackDistractors = listOf(
        "(noun) A piece of furniture with a flat top and one or more legs.",
        "(verb) To move through the water by moving your arms and legs.",
        "(adjective) Having a great distance from top to bottom.",
        "(noun) A small domesticated carnivorous mammal with soft fur.",
        "(verb) To rest your mind and body by closing your eyes.",
        "(adjective) Producing or reflecting a lot of light.",
        "(noun) A vehicle with four wheels powered by an internal engine.",
        "(verb) To speak softly and quietly.",
        "(noun) The star around which the earth orbits.",
        "(adjective) Expressing or feeling deep sorrow or unhappiness."
    )

    private val fallbackWords = listOf(
        "furniture", "swimming", "depth", "kitten", "sleeping", "shining", "vehicle", "whisper", "sunlight", "sadness"
    )

    private val _reviewUiState = MutableStateFlow(ReviewUiState())
    val reviewUiState: StateFlow<ReviewUiState> = _reviewUiState.asStateFlow()

    private val reviewQueue = ArrayDeque<ReviewTaskState>()
    private val historyStack = ArrayDeque<ReviewUiState>()
    private val futureStack = ArrayDeque<ReviewUiState>()
    private val demotedWordsThisSession = mutableSetOf<String>()  // 本轮已降级过的 word id（每个 session 仅降级一次）

    // ==================== 表单操作 ====================

    fun updateForm(form: WordFormState) {
        _formState.value = form
    }

    fun clearForm() {
        _formState.value = WordFormState()
    }

    // ==================== 搜索 ====================

    /** 词性排序：越常用数字越小 */
    private fun posPriority(pos: String): Int = when {
        pos.startsWith("noun") || pos.startsWith("n.") -> 0
        pos.startsWith("verb") || pos.startsWith("v.") -> 1
        pos.startsWith("adj") || pos.startsWith("adj.") -> 2
        pos.startsWith("adv") || pos.startsWith("adv.") -> 3
        pos.startsWith("prep") || pos.startsWith("prep.") -> 4
        pos.startsWith("pron") || pos.startsWith("pron.") -> 5
        pos.startsWith("conj") || pos.startsWith("conj.") -> 6
        pos.startsWith("interj") || pos.startsWith("interj.") || pos.startsWith("int.") -> 7
        pos.startsWith("det") || pos.startsWith("det.") -> 8
        else -> 9
    }

    /** 从原始 definitions 构建分组释义列表 — 改进版：释义打分排序 */
    private fun buildGroupedDefs(definitions: List<String>, chineseHints: List<String>): List<GroupedDef> {
        val posRegex = Regex("^\\(([a-zA-Z.]+)\\)\\s*")
        val result = mutableListOf<GroupedDef>()

        // 解析英文释义（FreeDict）— 遍历所有 entries
        for (def in definitions) {
            if (def == "(No dictionary definition found)") continue
            val match = posRegex.find(def)
            val pos = match?.groupValues?.get(1)?.lowercase() ?: "other"
            val cleanDef = if (match != null) def.removeRange(match.range).trim() else def

            // 释义打分：基础分来自词性常用度
            var score = posPriority(pos) * 10
            // 英文释义有完整句子加分
            if (cleanDef.length > 40) score -= 3
            else if (cleanDef.length > 20) score -= 1
            // 含具体例子加分
            if (cleanDef.contains("e.g.") || cleanDef.contains("such as") || cleanDef.contains("especially")) score -= 2
            // 含同义词加分
            if (cleanDef.contains("synonym") || cleanDef.contains("also called")) score -= 1

            result.add(GroupedDef(
                pos = pos,
                englishDef = cleanDef,
                rawText = def,
                source = "freedict",
                rankScore = score
            ))
        }

        // Youdao 中文提示：按词性分组
        val youdaoPosRegex = Regex("^([a-zA-Z]+\\.)\\s*")
        for (hint in chineseHints) {
            val match = youdaoPosRegex.find(hint)
            val pos = match?.groupValues?.get(1)?.removeSuffix(".")?.lowercase() ?: "other"
            val cleanHint = if (match != null) hint.removeRange(match.range).trim() else hint

            // 中文释义排在英文后面（基础 +30），含完整句子的再降分（优先级提升）
            var score = posPriority(pos) * 10 + 30
            if (cleanHint.length > 15) score -= 2
            if (cleanHint.contains("指") || cleanHint.contains("形容") || cleanHint.contains("比喻")) score -= 1

            result.add(GroupedDef(
                pos = pos,
                englishDef = hint,
                rawText = hint,
                source = "youdao",
                rankScore = score
            ))
        }

        // 按 rankScore 排序（越小越优先）
        return result.sortedBy { it.rankScore }
    }

    fun searchWord(word: String) {
        if (word.isBlank()) {
            Log.d("WordVM_SEARCH", "searchWord: word is blank, returning")
            return
        }
        Log.d("WordVM_SEARCH", "searchWord: starting search for '$word'")
        _searchState.value = SearchState.Loading

        viewModelScope.launch {
            Log.d("WordVM_SEARCH", "searchWord: launched coroutine, calling fetchWordInfo")
            val result = repository.fetchWordInfo(word)
            result.onSuccess { data ->
                Log.d("WordVM_SEARCH", "searchWord: SUCCESS - word=${data.word}, phonetic='${data.phonetic}', defs=${data.definitions.size}")
                val hasRealDef = data.definitions.any { it != "(No dictionary definition found)" } || data.chineseHint.isNotBlank()
                val isFallback = !hasRealDef

                val groupedDefs = buildGroupedDefs(data.definitions, parseChineseHintsToList(data.chineseHint))

                val success = SearchState.Success(
                    word = data.word,
                    phonetic = data.phonetic,
                    definitions = data.definitions,
                    groupedDefs = groupedDefs,
                    chineseHint = data.chineseHint,
                    sentence = data.exampleSentence,
                    audioUrl = data.audioUrl,
                    sourceDetails = data.sourceDetails,
                    isFallbackAllEmpty = isFallback
                )
                _searchState.value = success

                // 取前 8 条候选，默认勾选前 3
                val topDefs = groupedDefs
                    .filter { it.rawText != "(No dictionary definition found)" }
                    .take(8)
                val defaultSelected = topDefs.take(3).map { it.rawText }

                val newForm = WordFormState(
                    word = data.word,
                    phonetic = data.phonetic,
                    englishMeaning = defaultSelected.joinToString("\n"),
                    chineseHint = data.chineseHint,
                    sentence = data.exampleSentence,
                    audioUrl = data.audioUrl,
                    candidateDefs = topDefs.map { it.rawText },
                    candidateGroupedDefs = topDefs
                )
                Log.d("WordVM_SEARCH", "searchWord: setting formState word='${newForm.word}'")
                _formState.value = newForm
            }.onFailure { error ->
                Log.d("WordVM_SEARCH", "searchWord: FAILURE - message='${error.message}'")
                _searchState.value = SearchState.Error(error.message ?: "Unknown Error")
            }
        }
    }

    /** 将 chineseHint 格式 "1. ...\n2. ..." 拆回 List */
    private fun parseChineseHintsToList(chineseHint: String): List<String> {
        if (chineseHint.isBlank()) return emptyList()
        return chineseHint.split("\n").mapNotNull { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) null
            else trimmed.replace(Regex("^\\d+\\.\\s*"), "")
        }
    }

    fun saveFromForm() {
        val form = _formState.value
        if (!form.isValid()) return

        viewModelScope.launch {
            val newWord = WordEntity(
                id = UUID.randomUUID().toString(),
                word = form.word.trim(),
                englishMeaning = form.englishMeaning.trim(),
                chineseMeaning = form.chineseHint.trim(),
                sentence = "${form.sentence.trim()}|||${form.note.trim()}",
                note = form.phonetic.trim(),
                audioUrl = form.audioUrl.trim(),
                level = 0,
                nextReviewTime = 0L
            )
            wordDao.insertWord(newWord)
        }
    }

    /** 从 assets 加载 Starter-50 词包并入库，每个词独立 schedule dayOffset */
    fun loadStarterPack(context: Context) {
        viewModelScope.launch {
            try {
                val jsonText = context.assets.open("Starter-50.json").bufferedReader().use { it.readText() }
                val existingWords = wordDao.getAllWordsSync().map { it.word.lowercase() }.toSet()
                val result = WordExportImport.parseWordPackJson(jsonText, existingWords) ?: return@launch
                val newWords = result.words
                if (newWords.isEmpty()) return@launch
                val now = System.currentTimeMillis()
                val dayMs = 24L * 60 * 60 * 1000
                newWords.forEachIndexed { index, w ->
                    val dayOffset = index / 20
                    val word = WordEntity(
                        id = UUID.randomUUID().toString(),
                        word = w.word,
                        englishMeaning = w.englishMeaning,
                        chineseMeaning = w.chineseMeaning,
                        sentence = "${w.sentence}|||${w.note}",
                        note = "",
                        audioUrl = "",
                        level = 0,
                        nextReviewTime = if (dayOffset == 0) 0L else now + dayOffset * dayMs
                    )
                    wordDao.insertWord(word)
                }
            } catch (e: Exception) {
                Log.e("WordVM", "Failed to load starter pack", e)
            }
        }
    }

    // ==================== 复习队列初始化 (§8) ====================

    fun initReviewQueue(allWords: List<WordEntity>) {
        val now = System.currentTimeMillis() - 10_000L  // 给 10 秒缓冲容差

        val defWords = allWords.filter { it.englishMeaning.isNotBlank() }

        // §8: 最逾期优先
        val overdueWords = defWords.filter { it.nextReviewTime <= now }
            .sortedBy { it.nextReviewTime }

        // §8: 10 词一组 shuffle
        val tenBlockShuffle = overdueWords.chunked(10).flatMap { chunk -> chunk.shuffled() }

        // 不限制新词数量，仅统计数量用于提醒
        val newWords = tenBlockShuffle.filter { it.repetition == 0 }
        val reviewWords = tenBlockShuffle.filter { it.repetition > 0 }

        reviewQueue.clear()
        historyStack.clear()
        futureStack.clear()
        demotedWordsThisSession.clear()

        val ordered = newWords + reviewWords
        val defWordCount = allWords.count { it.englishMeaning.isNotBlank() }
        val tasks = ordered.map { word ->
            val type = determineReviewQuestionType(word, word.lapsedType, defWordCount)
            val options = generateReviewOptions(type, word, allWords)
            ReviewTaskState(word = word, type = type, options = options)
        }
        reviewQueue.addAll(tasks)

        // 新词超过 20 个时设置提醒
        val warning = newWords.size > 20
        _reviewUiState.value = _reviewUiState.value.copy(
            newWordWarning = warning,
            totalWords = tasks.size,
            completedWords = 0,
            correctCount = 0,
            wrongCount = 0
        )

        nextQuestion()
    }

    // ==================== 题型分配 (§3) ====================

    /** 从单词的当前 rep 和 lapsedType 决定题型 */
    private fun determineReviewQuestionType(word: WordEntity, lapsedType: String? = null, defWordCount: Int = 0): QuestionType {
        // §7: 笔记本少于 2 个有定义的词时跳 T1/T2（无法生成有效干扰项）
        if (defWordCount < 2) {
            val types = questionTypesForLevel(word.repetition)
            // 只保留 T3/T4
            val eligible = types.filter { it == QuestionType.SPELLING || it == QuestionType.FILL_BLANK }
            if (eligible.isNotEmpty()) return eligible.random()
            // 如果 table 里只有 T1/T2（例如 level 0-2）,用 T3 代替
            return QuestionType.SPELLING
        }

        // 如果有 lapsedType，且该题型不要求大于当前题型的难度
        if (lapsedType != null) {
            val lapsedQ = stringToQuestionType(lapsedType)
            if (lapsedQ != null) {
                val tableTypes = questionTypesForLevel(word.repetition)
                // 从中选出不更难的类型：所有 <= 失败题型 的类型
                val eligible = tableTypes.filter { it.ordinal <= lapsedQ.ordinal }
                // 同样处理少词情况
                val finalEligible = if (defWordCount < 2) eligible.filter { it == QuestionType.SPELLING || it == QuestionType.FILL_BLANK } else eligible
                if (finalEligible.isNotEmpty()) return finalEligible.random()
                // 如果 table 里没有合适的，就用失败题型（但要检查是否可用）
                if (defWordCount < 2 && (lapsedQ == QuestionType.CHOICE || lapsedQ == QuestionType.REVERSE_CHOICE)) {
                    return QuestionType.SPELLING
                }
                return lapsedQ
            }
        }

        val types = questionTypesForLevel(word.repetition)
        // 少词时过滤掉选择题
        val finalTypes = if (defWordCount < 2) types.filter { it == QuestionType.SPELLING || it == QuestionType.FILL_BLANK } else types
        if (finalTypes.isNotEmpty()) return finalTypes.random()
        return QuestionType.SPELLING
    }

    /** 题型难度顺序（ordinal 越大越难） */
    private val questionTypeOrder = listOf(
        QuestionType.CHOICE,        // T1 最简
        QuestionType.REVERSE_CHOICE, // T2
        QuestionType.SPELLING,      // T3 拼写
        QuestionType.FILL_BLANK     // T4 最难
    )

    /** 把 QuestionType 转成 id 字符串 */
    private fun questionTypeToString(t: QuestionType): String = t.id
    private fun stringToQuestionType(s: String): QuestionType? =
        QuestionType.entries.firstOrNull { it.id == s }

    /** §3 — 按 level 取题型池 */
    private fun questionTypesForLevel(rep: Int): List<QuestionType> {
        // 题型难度保证：从简单到困难使用 ordinal 即可
        return when (rep) {
            0, 1 -> listOf(QuestionType.CHOICE)                                     // 全是选择题
            2 -> listOf(QuestionType.REVERSE_CHOICE, QuestionType.CHOICE)            // 60/40
            3 -> listOf(QuestionType.REVERSE_CHOICE, QuestionType.SPELLING)           // 40/60
            4 -> listOf(QuestionType.SPELLING, QuestionType.FILL_BLANK)               // 70/30
            5 -> listOf(QuestionType.SPELLING, QuestionType.FILL_BLANK)               // 30/70
            6 -> listOf(QuestionType.FILL_BLANK)                                      // 100%
            7 -> listOf(QuestionType.FILL_BLANK, QuestionType.REVERSE_CHOICE)          // 60/40
            8 -> listOf(QuestionType.FILL_BLANK, QuestionType.REVERSE_CHOICE)          // 50/50
            else -> listOf(QuestionType.REVERSE_CHOICE)                                // T2 6 选项
        }
    }

    /** 优先从单词列表中取，如不足就从后备库补充 */
    private fun getDistractorsForWord(
        correctSlice: String,
        word: WordEntity,
        allWordsList: List<WordEntity>,
        correctWordText: String = "",
        count: Int = 3,
        preferSamePrefix: Boolean = false
    ): List<String> {
        if (count <= 0) return emptyList()
        val defDistractors = mutableListOf<String>()
        val wordDistractors = mutableListOf<String>()

        if (preferSamePrefix && correctWordText.isNotEmpty()) {
            val prefix = correctWordText.take(2)
            val samePrefix = allWordsList
                .filter { it.word != correctWordText && it.word.startsWith(prefix) && it.englishMeaning.isNotBlank() }
                .shuffled()
            val rest = allWordsList
                .filter { it.word != correctWordText && !it.word.startsWith(prefix) && it.englishMeaning.isNotBlank() }
                .shuffled()
            // 首选 samePrefix，然后补充 rest
            val candidates = (samePrefix + rest).take(count)
            wordDistractors.addAll(candidates.map { it.word })
            if (wordDistractors.size < count) {
                val fallbackWordNeed = count - wordDistractors.size
                wordDistractors.addAll(fallbackWords.filter { it != correctWordText && it !in wordDistractors }.take(fallbackWordNeed))
            }
            return wordDistractors.take(count)
        }

        // T1 distractor — 从其他词的定义中选
        var otherDefs = allWordsList
            .filter { it.word != word.word && it.englishMeaning.isNotBlank() }
            .flatMap { w ->
                w.englishMeaning.split("\n").filter { l -> l.isNotBlank() && !l.contains(word.word, ignoreCase = true) }
            }
            .shuffled()

        // 优先选择长度接近的（使选项长度均衡）
        val correctLen = correctSlice.length
        val similarLengths = otherDefs.filter { kotlin.math.abs(it.length - correctLen) <= 10 }
        defDistractors.addAll(similarLengths.take(count))
        if (defDistractors.size < count) {
            val extra = otherDefs.filter { it !in defDistractors }.take(count - defDistractors.size)
            defDistractors.addAll(extra)
        }
        // 后备
        if (defDistractors.size < count) {
            val need = count - defDistractors.size
            defDistractors.addAll(fallbackDistractors.filter { it != correctSlice && it !in defDistractors }.take(need))
        }
        return defDistractors.take(count)
    }

    /** 为当前题型生成选择题选项 */
    private fun generateReviewOptions(type: QuestionType, word: WordEntity, allWordsList: List<WordEntity>, isRetryOptions: Boolean = false): List<String> {
        return when (type) {
            QuestionType.CHOICE -> {
                val correctSlice = word.englishMeaning.split("\n").filter { it.isNotBlank() }.randomOrNull()?.trim() ?: word.englishMeaning.trim()
                if (correctSlice.isBlank()) return emptyList()
                val distractors = getDistractorsForWord(correctSlice, word, allWordsList)
                (distractors + correctSlice).shuffled()
            }
            QuestionType.REVERSE_CHOICE -> {
                val rep = word.repetition
                val totalOptions = if (rep >= 7) 6 else 4
                val correctWord = word.word
                val distractors = getDistractorsForWord(
                    correctSlice = correctWord, word = word,
                    allWordsList = allWordsList, correctWordText = correctWord,
                    count = totalOptions - 1, preferSamePrefix = true
                )
                (distractors + correctWord).shuffled()
            }
            QuestionType.SPELLING, QuestionType.FILL_BLANK -> emptyList()
        }
    }

    /** 检查单词是否有可用的例句用于填空 */
    private fun wordHasUsableSentence(word: WordEntity, sentence: String): Boolean {
        if (sentence.isBlank()) return false
        return buildFillBlankPattern(word.word)?.let { pattern ->
            val count = pattern.findAll(sentence.lowercase()).toList().size
            count == 1
        } ?: false
    }

    /** 获取填空用的 mask 句（下划线，保留变形尾部，去掉word本身的一个实例） */
    private fun maskSentenceForFillBlank(word: WordEntity, sentence: String): String? {
        val pattern = buildFillBlankPattern(word.word) ?: return null
        val match = pattern.find(sentence) ?: return null
        val raw = word.word.lowercase()
        val parts = raw.split(" ")
        if (parts.size == 1) {
            // 单字词：保持现有的变形后缀逻辑
            val suffix = match.groupValues[1]
            val blankText = "_________$suffix"
            return sentence.replaceFirst(pattern, blankText)
        } else {
            // 多词条目（短语动词）
            val blankText = "_________"
            val matchedText = match.groupValues[0]
            return sentence.replaceFirst(pattern, blankText)
        }
    }

    /**
     * 为填空题型构建匹配模式，支持：
     * - 单字词：匹配原形 + 常见变形（ed/ing/s/es/d/n/t/ies）
     * - 多词条目（短语动词）：首词变形 + 其余词原样
     * - 可分离动词：首词变形 + 可选代词 + 其余词
     * 返回 null 表示无法生成有效模式（不产生坏题）。
     */
    private fun buildFillBlankPattern(wordText: String): Regex? {
        val lower = wordText.lowercase().trim()
        if (lower.isBlank()) return null
        val parts = lower.split("\\s+".toRegex())

        return if (parts.size == 1) {
            // 单字词：原形 + 常见变形（包括 -ies→-y, -es, -ed, -ing, -s, -d, -n, -t）
            val escaped = Regex.escape(lower)
            Regex("""\b${escaped}(?:ies|ed|ing|s|es|d|n|t)?\b""", RegexOption.IGNORE_CASE)
        } else {
            // 多词条目（如 "break down", "look up"）
            val first = Regex.escape(parts[0])
            val rest = parts.drop(1).joinToString(" ") { Regex.escape(it) }
            // 匹配：首词变形 + (可选空格 + 代词) + 空格 + 其余词
            // 代词池：it/them/him/her/me/us/this/that/these/those
            val pronoun = "(?:\\s+(?:it|them|him|her|me|us|this|that|these|those))?"
            val suffix = "(?:ies|ed|ing|s|es|d|n|t)?"
            Regex(
                """\b${first}${suffix}${pronoun}\s+${rest}\b""",
                RegexOption.IGNORE_CASE
            )
        }
    }

    // ==================== SM-2 算法 (§4, §5) ====================

    companion object {
        private const val MAX_EF = 3.0
        private const val MIN_EF = 1.3
    }

    /** §4 — 基础间隔表 */
    private fun baseIntervalFor(rep: Int): Double {
        return when (rep) {
            1 -> 1.0
            2 -> 3.0
            3 -> 7.0
            4 -> 14.0
            5 -> 30.0
            6 -> 60.0
            7 -> 90.0
            8 -> 120.0
            9 -> 180.0
            10 -> 270.0
            else -> 365.0 // 最大
        }
    }

    /** §4 — 应用 EF 缩放 */
    private fun scaledInterval(baseDays: Double, rep: Int, ef: Double): Double {
        val scaled = if (rep >= 3) baseDays * ef / 2.5 else baseDays
        return min(scaled, 365.0)
    }

    /** §4 — 抖动 */
    private fun applyFuzz(days: Double): Double {
        return if (days <= 7.0) {
            // 短间隔只向下抖动
            days * (0.85 + Random.nextFloat() * 0.15) // 0.85~1.0
        } else {
            days * (0.85 + Random.nextFloat() * 0.30) // 0.85~1.15
        }
    }

    /** §4 — 答对时 SM-2 更新（首次回答，不是 retry） */
    private fun sm2UpdateCorrect(firstAttempt: Boolean, word: WordEntity): WordEntity {
        if (!firstAttempt) return word  // retry 永不改变 rep/EF

        val newRep = word.repetition + 1
        val baseDays = baseIntervalFor(newRep)
        val ef = min(MAX_EF, word.easinessFactor + 0.1)
        val intervalDays = applyFuzz(scaledInterval(baseDays, newRep, ef))
        val now = System.currentTimeMillis()

        return word.copy(
            repetition = newRep,
            level = min(newRep, 9),
            easinessFactor = ef,
            nextReviewTime = now + (intervalDays * 24 * 60 * 60 * 1000).toLong(),
            lapsedType = null,         // 清除降级标记
            lastReviewTime = now
        )
    }

    /** §5 — 分档降级（首次答错） */
    private fun sm2UpdateWrong(word: WordEntity, failedType: QuestionType): WordEntity {
        val rep = word.repetition
        val newRep = when {
            rep <= 1 -> 0
            rep in 2..3 -> max(0, rep - 1)
            else -> max(1, rep - 2)
        }
        val ef = max(MIN_EF, word.easinessFactor - 0.2)
        val now = System.currentTimeMillis()

        return word.copy(
            repetition = newRep,
            level = min(newRep, 9),
            easinessFactor = ef,
            nextReviewTime = now + 24L * 60 * 60 * 1000,  // 明天
            lapsedType = failedType.id,
            lastReviewTime = now
        )
    }

    /** T3/T4 答案判分 (§6) */
    private fun isTypedAnswerCorrect(input: String, word: WordEntity, allWordsList: List<WordEntity>): Boolean {
        val normalized = input.trim().lowercase()
        val target = word.word.lowercase()

        // 1. 精确匹配
        if (normalized == target) return true

        // 2. 填空的变形形式（句子里用的-ed/-ing/-s/-es）
        val sentence = word.sentence.split("|||").firstOrNull()?.trim() ?: ""
        if (sentence.isNotBlank()) {
            // 尝试在句子中找到原始的变形形式
            val wordPattern = Regex("""\b${Regex.escape(target)}((?:ed|ing|s|es|d|n|t)?)\b""", RegexOption.IGNORE_CASE)
            val match = wordPattern.find(sentence)
            if (match != null) {
                val inflected = target + match.groupValues[1]
                if (normalized == inflected) return true
            }
        }

        // 3. 近 miss（编辑距离 1 且不是另一个词库里的词）
        if (normalized.length >= 5) {
            val otherWords = allWordsList.map { it.word.lowercase() }.toSet() - target
            if (normalized !in otherWords) {
                if (levenshteinDistance(normalized, target) <= 1) return true
            }
        }

        return false
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j
        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
            }
        }
        return dp[m][n]
    }

    // ==================== 复习出题 ====================

    private fun nextQuestion() {
        if (futureStack.isNotEmpty()) {
            _reviewUiState.value = futureStack.removeFirst()
            return
        }

        if (reviewQueue.isEmpty()) {
            _reviewUiState.value = ReviewUiState(isFinished = true)
            return
        }

        val currentTask = reviewQueue.first()

        _reviewUiState.value = ReviewUiState(
            isFinished = false,
            currentWord = currentTask.word,
            questionType = currentTask.type,
            choiceOptions = currentTask.options,
            isRevealed = false,
            isShake = false,
            isRetry = currentTask.retryCount > 0,
            showMyAnswerWasCorrect = (currentTask.type == QuestionType.SPELLING || currentTask.type == QuestionType.FILL_BLANK)
        )
    }

    fun submitAnswer(isCorrect: Boolean) {
        val currentState = _reviewUiState.value
        if (reviewQueue.isEmpty()) return
        val currentTask = reviewQueue.first()

        viewModelScope.launch {
            if (isCorrect) {
                if (currentTask.retryCount == 0) {
                    // 首次答对 → SM-2 升级
                    val updatedWord = sm2UpdateCorrect(firstAttempt = true, currentTask.word)
                    wordDao.insertWord(updatedWord)
                    reviewQueue.removeFirst()
                    _reviewUiState.value = currentState.copy(
                        isRevealed = true,
                        currentWord = updatedWord,
                        correctCount = currentState.correctCount + 1,
                        completedWords = currentState.completedWords + 1
                    )
                } else {
                    // retry 答对 → 不改变 rep/EF/level，移出队列
                    reviewQueue.removeFirst()
                    _reviewUiState.value = currentState.copy(
                        isRevealed = true,
                        correctCount = currentState.correctCount + 1,
                        completedWords = currentState.completedWords + 1
                    )
                }
            } else {
                // 答错
                if (currentTask.retryCount == 0) {
                    // 首次答错 → 降级（仅一次）+ 入队尾重试
                    if (currentTask.word.id !in demotedWordsThisSession) {
                        val failedType = currentTask.type
                        val updatedWord = sm2UpdateWrong(currentTask.word, failedType)
                        wordDao.insertWord(updatedWord)
                        demotedWordsThisSession.add(currentTask.word.id)

                        val retryTask = ReviewTaskState(
                            word = updatedWord,
                            type = failedType,
                            options = generateReviewOptions(failedType, updatedWord, emptyList()),
                            retryCount = 1,
                            failedType = failedType
                        )
                        reviewQueue.removeFirst()
                        reviewQueue.addLast(retryTask)
                        _reviewUiState.value = currentState.copy(
                            isRevealed = true,
                            isShake = true,
                            currentWord = updatedWord,
                            wrongCount = currentState.wrongCount + 1
                        )
                    } else {
                        // 已经降级过，直接移出（理论上不会走到这里）
                        reviewQueue.removeFirst()
                        _reviewUiState.value = currentState.copy(
                            isRevealed = true,
                            isShake = true,
                            wrongCount = currentState.wrongCount + 1,
                            completedWords = currentState.completedWords + 1
                        )
                    }
                } else {
                    // 重试答错 → 回到队列尾继续重试，不降级、不改题型
                    val retryAgain = currentTask.copy(retryCount = currentTask.retryCount + 1)
                    reviewQueue.removeFirst()
                    reviewQueue.addLast(retryAgain)
                    _reviewUiState.value = currentState.copy(
                        isRevealed = true,
                        isShake = true,
                        wrongCount = currentState.wrongCount + 1
                    )
                }
            }
        }
    }

    fun submitTypedAnswer(input: String) {
        val currentState = _reviewUiState.value
        if (reviewQueue.isEmpty()) return
        val currentTask = reviewQueue.first()

        val isCorrect = isTypedAnswerCorrect(input, currentTask.word, allWords.value)

        // 仍通过 submitAnswer 走标准流程
        submitAnswer(isCorrect)
    }

    /** "My answer was correct" — 撤销刚发生的答错判定 */
    fun undoWrongAnswer() {
        val currentState = _reviewUiState.value
        if (reviewQueue.isEmpty()) return
        val currentTask = reviewQueue.first()

        // 只对 retry 错误有意义；反之需要恢复
        // 简单方法：将当前 task 标记为正确并移除
        if (currentTask.retryCount > 0) {
            // 这个 task 是从队尾回来的 retry；把它当作正确
            val updatedWord = currentTask.word
            // 已经降级过了，不需要额外操作，只移出队列
            reviewQueue.removeFirst()
            _reviewUiState.value = currentState.copy(isRevealed = true)
        }
    }

    fun swipeNext() {
        val currentState = _reviewUiState.value
        if (!currentState.isRevealed && !currentState.isFinished) return

        if (!currentState.isFinished) {
            historyStack.addLast(currentState)
        }
        nextQuestion()
    }

    fun swipePrevious() {
        if (historyStack.isEmpty()) return
        val currentState = _reviewUiState.value
        if (!currentState.isFinished) {
            futureStack.addFirst(currentState)
        }
        _reviewUiState.value = historyStack.removeLast()
    }

    // ==================== 数据管理 ====================

    fun batchSaveWords(words: List<String>, onResult: ((Int) -> Unit)? = null) {
        viewModelScope.launch {
            val existingWords = wordDao.getAllWordsSync().map { it.word.lowercase() }.toSet()
            val now = System.currentTimeMillis()
            val dayMs = 24L * 60 * 60 * 1000
            var imported = 0

            words.forEachIndexed { index, wordText ->
                val trimmed = wordText.trim()
                if (trimmed.isBlank() || trimmed.lowercase() in existingWords) return@forEachIndexed

                var englishMeaning = ""
                var chineseMeaning = ""
                var sentence = ""
                var phonetic = ""
                var audioUrl = ""

                try {
                    val result = repository.fetchWordInfo(trimmed)
                    result.onSuccess { data ->
                        // 使用分组释义排序取前3条最佳英文释义
                        val groupedDefs = buildGroupedDefs(data.definitions, parseChineseHintsToList(data.chineseHint))
                        val topDefs = groupedDefs
                            .filter { it.source == "freedict" && it.rawText != "(No dictionary definition found)" }
                            .take(3)
                        if (topDefs.isNotEmpty()) {
                            englishMeaning = topDefs.joinToString("\n") { it.rawText }
                        }
                        chineseMeaning = data.chineseHint
                        sentence = data.exampleSentence
                        phonetic = data.phonetic
                        audioUrl = data.audioUrl
                    }
                } catch (_: Exception) { }

                val dayOffset = index / 20
                val newWord = WordEntity(
                    id = UUID.randomUUID().toString(),
                    word = trimmed,
                    englishMeaning = englishMeaning,
                    chineseMeaning = chineseMeaning,
                    sentence = sentence,
                    note = phonetic,
                    audioUrl = audioUrl,
                    level = 0,
                    nextReviewTime = if (dayOffset == 0) 0L else now + dayOffset * dayMs
                )
                wordDao.insertWord(newWord)
                imported++

                if (index < words.size - 1) {
                    kotlinx.coroutines.delay(200)
                }
            }

            onResult?.invoke(imported)
        }
    }

    fun resetSearch() {
        _searchState.value = SearchState.Idle
    }

    fun updateWord(word: WordEntity) {
        viewModelScope.launch {
            wordDao.updateWord(word)
        }
    }

    fun deleteWord(word: WordEntity) {
        viewModelScope.launch {
            wordDao.deleteWord(word)
        }
    }

    // ==================== 数据导出/导入 ====================

    suspend fun exportWords(): String {
        val words = wordDao.getAllWordsSync()
        return WordExportImport.exportToJson(words)
    }

    suspend fun exportWordPack(packName: String = "My Word Pack"): String {
        val words = wordDao.getAllWordsSync()
        return WordExportImport.exportAsWordPack(words, packName)
    }

    fun importWords(jsonText: String, onResult: (Int) -> Unit) {
        viewModelScope.launch {
            val result = WordExportImport.parseImportJson(jsonText) ?: run {
                onResult(-1)
                return@launch
            }
            var count = 0
            result.toInsert.forEach { ew ->
                wordDao.insertWord(WordExportImport.toEntity(ew))
                count++
            }
            onResult(count)
        }
    }

    // ==================== 词库包导入（预览→确认） ====================

    fun previewWordPack(jsonText: String, existingWords: Set<String>, callback: (WordPackResult?) -> Unit) {
        viewModelScope.launch {
            val result = WordExportImport.parseWordPackJson(jsonText, existingWords)
            callback(result)
        }
    }

    fun confirmImportWordPack(words: List<ExportWord>, dailyNewWords: Int = 20, onResult: (Int) -> Unit) {
        viewModelScope.launch {
            var count = 0
            val now = System.currentTimeMillis()
            val dayMs = 24L * 60 * 60 * 1000
            words.forEachIndexed { index, ew ->
                // 错峰排期：每 dailyNewWords 个词分到一天
                val dayOffset = index / dailyNewWords.coerceAtLeast(1)
                val scheduledTime = if (dayOffset == 0) 0L else now + dayOffset * dayMs
                val entity = WordExportImport.toEntity(ew).copy(nextReviewTime = scheduledTime)
                wordDao.insertWord(entity)
                count++
            }
            onResult(count)
        }
    }
}

class WordViewModelFactory(private val wordDao: WordDao) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(WordViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return WordViewModel(wordDao) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}