package com.ruankezhu.app.screen

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable
import com.ruankezhu.app.R
import com.ruankezhu.app.components.CameraComponent
import com.ruankezhu.app.components.FacePhotoControlComponent
import com.ruankezhu.app.components.httpClientGuard
import com.ruankezhu.app.ui.theme.AirBackground
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.GlassCircleButton

@Serializable
object FaceManagementDestination

@Composable
fun FaceManagementScreen(navBack: () -> Unit) {
    val client = httpClientGuard(onNavigateBack = navBack) ?: return
    val hapticFeedback = LocalHapticFeedback.current
    var isCameraVisible by remember { mutableStateOf(false) }
    var pendingBitmap by remember { mutableStateOf<Bitmap?>(null) }
    if (isCameraVisible) {
        BackHandler {
            isCameraVisible = false
        }
        CameraComponent(
            pictureCount = 1,
            isDefaultBackCamera = false,
        ) { pictures ->
            pendingBitmap = pictures.firstOrNull()
            isCameraVisible = false
        }
        return
    }
    AirBackground {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp, 16.dp, 16.dp, 0.dp)
                    .clickable {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        navBack()
                    }
            ) {
                GlassCircleButton(
                    iconRes = R.drawable.ic_arrow_left,
                    contentDescription = "返回",
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        navBack()
                    }
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    "人脸管理",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Ink
                )
            }
            FacePhotoControlComponent(
                phoneNumber = client.phoneNumber,
                onStartCamera = {
                    isCameraVisible = true
                },
                pendingCapturedBitmap = pendingBitmap,
                onPendingCapturedBitmapHandled = {
                    pendingBitmap = null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            )
        }
    }
}
