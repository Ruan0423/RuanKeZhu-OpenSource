package com.ruankezhu.app.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruankezhu.app.R
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.CardShape
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.SmallTileShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.BorderStroke

@Composable
fun ChaoxingTutorialCard(modifier: Modifier = Modifier) {
    val hapticFeedback = LocalHapticFeedback.current
    var isShowDialog by remember { mutableStateOf(false) }
    Card(
        onClick = {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
            isShowDialog = true
        },
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = AppColors.SurfaceWhite),
        border = BorderStroke(0.8.dp, AppColors.Hair),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp, 12.dp)
        ) {
            InnerTile(
                shape = SmallTileShape,
                padding = PaddingValues(0.dp),
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_circle_question_mark),
                    contentDescription = null,
                    tint = AppColors.Ink,
                    modifier = Modifier
                        .size(24.dp)
                        .align(Alignment.Center)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "学习通使用教程",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 22.sp,
                    color = AppColors.Ink
                )
                Text(
                    "签到与本地监听说明",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = AppColors.Titanium
                )
            }
        }
    }
    if (isShowDialog) {
        AlertDialog(
            onDismissRequest = { isShowDialog = false },
            title = { Text("学习通使用教程") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    TutorialStep("1. 登录学习通", "在「签到」页输入学习通手机号和密码完成登录，登录后可看到课程列表。")
                    TutorialStep("2. 签到", "课程列表会自动刷新，出现签到活动后点击对应课程进入签到。")
                    TutorialStep(
                        "3. 手动监听",
                        "保持 App 后台运行，可实时收到 IM 签到提醒；关闭 App 后监听结束。"
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { isShowDialog = false }) {
                    Text("知道了", color = AppColors.Ink)
                }
            }
        )
    }
}

@Composable
private fun TutorialStep(title: String, content: String) {
    Column(modifier = Modifier.padding(vertical = 6.dp)) {
        Text(
            title,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = AppColors.Ink
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            content,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = AppColors.Titanium
        )
    }
}
