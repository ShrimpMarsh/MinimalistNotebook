package com.example.minimalistnotebook.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.example.minimalistnotebook.ui.theme.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchTextSheet(
    initialText: String = "",
    onDismiss: () -> Unit,
    onBatchSave: (List<String>) -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // 统一的高级色彩规范 — 从 Theme 导入

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PremiumBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = "Batch Text Entry",
                fontSize = 24.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                color = DeepText
            )

            Text(
                text = "Separate words with spaces, commas, or new lines.",
                fontSize = 14.sp,
                fontFamily = FontFamily.Serif,
                color = DeepText.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(CardBg, RoundedCornerShape(16.dp))
                    .border(1.dp, DeepText.copy(alpha = 0.1f), RoundedCornerShape(16.dp)) // 🌟 极细的浅色边框
                    .padding(16.dp)
            ) {
                if (text.isEmpty()) {
                    Text(
                        text = "e.g.\napple\nbanana, cherry\ndog",
                        color = DeepText.copy(alpha = 0.3f),
                        fontFamily = FontFamily.Serif,
                        fontSize = 16.sp
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = TextStyle(
                        color = DeepText,
                        fontSize = 16.sp,
                        fontFamily = FontFamily.Serif,
                        lineHeight = 24.sp
                    ),
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 液态玻璃 Smart Import 按钮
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
                    .clickable {
                        val words = text.split(Regex("[\\s,;，；\n]+"))
                            .filter { it.isNotBlank() }
                            .map { it.trim().lowercase() }
                            .distinct()

                        if (words.isNotEmpty()) {
                            onBatchSave(words)
                        }
                        onDismiss()
                    },
                contentAlignment = Alignment.Center
            ) {
                // 高光层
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
                Text("Smart Import", fontSize = 16.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}