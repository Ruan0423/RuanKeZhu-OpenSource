package com.ruankezhu.app.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.components.CustomizeClientCard
import com.ruankezhu.app.ui.theme.AirBackground
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.FontGilroy
import com.ruankezhu.app.ui.theme.InputShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.utilities.displaySnackbar
import com.ruankezhu.app.utilities.snackbarReport

@Composable
fun LoginPage(
    failureNetworkRedirectPhoneNumber: String? = null,
    navToCourseListDestination: () -> Unit
) {
    var phoneNumber by remember(failureNetworkRedirectPhoneNumber) {
        mutableStateOf(failureNetworkRedirectPhoneNumber ?: "")
    }
    var password by remember { mutableStateOf("") }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    val snackbarHost = LocalSnackbarHostState.current
    val focusManager = LocalFocusManager.current
    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = AppColors.Tile,
        unfocusedContainerColor = AppColors.Tile,
        focusedBorderColor = AppColors.Ink,
        unfocusedBorderColor = AppColors.Titanium2,
        focusedTextColor = AppColors.Ink,
        unfocusedTextColor = AppColors.Ink,
        cursorColor = AppColors.Ink,
        focusedLeadingIconColor = AppColors.Ink,
        unfocusedLeadingIconColor = AppColors.Titanium,
        focusedTrailingIconColor = AppColors.Titanium,
        unfocusedTrailingIconColor = AppColors.Titanium
    )
    AirBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .shadow(
                        elevation = 12.dp,
                        shape = CircleShape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.08f),
                        spotColor = Color.Black.copy(alpha = 0.08f)
                    )
                    .clip(CircleShape)
                    .background(AppColors.GlassFill, CircleShape)
                    .border(
                        width = 0.8.dp,
                        brush = Brush.verticalGradient(
                            listOf(AppColors.RimStart, AppColors.RimEnd)
                        ),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(R.drawable.ic_user_round_cog),
                    contentDescription = null,
                    tint = AppColors.Ink,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                "登录学习通",
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
                color = AppColors.Ink
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                buildAnnotatedString {
                    append("如安课助（")
                    withStyle(
                        SpanStyle(
                            fontFamily = FontGilroy,
                            fontSize = 14.sp
                        )
                    ) {
                        append("Ruankezhu")
                    }
                    append("）登录的账号密码只经过学习通，本软件不会存储也看不到您的密码")
                },
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                color = AppColors.Titanium,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                "输入手机号：",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AppColors.Titanium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
            )
            OutlinedTextField(
                value = phoneNumber,
                onValueChange = {
                    phoneNumber = it
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                shape = InputShape,
                colors = textFieldColors
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                "输入密码：",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = AppColors.Titanium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
            )
            var isPasswordVisible by remember { mutableStateOf(false) }
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                visualTransformation = if (isPasswordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
                shape = InputShape,
                colors = textFieldColors,
                trailingIcon = {
                    IconButton(onClick = {
                        isPasswordVisible = !isPasswordVisible
                    }) {
                        Icon(
                            if (isPasswordVisible) painterResource(R.drawable.ic_eye) else painterResource(
                                R.drawable.ic_eye_closed
                            ), null
                        )
                    }
                }
            )
            Spacer(modifier = Modifier.height(20.dp))
            PrimaryGlassButton(
                text = "登录",
                onClick = {
                    focusManager.clearFocus()
                    coroutineScope.launch {
                        runCatching {
                            ChaoxingHttpClient.create(phoneNumber, password, context)
                        }.onFailure {
                            it.snackbarReport(
                                snackbarHost,
                                coroutineScope,
                                "登录失败",
                                hapticFeedback
                            )
                        }.onSuccess {
                            if (ChaoxingHttpClient.instance != null) {
                                snackbarHost.displaySnackbar("登录成功", coroutineScope)
                                navToCourseListDestination()
                            }
                        }
                    }
                },
                modifier = Modifier.width(200.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (failureNetworkRedirectPhoneNumber != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
                        padding = PaddingValues(16.dp)
                    ) {
                        fun retryAutoLogin() {
                            coroutineScope.launch {
                                runCatching {
                                    ChaoxingHttpClient.loadFromDataStore(
                                        context.chaoxingDataStore.data.first(),
                                        context
                                    )
                                }.onSuccess {
                                    if (ChaoxingHttpClient.instance != null) {
                                        snackbarHost.displaySnackbar("登录成功", coroutineScope)
                                        navToCourseListDestination()
                                    }
                                }.onFailure {
                                    it.snackbarReport(
                                        snackbarHost,
                                        coroutineScope,
                                        "登录失败",
                                        hapticFeedback
                                    )
                                }
                            }
                        }
                        Text(
                            "自动登录失败，可能是遇到了网络问题或修改了学习通密码。",
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            color = AppColors.Titanium
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        PrimaryGlassButton(
                            text = "尝试重新自动登录",
                            onClick = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                                retryAutoLogin()
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        CustomizeClientCard {
                            retryAutoLogin()
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_info),
                                null,
                                tint = AppColors.Ember,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                "如果登录账号持续出现问题，请检查网络后重试。",
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = AppColors.Titanium,
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}
