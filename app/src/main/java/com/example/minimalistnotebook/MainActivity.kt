package com.example.minimalistnotebook

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.minimalistnotebook.data.ReminderPreferences
import com.example.minimalistnotebook.data.WordExportImport
import com.example.minimalistnotebook.data.WordPackResult
import com.example.minimalistnotebook.data.local.AppDatabase
import com.example.minimalistnotebook.service.ReminderScheduler
import com.example.minimalistnotebook.ui.WordViewModel
import com.example.minimalistnotebook.ui.WordViewModelFactory
import com.example.minimalistnotebook.ui.screens.AddWordScreen
import com.example.minimalistnotebook.ui.screens.dashboard.DashboardScreen
import com.example.minimalistnotebook.ui.screens.list.WordListScreen
import com.example.minimalistnotebook.ui.screens.settings.SettingsScreen
import com.example.minimalistnotebook.ui.theme.*
import com.example.minimalistnotebook.utils.TtsEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader

class MainActivity : ComponentActivity() {

    companion object {
        private var isRecovering = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 全局崩溃捕获：未捕获异常时自动重启 Activity
        if (!isRecovering) {
            val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                // 持久化标记，避免无限重启循环
                isRecovering = true
                val prefs = getSharedPreferences("crash_prefs", Context.MODE_PRIVATE)
                prefs.edit().putLong("last_crash_time", System.currentTimeMillis()).apply()

                // 调用默认 handler（仍会崩溃退出，但系统会重启 Activity）
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }

        try {
            val database = AppDatabase.getDatabase(this)
            val viewModel: WordViewModel by viewModels {
                WordViewModelFactory(database.wordDao())
            }
            val reminderPrefs = ReminderPreferences(this)

            TtsEngine.init(this)

            setContent {
                MinimalistNotebookTheme {
                    val context = LocalContext.current
                    val scope = rememberCoroutineScope()
                    var currentScreen by remember { mutableStateOf("dashboard") }
                    var dashboardSelectedTab by remember { mutableStateOf("wordlist") }

                    val wordList by viewModel.allWords.collectAsState()
                    val searchState by viewModel.searchState.collectAsState()

                    // 通知权限请求（Android 13+ 必须运行时授权，否则提醒无法显示）
                    val notifPermLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission()
                    ) { /* 用户选择后无需额外处理 */ }

                    // 恢复提醒调度 + 权限补请求
                    LaunchedEffect(Unit) {
                        val settings = reminderPrefs.settings.first()
                        if (settings.enabled) {
                            ReminderScheduler.schedule(context, settings.hour, settings.minute)

                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                                != android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    }

                    when (currentScreen) {
                        "dashboard" -> {
                            DashboardScreen(
                                wordList = wordList,
                                selectedBottomTab = dashboardSelectedTab,
                                onTabChange = { tab -> dashboardSelectedTab = tab },
                                onNavigateToAdd = { currentScreen = "add" },
                                onNavigateToList = { currentScreen = "list" },
                                onNavigateToReview = { currentScreen = "review" },
                                onNavigateToSettings = { currentScreen = "settings" },
                                onExport = { viewModel.exportWords() },
                                onImport = { json -> viewModel.importWords(json) { } },
                                reminderPrefs = reminderPrefs
                            )
                        }

                        "settings" -> {
                            BackHandler { currentScreen = "dashboard" }
                            SettingsScreen(
                                onBack = { currentScreen = "dashboard" },
                                onExport = suspend { viewModel.exportWords() },
                                reminderPrefs = reminderPrefs
                            )
                        }

                        "review" -> {
                            BackHandler { currentScreen = "dashboard" }
                            val reviewUiState by viewModel.reviewUiState.collectAsState()

                            LaunchedEffect(Unit) {
                                viewModel.initReviewQueue(wordList)
                            }

                            com.example.minimalistnotebook.ui.screens.ReviewScreen(
                                uiState = reviewUiState,
                                onSubmitAnswer = { isCorrect -> viewModel.submitAnswer(isCorrect) },
                                onTypedSubmit = { input -> viewModel.submitTypedAnswer(input) },
                                onUndoWrongAnswer = { viewModel.undoWrongAnswer() },
                                onSwipeNext = { viewModel.swipeNext() },
                                onSwipePrevious = { viewModel.swipePrevious() },
                                onExit = { currentScreen = "dashboard" }
                            )
                        }

                        "add" -> {
                            BackHandler { currentScreen = "dashboard" }

                            val formState by viewModel.formState.collectAsState()

                            // 文件选择器：导入词库包或用户备份 JSON
                            var showWordPackDialog by remember { mutableStateOf(false) }
                            var wordPackPreview by remember { mutableStateOf<WordPackResult?>(null) }
                            var wordPackJsonText by remember { mutableStateOf("") }

                            val wordPackLauncher = rememberLauncherForActivityResult(
                                contract = ActivityResultContracts.OpenDocument()
                            ) { uri ->
                                if (uri != null) {
                                    scope.launch {
                                        try {
                                            val reader = BufferedReader(InputStreamReader(context.contentResolver.openInputStream(uri)))
                                            val jsonText = reader.readText()
                                            reader.close()

                                            val existingWordSet = wordList.map { it.word.lowercase() }.toSet()
                                            viewModel.previewWordPack(jsonText, existingWordSet) { preview ->
                                                if (preview != null && preview.totalCount > 0) {
                                                    wordPackPreview = preview
                                                    wordPackJsonText = jsonText
                                                    showWordPackDialog = true
                                                } else {
                                                    Toast.makeText(context, "Invalid word pack", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "Import failed: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }

                            // 词库导入预览确认弹窗
                            val currentPreview = wordPackPreview
                            if (showWordPackDialog && currentPreview != null) {
                                AlertDialog(
                                    onDismissRequest = { showWordPackDialog = false; wordPackPreview = null },
                                    title = {
                                        Text(
                                            text = currentPreview.packName,
                                            fontFamily = FontFamily.Serif,
                                            fontWeight = FontWeight.Bold,
                                            color = DeepText
                                        )
                                    },
                                    text = {
                                        Column {
                                            Text(
                                                text = "This pack contains ${currentPreview.totalCount} words.",
                                                fontFamily = FontFamily.Serif,
                                                color = DeepText,
                                                fontSize = 14.sp
                                            )
                                            if (currentPreview.duplicateCount > 0) {
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = "${currentPreview.duplicateCount} already exist in your notebook, will be skipped.",
                                                    fontFamily = FontFamily.Serif,
                                                    fontSize = 13.sp,
                                                    color = SlateGray
                                                )
                                            }
                                            if (currentPreview.invalidCount > 0) {
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = "${currentPreview.invalidCount} entries skipped (empty word).",
                                                    fontFamily = FontFamily.Serif,
                                                    fontSize = 13.sp,
                                                    color = WrongRed
                                                )
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        Text(
                                            text = "Import",
                                            modifier = Modifier
                                                .clickable {
                                                    val wordSet = wordList.map { w -> w.word.lowercase() }.toSet()
                                                    val newWords = currentPreview.words.filter { it.word.lowercase() !in wordSet }
                                                    viewModel.confirmImportWordPack(newWords) { count ->
                                                        Toast.makeText(context, "Imported $count words", Toast.LENGTH_SHORT).show()
                                                    }
                                                    showWordPackDialog = false
                                                    wordPackPreview = null
                                                }
                                                .padding(12.dp),
                                            fontFamily = FontFamily.Serif,
                                            fontWeight = FontWeight.Bold,
                                            color = WarmOrange
                                        )
                                    },
                                    dismissButton = {
                                        Text(
                                            text = "Cancel",
                                            modifier = Modifier
                                                .clickable { showWordPackDialog = false; wordPackPreview = null }
                                                .padding(12.dp),
                                            fontFamily = FontFamily.Serif,
                                            color = DeepText.copy(alpha = 0.6f)
                                        )
                                    },
                                    containerColor = PremiumBg
                                )
                            }

                            AddWordScreen(
                                searchState = searchState,
                                formState = formState,
                                onSearch = { word -> viewModel.searchWord(word) },
                                onUpdateForm = { form -> viewModel.updateForm(form) },
                                onSave = {
                                    viewModel.saveFromForm()
                                    viewModel.resetSearch()
                                    currentScreen = "dashboard"
                                },
                                onBatchSave = { words ->
                                    viewModel.batchSaveWords(words)
                                    Toast.makeText(context, "Imported ${words.size} words", Toast.LENGTH_SHORT).show()
                                    currentScreen = "dashboard"
                                },
                                onLoadWordPack = {
                                    wordPackLauncher.launch(arrayOf("application/json", "*/*"))
                                },
                                onBack = { currentScreen = "dashboard" }
                            )
                        }

                        "list" -> {
                            BackHandler { currentScreen = "dashboard" }

                            WordListScreen(
                                wordList = wordList,
                                onBack = { currentScreen = "dashboard" },
                                onUpdateWord = { updatedWord -> viewModel.updateWord(updatedWord) },
                                onDeleteWord = { wordToDelete -> viewModel.deleteWord(wordToDelete) }
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Startup Error: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        TtsEngine.shutdown()
        super.onDestroy()
    }
}