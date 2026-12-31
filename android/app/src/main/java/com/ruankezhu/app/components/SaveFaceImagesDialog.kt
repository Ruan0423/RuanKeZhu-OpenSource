package com.ruankezhu.app.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingFaceHelper
import com.ruankezhu.app.api.ChaoxingHttpRequesterPool
import com.ruankezhu.app.datastore.ChaoxingOtherUserSession
import com.ruankezhu.app.utilities.FaceRecognitionData
import com.ruankezhu.app.utilities.FaceRecognitionImageStatus
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.snackbarReport
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton

@Composable
fun SaveFaceImagesDialog(
    faceRecognitionData: FaceRecognitionData,
    otherUserSessionList: List<ChaoxingOtherUserSession?>,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    var isSaving by remember { mutableStateOf(false) }
    SnackbarAlertDialog(
        onDismissRequest = {
            if (!isSaving) {
                faceRecognitionData.newImagePhones.clear()
                onFinished()
            }
        },
        title = { Text("保存人脸照片？") },
        text = { Text("是否保存刚才拍摄的 ${faceRecognitionData.newImagePhones.size} 张人脸照片，以便下次签到使用？") },
        confirmButton = {
            val dialogSnackbarHost = LocalSnackbarHostState.current
            PrimaryGlassButton(text = "保存", enabled = !isSaving, onClick = {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                isSaving = true
                coroutineScope.launch {
                    faceRecognitionData.newImagePhones.toList().forEach { phoneNumber ->
                        faceRecognitionData.capturedBitmaps[phoneNumber]?.let { images ->
                            runCatching {
                                val savedImage = ChaoxingFaceHelper.saveFaceImage(
                                    ChaoxingHttpRequesterPool.getRequester(context, phoneNumber),
                                    context,
                                    images.second,
                                    phoneNumber
                                )
                                runCatching {
                                    ChaoxingFaceHelper.afterUsingFaceImage(
                                        context,
                                        phoneNumber,
                                        savedImage.objectId,
                                        false
                                    )
                                }
                                faceRecognitionData.capturedBitmaps.remove(phoneNumber)
                                faceRecognitionData.setStatus(
                                    FaceRecognitionImageStatus.HaveImage,
                                    phoneNumber,
                                    otherUserSessionList
                                )
                            }.onFailure {
                                it.snackbarReport(
                                    dialogSnackbarHost,
                                    coroutineScope,
                                    "保存人脸照片失败",
                                    hapticFeedback
                                )
                            }
                        }
                    }
                    faceRecognitionData.newImagePhones.clear()
                    isSaving = false
                    onFinished()
                }
            })
        },
        dismissButton = {
            OutlinedButton(enabled = !isSaving, shape = PillShape, border = BorderStroke(1.dp, AppColors.Hair), colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Ink), onClick = {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                faceRecognitionData.newImagePhones.clear()
                onFinished()
            }) { Text("不保存") }
        },
        icon = {
            Icon(
                painterResource(R.drawable.ic_image_plus),
                null,
                modifier = Modifier.size(40.dp),
                tint = AppColors.Ink
            )
        }
    )
}
