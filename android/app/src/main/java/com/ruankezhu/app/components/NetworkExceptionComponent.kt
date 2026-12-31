package com.ruankezhu.app.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruankezhu.app.R
import com.ruankezhu.app.utilities.getThisOrCauseNetworkExceptionMessage
import com.ruankezhu.app.ui.theme.AirBackground
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.PrimaryGlassButton

@Composable
fun NetworkExceptionComponent(
    exception: Throwable,
    onRetry: () -> Unit
) {
    AirBackground {
        val networkExceptionTips = remember(exception) {
            exception.getThisOrCauseNetworkExceptionMessage()
        }
        val hapticFeedback = LocalHapticFeedback.current
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            InnerTile(
                shape = CircleShape,
                padding = PaddingValues(0.dp),
                modifier = Modifier.size(96.dp)
            ) {
                Icon(
                    if (networkExceptionTips == null) painterResource(R.drawable.ic_message_circle_x) else painterResource(
                        R.drawable.ic_wifi_off
                    ),
                    null,
                    modifier = Modifier
                        .size(40.dp)
                        .align(Alignment.Center),
                    tint = AppColors.Ink
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                networkExceptionTips
                    ?: "啊哦~出现了未知错误。${exception::class.java.simpleName}\n${exception.localizedMessage}",
                lineHeight = 22.sp,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                color = AppColors.Titanium
            )
            Spacer(modifier = Modifier.height(16.dp))
            PrimaryGlassButton(
                text = "重试",
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onRetry()
                }
            )
        }
    }
}