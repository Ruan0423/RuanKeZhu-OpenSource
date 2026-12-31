package com.ruankezhu.app.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import com.ruankezhu.app.R
import com.ruankezhu.app.entity.SignPlatform
import com.ruankezhu.app.ui.theme.GlassCircleButton
import com.ruankezhu.app.ui.theme.PageTitle
import com.ruankezhu.app.ui.theme.SegmentedCapsule
import com.ruankezhu.app.utilities.SignMonitorPresence

@Serializable
object SignHomeDestination

@Composable
fun SignHomeScreen(
    selectedPlatform: SignPlatform,
    onSelectPlatform: (SignPlatform) -> Unit,
    isShowSettings: Boolean,
    onOpenSettings: () -> Unit,
    chaoxingContent: @Composable () -> Unit
) {
    val hapticFeedback = LocalHapticFeedback.current
    var pendingPlatform by remember { mutableStateOf<SignPlatform?>(null) }
    val requestSelectPlatform: (SignPlatform) -> Unit = { platform ->
        if (platform != selectedPlatform && SignMonitorPresence.isRunning(selectedPlatform)) {
            pendingPlatform = platform
        } else {
            onSelectPlatform(platform)
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PageTitle(
                title = "签到",
                subtitle = "当前平台：${selectedPlatform.displayName}",
                modifier = Modifier.weight(1f)
            )
            if (isShowSettings) {
                GlassCircleButton(
                    iconRes = R.drawable.ic_settings,
                    contentDescription = "设置",
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onOpenSettings()
                    }
                )
            }
        }
        SegmentedCapsule(
            options = SignPlatform.entries.map { it.displayName },
            selectedIndex = SignPlatform.entries.indexOf(selectedPlatform),
            onSelected = { index ->
                hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                requestSelectPlatform(SignPlatform.entries[index])
            },
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when (selectedPlatform) {
                SignPlatform.CHAOXING -> chaoxingContent()
                SignPlatform.WEIZHUJIAO -> WzjsignScreen()
                SignPlatform.DUIFENYI -> DuifenyiScreen()
            }
        }
    }
    pendingPlatform?.let { platform ->
        AlertDialog(
            onDismissRequest = { pendingPlatform = null },
            icon = {
                Icon(
                    painterResource(R.drawable.ic_circle_question_mark),
                    contentDescription = null
                )
            },
            title = { Text("停止监听并切换平台？") },
            text = {
                Text(
                    "${selectedPlatform.displayName}正在监听签到，" +
                            "切换平台会停止监听，可能错过签到提醒。"
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pendingPlatform = null }) {
                        Text("取消")
                    }
                    FilledTonalButton(onClick = {
                        pendingPlatform = null
                        onSelectPlatform(platform)
                    }) {
                        Text("仍要切换")
                    }
                }
            }
        )
    }
}
