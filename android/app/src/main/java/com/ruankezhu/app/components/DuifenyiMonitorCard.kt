package com.ruankezhu.app.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruankezhu.app.api.DuifenyiMonitor
import com.ruankezhu.app.api.DuifenyiMonitorStatus
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.InputShape
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton
import com.ruankezhu.app.ui.theme.StatusChip
import com.ruankezhu.app.ui.theme.StatusTone

@Composable
fun DuifenyiMonitorCard(
    status: DuifenyiMonitorStatus,
    isRunning: Boolean,
    isEnabled: Boolean,
    disabledHint: String,
    onStart: () -> Unit,
    onStop: () -> Unit,
    delayText: String,
    onDelayChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    configSummary: String? = null
) {
    val hapticFeedback = LocalHapticFeedback.current
    val isError = status.state == DuifenyiMonitor.STATE_ERROR ||
            status.state == DuifenyiMonitor.STATE_LOGIN_EXPIRED
    val tone = when {
        isError -> StatusTone.Warning
        isRunning || status.state == DuifenyiMonitor.STATE_SUCCESS -> StatusTone.Positive
        else -> StatusTone.Neutral
    }
    AppCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "实时监听",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Ink,
                    modifier = Modifier.weight(1f)
                )
                if (isRunning && status.state == DuifenyiMonitor.STATE_SIGNING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = AppColors.Ink
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                StatusChip(
                    text = duifenyiMonitorStateText(status),
                    tone = tone
                )
            }
            if (configSummary != null && configSummary.isNotBlank()) {
                Text(
                    configSummary,
                    fontSize = 12.sp,
                    color = AppColors.Titanium
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = delayText,
                    onValueChange = onDelayChange,
                    label = { Text("延迟秒数") },
                    singleLine = true,
                    enabled = isEnabled && !isRunning,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = InputShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.Ink,
                        unfocusedBorderColor = AppColors.Titanium2.copy(alpha = 0.35f),
                        disabledBorderColor = AppColors.Titanium2.copy(alpha = 0.2f),
                        focusedContainerColor = AppColors.Tile,
                        unfocusedContainerColor = AppColors.Tile,
                        disabledContainerColor = AppColors.Tile,
                        cursorColor = AppColors.Ink,
                        focusedLabelColor = AppColors.Ink,
                        unfocusedLabelColor = AppColors.Titanium,
                        focusedTextColor = AppColors.Ink,
                        unfocusedTextColor = AppColors.Ink,
                        disabledTextColor = AppColors.Titanium
                    ),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "0~120 秒",
                    fontSize = 12.sp,
                    color = AppColors.Titanium
                )
            }
            InnerTile(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (isRunning) {
                        val countdownAction = when (status.state) {
                            DuifenyiMonitor.STATE_SIGNING -> "后签到"
                            DuifenyiMonitor.STATE_WAITING -> "后签到"
                            else -> "后检查"
                        }
                        Text(
                            "已检查 ${status.pollCount} 次 · 上次 ${status.lastCheckAt.ifBlank { "—" }}" +
                                    " · ${status.countdown}s $countdownAction",
                            fontSize = 12.sp,
                            color = AppColors.Titanium
                        )
                    } else {
                        Text(
                            if (status.lastCheckAt.isBlank()) "尚未开始检查"
                            else "已检查 ${status.pollCount} 次 · 上次 ${status.lastCheckAt}",
                            fontSize = 12.sp,
                            color = AppColors.Titanium
                        )
                    }
                    if (status.remainingSeconds > 0) {
                        Text(
                            "签到剩余 ${status.remainingSeconds} 秒",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.Ink
                        )
                    }
                    Text(
                        "本次已签到 ${status.signCount} 次",
                        fontSize = 12.sp,
                        color = AppColors.Titanium
                    )
                }
            }
            if (status.message.isNotBlank()) {
                Text(
                    status.message,
                    fontSize = 12.sp,
                    color = if (isError) AppColors.Ember else AppColors.Titanium
                )
            }
            if (!isEnabled && !isRunning && disabledHint.isNotBlank()) {
                Text(
                    disabledHint,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppColors.Ember
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryGlassButton(
                    text = "开始监听",
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                        onStart()
                    },
                    enabled = isEnabled && !isRunning,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onStop()
                    },
                    enabled = isRunning,
                    shape = PillShape,
                    border = BorderStroke(1.dp, AppColors.Titanium2.copy(alpha = 0.3f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AppColors.Ink,
                        disabledContentColor = AppColors.Titanium2
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                ) {
                    Text("停止监听", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

private fun duifenyiMonitorStateText(status: DuifenyiMonitorStatus): String =
    when (status.state) {
        DuifenyiMonitor.STATE_LISTENING -> "监听中"
        DuifenyiMonitor.STATE_WAITING -> "等待签到"
        DuifenyiMonitor.STATE_SIGNING -> "正在签到"
        DuifenyiMonitor.STATE_SUCCESS -> "签到成功，继续监听"
        DuifenyiMonitor.STATE_LOGIN_EXPIRED -> "登录已失效，请重新登录"
        DuifenyiMonitor.STATE_STOPPED -> "已停止"
        DuifenyiMonitor.STATE_ERROR -> "轮询或签到异常"
        else -> status.message.ifBlank { status.state.ifBlank { "未启动" } }
    }
