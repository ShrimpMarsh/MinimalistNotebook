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
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.example.minimalistnotebook.data.ReminderPreferences
import com.example.minimalistnotebook.data.local.AppDatabase
import com.example.minimalistnotebook.service.ReminderScheduler
import com.example.minimalistnotebook.ui.WordViewModel
import com.example.minimalistnotebook.ui.WordViewModelFactory
import com.example.minimalistnotebook.ui.screens.AddWordScreen
import com.example.minimalistnotebook.ui.screens.dashboard.DashboardScreen
import com.example.minimalistnotebook.ui.screens.list.WordListScreen
import com.example.minimalistnotebook.ui.screens.settings.SettingsScreen
import com.example.minimalistnotebook.ui.theme.MinimalistNotebookTheme
import com.example.minimalistnotebook.utils.TtsEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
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
                                onSwipeNext = { viewModel.swipeNext() },
                                onSwipePrevious = { viewModel.swipePrevious() },
                                onExit = { currentScreen = "dashboard" }
                            )
                        }

                        "add" -> {
                            BackHandler { currentScreen = "dashboard" }

                            val formState by viewModel.formState.collectAsState()

                            // 文件选择器：导入预置词库或用户备份 JSON
                            val wordPackLauncher = rememberLauncherForActivityResult(
                                contract = ActivityResultContracts.OpenDocument()
                            ) { uri ->
                                if (uri != null) {
                                    scope.launch {
                                        try {
                                            val reader = BufferedReader(InputStreamReader(context.contentResolver.openInputStream(uri)))
                                            val jsonText = reader.readText()
                                            reader.close()
                                            // 兼容两种格式：直接数组 [{...}] 或 {"words": [{...}]}
                                            val arr = try {
                                                JSONArray(jsonText)
                                            } catch (_: Exception) {
                                                JSONObject(jsonText).optJSONArray("words")
                                            }
                                            if (arr != null && arr.length() > 0) {
                                                viewModel.importStarterPack(arr.toString())
                                                Toast.makeText(context, "Imported ${arr.length()} words", Toast.LENGTH_SHORT).show()
                                                currentScreen = "dashboard"
                                            } else {
                                                Toast.makeText(context, "Invalid word pack", Toast.LENGTH_SHORT).show()
                                            }
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "Import failed: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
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
                                    Toast.makeText(context, "已批量导入 ${words.size} 个单词", Toast.LENGTH_SHORT).show()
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