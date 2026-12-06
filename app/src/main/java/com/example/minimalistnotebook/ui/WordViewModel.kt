package com.example.minimalistnotebook.ui

import android.util.Log
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.minimalistnotebook.data.WordExportImport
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
        /** 双源查询状态详情，用户知道哪个源有数据哪个没有 */
        val sourceDetails: Map<String, SourceDetail> = emptyMap(),
        /** 是否所有源都查不到有效数据 */
        val isFallbackAllEmpty: Boolean = false
    ) : SearchState()
    data class Error(val message: String) : SearchState()
}

enum class QuestionType {
    CHOICE,
    SPELLING,
    FILL_BLANK
}

data class ReviewUiState(
    val isFinished: Boolean = false,
    val currentWord: WordEntity? = null,
    val questionType: QuestionType = QuestionType.CHOICE,
    val choiceOptions: List<String> = emptyList(),
    val isRevealed: Boolean = false,
    val isShake: Boolean = false
)

data class ReviewTask(
    val word: WordEntity,
    val type: QuestionType,
    val options: List<String>,
    var isFailed: Boolean = false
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
    /** 查词成功后推荐的候选释义列表（用户可选择性勾选） */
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

    // ========== 表单状态（用户编辑区，与搜索解耦） ==========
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

    private val _reviewUiState = MutableStateFlow(ReviewUiState())
    val reviewUiState: StateFlow<ReviewUiState> = _reviewUiState.asStateFlow()

    private val reviewQueue = ArrayDeque<ReviewTask>()
    private val historyStack = ArrayDeque<ReviewUiState>()
    private val futureStack = ArrayDeque<ReviewUiState>()
    private val previousAnswerIndex = mutableMapOf<String, Int>()

    // ==================== 表单操作 ====================

    /** 更新表单状态 */
    fun updateForm(form: WordFormState) {
        _formState.value = form
    }

    /** 清空表单 */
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
                // 候选推荐释义：取前 5 条最常用的
                val topDefs = data.definitions
                    .filter { it != "(No dictionary definition found)" }
                    .take(5)
                // 默认选中前 3 条最常用释义（智能推荐预选）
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

    /** 从当前表单状态保存词条 */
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

    // ==================== 复习 ====================

    fun initReviewQueue(allWords: List<WordEntity>) {
        val now = System.currentTimeMillis()
        val dueWords = allWords.filter { it.nextReviewTime <= now }.shuffled()

        reviewQueue.clear()
        historyStack.clear()
        futureStack.clear()
        previousAnswerIndex.clear()

        val tasks = dueWords.map { word ->
            val type = determineQuestionType(word.level)
            val options = if (type == QuestionType.CHOICE) generateOptions(word, allWords) else emptyList()
            ReviewTask(word, type, options)
        }
        reviewQueue.addAll(tasks)

        nextQuestion()
    }

    private fun generateOptions(word: WordEntity, allWordsList: List<WordEntity>): List<String> {
        val correctSlice = word.englishMeaning.split("\n").filter { it.isNotBlank() }.randomOrNull()?.trim() ?: word.englishMeaning.trim()

        var distractors = allWordsList
            .filter { it.word != word.word && it.englishMeaning.isNotBlank() }
            .shuffled()
            .take(3)
            .map { w -> w.englishMeaning.split("\n").filter { it.isNotBlank() }.randomOrNull()?.trim() ?: w.englishMeaning.trim() }

        if (distractors.size < 3) {
            val needed = 3 - distractors.size
            val extraDistractors = fallbackDistractors
                .filter { it != correctSlice && !distractors.contains(it) }
                .shuffled()
                .take(needed)
            distractors = distractors + extraDistractors
        }
        return (distractors + correctSlice).shuffled()
    }

    private fun determineQuestionType(level: Int): QuestionType {
        return when {
            level <= 2 -> QuestionType.CHOICE
            level <= 4 -> QuestionType.SPELLING
            level in 5..8 -> {
                if (Random.nextInt(100) < 70) QuestionType.FILL_BLANK else QuestionType.SPELLING
            }
            else -> QuestionType.CHOICE
        }
    }

    // ==================== SM-2 算法 ====================

    /** SM-2 增强版：fuzz 抖动 + 答错部分保留 */
    private fun sm2Update(word: WordEntity, isCorrect: Boolean): WordEntity {
        val ef = word.easinessFactor
        val rep = word.repetition

        if (!isCorrect) {
            // 答错
            val newEf = max(1.3, ef - 0.2)

            // 🌟 答错部分保留：如果之前连续答对 ≥3 次，间隔不完全归零
            val nextTime = if (rep >= 3) {
                // 保留一些记忆：取 1~3 天的随机间隔
                val partialDays = 1 + (kotlin.random.Random.nextFloat() * 2.0) // 1~3 天
                System.currentTimeMillis() + (partialDays * 24 * 60 * 60 * 1000).toLong()
            } else {
                System.currentTimeMillis() + (1L * 24 * 60 * 60 * 1000) // 1天后
            }

            return word.copy(
                easinessFactor = newEf,
                repetition = 0,
                level = 0,
                nextReviewTime = nextTime
            )
        }

        // 答对
        val newRep = rep + 1
        val intervalDays = when (newRep) {
            1 -> 1.0       // 第一次正确 → 1天
            2 -> 6.0       // 第二次正确 → 6天
            else -> {
                // 第三次起：前间隔 * EF
                val prevInterval = when (newRep - 1) {
                    1 -> 1.0
                    2 -> 6.0
                    else -> {
                        val prevPrevInterval = when (newRep - 2) {
                            1 -> 1.0; 2 -> 6.0
                            else -> 6.0 * ef
                        }
                        prevPrevInterval * ef
                    }
                }
                prevInterval * ef
            }
        }

        // 🌟 Fuzz 抖动：±15% 随机扰动，防止同级词扎堆到期
        val fuzzFactor = 0.85 + kotlin.random.Random.nextFloat() * 0.40 // 0.85 ~ 1.25
        val fuzzedInterval = intervalDays * fuzzFactor

        val newEf = max(1.3, ef + 0.1)
        val nextTime = System.currentTimeMillis() + (fuzzedInterval * 24 * 60 * 60 * 1000).toLong()
        val newLevel = minOf(newRep, 9)

        return word.copy(
            easinessFactor = newEf,
            repetition = newRep,
            level = newLevel,
            nextReviewTime = nextTime
        )
    }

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
        val displayOptions = if (currentTask.type == QuestionType.CHOICE && currentTask.isFailed) {
            currentTask.options.shuffled()
        } else {
            currentTask.options
        }

        _reviewUiState.value = ReviewUiState(
            isFinished = false,
            currentWord = currentTask.word,
            questionType = currentTask.type,
            choiceOptions = displayOptions,
            isRevealed = false,
            isShake = false
        )
    }

    fun submitAnswer(isCorrect: Boolean) {
        val currentState = _reviewUiState.value
        if (reviewQueue.isEmpty()) return
        val currentTask = reviewQueue.first()

        viewModelScope.launch {
            if (isCorrect) {
                val updatedWord = sm2Update(currentTask.word, true)
                wordDao.insertWord(updatedWord)
                reviewQueue.removeFirst()
                _reviewUiState.value = currentState.copy(isRevealed = true, currentWord = updatedWord)
            } else {
                // 答错：强制1天后再复习，应用 SM-2 重置
                val updatedWord = sm2Update(currentTask.word, false)
                wordDao.insertWord(updatedWord)
                currentTask.isFailed = true
                // 更新 task 中的 word 引用
                reviewQueue.removeFirst()
                reviewQueue.addLast(currentTask)
                _reviewUiState.value = currentState.copy(isRevealed = true, isShake = true)
            }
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

    /** 导入 Starter Pack 完整词条 */
    fun importStarterPack(jsonText: String) {
        viewModelScope.launch {
            try {
                val arr = org.json.JSONArray(jsonText)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val wordText = obj.optString("word", "").trim()
                    if (wordText.isBlank()) continue
                    val newWord = WordEntity(
                        id = UUID.randomUUID().toString(),
                        word = wordText,
                        englishMeaning = obj.optString("englishMeaning", ""),
                        chineseMeaning = obj.optString("chineseMeaning", ""),
                        sentence = obj.optString("sentence", ""),
                        note = "",
                        audioUrl = "",
                        level = 0,
                        nextReviewTime = 0L
                    )
                    wordDao.insertWord(newWord)
                }
            } catch (e: Exception) {
                Log.e("WordVM", "importStarterPack failed", e)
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