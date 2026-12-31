package com.ruankezhu.app.components

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.LargeTileShape
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.displaySnackbar

@Composable
fun QRCodeDialog(
    qrUrl: String?,
    isSubscribing: Boolean,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHost = LocalSnackbarHostState.current
    val qrBitmap = remember(qrUrl) {
        qrUrl?.let { generateQrBitmap(it) }
    }
    val link = qrUrl.orEmpty()
    SnackbarAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("二维码签到") },
        text = { snackbarHost ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when {
                    qrUrl.isNullOrBlank() && isSubscribing -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 2.dp,
                            color = AppColors.Ink
                        )
                        Text(
                            "正在获取二维码...",
                            fontSize = 13.sp,
                            color = AppColors.Titanium
                        )
                    }

                    qrBitmap != null -> {
                        InnerTile(
                            shape = LargeTileShape,
                            padding = PaddingValues(10.dp)
                        ) {
                            Image(
                                bitmap = qrBitmap,
                                contentDescription = "签到二维码",
                                modifier = Modifier.size(220.dp)
                            )
                        }
                    }

                    else -> {
                        Text(
                            "二维码生成失败，请复制链接后打开",
                            fontSize = 13.sp,
                            color = AppColors.Titanium
                        )
                    }
                }
                if (link.isNotBlank()) {
                    Text(
                        "用微信扫码，或复制下方链接到微信中打开",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = AppColors.Titanium,
                        textAlign = TextAlign.Center
                    )
                    SelectionContainer {
                        Text(
                            link,
                            fontSize = 12.sp,
                            color = AppColors.Ink
                        )
                    }
                }
            }
        },
        confirmButton = {
            PrimaryGlassButton(
                text = "复制链接",
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("二维码链接", link))
                    snackbarHost.displaySnackbar("链接已复制", coroutineScope)
                },
                enabled = link.isNotBlank()
            )
        },
        dismissButton = {
            OutlinedButton(
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onDismissRequest()
                },
                shape = PillShape,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Titanium)
            ) {
                Text("关闭")
            }
        }
    )
}

private fun generateQrBitmap(content: String, size: Int = 512): androidx.compose.ui.graphics.ImageBitmap? =
    runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                pixels[y * size + x] =
                    if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            .apply { setPixels(pixels, 0, size, 0, 0, size, size) }
            .asImageBitmap()
    }.getOrNull()
