package com.ruankezhu.app.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.entity.ChaoxingOtherUserSharedEntity
import com.ruankezhu.app.utilities.reportIgnored
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton

@Composable
fun RequireLoginAlertDialog(
    naviBack: () -> Unit,
    onSharedEntityReceived: (ChaoxingOtherUserSharedEntity) -> Unit
) {
    var isShowDialog by remember { mutableStateOf(true) }
    var phoneNumber by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf("") }
    val context = LocalContext.current
    val coroutineContext = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    if (isShowDialog) {
        SnackbarAlertDialog(
            onDismissRequest = { },
            title = {
                Text("重新登录")
            },
            text = {
                Column {
                    Text("如果需要使用登录其他用户、帮助签到的功能，需要升级程序数据库，重新登录学习通账号。")
                    OutlinedTextField(
                        value = phoneNumber,
                        onValueChange = { phoneNumber = it },
                        label = { Text("手机号") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(errorText, color = AppColors.Ember)
                }
            },
            confirmButton = {
                PrimaryGlassButton(
                    text = "登录",
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        coroutineContext.launch {
                            runCatching {
                                ChaoxingHttpClient.checkSharedEntity(phoneNumber, password, context)
                            }.onFailure {
                                it.reportIgnored()
                                errorText = it.message ?: "登录失败"
                            }.onSuccess {
                                onSharedEntityReceived(it)
                                isShowDialog = false
                            }
                        }
                    }
                )
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        isShowDialog = false
                        naviBack()
                    },
                    shape = PillShape,
                    border = BorderStroke(1.dp, AppColors.Ember),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Ember)
                ) {
                    Text("退出")
                }
            }
        )
    }
}