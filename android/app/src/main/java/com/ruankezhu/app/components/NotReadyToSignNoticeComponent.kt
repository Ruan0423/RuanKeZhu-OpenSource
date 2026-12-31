package com.ruankezhu.app.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruankezhu.app.R
import com.ruankezhu.app.ui.theme.AirBackground
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton

@Composable
fun NotReadyToSignNoticeComponent(
    onSignForOtherUser: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isExpiredSign: Boolean = false,
    navBack: () -> Unit,
) {
    val hapticFeedback = LocalHapticFeedback.current
    AirBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            InnerTile(
                shape = CircleShape,
                padding = PaddingValues(0.dp),
                modifier = Modifier.size(84.dp)
            ) {
                Icon(
                    painterResource(
                        if (isExpiredSign) {
                            R.drawable.ic_clipboard_x
                        } else {
                            R.drawable.ic_clipboard_check
                        }
                    ),
                    contentDescription = if (isExpiredSign) {
                        "签到已截止"
                    } else {
                        "已签到"
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .align(Alignment.Center),
                    tint = if (isExpiredSign) AppColors.Ember else AppColors.Jade
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                if (isExpiredSign) {
                    "当前签到活动已经截止，无法签到。"
                } else {
                    "当前签到活动已经签到，不能重复签到。"
                },
                color = AppColors.Ink,
                fontSize = 16.sp
            )
            Spacer(modifier = Modifier.height(20.dp))
            PrimaryGlassButton(
                text = if (isExpiredSign) {
                    "仍为其他用户签到"
                } else {
                    "为其他用户签到"
                },
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    if (isExpiredSign)
                        onDismiss()
                    else
                        onSignForOtherUser()
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    navBack()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = PillShape,
                border = BorderStroke(1.dp, AppColors.Hair),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Ink)
            ) {
                Text("返回")
            }
            TextButton(onClick = {
                onDismiss()
            }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (isExpiredSign) {
                        "我认为这是BUG，签到并没有截止。"
                    } else {
                        "我认为这是BUG，我并没有签到。"
                    },
                    color = AppColors.Titanium,
                    fontSize = 13.sp
                )
            }
        }
    }
}