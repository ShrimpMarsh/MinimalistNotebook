package com.example.minimalistnotebook.ui.screens.settings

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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.minimalistnotebook.data.ReminderPreferences
import com.example.minimalistnotebook.ui.theme.*
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
    reminderPrefs: ReminderPreferences?
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val reminderSettings by (reminderPrefs?.settings?.collectAsState(initial = ReminderPreferences.ReminderSettings())
        ?: remember { mutableStateOf(ReminderPreferences.ReminderSettings()) })

    var showReminderDialog by remember { mutableStateOf(false) }
    var editingHour by remember { mutableIntStateOf(reminderSettings.hour) }
    var editingMinute by remember { mutableIntStateOf(reminderSettings.minute) }
    var showAboutDialog by remember { mutableStateOf(false) }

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
                        Toast.makeText(context, "导出成功", Toast.LENGTH_SHORT).show()
                    }
                    if (reminderPrefs != null) {
                        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        reminderPrefs.setLastBackupDate(today)
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "导出失败: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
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
            Text("Settings", fontSize = 36.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, color = DeepText)
            Spacer(modifier = Modifier.height(40.dp))

            // ========== 功能卡片列表 ==========
            // --- Export Data ---
            SettingCard(title = "📤 Export Data", subtitle = "Backup your word list as JSON") {
                coroutineScope.launch {
                    pendingExportJson = onExport()
                    exportLauncher.launch("minimalist_notebook_backup.json")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // --- Review Reminder ---
            SettingCard(
                title = if (reminderSettings.enabled) "🔔 Daily Review Reminder" else "🔕 Daily Review Reminder",
                subtitle = if (reminderSettings.enabled) "${"%02d".format(reminderSettings.hour)}:${"%02d".format(reminderSettings.minute)}" else "Tap to configure"
            ) {
                editingHour = reminderSettings.hour
                editingMinute = reminderSettings.minute
                showReminderDialog = true
            }

            Spacer(modifier = Modifier.height(12.dp))

            // --- Backup Reminder Toggle ---
            SettingToggleCard(
                title = "💾 Backup Reminder",
                subtitle = "Remind me to export a backup. Off = snooze 30 days.",
                checked = reminderSettings.backupReminderEnabled,
                onCheckedChange = { enabled ->
                    coroutineScope.launch {
                        if (!enabled) {
                            // 关闭 = 暂停30天：记录今天的日期为最后备份日期
                            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                            reminderPrefs?.setLastBackupDate(today)
                        } else {
                            // 重新打开 = 清除暂停状态，让 30 天后能再弹
                            reminderPrefs?.setLastBackupDate("")
                        }
                        reminderPrefs?.setBackupReminderEnabled(enabled)
                    }
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // --- About ---
            SettingCard(title = "About", subtitle = "Minimalist Notebook v2.0") {
                showAboutDialog = true
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // 提醒时间设置弹窗
    if (showReminderDialog && reminderPrefs != null) {
        ReminderTimeDialog(
            hour = editingHour,
            minute = editingMinute,
            onHourChange = { editingHour = it },
            onMinuteChange = { editingMinute = it },
            enabled = reminderSettings.enabled,
            onEnabledChange = { enabled ->
                coroutineScope.launch { reminderPrefs.setEnabled(enabled) }
            },
            onConfirm = {
                coroutineScope.launch {
                    reminderPrefs.setTime(editingHour, editingMinute)
                    if (!reminderSettings.enabled) {
                        reminderPrefs.setEnabled(true)
                    }
                }
                showReminderDialog = false
            },
            onDismiss = { showReminderDialog = false }
        )
    }

    // About 弹窗
    if (showAboutDialog) {
        AboutDialog(onDismiss = { showAboutDialog = false })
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
                    checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                    checkedTrackColor = WarmOrange,
                    uncheckedThumbColor = androidx.compose.ui.graphics.Color.White,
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
private fun AboutDialog(onDismiss: () -> Unit) {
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
                "Minimalist Notebook",
                fontSize = 24.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Black,
                color = DeepText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "v2.0",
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
                "独立开发者 • ShrimpMarsh",
                fontSize = 15.sp,
                fontFamily = FontFamily.Serif,
                color = DeepText,
                lineHeight = 22.sp
            )
            Text(
                "免费开源 • 永不收费",
                fontSize = 14.sp,
                fontFamily = FontFamily.Serif,
                color = DeepBurgundy,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 项目地址
            Text(
                "项目地址",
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

            // 捐赠文案
            Text(
                "☕ 请杯咖啡",
                fontSize = 18.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                color = DeepText
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "如果这个 app 对你有一点点帮助，\n欢迎请我喝杯咖啡，支持持续更新 ❤️",
                fontSize = 13.sp,
                fontFamily = FontFamily.Serif,
                color = DeepText.copy(alpha = 0.65f),
                lineHeight = 20.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            // 两个收款码占位
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                // 微信收款码占位
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(100.dp)
                            .background(DeepText.copy(alpha = 0.06f), RoundedCornerShape(12.dp))
                            .border(1.dp, DeepText.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "微信收款码",
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Serif,
                            color = DeepText.copy(alpha = 0.4f),
                            lineHeight = 16.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "微信",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Serif,
                        color = DeepText.copy(alpha = 0.45f)
                    )
                }
                // 支付宝收款码占位
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(100.dp)
                            .background(DeepText.copy(alpha = 0.06f), RoundedCornerShape(12.dp))
                            .border(1.dp, DeepText.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "支付宝收款码",
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Serif,
                            color = DeepText.copy(alpha = 0.4f),
                            lineHeight = 16.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "支付宝",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Serif,
                        color = DeepText.copy(alpha = 0.45f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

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
                    "关闭",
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
    hour: Int,
    minute: Int,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(PremiumBg, RoundedCornerShape(24.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Review Reminder", fontSize = 20.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = DeepText)
            Spacer(modifier = Modifier.height(16.dp))

            // 开关
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Enable Reminder", fontSize = 16.sp, fontFamily = FontFamily.Serif, color = DeepText)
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
                        label = "Hour"
                    )
                    Text(":", fontSize = 28.sp, fontFamily = FontFamily.Serif, color = DeepText, modifier = Modifier.padding(horizontal = 6.dp))
                    TimeWheelColumn(
                        value = minute,
                        range = 0..59,
                        onChange = onMinuteChange,
                        label = "Min"
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    "Cancel",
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
                    "Save",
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