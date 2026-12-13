package com.example.minimalistnotebook.ui.screens.dashboard

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.example.minimalistnotebook.R
import com.example.minimalistnotebook.data.ReminderPreferences
import com.example.minimalistnotebook.data.local.WordEntity
import com.example.minimalistnotebook.service.ReminderScheduler
import com.example.minimalistnotebook.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader

// 🌟 核心修复：顶级变量 (Top-level variable)
// 只要 App 进程存活，这个变量就一直存在，完美记录动画是否已经播放过
private var globalHasSplashPlayed = false

@Composable
fun DashboardScreen(
    wordList: List<WordEntity>,
    selectedBottomTab: String = "wordlist",
    onTabChange: (String) -> Unit = {},
    onNavigateToAdd: () -> Unit,
    onNavigateToList: () -> Unit,
    onNavigateToReview: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onExport: suspend () -> String = { "" },
    onImport: (String) -> Unit = {},
    reminderPrefs: ReminderPreferences? = null,
    onLoadStarter: () -> Unit = {}
) {
    var currentRealTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5000)
            currentRealTime = System.currentTimeMillis()
        }
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // 提醒设置状态
    val reminderSettings by (reminderPrefs?.settings?.collectAsState(initial = ReminderPreferences.ReminderSettings()) ?: remember { mutableStateOf(ReminderPreferences.ReminderSettings()) })
    var showReminderDialog by remember { mutableStateOf(false) }
    var showStarterDialog by remember { mutableStateOf(false) }

    // 导入/导出对话框状态（在 launcher 前声明）
    var showImportDialog by remember { mutableStateOf(false) }
    var importPreview by remember { mutableStateOf<String?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportJson by remember { mutableStateOf("") }

    // 提醒时间编辑状态
    var editingReminderHour by remember { mutableIntStateOf(8) }
    var editingReminderMinute by remember { mutableIntStateOf(0) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val json = onExport()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray())
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Export completed", Toast.LENGTH_SHORT).show()
                    }
                    // 记录备份日期
                    if (reminderPrefs != null) {
                        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                        reminderPrefs.setLastBackupDate(today)
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Export failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val reader = BufferedReader(InputStreamReader(context.contentResolver.openInputStream(uri)))
                    val json = reader.readText()
                    withContext(Dispatchers.Main) {
                        showImportDialog = true
                        importPreview = json
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Read file failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    val totalWords = wordList.size
    val toReviewCount = wordList.count { it.nextReviewTime <= currentRealTime }
    val noDefinitionCount = wordList.count { it.englishMeaning.isBlank() }

    val premiumGradient = Brush.verticalGradient(
        colors = listOf(PremiumBg, GradientBottom)
    )

    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp
    val centerOffset = -(screenWidth * 0.26f)

    // 🌟 如果全局变量显示已播放过，就直接将本地状态设为 true
    var isSplashFinished by remember { mutableStateOf(globalHasSplashPlayed) }

    // 备份提醒：开屏动画结束后检查 → 底部浮动横幅（7天+30单词+30天暂停）
    var showBackupSnackbar by remember { mutableStateOf(false) }
    var backupSnackbarDays by remember { mutableIntStateOf(0) }
    var backupSnackbarChecked by remember { mutableStateOf(false) }

    LaunchedEffect(isSplashFinished, backupSnackbarChecked) {
        if (!isSplashFinished) return@LaunchedEffect
        if (backupSnackbarChecked) return@LaunchedEffect
        if (totalWords < 30) return@LaunchedEffect
        // 备份提醒开关关闭则不弹
        if (!reminderSettings.backupReminderEnabled) {
            backupSnackbarChecked = true
            return@LaunchedEffect
        }

        // 首次启动时间检查：安装7天后才提醒
        val firstLaunchTime = reminderSettings.firstLaunchTime
        if (firstLaunchTime > 0L) {
            val daysSinceInstall = (System.currentTimeMillis() - firstLaunchTime) / (24L * 60 * 60 * 1000)
            if (daysSinceInstall < 7) {
                backupSnackbarChecked = true
                return@LaunchedEffect
            }
        }

        // 记录首次启动时间（如果还没记过）
        if (firstLaunchTime == 0L) {
            coroutineScope.launch {
                reminderPrefs?.setFirstLaunchTime(System.currentTimeMillis())
            }
            backupSnackbarChecked = true
            return@LaunchedEffect
        }

        // 30天暂停期检查
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val dismissDateStr = reminderSettings.lastBackupDismissDate
        if (dismissDateStr.isNotBlank()) {
            try {
                val dismissMs = fmt.parse(dismissDateStr)?.time ?: 0L
                val daysSinceDismiss = (System.currentTimeMillis() - dismissMs) / (24L * 60 * 60 * 1000)
                if (daysSinceDismiss < 30) {
                    backupSnackbarChecked = true
                    return@LaunchedEffect
                }
            } catch (_: Exception) { }
        }

        // 计算距上次备份天数
        val days = if (reminderSettings.lastBackupDate.isBlank()) {
            -1  // 从未备份
        } else {
            try {
                val lastBak = fmt.parse(reminderSettings.lastBackupDate)?.time ?: 0L
                ((System.currentTimeMillis() - lastBak) / (24L * 60 * 60 * 1000)).toInt()
            } catch (_: Exception) { 999 }
        }
        if (days == -1 || days >= 30) {
            backupSnackbarDays = days
            showBackupSnackbar = true
        }
        backupSnackbarChecked = true
    }

    // 核心优化：如果已经播过动画了，所有的起始数值直接跳到最终完成态
    val claspOffsetX = remember { Animatable(if (globalHasSplashPlayed) 30f else 0f) }
    val coverRotationY = remember { Animatable(if (globalHasSplashPlayed) -100f else 0f) }
    val baseAlpha = remember { Animatable(if (globalHasSplashPlayed) 0f else 1f) }

    val paperOffsetX = remember { Animatable(if (globalHasSplashPlayed) 0f else centerOffset.value) }
    val paperWobble = remember { Animatable(if (globalHasSplashPlayed) 2f else -15f) }

    // UI 内容的透明度，如果播过了，一进来就是 1f (完全可见)
    val contentAlpha = remember { Animatable(if (globalHasSplashPlayed) 1f else 0f) }
    val splashBgAlpha = remember { Animatable(if (globalHasSplashPlayed) 0f else 1f) }
    val textAlpha = remember { Animatable(if (globalHasSplashPlayed) 1f else 0f) }

    LaunchedEffect(Unit) {
        // 🌟 只有在全局标记为 false 时，才执行这套耗时的 3D 开屏动画
        if (!globalHasSplashPlayed) {
            delay(150)

            claspOffsetX.animateTo(30f, tween(250, easing = FastOutSlowInEasing))
            coverRotationY.animateTo(-100f, tween(500, easing = LinearOutSlowInEasing))

            launch { baseAlpha.animateTo(0f, tween(400)) }
            launch { paperOffsetX.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow)) }
            launch { paperWobble.animateTo(2f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow)) }
            launch { contentAlpha.animateTo(1f, tween(600)) }
            launch { splashBgAlpha.animateTo(0f, tween(600)) }

            delay(400)
            textAlpha.animateTo(1f, tween(500))

            delay(500)
            // 动画彻底结束，将标记设为 true。以后切页面回来就不会再播放了！
            isSplashFinished = true
            globalHasSplashPlayed = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val bottomPanelYOffset = maxHeight - 56.dp - 20.dp
        // selectedBottomTab 由外部通过 selectedBottomTab + onTabChange 管理，保持跨页面持久

        // ==========================================
        // 底部真实 UI 层 (动画结束后永远保留，切页面回来直接展示它)
        // ==========================================
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(premiumGradient)
                .alpha(contentAlpha.value)
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 100.dp)
        ) {
            Spacer(modifier = Modifier.height(40.dp))
            Text("Minimalist", fontSize = 48.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Serif, color = DeepText, lineHeight = 52.sp, letterSpacing = (-1).sp)
            Text("Notebook", fontSize = 48.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.8f), lineHeight = 52.sp)
            Spacer(modifier = Modifier.height(16.dp))
            Text("How tiny words create\nremarkable fluency", fontSize = 18.sp, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, color = WarmOrange, lineHeight = 26.sp)
            Spacer(modifier = Modifier.height(24.dp))

            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Box(modifier = Modifier.fillMaxWidth(0.55f).aspectRatio(1f).align(Alignment.CenterStart).drawBehind {
                    val lightRadius = size.width * 0.85f
                    drawCircle(Brush.radialGradient(listOf(WarmOrange.copy(alpha = 0.35f), WarmOrange.copy(alpha = 0.15f), WarmOrange.copy(alpha = 0.05f), Color.Transparent), center = center, radius = lightRadius), radius = lightRadius, center = center)
                }, contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = "$totalWords", fontSize = 64.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Serif, color = DeepText)
                        Text(text = "Total Words", fontSize = 14.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.6f), fontWeight = FontWeight.Bold)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.48f)
                        .aspectRatio(1f)
                        .align(Alignment.CenterEnd)
                        .graphicsLayer { transformOrigin = TransformOrigin(0.5f, 0.2f); rotationZ = paperWobble.value },
                    contentAlignment = Alignment.Center
                ) {
                    Box(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                        Box(modifier = Modifier.matchParentSize().padding(start = 4.dp, top = 4.dp).background(DeepBurgundy.copy(alpha = 0.12f), LooseLeafPaperShape()))
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .padding(end = 4.dp, bottom = 4.dp)
                                .background(LooseLeafColor, LooseLeafPaperShape())
                                .border(1.dp, DeepText.copy(alpha = 0.08f), LooseLeafPaperShape())
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(top = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(text = "$toReviewCount", fontSize = 52.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, color = if (toReviewCount > 0) WarmOrange else DeepText)
                                Text(text = "To Review", fontSize = 14.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.8f), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1f)) {
                        DashboardGlassButton(
                            text = if (totalWords == 0) "Add Your First Word" else "Start Review",
                            onClick = {
                                if (toReviewCount > 0) {
                                    onNavigateToReview()
                                } else if (totalWords == 0) {
                                    showStarterDialog = true
                                }
                            },
                            enabled = true
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    // "+" 液态玻璃圆形按钮
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .background(DeepBurgundy, CircleShape)
                            .graphicsLayer {
                                shadowElevation = 6.dp.toPx()
                                shape = CircleShape
                                clip = true
                            }
                            .clickable { onNavigateToAdd() },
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
                                            Color.White.copy(alpha = 0.10f)
                                        ),
                                        startY = 0f,
                                        endY = Float.POSITIVE_INFINITY
                                    ),
                                    CircleShape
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
                                    shape = CircleShape
                                )
                        )
                        Text("+", color = Color.White, fontSize = 32.sp, fontFamily = FontFamily.Serif, modifier = Modifier.offset(y = (-2).dp))
                    }
                }

                // 空状态引导：文字和按钮全部移除，干净 UI

                Spacer(modifier = Modifier.height(36.dp))
            }
        }

        // ========== iOS 26 Liquid Glass TabBar 风格底部面板 ==========
        // ZStack 浮动在 BoxWithConstraints 底部，用 offset(Y) 绝对定位
        // 流动深酒红内框 + 液态玻璃大框
        val tabWidth = (maxWidth - 24.dp - 18.dp) / 2f  // 大框宽度-两侧padding-间距 / 2
        val pillOffset by animateDpAsState(
            targetValue = if (selectedBottomTab == "wordlist") 0.dp else tabWidth + 6.dp,
            animationSpec = tween(350, easing = FastOutSlowInEasing)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = bottomPanelYOffset)
                .padding(horizontal = 12.dp)
                .height(56.dp)
                .graphicsLayer {
                    shadowElevation = 2.dp.toPx()
                    shape = RoundedCornerShape(28.dp)
                    clip = true
                }
        ) {
            // 液态玻璃底层——用多层层叠实现玻璃感
            // 第1层：半透明泛白基底 + 垂直渐变（顶部亮、底部暗），透出背景色
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.22f),
                                Color.White.copy(alpha = 0.08f),
                                Color.White.copy(alpha = 0.04f)
                            )
                        ),
                        RoundedCornerShape(28.dp)
                    )
            )
            // 第2层：上方高光（模拟玻璃折射）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.20f),
                                Color.White.copy(alpha = 0.02f)
                            )
                        ),
                        RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                    )
            )
            // 第3层：边缘光（上亮下暗）
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.55f),
                                Color.White.copy(alpha = 0.12f)
                            )
                        ),
                        shape = RoundedCornerShape(28.dp)
                    )
            )

            // ===== 流动内框（DeepBurgundy pill）=====
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(tabWidth)
                    .offset(x = pillOffset + 6.dp)
                    .padding(vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(DeepBurgundy, RoundedCornerShape(22.dp))
                        .graphicsLayer { shape = RoundedCornerShape(22.dp); clip = true }
                ) {
                    // pill 上的液态高光
                    Box(Modifier.matchParentSize().background(
                        Brush.verticalGradient(listOf(Color.White.copy(0.22f), Color.White.copy(0.06f), Color.White.copy(0.10f))),
                        RoundedCornerShape(22.dp)
                    ))
                    Box(Modifier.matchParentSize().border(1.dp,
                        Brush.verticalGradient(listOf(Color.White.copy(0.35f), Color.White.copy(0.05f))),
                        RoundedCornerShape(22.dp)
                    ))
                }
            }

            // ===== 点击区域 + 文字 =====
            Row(
                modifier = Modifier.fillMaxWidth().matchParentSize().padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Word List
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable {
                            onTabChange("wordlist")
                            coroutineScope.launch { delay(380); onNavigateToList() }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Word List",
                        fontSize = 15.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        color = if (selectedBottomTab == "wordlist") Color.White
                               else Color.White.copy(alpha = 0.5f)
                    )
                }
                // Settings
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable {
                            onTabChange("settings")
                            coroutineScope.launch { delay(380); onNavigateToSettings() }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Settings",
                        fontSize = 15.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        color = if (selectedBottomTab == "settings") Color.White
                               else Color.White.copy(alpha = 0.5f)
                    )
                }
            }
        }

        // ============ Starter 引导对话框 ============
        if (showStarterDialog) {
            AlertDialog(
                onDismissRequest = { showStarterDialog = false },
                title = {
                    Text("Start Learning?", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = DeepText)
                },
                text = {
                    Text(
                        "You haven't added any words yet. Start with 50 common English words?",
                        fontFamily = FontFamily.Serif, color = DeepText, fontSize = 14.sp
                    )
                },
                confirmButton = {
                    Text(
                        "Yes, Load Starter Pack",
                        modifier = Modifier.clickable {
                            showStarterDialog = false
                            onLoadStarter()
                        }.padding(12.dp),
                        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = WarmOrange
                    )
                },
                dismissButton = {
                    Text(
                        "No, I'll add my own",
                        modifier = Modifier.clickable {
                            showStarterDialog = false
                            onNavigateToAdd()
                        }.padding(12.dp),
                        fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.6f)
                    )
                },
                containerColor = PremiumBg
            )
        }

        // ============ 导入确认对话框 ============
        if (showImportDialog && importPreview != null) {
            AlertDialog(
                onDismissRequest = { showImportDialog = false; importPreview = null },
                title = { Text("Import Data", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = DeepText) },
                text = {
                    Text(
                        "Import the selected file. Existing words will not be overwritten.",
                        fontFamily = FontFamily.Serif, color = DeepText, fontSize = 14.sp
                    )
                },
                confirmButton = {
                    Text(
                        "Import",
                        modifier = Modifier.clickable {
                            onImport(importPreview!!)
                            showImportDialog = false
                            importPreview = null
                            Toast.makeText(context, "Import completed", Toast.LENGTH_SHORT).show()
                        }.padding(12.dp),
                        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = WarmOrange
                    )
                },
                dismissButton = {
                    Text(
                        "Cancel",
                        modifier = Modifier.clickable { showImportDialog = false; importPreview = null }
                            .padding(12.dp),
                        fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.6f)
                    )
                },
                containerColor = PremiumBg
            )
        }

        // ============ 备份提醒白色浮动 snackbar ============
        if (showBackupSnackbar) {
            LaunchedEffect(Unit) {
                delay(3500)
                showBackupSnackbar = false
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 100.dp)
                    .zIndex(100f)
            ) {
                Box(
                    modifier = Modifier
                        .wrapContentWidth()
                        .height(44.dp)
                        .graphicsLayer {
                            shadowElevation = 8.dp.toPx()
                            shape = RoundedCornerShape(12.dp)
                            clip = true
                        }
                        .background(Color.White, RoundedCornerShape(12.dp))
                        .clickable {
                            showBackupSnackbar = false
                            exportLauncher.launch("minimalist_notebook_backup.json")
                        }
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text("", fontSize = 14.sp)
                        Text(
                            text = if (backupSnackbarDays < 0) "No backup found — tap to export"
                                   else "$backupSnackbarDays days since last backup — tap to export",
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF333333)
                        )
                    }
                }
            }
        }

        // ============ 提醒设置对话框 ============
        if (showReminderDialog && reminderPrefs != null) {
            AlertDialog(
                onDismissRequest = { showReminderDialog = false },
                title = { Text("Daily Review Reminder", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = DeepText) },
                text = {
                    Column {
                        Text("Set a fixed daily time for review reminders", fontSize = 14.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.7f))
                        Spacer(modifier = Modifier.height(16.dp))

                        // 开关
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Enable Reminder", fontSize = 16.sp, fontFamily = FontFamily.Serif, color = DeepText)
                            Spacer(modifier = Modifier.weight(1f))
                            Box(
                                modifier = Modifier
                                    .size(48.dp, 28.dp)
                                    .background(
                                        if (reminderSettings.enabled) WarmOrange else DeepText.copy(alpha = 0.2f),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        coroutineScope.launch {
                                            val newEnabled = !reminderSettings.enabled
                                            reminderPrefs.setEnabled(newEnabled)
                                            if (newEnabled) {
                                                ReminderScheduler.schedule(context, reminderSettings.hour, reminderSettings.minute)
                                            } else {
                                                ReminderScheduler.cancel(context)
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = if (reminderSettings.enabled) 22.dp else 2.dp)
                                        .size(24.dp)
                                        .background(Color.White, CircleShape)
                                )
                            }
                        }

                        if (reminderSettings.enabled) {
                            Spacer(modifier = Modifier.height(20.dp))
                            Text("Time", fontSize = 14.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.6f))
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // 小时选择 — Text + 点击递增
                                Text(
                                    text = "%02d".format(editingReminderHour),
                                    fontSize = 24.sp,
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepText,
                                    modifier = Modifier.clickable {
                                        editingReminderHour = (editingReminderHour + 1) % 24
                                    }.padding(8.dp)
                                )
                                Text(" : ", fontSize = 20.sp, color = DeepText)
                                Text(
                                    text = "%02d".format(editingReminderMinute),
                                    fontSize = 24.sp,
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepText,
                                    modifier = Modifier.clickable {
                                        editingReminderMinute = (editingReminderMinute + 1) % 60
                                    }.padding(8.dp)
                                )
                            }
                            Text("Tap to adjust", fontSize = 11.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.3f))
                        }
                    }
                },
                confirmButton = {
                    Text(
                        "Save",
                        modifier = Modifier.clickable {
                            coroutineScope.launch {
                                if (reminderSettings.enabled) {
                                    reminderPrefs.setTime(editingReminderHour, editingReminderMinute)
                                    ReminderScheduler.schedule(context, editingReminderHour, editingReminderMinute)
                                }
                                showReminderDialog = false
                            }
                        }.padding(12.dp),
                        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = WarmOrange
                    )
                },
                dismissButton = {
                    Text(
                        "Close",
                        modifier = Modifier.clickable { showReminderDialog = false }.padding(12.dp),
                        fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.6f)
                    )
                },
                containerColor = PremiumBg
            )
        }

        // ==========================================
        // 动画遮罩层与 3D 动画层 (切页面回来时将直接不被渲染！)
        // ==========================================
        if (!isSplashFinished) {
            Box(modifier = Modifier.fillMaxSize().background(CardBg).alpha(splashBgAlpha.value).zIndex(5f))

            Column(modifier = Modifier.fillMaxSize().padding(24.dp).zIndex(10f)) {
                Spacer(modifier = Modifier.height(40.dp))
                Text("Minimalist", fontSize = 48.sp, color = Color.Transparent, lineHeight = 52.sp, letterSpacing = (-1).sp)
                Text("Notebook", fontSize = 48.sp, color = Color.Transparent, lineHeight = 52.sp)
                Spacer(modifier = Modifier.height(16.dp))
                Text("How tiny words create\nremarkable fluency", fontSize = 18.sp, color = Color.Transparent, lineHeight = 26.sp)
                Spacer(modifier = Modifier.height(24.dp))

                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.48f)
                            .align(Alignment.CenterEnd)
                            .offset(x = paperOffsetX.value.dp)
                            .graphicsLayer { transformOrigin = TransformOrigin(0.5f, 0.2f); rotationZ = paperWobble.value },
                        contentAlignment = Alignment.Center
                    ) {
                        if (baseAlpha.value > 0.01f) {
                            Image(painter = painterResource(id = R.drawable.book_base), contentDescription = null, modifier = Modifier.fillMaxWidth().aspectRatio(1f).alpha(baseAlpha.value))
                        }

                        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f).padding(8.dp)) {
                            Box(modifier = Modifier.matchParentSize().padding(start = 4.dp, top = 4.dp).background(DeepBurgundy.copy(alpha = 0.12f), LooseLeafPaperShape()))
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .padding(end = 4.dp, bottom = 4.dp)
                                    .background(LooseLeafColor, LooseLeafPaperShape())
                                    .border(1.dp, DeepText.copy(alpha = 0.08f), LooseLeafPaperShape())
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(top = 28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.alpha(textAlpha.value)) {
                                        Text(text = "$toReviewCount", fontSize = 52.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, color = if (toReviewCount > 0) WarmOrange else DeepText)
                                        Text(text = "To Review", fontSize = 14.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.8f), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        if (coverRotationY.value > -90f) {
                            Image(
                                painter = painterResource(id = R.drawable.book_cover),
                                contentDescription = null,
                                modifier = Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer {
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                    rotationY = coverRotationY.value
                                    cameraDistance = 12f * density
                                }
                            )
                        }

                        if (baseAlpha.value > 0.01f) {
                            Image(
                                painter = painterResource(id = R.drawable.book_clasp),
                                contentDescription = null,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxWidth(0.3f)
                                    .offset(x = claspOffsetX.value.dp)
                                    .alpha(baseAlpha.value)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.weight(1f).height(64.dp))
                        Spacer(modifier = Modifier.width(16.dp))
                        Box(modifier = Modifier.size(64.dp))
                    }
                    Spacer(modifier = Modifier.height(36.dp))
                    Text("View My Word List", fontSize = 15.sp, color = Color.Transparent, modifier = Modifier.padding(8.dp))
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
fun DashboardGlassButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    val bg = if (enabled) DeepBurgundy else DeepBurgundy.copy(alpha = 0.1f)
    val tc = if (enabled) Color.White else DeepBurgundy.copy(alpha = 0.3f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(bg, CircleShape)
            .graphicsLayer {
                shadowElevation = if (enabled) 6.dp.toPx() else 0.dp.toPx()
                shape = CircleShape
                clip = true
            }
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        // 液态玻璃高光层（仅 enabled 时显示）
        if (enabled) {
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
                        CircleShape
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
                        shape = CircleShape
                    )
            )
        }
        Text(text, fontSize = 18.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = tc)
    }
}

class LooseLeafPaperShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path().apply {
            val cornerRadius = density.run { 12.dp.toPx() }
            addRoundRect(androidx.compose.ui.geometry.RoundRect(rect = androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height), topLeft = androidx.compose.ui.geometry.CornerRadius(cornerRadius, cornerRadius), topRight = androidx.compose.ui.geometry.CornerRadius(cornerRadius, cornerRadius), bottomLeft = androidx.compose.ui.geometry.CornerRadius(cornerRadius, cornerRadius), bottomRight = androidx.compose.ui.geometry.CornerRadius(cornerRadius, cornerRadius)))
            val holeRadius = density.run { 4.5.dp.toPx() }
            val holeMarginTop = density.run { 14.dp.toPx() }
            val numHoles = 3
            val spacing = size.width / numHoles
            for (i in 0 until numHoles) {
                val centerX = (i * spacing) + (spacing / 2)
                addOval(androidx.compose.ui.geometry.Rect(left = centerX - holeRadius, top = holeMarginTop - holeRadius, right = centerX + holeRadius, bottom = holeMarginTop + holeRadius))
            }
            fillType = PathFillType.EvenOdd
        }
        return Outline.Generic(path)
    }
}