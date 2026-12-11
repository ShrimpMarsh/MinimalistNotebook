package com.example.minimalistnotebook.ui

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

sealed class SearchState {
    object Idle : SearchState()
    object Loading : SearchState()
    data class Success(
        val word: String,
        val phonetic: String,
        val definitions: List<String>,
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
    val showMyAnswerWasCorrect: Boolean = false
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
    val candidateDefs: List<String> = emptyList()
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

                val success = SearchState.Success(
                    word = data.word,
                    phonetic = data.phonetic,
                    definitions = data.definitions,
                    chineseHint = data.chineseHint,
                    sentence = data.exampleSentence,
                    audioUrl = data.audioUrl,
                    sourceDetails = data.sourceDetails,
                    isFallbackAllEmpty = isFallback
                )
                _searchState.value = success
                val topDefs = data.definitions
                    .filter { it != "(No dictionary definition found)" }
                    .take(5)
                val defaultSelected = topDefs.take(3)
                val newForm = WordFormState(
                    word = data.word,
                    phonetic = data.phonetic,
                    englishMeaning = defaultSelected.joinToString("\n"),
                    chineseHint = data.chineseHint,
                    sentence = data.exampleSentence,
                    audioUrl = data.audioUrl,
                    candidateDefs = topDefs
                )
                Log.d("WordVM_SEARCH", "searchWord: setting formState word='${newForm.word}'")
                _formState.value = newForm
            }.onFailure { error ->
                Log.d("WordVM_SEARCH", "searchWord: FAILURE - message='${error.message}'")
                _searchState.value = SearchState.Error(error.message ?: "Unknown Error")
            }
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

    // ==================== 复习队列初始化 (§8) ====================

    fun initReviewQueue(allWords: List<WordEntity>) {
        val now = System.currentTimeMillis() - 10_000L  // 给 10 秒缓冲容差

        val defWords = allWords.filter { it.englishMeaning.isNotBlank() }

        // §8: 最逾期优先
        val overdueWords = defWords.filter { it.nextReviewTime <= now }
            .sortedBy { it.nextReviewTime }

        // §8: 10 词一组 shuffle
        val tenBlockShuffle = overdueWords.chunked(10).flatMap { chunk -> chunk.shuffled() }

        // §8: 每天最多 20 个新词 (rep=0)
        val newWords = mutableListOf<WordEntity>()
        val reviewWords = mutableListOf<WordEntity>()
        var newWordCount = 0
        for (w in tenBlockShuffle) {
            if (w.repetition == 0 && newWordCount < 20) {
                newWords.add(w)
                newWordCount++
            } else if (w.repetition == 0) {
                // 超过 20 个新词，移到最后一天 → 仍然显示但延迟到队列末尾
                reviewWords.add(w)
            } else {
                reviewWords.add(w)
            }
        }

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
        // 要求例句包含单词的全词匹配（允许派生形式）
        val wordPattern = word.word.lowercase()
        val sentenceLower = sentence.lowercase()
        // 查找单词（作为完整单词，允许后接 -ed/-ing/-s/-es）
        val regex = Regex("""\b${Regex.escape(wordPattern)}(?:ed|ing|s|es|d|n|t)?\b""")
        val matches = regex.findAll(sentenceLower).toList()
        // 要求出现且只出现一次
        return matches.size == 1
    }

    /** 获取填空用的 maSK 句（下单划线，保留变形尾部和去掉word本身的一个实例） */
    private fun maskSentenceForFillBlank(word: WordEntity, sentence: String): String? {
        val lowerWord = word.word.lowercase()
        val wordPattern = Regex("""\b${Regex.escape(lowerWord)}((?:ed|ing|s|es|d|n|t)?)\b""", RegexOption.IGNORE_CASE)
        val match = wordPattern.find(sentence)
        if (match == null) return null
        val suffix = match.groupValues[1]  // e.g. "ed", "ing"
        val blankText = "_________$suffix"
        return sentence.replaceFirst(wordPattern, blankText)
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
                    _reviewUiState.value = currentState.copy(isRevealed = true, currentWord = updatedWord)
                } else {
                    // retry 答对 → 不改变 rep/EF/level，移出队列
                    reviewQueue.removeFirst()
                    _reviewUiState.value = currentState.copy(isRevealed = true)
                }
            } else {
                // 答错
                if (currentTask.retryCount == 0) {
                    // 首次答错 → 降级 + 入队尾重试
                    if (currentTask.word.id !in demotedWordsThisSession) {
                        val failedType = currentTask.type
                        val updatedWord = sm2UpdateWrong(currentTask.word, failedType)
                        wordDao.insertWord(updatedWord)
                        demotedWordsThisSession.add(currentTask.word.id)

                        // 构造重试任务
                        val retryType = failedType
                        val retryOptions = generateReviewOptions(retryType, updatedWord, emptyList())
                        val retryTask = ReviewTaskState(
                            word = updatedWord,
                            type = retryType,
                            options = retryOptions,
                            retryCount = 1,
                            failedType = failedType
                        )
                        reviewQueue.removeFirst()
                        reviewQueue.addLast(retryTask)
                        _reviewUiState.value = currentState.copy(isRevealed = true, isShake = true, currentWord = updatedWord)
                    } else {
                        // 已经在本 session 被降级过（不可能，因为首次答错才会标记）
                        reviewQueue.removeFirst()
                        _reviewUiState.value = currentState.copy(isRevealed = true, isShake = true)
                    }
                } else if (currentTask.retryCount == 1) {
                    // 第一次重试也答错 → 用 T1（最简单的）再试一次
                    val t1Options = generateReviewOptions(QuestionType.CHOICE, currentTask.word, allWords.value)
                    val retryAgain = currentTask.copy(
                        retryCount = 2,
                        type = QuestionType.CHOICE,
                        options = t1Options
                    )
                    reviewQueue.removeFirst()
                    reviewQueue.addLast(retryAgain)
                    _reviewUiState.value = currentState.copy(isRevealed = true, isShake = true)
                } else {
                    // 第二次重试答错 → 移出队列，下次复习 1 天
                    val updatedWord = currentTask.word.copy(
                        nextReviewTime = System.currentTimeMillis() + 24L * 60 * 60 * 1000
                    )
                    wordDao.insertWord(updatedWord)
                    reviewQueue.removeFirst()
                    _reviewUiState.value = currentState.copy(isRevealed = true, isShake = true, currentWord = updatedWord)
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

    fun batchSaveWords(words: List<String>) {
        viewModelScope.launch {
            words.forEach { wordText ->
                val newWord = WordEntity(
                    id = UUID.randomUUID().toString(),
                    word = wordText,
                    englishMeaning = "",
                    chineseMeaning = "",
                    sentence = "",
                    note = "",
                    audioUrl = "",
                    level = 0,
                    nextReviewTime = 0L
                )
                wordDao.insertWord(newWord)
            }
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

    fun confirmImportWordPack(words: List<ExportWord>, onResult: (Int) -> Unit) {
        viewModelScope.launch {
            var count = 0
            words.forEach { ew ->
                wordDao.insertWord(WordExportImport.toEntity(ew))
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