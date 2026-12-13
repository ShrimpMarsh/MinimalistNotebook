package com.example.minimalistnotebook.ui.screens.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.minimalistnotebook.data.AppPreferences
import com.example.minimalistnotebook.data.ReminderPreferences
import com.example.minimalistnotebook.service.ReminderScheduler
import com.example.minimalistnotebook.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onExport: suspend () -> String,
    onExportWordPack: suspend () -> String = { "" },
    reminderPrefs: ReminderPreferences?,
    appPrefs: AppPreferences? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val reminderSettings by (reminderPrefs?.settings?.collectAsState(initial = ReminderPreferences.ReminderSettings())
        ?: remember { mutableStateOf(ReminderPreferences.ReminderSettings()) })

    val appSettings by appPrefs?.settings?.collectAsState(initial = AppPreferences.AppSettings())
        ?: remember { mutableStateOf(AppPreferences.AppSettings()) }

    var showReminderDialog by remember { mutableStateOf(false) }
    var editingHour by remember { mutableIntStateOf(reminderSettings.hour) }
    var editingMinute by remember { mutableIntStateOf(reminderSettings.minute) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showDailyWordsDialog by remember { mutableStateOf(false) }

    // Phase 3.9: 中/英 切换
    var useChinese by remember { mutableStateOf(false) }
    val T = if (useChinese) SettingsStrings.ZH else SettingsStrings.EN

    // 通知权限申请器（Android 13 及以上）
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            checkExactAlarmPermission(context)
        } else {
            Toast.makeText(
                context,
                "Notification permission is required for review reminders to work.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun requestReminderPermissionsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            checkExactAlarmPermission(context)
        }
    }

    // 导出 Launcher（放在 Composable 顶层）
    var pendingExportJson by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val json = pendingExportJson ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray())
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Export completed", Toast.LENGTH_SHORT).show()
                    }
                    if (reminderPrefs != null) {
                        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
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

    // Phase 4.8: 导出词包 Launcher
    var pendingWordPackJson by remember { mutableStateOf<String?>(null) }
    val exportWordPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val json = pendingWordPackJson ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray())
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Word pack exported", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Export failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    val bgGradient = Brush.verticalGradient(
        colors = listOf(PremiumBg, GradientBottom)
    )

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

            // 返回按钮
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

            // 标题
            Text(T.settings, fontSize = 36.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, color = DeepText)
            Spacer(modifier = Modifier.height(40.dp))

            // ========== 功能卡片列表 ==========
            // --- Export Data ---
            SettingCard(title = T.exportData, subtitle = T.exportSubtitle) {
                coroutineScope.launch {
                    pendingExportJson = onExport()
                    exportLauncher.launch("minimalist_notebook_backup.json")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // --- Export as Word Pack ---
            SettingCard(title = T.exportWordPack, subtitle = T.exportWordPackSubtitle) {
                coroutineScope.launch {
                    pendingWordPackJson = onExportWordPack()
                    exportWordPackLauncher.launch("word_pack.json")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // --- Review Reminder ---
            SettingCard(
                title = if (reminderSettings.enabled) T.reminderOn else T.reminderOff,
                subtitle = if (reminderSettings.enabled) "${"%02d".format(reminderSettings.hour)}:${"%02d".format(reminderSettings.minute)}" else T.tapToConfigure
            ) {
                editingHour = reminderSettings.hour
                editingMinute = reminderSettings.minute
                showReminderDialog = true
            }

            Spacer(modifier = Modifier.height(12.dp))

            // --- Backup Reminder Toggle ---
            SettingToggleCard(
                title = T.backupReminder,
                subtitle = T.backupSubtitle,
                checked = reminderSettings.backupReminderEnabled,
                onCheckedChange = { enabled ->
                    coroutineScope.launch {
                        if (!enabled) {
                            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                            reminderPrefs?.setLastBackupDate(today)
                        } else {
                            reminderPrefs?.setLastBackupDate("")
                        }
                        reminderPrefs?.setBackupReminderEnabled(enabled)
                    }
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // --- About ---
            SettingCard(title = T.about, subtitle = T.aboutSubtitle) {
                showAboutDialog = true
            }

            Spacer(modifier = Modifier.height(12.dp))

            // --- Daily New Words ---
            SettingCard(
                title = T.dailyNewWords,
                subtitle = "${T.dailyNewWordsSubtitle} ${appSettings.dailyNewWords} ${T.perDay}."
            ) {
                showDailyWordsDialog = true
            }

            Spacer(modifier = Modifier.height(24.dp))

            // --- 中/英 切换按钮（底部居中） ---
            Text(
                text = if (useChinese) T.switchToEnglish else T.switchToChinese,
                fontSize = 13.sp,
                fontFamily = FontFamily.Serif,
                color = DeepText.copy(alpha = 0.45f),
                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                modifier = Modifier
                    .clickable { useChinese = !useChinese }
                    .padding(vertical = 8.dp, horizontal = 16.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // 提醒时间设置弹窗
    if (showReminderDialog && reminderPrefs != null) {
        ReminderTimeDialog(
            useChinese = useChinese,
            hour = editingHour,
            minute = editingMinute,
            onHourChange = { editingHour = it },
            onMinuteChange = { editingMinute = it },
            enabled = reminderSettings.enabled,
            onEnabledChange = { enabled ->
                coroutineScope.launch { reminderPrefs.setEnabled(enabled) }
                if (enabled) {
                    requestReminderPermissionsIfNeeded()
                } else {
                    ReminderScheduler.cancel(context)
                }
            },
            onConfirm = {
                val wasDisabled = !reminderSettings.enabled
                coroutineScope.launch {
                    reminderPrefs.setTime(editingHour, editingMinute)
                    if (wasDisabled) {
                        reminderPrefs.setEnabled(true)
                    }
                }
                if (wasDisabled) {
                    requestReminderPermissionsIfNeeded()
                }
                ReminderScheduler.schedule(context, editingHour, editingMinute)
                showReminderDialog = false
            },
            onDismiss = { showReminderDialog = false }
        )
    }

    // About 弹窗
    if (showAboutDialog) {
        AboutDialog(useChinese = useChinese, onDismiss = { showAboutDialog = false })
    }

    // Daily New Words 弹窗
    if (showDailyWordsDialog && appPrefs != null) {
        var editingDailyWords by remember { mutableIntStateOf(appSettings.dailyNewWords) }

        androidx.compose.ui.window.Dialog(onDismissRequest = { showDailyWordsDialog = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PremiumBg, RoundedCornerShape(24.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(T.dailyNewWords, fontSize = 20.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = DeepText)
                Spacer(modifier = Modifier.height(4.dp))
                Text(T.dailyWordsDesc, fontSize = 13.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.6f))
                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(DeepBurgundy.copy(alpha = 0.1f))
                            .clickable {
                                if (editingDailyWords > 1) editingDailyWords--
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("-", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = DeepBurgundy)
                    }

                    Spacer(modifier = Modifier.width(20.dp))
                    Text(
                        text = "$editingDailyWords",
                        fontSize = 32.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        color = DeepText
                    )
                    Spacer(modifier = Modifier.width(20.dp))

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(DeepBurgundy.copy(alpha = 0.1f))
                            .clickable {
                                if (editingDailyWords < 100) editingDailyWords++
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("+", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = DeepBurgundy)
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        T.cancel,
                        fontSize = 16.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        color = DeepText.copy(alpha = 0.5f),
                        modifier = Modifier
                            .clickable { showDailyWordsDialog = false }
                            .padding(12.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        T.save,
                        fontSize = 16.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        color = WarmOrange,
                        modifier = Modifier
                            .clickable {
                                coroutineScope.launch {
                                    appPrefs.setDailyNewWords(editingDailyWords)
                                }
                                showDailyWordsDialog = false
                            }
                            .padding(12.dp)
                    )
                }
            }
        }
    }
}

private fun checkExactAlarmPermission(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        !ReminderScheduler.canScheduleExactAlarms(context)
    ) {
        Toast.makeText(
            context,
            "Allow alarms & reminders on the next screen for on-time notifications.",
            Toast.LENGTH_LONG
        ).show()
        runCatching {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            context.startActivity(intent)
        }
    }
}

@Composable
private fun SettingToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = DeepBurgundy)
                Spacer(modifier = Modifier.height(2.dp))
                Text(subtitle, fontSize = 13.sp, fontFamily = FontFamily.Serif, color = DeepBurgundy.copy(alpha = 0.65f))
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = WarmOrange,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = DeepText.copy(alpha = 0.15f)
                )
            )
        }
    }
}

@Composable
private fun SettingCard(title: String, subtitle: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = DeepBurgundy)
                Spacer(modifier = Modifier.height(2.dp))
                Text(subtitle, fontSize = 13.sp, fontFamily = FontFamily.Serif, color = DeepBurgundy.copy(alpha = 0.65f))
            }
            Text("›", fontSize = 22.sp, color = DeepBurgundy.copy(alpha = 0.5f), fontFamily = FontFamily.Serif)
        }
    }
}

@Composable
private fun AboutDialog(useChinese: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val repoUrl = "https://github.com/ShrimpMarsh/MinimalistNotebook"
    val A = if (useChinese) SettingsStrings.ZH else SettingsStrings.EN

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(PremiumBg, RoundedCornerShape(24.dp))
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 标题
            Text(
                A.aboutTitle,
                fontSize = 24.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Black,
                color = DeepText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                A.aboutVersion,
                fontSize = 16.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                color = DeepBurgundy
            )

            Spacer(modifier = Modifier.height(24.dp))
            HorizontalDivider(color = DeepText.copy(alpha = 0.1f))
            Spacer(modifier = Modifier.height(20.dp))

            // 开发者
            Text(
                A.aboutDeveloper,
                fontSize = 15.sp,
                fontFamily = FontFamily.Serif,
                color = DeepText,
                lineHeight = 22.sp
            )
            Text(
                A.aboutLicense,
                fontSize = 14.sp,
                fontFamily = FontFamily.Serif,
                color = DeepBurgundy,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 项目地址
            Text(
                A.aboutRepository,
                fontSize = 13.sp,
                fontFamily = FontFamily.Serif,
                color = DeepText.copy(alpha = 0.5f)
            )
            Text(
                "github.com/ShrimpMarsh/MinimalistNotebook",
                fontSize = 12.sp,
                fontFamily = FontFamily.Serif,
                color = WarmOrange.copy(alpha = 0.8f),
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(24.dp))
            HorizontalDivider(color = DeepText.copy(alpha = 0.1f))
            Spacer(modifier = Modifier.height(20.dp))

            // GitHub star support文案
            Text(
                A.aboutSupportTitle,
                fontSize = 18.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                color = DeepText
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                A.aboutSupportDesc,
                fontSize = 13.sp,
                fontFamily = FontFamily.Serif,
                color = DeepText.copy(alpha = 0.65f),
                lineHeight = 20.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(18.dp))

            // 前往 GitHub 点亮 Star 按钮
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(WarmOrange)
                    .clickable {
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(repoUrl))
                            context.startActivity(intent)
                        }.onFailure {
                            Toast.makeText(context, "No browser found", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    A.aboutStarBtn,
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 关闭按钮
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepBurgundy)
                    .clickable { onDismiss() }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    A.aboutClose,
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun ReminderTimeDialog(
    useChinese: Boolean,
    hour: Int,
    minute: Int,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val R = if (useChinese) SettingsStrings.ZH else SettingsStrings.EN
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(PremiumBg, RoundedCornerShape(24.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(R.reminderDialogTitle, fontSize = 20.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = DeepText)
            Spacer(modifier = Modifier.height(16.dp))

            // 开关
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(R.enableLabel, fontSize = 16.sp, fontFamily = FontFamily.Serif, color = DeepText)
                Box(
                    modifier = Modifier
                        .size(48.dp, 28.dp)
                        .background(
                            if (enabled) WarmOrange else DeepText.copy(alpha = 0.15f),
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { onEnabledChange(!enabled) }
                        .padding(2.dp),
                    contentAlignment = if (enabled) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .background(Color.White, CircleShape)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (enabled) {
                // 时间滚轮选择
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    TimeWheelColumn(
                        value = hour,
                        range = 0..23,
                        onChange = onHourChange,
                        label = R.timeHour
                    )
                    Text(":", fontSize = 28.sp, fontFamily = FontFamily.Serif, color = DeepText, modifier = Modifier.padding(horizontal = 6.dp))
                    TimeWheelColumn(
                        value = minute,
                        range = 0..59,
                        onChange = onMinuteChange,
                        label = R.timeMin
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    R.dialogCancel,
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    color = DeepText.copy(alpha = 0.5f),
                    modifier = Modifier
                        .clickable { onDismiss() }
                        .padding(12.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    R.dialogSave,
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    color = WarmOrange,
                    modifier = Modifier
                        .clickable { onConfirm() }
                        .padding(12.dp)
                )
            }
        }
    }
}

@Composable
private fun TimeWheelColumn(
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    label: String
) {
    val itemHeightDp = 36.dp
    val visibleItems = 5 // 显示 5 行（中间那行是选中）
    val listHeight = itemHeightDp * visibleItems

    // 构建显示列表：前后 padding 让滚轴有缓冲
    val items = remember {
        val list = mutableListOf<Int?>()
        repeat(visibleItems) { list.add(null) }
        list.addAll(range.toList())
        repeat(visibleItems) { list.add(null) }
        list
    }

    // 当前值在 items 中的索引
    val currentIndex = items.indexOf(value).let { if (it < 0) visibleItems + range.indexOf(value) else it }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = currentIndex)
    val coroutineScope = rememberCoroutineScope()

    // 监听滚动自动更新选中值
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            if (info.visibleItemsInfo.isNotEmpty()) {
                val center = info.viewportEndOffset / 2
                info.visibleItemsInfo.minByOrNull {
                    kotlin.math.abs(it.offset + it.size / 2 - center)
                }?.index
            } else null
        }.collect { centerIndex ->
            if (centerIndex != null) {
                val raw = items.getOrNull(centerIndex)
                if (raw != null && raw in range && raw != value) {
                    onChange(raw)
                }
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(72.dp)
    ) {
        Box(
            modifier = Modifier
                .height(listHeight)
                .width(72.dp)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.matchParentSize()
            ) {
                itemsIndexed(items) { index, item ->
                    if (item == null) {
                        Box(modifier = Modifier.height(itemHeightDp))
                    } else {
                        val selected = item == value
                        Box(
                            modifier = Modifier
                                .height(itemHeightDp)
                                .fillMaxWidth()
                                .clickable {
                                    coroutineScope.launch {
                                        listState.animateScrollToItem(index)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "%02d".format(item),
                                fontSize = if (selected) 24.sp else 16.sp,
                                fontFamily = FontFamily.Serif,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) DeepText else DeepText.copy(alpha = 0.3f),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            // 渐变遮罩：顶部和底部淡出
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                PremiumBg,
                                Color.Transparent,
                                Color.Transparent,
                                PremiumBg
                            ),
                            startY = 0f,
                            endY = Float.POSITIVE_INFINITY
                        )
                    )
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(label, fontSize = 12.sp, fontFamily = FontFamily.Serif, color = DeepText.copy(alpha = 0.4f))
    }
}

// ========== 中/英 字符串资源 ==========
data class SettingsStrings(
    val settings: String,
    val exportData: String,
    val exportSubtitle: String,
    val exportWordPack: String,
    val exportWordPackSubtitle: String,
    val reminderOn: String,
    val reminderOff: String,
    val tapToConfigure: String,
    val backupReminder: String,
    val backupSubtitle: String,
    val about: String,
    val aboutSubtitle: String,
    val dailyNewWords: String,
    val dailyNewWordsSubtitle: String,
    val perDay: String,
    val switchToChinese: String,
    val switchToEnglish: String,
    val cancel: String,
    val save: String,
    val dailyWordsDesc: String,
    // About dialog
    val aboutTitle: String,
    val aboutVersion: String,
    val aboutDeveloper: String,
    val aboutLicense: String,
    val aboutRepository: String,
    val aboutSupportTitle: String,
    val aboutSupportDesc: String,
    val aboutStarBtn: String,
    val aboutClose: String,
    // Reminder dialog
    val reminderDialogTitle: String,
    val enableLabel: String,
    val timeHour: String,
    val timeMin: String,
    val dialogCancel: String,
    val dialogSave: String,
) {
    companion object {
        val EN = SettingsStrings(
            settings = "Settings",
            exportData = "Export Data",
            exportSubtitle = "Back up all words to a JSON file",
            exportWordPack = "Export as Word Pack",
            exportWordPackSubtitle = "Share a clean word pack (no progress data)",
            reminderOn = "Review Reminder · On",
            reminderOff = "Review Reminder",
            tapToConfigure = "Tap to configure",
            backupReminder = "Backup Reminder",
            backupSubtitle = "Remind to export every 7 days",
            about = "About",
            aboutSubtitle = "Version · Repo · Support",
            dailyNewWords = "Daily New Words",
            dailyNewWordsSubtitle = "New words per session:",
            perDay = "",
            switchToChinese = "Switch to 中文",
            switchToEnglish = "Change to English",
            cancel = "Cancel",
            save = "Save",
            dailyWordsDesc = "How many new words to study each session",
            aboutTitle = "Minimalist Notebook",
            aboutVersion = "v3.1",
            aboutDeveloper = "Independent Developer · ShrimpMarsh",
            aboutLicense = "Free & Open Source",
            aboutRepository = "Repository",
            aboutSupportTitle = "Support the Project",
            aboutSupportDesc = "If this app helps you,\ngive it a star on GitHub",
            aboutStarBtn = "Star on GitHub",
            aboutClose = "Close",
            reminderDialogTitle = "Review Reminder",
            enableLabel = "Enable Reminder",
            timeHour = "Hour",
            timeMin = "Min",
            dialogCancel = "Cancel",
            dialogSave = "Save",
        )

        val ZH = SettingsStrings(
            settings = "设置",
            exportData = "导出数据",
            exportSubtitle = "将所有单词备份为 JSON 文件",
            exportWordPack = "导出词包",
            exportWordPackSubtitle = "分享不含复习进度的纯净词包",
            reminderOn = "复习提醒 · 已开启",
            reminderOff = "复习提醒",
            tapToConfigure = "点击设置",
            backupReminder = "备份提醒",
            backupSubtitle = "每 7 天提醒导出一次",
            about = "关于",
            aboutSubtitle = "版本 · 仓库 · 支持",
            dailyNewWords = "每日新增词汇",
            dailyNewWordsSubtitle = "每轮学习新词:",
            perDay = "个",
            switchToChinese = "Switch to 中文",
            switchToEnglish = "Change to English",
            cancel = "取消",
            save = "保存",
            dailyWordsDesc = "每轮学习多少新词",
            aboutTitle = "Minimalist Notebook",
            aboutVersion = "v3.1",
            aboutDeveloper = "独立开发者 · ShrimpMarsh",
            aboutLicense = "免费开源",
            aboutRepository = "项目仓库",
            aboutSupportTitle = "支持项目",
            aboutSupportDesc = "如果这个应用对你有帮助，\n在 GitHub 上点个 Star",
            aboutStarBtn = "去 GitHub 点 Star",
            aboutClose = "关闭",
            reminderDialogTitle = "复习提醒",
            enableLabel = "开启提醒",
            timeHour = "时",
            timeMin = "分",
            dialogCancel = "取消",
            dialogSave = "保存",
        )
    }
}
