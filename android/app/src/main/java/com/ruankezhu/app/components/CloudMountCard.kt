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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruankezhu.app.api.CloudMountApi
import com.ruankezhu.app.entity.CloudMountStatus
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton
import com.ruankezhu.app.ui.theme.StatusChip
import com.ruankezhu.app.ui.theme.StatusTone
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun CloudMountCard(
    status: CloudMountStatus?,
    isConfigured: Boolean,
    isBusy: Boolean,
    canStart: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    configSummary: String? = null,
    title: String = "云端挂载",
    startLabel: String = "开启挂载",
    stopLabel: String = "停止挂载"
) {
    val hapticFeedback = LocalHapticFeedback.current
    val timeFormatter = remember {
        DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
    }
    val isRunning = status?.isRunning == true
    val isErrorState = status?.state == CloudMountApi.STATE_LOGIN_EXPIRED ||
            status?.state == CloudMountApi.STATE_ERROR
    val tone = when {
        isErrorState -> StatusTone.Warning
        isRunning -> StatusTone.Positive
        else -> StatusTone.Neutral
    }
    AppCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Ink,
                    modifier = Modifier.weight(1f)
                )
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = AppColors.Ink
                    )
                } else if (isConfigured) {
                    StatusChip(
                        text = cloudMountStateText(status),
                        tone = tone
                    )
                } else {
                    StatusChip(
                        text = "未配置",
                        tone = StatusTone.Warning
                    )
                }
            }
            if (!isConfigured) {
                Text(
                    "${title}未配置",
                    fontSize = 13.sp,
                    color = AppColors.Ember
                )
            } else {
                if (configSummary != null && configSummary.isNotBlank()) {
                    Text(
                        configSummary,
                        fontSize = 12.sp,
                        color = AppColors.Titanium
                    )
                }
                status?.message?.takeIf { it.isNotBlank() }?.let { message ->
                    Text(
                        message,
                        fontSize = 12.sp,
                        color = if (isErrorState) AppColors.Ember else AppColors.Titanium
                    )
                }
                InnerTile(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "最近活跃：${formatCloudMountTime(status?.lastActiveAt.orEmpty(), timeFormatter)}" +
                                "  已签到：${status?.signCount ?: 0} 次",
                        fontSize = 12.sp,
                        color = AppColors.Titanium
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryGlassButton(
                    text = startLabel,
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                        onStart()
                    },
                    enabled = isConfigured && !isBusy && canStart && !isRunning,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onStop()
                    },
                    enabled = isConfigured && !isBusy && isRunning,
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
                    Text(stopLabel, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

private fun cloudMountStateText(status: CloudMountStatus?): String {
    if (status == null) return "未开启"
    return when (status.state) {
        CloudMountApi.STATE_LISTENING -> "监听中"
        CloudMountApi.STATE_WAITING -> "等待签到"
        CloudMountApi.STATE_SIGNING -> "正在签到"
        CloudMountApi.STATE_SUCCESS -> "签到成功，继续监听"
        CloudMountApi.STATE_LOGIN_EXPIRED -> "登录已失效，请重新绑定或登录"
        CloudMountApi.STATE_STOPPED -> "已停止"
        CloudMountApi.STATE_ERROR -> "轮询或签到异常"
        else -> status.message.ifBlank { status.state.ifBlank { "未开启" } }
    }
}

private fun formatCloudMountTime(value: String, formatter: DateTimeFormatter): String {
    if (value.isBlank()) return "无"
    return runCatching { formatter.format(Instant.parse(value)) }.getOrDefault(value)
}
