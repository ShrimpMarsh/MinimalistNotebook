package com.example.minimalistnotebook.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.minimalistnotebook.data.local.WordEntity
import com.example.minimalistnotebook.ui.QuestionType
import com.example.minimalistnotebook.ui.ReviewUiState
import com.example.minimalistnotebook.ui.theme.*
import com.example.minimalistnotebook.utils.TtsEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ReviewScreen(
    uiState: ReviewUiState,
    onSubmitAnswer: (Boolean) -> Unit,
    onTypedSubmit: (String) -> Unit,
    onUndoWrongAnswer: () -> Unit,
    onSwipeNext: () -> Unit,
    onSwipePrevious: () -> Unit,
    onExit: () -> Unit
) {
    val premiumGradient = Brush.verticalGradient(
        colors = listOf(PremiumBg, GradientBottom)
    )
    val coroutineScope = rememberCoroutineScope()

    val playAudio: () -> Unit = remember(uiState.currentWord?.word) {
        {
            uiState.currentWord?.word?.let { word ->
                if (word.isNotBlank()) {
                    TtsEngine.speak(word)
                }
            }
        }
    }

    // 选择题模式下自动发音 (T1 和 T2 都自动发音)
    LaunchedEffect(uiState.currentWord?.id) {
        if (!uiState.isFinished && uiState.questionType in listOf(QuestionType.CHOICE, QuestionType.REVERSE_CHOICE)) {
            playAudio()
        }
    }

    // 切换题型时重置单词的字号动画状态
    var wordScaleModifier by remember(uiState.questionType, uiState.currentWord?.id) { mutableStateOf(1f) }

    val offsetX = remember { Animatable(0f) }
    val rotationY = remember { Animatable(0f) }

    LaunchedEffect(uiState.isRevealed, uiState.currentWord?.id) {
        if (uiState.isRevealed) {
            rotationY.animateTo(180f, tween(800, easing = FastOutSlowInEasing))
        } else {
            rotationY.snapTo(0f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(premiumGradient)
            .pointerInput(uiState.isRevealed) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        coroutineScope.launch {
                            if (offsetX.value < -150f && uiState.isRevealed) {
                                offsetX.animateTo(-1000f, tween(250))
                                onSwipeNext()
                                offsetX.snapTo(0f)
                            } else if (offsetX.value > 150f) {
                                offsetX.animateTo(1000f, tween(250))
                                onSwipePrevious()
                                offsetX.snapTo(0f)
                            } else {
                                offsetX.animateTo(0f, tween(300, easing = FastOutSlowInEasing))
                            }
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        coroutineScope.launch { offsetX.snapTo(offsetX.value + dragAmount) }
                    }
                )
            }
    ) {
        // 顶部：后退 + 进度条 & 统计
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(top = 48.dp, start = 24.dp, end = 24.dp)
                .zIndex(10f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(Color.White.copy(alpha = 0.6f), CircleShape)
                    .border(1.dp, DeepText.copy(alpha = 0.05f), CircleShape)
                    .clickable { onExit() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Back",
                    tint = DeepText,
                    modifier = Modifier.size(28.dp)
                )
            }

            if (!uiState.isFinished && uiState.totalWords > 0) {
                Column(modifier = Modifier.weight(1f)) {
                    // 进度文字
                    Text(
                        text = "${uiState.completedWords} / ${uiState.totalWords}",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        color = DeepText.copy(alpha = 0.5f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    // 进度条
                    val progress = if (uiState.totalWords > 0)
                        uiState.completedWords.toFloat() / uiState.totalWords.toFloat() else 0f
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(DeepText.copy(alpha = 0.1f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction = progress)
                                .clip(RoundedCornerShape(2.dp))
                                .background(WarmOrange)
                        )
                    }
                }
            }
        }

        if (uiState.isFinished) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 32.dp)) {
                    Text("All Caught Up!", fontSize = 32.sp, fontFamily = FontFamily.Serif, color = DeepText)
                    Spacer(modifier = Modifier.height(24.dp))

                    // 小结卡片
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(CardBg)
                            .border(1.dp, DeepText.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                            .padding(24.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.Start) {
                            Text(
                                "Session Summary",
                                fontSize = 18.sp,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold,
                                color = DeepText
                            )
                            Spacer(modifier = Modifier.height(16.dp))

                            val totalAnswered = uiState.correctCount + uiState.wrongCount
                            val accuracy = if (totalAnswered > 0)
                                "%.0f".format(uiState.correctCount.toFloat() / totalAnswered * 100)
                            else "0"

                            SummaryRow("Words Reviewed", "${uiState.totalWords}")
                            SummaryRow("Correct", "${uiState.correctCount}", valueColor = CorrectGreen)
                            SummaryRow("Wrong", "${uiState.wrongCount}", valueColor = WrongRed)
                            SummaryRow("Accuracy", "$accuracy%")
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.White)
                            .clickable { onExit() }
                            .padding(horizontal = 24.dp, vertical = 12.dp)
                    ) {
                        Text("Back to Dashboard", fontSize = 16.sp, color = DeepText, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            uiState.currentWord?.let { word ->
                val cardModifier = Modifier
                    .fillMaxSize()
                    .padding(top = 110.dp, bottom = 90.dp, start = 24.dp, end = 24.dp)

                Box(
                    modifier = cardModifier
                        .offset(y = 16.dp)
                        .scale(0.92f)
                        .clip(RoundedCornerShape(32.dp))
                        .background(CardBg.copy(alpha = 0.5f))
                )

                Box(
                    modifier = cardModifier
                        .graphicsLayer {
                            this.translationX = offsetX.value
                            this.rotationY = rotationY.value
                            if (uiState.isRevealed) {
                                this.rotationZ = offsetX.value / 35f
                            }
                            cameraDistance = 16f * density
                        }
                ) {
                    if (rotationY.value <= 90f) {
                        ReviewFrontCard(word, uiState, playAudio, onSubmitAnswer, onTypedSubmit, onUndoWrongAnswer)
                    } else {
                        Box(modifier = Modifier.fillMaxSize().graphicsLayer { this.rotationY = 180f }) {
                            ReviewBackCard(word, playAudio)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 32.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                if (uiState.isRevealed) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 40.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HandDrawnArrow(isLeft = true)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Swipe next", fontSize = 20.sp, fontFamily = FontFamily.Cursive, color = DeepText.copy(alpha = 0.65f))
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Swipe back", fontSize = 20.sp, fontFamily = FontFamily.Cursive, color = DeepText.copy(alpha = 0.65f))
                            Spacer(modifier = Modifier.width(8.dp))
                            HandDrawnArrow(isLeft = false)
                        }
                    }
                } else {
                    // 答题时底栏保持空白，提示已上移到卡片顶部
                }
            }
        }
    }
}

@Composable
fun HandDrawnArrow(isLeft: Boolean) {
    val arrowColor = DeepText.copy(alpha = 0.55f)
    Canvas(modifier = Modifier.size(32.dp, 12.dp)) {
        val path = Path().apply {
            if (isLeft) {
                moveTo(size.width, size.height / 2 + 2f)
                quadraticTo(size.width / 2, size.height / 2 - 4f, 0f, size.height / 2)
                moveTo(8f, size.height / 2 - 5f)
                lineTo(0f, size.height / 2)
                lineTo(6f, size.height / 2 + 6f)
            } else {
                moveTo(0f, size.height / 2 - 2f)
                quadraticTo(size.width / 2, size.height / 2 + 4f, size.width, size.height / 2)
                moveTo(size.width - 8f, size.height / 2 - 5f)
                lineTo(size.width, size.height / 2)
                lineTo(size.width - 6f, size.height / 2 + 6f)
            }
        }
        drawPath(
            path = path,
            color = arrowColor,
            style = Stroke(
                width = 1.2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
fun ReviewFrontCard(
    word: WordEntity,
    uiState: ReviewUiState,
    playAudio: () -> Unit,
    onSubmit: (Boolean) -> Unit,
    onTypedSubmit: (String) -> Unit,
    onUndoWrongAnswer: () -> Unit
) {
    var selectedOption by remember(word.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val shakeOffset = remember { Animatable(0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(32.dp))
            .background(CardBg)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (uiState.questionType) {
            QuestionType.CHOICE -> ChoiceQuestionContent(word, uiState, playAudio, selectedOption, shakeOffset, scope, onSubmit) { selectedOption = it }
            QuestionType.REVERSE_CHOICE -> ReverseChoiceContent(word, uiState, playAudio, selectedOption, shakeOffset, scope, onSubmit) { selectedOption = it }
            QuestionType.SPELLING -> SpellingContent(word, uiState, playAudio, shakeOffset, scope, onSubmit, onTypedSubmit, onUndoWrongAnswer, isFillBlank = false)
            QuestionType.FILL_BLANK -> SpellingContent(word, uiState, playAudio, shakeOffset, scope, onSubmit, onTypedSubmit, onUndoWrongAnswer, isFillBlank = true)
        }
    }
}

// ==================== T1: Forward Choice ====================

@Composable
fun ChoiceQuestionContent(
    word: WordEntity,
    uiState: ReviewUiState,
    playAudio: () -> Unit,
    selectedOption: String?,
    shakeOffset: Animatable<Float, AnimationVector1D>,
    scope: CoroutineScope,
    onSubmit: (Boolean) -> Unit,
    onSelect: (String?) -> Unit
) {
    // 单词居中，可点击发声，字号适中（30sp），不抢视线
    Text(
        word.word,
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Serif,
        color = DeepText,
        style = TextStyle(hyphens = Hyphens.Auto),
        modifier = Modifier.clickable { playAudio() }
    )
    if (word.note.isNotBlank()) {
        Spacer(modifier = Modifier.height(6.dp))
        Text(word.note, fontSize = 16.sp, color = DeepText.copy(alpha = 0.5f), fontFamily = FontFamily.Serif)
    }
    Spacer(modifier = Modifier.height(28.dp))

    // 任务说明——天然分割线
    Text(
        text = "Select the correct definition",
        fontSize = 16.sp,
        color = DeepText.copy(alpha = 0.55f),
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal
    )
    Spacer(modifier = Modifier.height(24.dp))

    uiState.choiceOptions.forEach { option ->
        val isCorrect = word.englishMeaning.split("\n").map { it.trim() }.contains(option.trim())
        val isSelected = option == selectedOption

        val bgColor = when {
            selectedOption != null && isCorrect -> CorrectGreen.copy(alpha = 0.15f)
            isSelected && !isCorrect -> WrongRed.copy(alpha = 0.15f)
            else -> Color.White
        }

        val textColor = when {
            selectedOption != null && isCorrect -> CorrectGreen
            isSelected && !isCorrect -> WrongRed
            else -> DeepText
        }

        val modifierOffset = if (isSelected && !isCorrect) shakeOffset.value else 0f

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .offset(x = modifierOffset.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(bgColor)
                .border(
                    width = 1.dp,
                    color = if (bgColor != Color.White) textColor.copy(alpha = 0.5f) else Color.Transparent,
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable(enabled = selectedOption == null) {
                    onSelect(option)
                    if (isCorrect) {
                        playAudio()
                    }
                    scope.launch {
                        if (!isCorrect) {
                            shakeOffset.animateTo(15f, tween(50))
                            shakeOffset.animateTo(-15f, tween(50))
                            shakeOffset.animateTo(15f, tween(50))
                            shakeOffset.animateTo(0f, tween(50))
                        }
                        delay(800)
                        onSubmit(isCorrect)
                    }
                }
                .padding(20.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            // 去掉词性前缀着色：统一显示纯释义文本
            val displayText = option.trim()
            Text(
                text = displayText,
                fontSize = 15.sp,
                fontFamily = FontFamily.Serif,
                color = textColor,
                lineHeight = 22.sp,
                textAlign = TextAlign.Start,
                style = TextStyle(hyphens = Hyphens.Auto)
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))
    Text(
        text = "I forget",
        fontSize = 15.sp,
        fontFamily = FontFamily.Serif,
        color = DeepText.copy(alpha = 0.7f),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = selectedOption == null) {
                onSelect("forget")
                scope.launch {
                    delay(500)
                    onSubmit(false)
                }
            }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

// ==================== T2: Reverse Choice ====================

@Composable
fun ReverseChoiceContent(
    word: WordEntity,
    uiState: ReviewUiState,
    playAudio: () -> Unit,
    selectedOption: String?,
    shakeOffset: Animatable<Float, AnimationVector1D>,
    scope: CoroutineScope,
    onSubmit: (Boolean) -> Unit,
    onSelect: (String?) -> Unit
) {
    // 显示定义作为提示（去掉词性前缀）
    val hintDef = word.englishMeaning.split("\n")
        .firstOrNull { it.isNotBlank() }?.trim()
        ?.replace(Regex("^\\([a-zA-Z]+\\)\\s*"), "") ?: word.englishMeaning.trim()

    Text(
        text = hintDef,
        fontSize = 18.sp,
        fontFamily = FontFamily.Serif,
        color = DeepText,
        lineHeight = 26.sp,
        textAlign = TextAlign.Start,
        style = TextStyle(hyphens = Hyphens.Auto),
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(modifier = Modifier.height(20.dp))

    Text(
        text = "Select the correct word",
        fontSize = 16.sp,
        color = DeepText.copy(alpha = 0.55f),
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal
    )
    Spacer(modifier = Modifier.height(24.dp))

    // 选项：单词（点击可发音）
    val totalOptions = uiState.choiceOptions.size
    uiState.choiceOptions.forEach { option ->
        val isCorrect = option.trim().equals(word.word, ignoreCase = true)
        val isSelected = option == selectedOption

        val bgColor = when {
            selectedOption != null && isCorrect -> CorrectGreen.copy(alpha = 0.15f)
            isSelected && !isCorrect -> WrongRed.copy(alpha = 0.15f)
            else -> Color.White
        }

        val textColor = when {
            selectedOption != null && isCorrect -> CorrectGreen
            isSelected && !isCorrect -> WrongRed
            else -> DeepText
        }

        val modifierOffset = if (isSelected && !isCorrect) shakeOffset.value else 0f

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .offset(x = modifierOffset.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(bgColor)
                .border(
                    width = 1.dp,
                    color = if (bgColor != Color.White) textColor.copy(alpha = 0.5f) else DeepText.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable(enabled = selectedOption == null) {
                    onSelect(option)
                    if (isCorrect) {
                        playAudio()
                    }
                    scope.launch {
                        if (!isCorrect) {
                            shakeOffset.animateTo(15f, tween(50))
                            shakeOffset.animateTo(-15f, tween(50))
                            shakeOffset.animateTo(15f, tween(50))
                            shakeOffset.animateTo(0f, tween(50))
                        }
                        delay(800)
                        onSubmit(isCorrect)
                    }
                }
                .padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = option.trim(),
                fontSize = if (totalOptions <= 4) 18.sp else 16.sp,
                fontFamily = FontFamily.Serif,
                color = textColor,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Start,
                style = TextStyle(hyphens = Hyphens.Auto)
            )
        }
    }

    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "I forget",
        fontSize = 15.sp,
        fontFamily = FontFamily.Serif,
        color = DeepText.copy(alpha = 0.7f),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = selectedOption == null) {
                onSelect("forget")
                scope.launch {
                    delay(500)
                    onSubmit(false)
                }
            }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
fun SpellingContent(
    word: WordEntity,
    uiState: ReviewUiState,
    playAudio: () -> Unit,
    shakeOffset: Animatable<Float, AnimationVector1D>,
    scope: CoroutineScope,
    onSubmit: (Boolean) -> Unit,
    onTypedSubmit: (String) -> Unit,
    onUndoWrongAnswer: () -> Unit,
    isFillBlank: Boolean
) {
    var inputText by remember(word.id) { mutableStateOf("") }
    var evaluatedCorrect by remember(word.id) { mutableStateOf<Boolean?>(null) }
    var showMyAnswerWasCorrect by remember(word.id) { mutableStateOf(false) }

    // 判断实际题型（是否真的有可用例句填空）
    val parsedSentence = word.sentence.split("|||").firstOrNull()?.trim() ?: ""
    val actualFillBlank = isFillBlank && parsedSentence.contains(word.word, ignoreCase = true)

    val title = if (actualFillBlank) "Fill in the blank" else "Spell the word"
    val instruction = if (actualFillBlank) "Type the missing word in the sentence" else "Type the word that matches this definition"

    Text(
        text = instruction,
        fontSize = 16.sp,
        color = DeepText.copy(alpha = 0.55f),
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal
    )
    Spacer(modifier = Modifier.height(24.dp))

    if (actualFillBlank) {
        // 填空模式：显示带空格的句子
        val maskedSentence = parsedSentence.replace("(?i)${Regex.escape(word.word)}".toRegex(), "_________")
        Text(
            text = maskedSentence,
            fontSize = 18.sp,
            fontFamily = FontFamily.Serif,
            color = DeepText,
            lineHeight = 28.sp,
            textAlign = TextAlign.Center,
            style = TextStyle(hyphens = Hyphens.Auto)
        )
    } else {
        // 拼写模式：显示一个随机释义作为提示（去掉词性前缀）
        val hint = remember(word.id) {
            word.englishMeaning.split("\n")
                .filter { it.isNotBlank() }
                .randomOrNull()?.trim()
                ?.replace(Regex("^\\([a-zA-Z]+\\)\\s*"), "") ?: word.chineseMeaning
        }

        Text(
            text = hint,
            fontSize = 18.sp,
            fontFamily = FontFamily.Serif,
            color = DeepText,
            lineHeight = 28.sp,
            textAlign = TextAlign.Center,
            style = TextStyle(hyphens = Hyphens.Auto)
        )

        // 首字母提示（拼写模式）
        if (!isFillBlank && word.word.length >= 3) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "First letter: \"${word.word.first().uppercase()}\"",
                fontSize = 14.sp,
                fontFamily = FontFamily.Serif,
                color = WarmOrange.copy(alpha = 0.6f),
                letterSpacing = 2.sp
            )
        }
    }

    Spacer(modifier = Modifier.height(48.dp))

    val bgColor = when (evaluatedCorrect) {
        true -> CorrectGreen.copy(alpha = 0.15f)
        false -> WrongRed.copy(alpha = 0.15f)
        null -> Color.White
    }

    val textColor = when (evaluatedCorrect) {
        true -> CorrectGreen
        false -> WrongRed
        null -> DeepText
    }

    val modifierOffset = if (evaluatedCorrect == false) shakeOffset.value else 0f

    BasicTextField(
        value = inputText,
        onValueChange = { if (evaluatedCorrect == null) inputText = it },
        textStyle = TextStyle(
            fontSize = 24.sp,
            fontFamily = FontFamily.Serif,
            color = textColor,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp
        ),
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .offset(x = modifierOffset.dp)
            .background(bgColor, RoundedCornerShape(16.dp))
            .border(
                width = 1.dp,
                color = if (bgColor != Color.White) textColor.copy(alpha = 0.5f) else DeepText.copy(alpha = 0.15f),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(20.dp),
        decorationBox = { innerTextField ->
            Box(contentAlignment = Alignment.Center) {
                if (inputText.isEmpty()) {
                    Text(
                        text = "Type your answer",
                        color = DeepText.copy(alpha = 0.3f),
                        fontSize = 16.sp,
                        fontFamily = FontFamily.Serif
                    )
                }
                innerTextField()
            }
        }
    )

    Spacer(modifier = Modifier.height(24.dp))

    // Submit 按钮
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (inputText.isNotBlank() && evaluatedCorrect == null) DeepText else DeepText.copy(alpha = 0.1f))
            .clickable(enabled = inputText.isNotBlank() && evaluatedCorrect == null) {
                onTypedSubmit(inputText.trim())
                evaluatedCorrect = true
                playAudio()
            }
            .padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Submit",
            color = if (inputText.isNotBlank() && evaluatedCorrect == null) Color.White else DeepText.copy(alpha = 0.3f),
            fontSize = 16.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold
        )
    }

    // 显示 "My answer was correct" 按钮（仅当 typed answer 在 retry 时）
    if (uiState.showMyAnswerWasCorrect && evaluatedCorrect == null && uiState.isRetry) {
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(WarmOrange.copy(alpha = 0.1f))
                .border(1.dp, WarmOrange.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                .clickable {
                    onUndoWrongAnswer()
                }
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "My answer was correct",
                fontSize = 14.sp,
                fontFamily = FontFamily.Serif,
                color = WarmOrange,
                fontWeight = FontWeight.Bold
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    // 标准 "I forget" 按钮
    val forgetEnabled = evaluatedCorrect == null
    Text(
        text = "I forget",
        fontSize = 15.sp,
        fontFamily = FontFamily.Serif,
        color = DeepText.copy(alpha = if (forgetEnabled) 0.7f else 0.2f),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = forgetEnabled) {
                evaluatedCorrect = false
                inputText = word.word

                scope.launch {
                    delay(800)
                    onSubmit(false)
                }
            }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
fun ReviewBackCard(word: WordEntity, playAudio: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(32.dp))
            .background(CardBg)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 48.dp, horizontal = 24.dp)
    ) {
        Text(
            word.word,
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Serif,
            color = DeepText,
            style = TextStyle(hyphens = Hyphens.Auto),
            modifier = Modifier.clickable { playAudio() }
        )
        if (word.note.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(word.note, fontSize = 16.sp, color = DeepText.copy(alpha = 0.5f), fontFamily = FontFamily.Serif)
        }
        Spacer(modifier = Modifier.height(24.dp))

        Text(word.englishMeaning, fontSize = 18.sp, fontFamily = FontFamily.Serif, color = DeepText, lineHeight = 26.sp, style = TextStyle(hyphens = Hyphens.Auto))
        Spacer(modifier = Modifier.height(32.dp))

        val parts = word.sentence.split("|||")
        val example = parts.getOrNull(0)?.takeIf { it.isNotBlank() }
        val note = parts.getOrNull(1)?.takeIf { it.isNotBlank() }

        if (example != null) {
            Row {
                Box(modifier = Modifier.width(3.dp).height(24.dp).background(WarmOrange, RoundedCornerShape(1.dp)))
                Spacer(modifier = Modifier.width(12.dp))
                Text(example, fontSize = 16.sp, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, color = DeepText.copy(alpha = 0.7f), lineHeight = 24.sp, style = TextStyle(hyphens = Hyphens.Auto))
            }
            Spacer(modifier = Modifier.height(24.dp))
        }

        if (note != null) {
            Text("Note: $note", fontSize = 15.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.8f))
            Spacer(modifier = Modifier.height(24.dp))
        }

        Spacer(modifier = Modifier.weight(1f, fill = false))
        Spacer(modifier = Modifier.height(32.dp))

        if (word.chineseMeaning.isNotBlank()) {
            com.example.minimalistnotebook.ui.components.ScratchOffHint(
                hintText = word.chineseMeaning,
                onHintChange = { }
            )
        }
    }
}

/** Phase 3.3: 结束小结的一行数据 */
@Composable
private fun SummaryRow(label: String, value: String, valueColor: Color = DeepText) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontFamily = FontFamily.Serif,
            color = DeepText.copy(alpha = 0.6f)
        )
        Text(
            text = value,
            fontSize = 15.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}