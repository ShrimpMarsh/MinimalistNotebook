package com.example.minimalistnotebook.ui.screens

import android.util.Log
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.minimalistnotebook.data.repository.SourceDetail
import com.example.minimalistnotebook.data.repository.SourceStatus
import com.example.minimalistnotebook.ui.GroupedDef
import com.example.minimalistnotebook.ui.SearchState
import com.example.minimalistnotebook.ui.WordFormState
import com.example.minimalistnotebook.ui.components.BatchTextSheet
import com.example.minimalistnotebook.ui.theme.*
import com.example.minimalistnotebook.utils.createImageUri
import com.example.minimalistnotebook.utils.processOcrImage

private val bgGradient = Brush.verticalGradient(
    colors = listOf(PremiumBg, GradientBottom)
)

@Composable
fun AddWordScreen(
    searchState: SearchState,
    formState: WordFormState,
    onSearch: (String) -> Unit,
    onUpdateForm: (WordFormState) -> Unit,
    onSave: () -> Unit,
    onBatchSave: (List<String>) -> Unit,
    onLoadWordPack: () -> Unit,
    onImportTxt: () -> Unit = {},
    onBack: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val context = LocalContext.current
    var showBatchSheet by remember { mutableStateOf(false) }
    var showOcrMenu by remember { mutableStateOf(false) }
    var batchInitialText by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    // 追踪上次搜索的文本，防止用户在输入框点击时光标变化清空已填充的表单
    var lastSearchText by remember { mutableStateOf("") }
    // 是否有搜索结果（用于控制导入按钮的显示/隐藏）
    val hasResults = searchState is SearchState.Success || searchState is SearchState.Error

    // 搜索成功后填充表单，搜索失败时保留输入词
    LaunchedEffect(searchState) {
        when (searchState) {
            is SearchState.Success -> {
                Log.d("AddWordScreen", "LaunchedEffect: Success - word='${searchState.word}', filling form")
                lastSearchText = searchState.word
                val topDefs = searchState.groupedDefs
                    .filter { it.rawText != "(No dictionary definition found)" }
                    .take(8)
                val defaultSelected = topDefs.take(3).map { it.rawText }
                onUpdateForm(WordFormState(
                    word = searchState.word,
                    phonetic = searchState.phonetic,
                    englishMeaning = defaultSelected.joinToString("\n"),
                    chineseHint = searchState.chineseHint,
                    sentence = searchState.sentence,
                    audioUrl = searchState.audioUrl,
                    candidateDefs = topDefs.map { it.rawText },
                    candidateGroupedDefs = topDefs
                ))
            }
            is SearchState.Error -> {
                if (formState.word.isBlank()) {
                    Log.d("AddWordScreen", "LaunchedEffect: Error - filling form with inputText='$inputText'")
                    onUpdateForm(WordFormState(word = inputText))
                }
            }
            else -> {}
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            Toast.makeText(context, "Scanning text...", Toast.LENGTH_SHORT).show()
            processOcrImage(context, uri) { recognizedText ->
                batchInitialText = recognizedText
                showBatchSheet = true
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success && photoUri != null) {
            Toast.makeText(context, "Scanning text...", Toast.LENGTH_SHORT).show()
            processOcrImage(context, photoUri!!) { recognizedText ->
                batchInitialText = recognizedText
                showBatchSheet = true
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bgGradient)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(36.dp))

            // 返回按钮行
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(Color.White.copy(alpha = 0.8f), CircleShape)
                        .border(1.dp, DeepText.copy(alpha = 0.05f), CircleShape)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Back",
                        tint = DeepText,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(48.dp))

            // 标题区（居中）
            Text("New Word", fontSize = 36.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, color = DeepText)
            Spacer(modifier = Modifier.height(4.dp))
            Text("Type an English word to search", fontSize = 14.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.6f))

            Spacer(modifier = Modifier.height(40.dp))

            // 搜索框（回车触发搜索）
            SearchField(
                value = inputText,
                onValueChange = { newVal ->
                    Log.d("AddWordScreen", "onValueChange: '$newVal' (lastSearch='$lastSearchText')")
                    inputText = newVal
                    if (newVal != lastSearchText && searchState !is SearchState.Idle) {
                        Log.d("AddWordScreen", "onValueChange: clearing form because newVal='$newVal' != lastSearchText='$lastSearchText'")
                        onUpdateForm(WordFormState())
                    }
                },
                hint = "e.g. serendipity",
                onSearch = {
                    Log.d("AddWordScreen", "onSearch: inputText='$inputText'")
                    if (inputText.isNotBlank()) {
                        Log.d("AddWordScreen", "onSearch: triggering search for '${inputText.trim()}'")
                        onUpdateForm(WordFormState())
                        onSearch(inputText.trim())
                    }
                }
            )

            Spacer(modifier = Modifier.height(24.dp))

            // ========== 次级工具区（有搜索结果时隐藏） ==========
            if (!hasResults) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GlassPillButton(text = "Batch Paste", onClick = {
                        batchInitialText = ""
                        showBatchSheet = true
                    })
                    GlassPillButton(text = "Scan Text", onClick = { showOcrMenu = true })
                    GlassPillButton(text = "Import Word Pack", onClick = onLoadWordPack)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 搜索结果 + 编辑表单（只在有搜索结果时显示）
            if (hasResults) {
                HorizontalDivider(color = DeepText.copy(alpha = 0.1f), thickness = 1.dp)
                Spacer(modifier = Modifier.height(16.dp))

                // 搜索结果状态提示
                when (searchState) {
                    is SearchState.Loading -> Text("Searching...", color = DeepText.copy(alpha = 0.6f), fontFamily = FontFamily.Serif)

                    is SearchState.Error -> {
                        Text("${searchState.message}", color = ErrorRed, fontFamily = FontFamily.Serif, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        FallbackHint()
                    }

                    is SearchState.Success -> {
                        if (searchState.isFallbackAllEmpty) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Word not found", color = WarningOrange, fontFamily = FontFamily.Serif, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text("Check spelling or fill in manually below", color = DeepText.copy(alpha = 0.5f), fontFamily = FontFamily.Serif, fontSize = 12.sp)
                            Spacer(modifier = Modifier.height(8.dp))
                            FallbackHint()
                        } else {
                            SourceDetailBar(searchState.sourceDetails)
                        }
                    }

                    else -> {}
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 编辑表单
                WordEditForm(
                    formState = formState,
                    onUpdateForm = onUpdateForm,
                    onWordTap = { word ->
                        inputText = word
                        onUpdateForm(WordFormState())
                        onSearch(word)
                    }
                )

                Spacer(modifier = Modifier.height(16.dp))

                // 保存按钮（只在表单有内容时出现在搜索结果区）
                if (formState.word.isNotBlank()) {
                    GlassButton(
                        text = "Save Word",
                        onClick = {
                            onSave()
                            onUpdateForm(WordFormState())
                            inputText = ""
                            Toast.makeText(context, "\"${formState.word}\" saved to notebook", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        if (showBatchSheet) {
            BatchTextSheet(
                initialText = batchInitialText,
                onDismiss = { showBatchSheet = false },
                onBatchSave = onBatchSave
            )
        }

        if (showOcrMenu) {
            OcrMenuSheet(
                onDismiss = { showOcrMenu = false },
                onTakePhoto = {
                    photoUri = createImageUri(context)
                    photoUri?.let { cameraLauncher.launch(it) }
                },
                onChooseGallery = { galleryLauncher.launch("image/*") }
            )
        }
    }
}

/** 各数据源的状态条 */
@Composable
private fun SourceDetailBar(sourceDetails: Map<String, SourceDetail>) {
    if (sourceDetails.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            sourceDetails.forEach { (_, detail) ->
                val statusText = when (detail.status) {
                    SourceStatus.SUCCESS -> "✓ ${detail.source}"
                    SourceStatus.EMPTY -> "${detail.source} (empty)"
                    SourceStatus.TIMEOUT -> "${detail.source} (timeout)"
                    SourceStatus.ERROR -> "${detail.source} (error)"
                }
                val statusColor = when (detail.status) {
                    SourceStatus.SUCCESS -> SuccessGreen
                    SourceStatus.EMPTY -> DeepText.copy(alpha = 0.4f)
                    SourceStatus.TIMEOUT, SourceStatus.ERROR -> WarningOrange
                }
                Text(
                    text = statusText,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Serif,
                    color = statusColor,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        // 显示释义/音标等统计
        val totalDefs = sourceDetails.values.sumOf { it.definitionCount }
        val hasPhonetic = sourceDetails.values.any { it.hasPhonetic }
        val hasExample = sourceDetails.values.any { it.hasExample }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Defs: $totalDefs", fontSize = 11.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.45f))
            Text("Phonetic: ${if (hasPhonetic) "✓" else "—"}", fontSize = 11.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.45f))
            Text("Example: ${if (hasExample) "✓" else "—"}", fontSize = 11.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.45f))
        }
    }
}

/** 查不到词时的兜底引导 */
@Composable
private fun FallbackHint() {
    Column {
        Text(
            "Tips for manual entry",
            fontSize = 14.sp,
            fontFamily = FontFamily.Serif,
            color = DeepText,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            "• Fill in the fields below to add the word manually",
            fontSize = 12.sp,
            fontFamily = FontFamily.Serif,
            color = DeepText.copy(alpha = 0.55f)
        )
        Text(
            "• Batch paste, scan, and import file tools available below",
            fontSize = 12.sp,
            fontFamily = FontFamily.Serif,
            color = DeepText.copy(alpha = 0.55f)
        )
    }
}

@Composable
private fun WordEditForm(formState: WordFormState, onUpdateForm: (WordFormState) -> Unit, onWordTap: (String) -> Unit = {}) {
    Column(modifier = Modifier.fillMaxWidth()) {
        FormField("Word", formState.word) { onUpdateForm(formState.copy(word = it)) }
        Spacer(modifier = Modifier.height(12.dp))
        FormField("Phonetic", formState.phonetic, singleLine = true) { onUpdateForm(formState.copy(phonetic = it)) }
        Spacer(modifier = Modifier.height(12.dp))

        // English Meaning — 纯圆形标签，没有文本框
        Text("English Meaning", fontSize = 13.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.6f), fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        // 候选池 + 已选标签统一展示
        MeaningChipSection(formState, onUpdateForm, onWordTap)

        Spacer(modifier = Modifier.height(12.dp))
        FormField("Chinese Hint", formState.chineseHint, minLines = 2) { onUpdateForm(formState.copy(chineseHint = it)) }
        Spacer(modifier = Modifier.height(12.dp))
        FormField("Example Sentence", formState.sentence, minLines = 2) { onUpdateForm(formState.copy(sentence = it)) }
        Spacer(modifier = Modifier.height(12.dp))
        FormField("Personal Note", formState.note, minLines = 2) { onUpdateForm(formState.copy(note = it)) }
    }
}

/** 从英文释义文本中提取可点击的独立单词（过滤掉太短的和纯符号的） */
private fun extractTapWords(text: String): List<String> {
    return text
        .replace(Regex("[()\\[\\]{}.,;:!?\"'/\\-]"), " ")
        .split(Regex("\\s+"))
        .filter { it.length >= 3 && it.all { c -> c.isLetter() || c == '\'' } }
        .distinct()
}

@Composable
private fun MeaningChipSection(formState: WordFormState, onUpdateForm: (WordFormState) -> Unit, onWordTap: (String) -> Unit = {}) {
    val candidateGrouped = formState.candidateGroupedDefs
    val selectedRawSet = remember(candidateGrouped) {
        formState.englishMeaning.split("\n").filter { it.isNotBlank() }.toMutableSet()
    }
    val candidateDefs = formState.candidateDefs

    if (candidateGrouped.isEmpty() && selectedRawSet.isEmpty()) {
        // 没有任何数据和候选时显示可编辑文本框
        EmptyMeaningField(formState, onUpdateForm)
        return
    }

    // 按词性分组，使用与 VM 一致的排序
    val groups = candidateGrouped.groupBy { it.pos }
        .toSortedMap(compareBy { uiPosPriority(it) })

    Column(modifier = Modifier.fillMaxWidth()) {
        groups.forEach { (pos, defs) ->
            // 词性标题
            Text(
                text = pos.replaceFirstChar { it.uppercase() },
                fontSize = 12.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                color = DeepBurgundy.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
            )

            // 该词性下的释义条目
            defs.forEach { groupedDef ->
                val isSelected = groupedDef.rawText in selectedRawSet
                val isChinese = groupedDef.source == "youdao"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (groupedDef.rawText in selectedRawSet) {
                                selectedRawSet.remove(groupedDef.rawText)
                            } else {
                                selectedRawSet.add(groupedDef.rawText)
                            }
                            onUpdateForm(formState.copy(
                                englishMeaning = candidateGrouped
                                    .filter { it.rawText in selectedRawSet }
                                    .sortedBy { it.rankScore }
                                    .joinToString("\n") { it.rawText }
                            ))
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 勾选框
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .background(
                                if (isSelected) WarmOrange else Color.Transparent,
                                RoundedCornerShape(4.dp)
                            )
                            .border(
                                1.5.dp,
                                if (isSelected) WarmOrange else DeepText.copy(alpha = 0.25f),
                                RoundedCornerShape(4.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Text("✓", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    // 释义文本
                    val textColor = if (isSelected) DeepBurgundy else DeepText.copy(alpha = 0.7f)
                    val wordColor = if (isSelected) WarmOrange else Color(0xFF4A90D9)

                    val annotatedStr = remember(groupedDef.rawText, isSelected) {
                        val words = extractTapWords(groupedDef.englishDef)
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontSize = 14.sp, fontFamily = FontFamily.Serif, color = textColor)) {
                                var remaining = if (isChinese) groupedDef.rawText else groupedDef.englishDef
                                for (w in words) {
                                    val idx = remaining.indexOf(w)
                                    if (idx < 0) continue
                                    if (idx > 0) { append(remaining.substring(0, idx)) }
                                    pushStringAnnotation("jump_word", w)
                                    withStyle(SpanStyle(
                                        textDecoration = TextDecoration.Underline,
                                        color = wordColor
                                    )) { append(w) }
                                    pop()
                                    remaining = remaining.substring(idx + w.length)
                                }
                                if (remaining.isNotBlank()) { append(remaining) }
                            }
                            if (!isChinese) {
                                // 追加来源标签
                                append("  ")
                                withStyle(SpanStyle(
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Serif,
                                    color = DeepText.copy(alpha = 0.35f)
                                )) {
                                    append("(en)")
                                }
                            } else {
                                append("  ")
                                withStyle(SpanStyle(
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Serif,
                                    color = DeepText.copy(alpha = 0.35f)
                                )) {
                                    append("(zh)")
                                }
                            }
                        }
                    }

                    ClickableText(
                        text = annotatedStr,
                        onClick = { offset ->
                            val annotation = annotatedStr.getStringAnnotations("jump_word", offset, offset).firstOrNull()
                            if (annotation != null) {
                                onWordTap(annotation.item)
                            } else {
                                // toggle selection
                                if (groupedDef.rawText in selectedRawSet) {
                                    selectedRawSet.remove(groupedDef.rawText)
                                } else {
                                    selectedRawSet.add(groupedDef.rawText)
                                }
                                onUpdateForm(formState.copy(
                                    englishMeaning = candidateGrouped
                                        .filter { it.rawText in selectedRawSet }
                                        .sortedBy { it.rankScore }
                                        .joinToString("\n") { it.rawText }
                                ))
                            }
                        }
                    )
                }
            }
        }
    }
}

/** 词性排序辅助（UI 本地版本，与 VM 中的 posPriority 保持一致） */
private fun uiPosPriority(pos: String): Int = when {
    pos.startsWith("noun") || pos.startsWith("n") -> 0
    pos.startsWith("verb") || pos.startsWith("v") -> 1
    pos.startsWith("adj") -> 2
    pos.startsWith("adv") -> 3
    pos.startsWith("prep") -> 4
    pos.startsWith("pron") -> 5
    pos.startsWith("conj") -> 6
    pos.startsWith("interj") || pos.startsWith("int") -> 7
    pos.startsWith("det") -> 8
    else -> 9
}

@Composable
private fun EmptyMeaningField(formState: WordFormState, onUpdateForm: (WordFormState) -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardBg, RoundedCornerShape(12.dp))
            .border(1.dp, DeepText.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) {
        BasicTextField(
            value = formState.englishMeaning,
            onValueChange = { onUpdateForm(formState.copy(englishMeaning = it)) },
            minLines = 2,
            textStyle = TextStyle(fontSize = 15.sp, fontFamily = FontFamily.Serif, color = DeepText, lineHeight = 22.sp),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (formState.englishMeaning.isEmpty()) {
                    Text("Enter English meaning...", color = DeepText.copy(alpha = 0.3f), fontSize = 15.sp, fontFamily = FontFamily.Serif)
                }
                inner()
            }
        )
    }
}

@Composable
private fun FormField(label: String, value: String, singleLine: Boolean = false, minLines: Int = 1, onValueChange: (String) -> Unit) {
    Text(label, fontSize = 13.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.6f), fontWeight = FontWeight.Bold)
    Spacer(modifier = Modifier.height(4.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardBg, RoundedCornerShape(12.dp))
            .border(1.dp, DeepText.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            textStyle = TextStyle(fontSize = 15.sp, fontFamily = FontFamily.Serif, color = DeepText, lineHeight = 22.sp),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text("Enter $label...", color = DeepText.copy(alpha = 0.3f), fontSize = 15.sp, fontFamily = FontFamily.Serif)
                }
                inner()
            }
        )
    }
}

@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit, hint: String, onSearch: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardBg, RoundedCornerShape(24.dp))
            .border(1.5f.dp, DeepText.copy(alpha = 0.1f), RoundedCornerShape(24.dp))
            .padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) Text(hint, color = DeepText.copy(alpha = 0.4f), fontSize = 18.sp, fontFamily = FontFamily.Serif)
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = TextStyle(color = DeepText, fontSize = 18.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() })
                )
            }
            // GlassButton 质感的 Search 按钮
            Box(
                modifier = Modifier
                    .padding(start = 8.dp)
                    .widthIn(min = 80.dp)
                    .height(48.dp)
                    .background(DeepBurgundy, RoundedCornerShape(24.dp))
                    .graphicsLayer {
                        shadowElevation = 4.dp.toPx()
                        shape = RoundedCornerShape(24.dp)
                        clip = true
                    }
                    .clickable { onSearch() },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.22f),
                                    Color.White.copy(alpha = 0.06f),
                                    Color.White.copy(alpha = 0.10f)
                                ),
                                startY = 0f,
                                endY = Float.POSITIVE_INFINITY
                            ),
                            RoundedCornerShape(24.dp)
                        )
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.35f),
                                    Color.White.copy(alpha = 0.05f)
                                )
                            ),
                            shape = RoundedCornerShape(24.dp)
                        )
                )
                Text("Search", fontSize = 15.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}

@Composable
private fun PillButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    val bg = if (enabled) DeepBurgundy else DeepBurgundy.copy(alpha = 0.1f)
    val tc = if (enabled) Color.White else DeepBurgundy.copy(alpha = 0.3f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(bg, RoundedCornerShape(28.dp))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) { Text(text, fontSize = 18.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = tc) }
}

@Composable
private fun GlassPillButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .graphicsLayer {
                shadowElevation = 6.dp.toPx()
                shape = RoundedCornerShape(27.dp)
                clip = true
            }
            .background(DeepBurgundy, RoundedCornerShape(27.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        // 液态玻璃高光层
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color.White.copy(alpha = 0.06f),
                            Color.White.copy(alpha = 0.10f),
                        ),
                        startY = 0f,
                        endY = Float.POSITIVE_INFINITY
                    ),
                    RoundedCornerShape(27.dp)
                )
        )
        // 边缘光
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.35f),
                            Color.White.copy(alpha = 0.05f)
                        )
                    ),
                    shape = RoundedCornerShape(27.dp)
                )
        )
        Text(
            text = text,
            fontSize = 15.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

@Composable
private fun GlassButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(DeepBurgundy, RoundedCornerShape(27.dp))
            .graphicsLayer {
                shadowElevation = 6.dp.toPx()
                shape = RoundedCornerShape(27.dp)
                clip = true
            }
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        // 液态玻璃质感：顶部高光 + 底部微光 + 镜面反射效果
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.22f),  // 顶部强高光
                            Color.White.copy(alpha = 0.06f),  // 中间过渡
                            Color.White.copy(alpha = 0.10f),  // 底部微光反弹
                        ),
                        startY = 0f,
                        endY = Float.POSITIVE_INFINITY
                    ),
                    RoundedCornerShape(27.dp)
                )
        )
        // 镜面边缘光：一条细的高光线
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.35f),
                            Color.White.copy(alpha = 0.05f)
                        )
                    ),
                    shape = RoundedCornerShape(27.dp)
                )
        )
        Text(
            text = text,
            fontSize = 15.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun OcrMenuSheet(onDismiss: () -> Unit, onTakePhoto: () -> Unit, onChooseGallery: () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = PremiumBg,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp).padding(bottom = 32.dp)) {
            Text("Select Image Source", fontSize = 20.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = DeepText)
            Spacer(modifier = Modifier.height(20.dp))
            GlassPillButton(text = "Take Photo", onClick = { onTakePhoto(); onDismiss() })
            Spacer(modifier = Modifier.height(12.dp))
            GlassPillButton(text = "Choose from Gallery", onClick = { onChooseGallery(); onDismiss() })
        }
    }
}