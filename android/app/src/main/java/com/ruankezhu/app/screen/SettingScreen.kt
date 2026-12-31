package com.ruankezhu.app.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.components.CustomizeClientCard
import com.ruankezhu.app.components.SnackbarAlertDialog
import com.ruankezhu.app.ui.theme.AirBackground
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.PageTitle
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.SmallTileShape
import com.ruankezhu.app.utilities.LocalImageLoader
import com.ruankezhu.app.utilities.chaoxingDataStore

@Serializable
object SettingGraphDestination

@Serializable
object SettingDestination

var isAlwaysForceSign by mutableStateOf(false)

@Composable
fun SettingScreen(
    naviToLoginScreen: () -> Unit,
    naviToFavoriteLocationSetting: () -> Unit = {}
) {
    val imageLoader = LocalImageLoader.current
    AirBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp, 4.dp, 16.dp, 0.dp)
                .verticalScroll(rememberScrollState())
        ) {
            val context = LocalContext.current
            val hapticFeedback = LocalHapticFeedback.current
            val coroutineScope = rememberCoroutineScope()
            val displayUserEntity =
                (ChaoxingHttpClient.cloneInstance ?: ChaoxingHttpClient.instance)?.userEntity
            var isShowSignoffDialog by remember { mutableStateOf(false) }
            var isIgnoreAllConsistentDeviceCodeComponents by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                context.chaoxingDataStore.data.first().apply {
                    isIgnoreAllConsistentDeviceCodeComponents =
                        preferences.isIgnoreAllConsistentDeviceCodeComponents
                }
            }
            PageTitle(
                title = "设置",
                modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 16.dp)
            )
            if (isShowSignoffDialog) {
                SnackbarAlertDialog(
                    onDismissRequest = { isShowSignoffDialog = false },
                    title = { Text("确定要登出吗？", fontWeight = FontWeight.SemiBold) },
                    text = {
                        Text("当你登出时，你的签到统计数据和代签用户不会丢失。")
                    },
                    dismissButton = {
                        OutlinedButton(
                            onClick = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                                isShowSignoffDialog = false
                            },
                            shape = PillShape,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = AppColors.Titanium
                            )
                        ) {
                            Text("取消")
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                                coroutineScope.launch {
                                    ChaoxingHttpClient.cloneInstance = null
                                    context.chaoxingDataStore.updateData {
                                        it.toBuilder()
                                            .clearLoginSession()
                                            .build()
                                    }
                                    naviToLoginScreen()
                                }
                            },
                            shape = PillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppColors.InkGlass,
                                contentColor = Color.White
                            )
                        ) {
                            Text("登出", fontWeight = FontWeight.SemiBold)
                        }
                    }
                )
            }
            displayUserEntity?.let { entity ->
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            entity.pic,
                            imageLoader = imageLoader,
                            contentDescription = "头像",
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(AppColors.GlassFill, CircleShape)
                                .border(
                                    width = 0.8.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(AppColors.RimStart, AppColors.RimEnd)
                                    ),
                                    shape = CircleShape
                                )
                        )
                        Text(
                            "登录用户：${entity.name}",
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .weight(1f),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            color = AppColors.Ink
                        )
                        Row(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(AppColors.InkGlass, CircleShape)
                                .clickable {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    isShowSignoffDialog = true
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_log_out),
                                contentDescription = "登出",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            AppCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                            naviToFavoriteLocationSetting()
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InnerTile(
                        modifier = Modifier.size(40.dp),
                        shape = SmallTileShape,
                        padding = PaddingValues(0.dp)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_map_pinned),
                            contentDescription = null,
                            modifier = Modifier
                                .size(22.dp)
                                .align(Alignment.Center),
                            tint = AppColors.Ink
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "收藏的签到位置",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.Ink
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            "在地图上收藏常用的签到位置，位置签到时可以直接选用。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = AppColors.Titanium
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        painterResource(R.drawable.ic_arrow_left),
                        contentDescription = null,
                        tint = AppColors.Titanium2,
                        modifier = Modifier
                            .size(16.dp)
                            .rotate(180f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            CustomizeClientCard()
            Column {
                Spacer(modifier = Modifier.height(12.dp))
                fun setIgnoreAllConsistentDeviceCodeComponents(checked: Boolean) {
                    isIgnoreAllConsistentDeviceCodeComponents = checked
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    coroutineScope.launch(Dispatchers.IO) {
                        context.chaoxingDataStore.updateData {
                            it.toBuilder().setPreferences(
                                it.preferences.toBuilder().setIsIgnoreAllConsistentDeviceCodeComponents(
                                    isIgnoreAllConsistentDeviceCodeComponents
                                ).build()
                            ).build()
                        }
                    }
                }
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InnerTile(
                            modifier = Modifier.size(32.dp),
                            shape = SmallTileShape,
                            padding = PaddingValues(0.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_tablet_smartphone_check),
                                contentDescription = null,
                                tint = AppColors.Ink,
                                modifier = Modifier
                                    .size(18.dp)
                                    .align(Alignment.Center)
                            )
                        }
                        Text(
                            "关闭设备码提示图标",
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp)
                                .clickable {
                                    setIgnoreAllConsistentDeviceCodeComponents(
                                        !isIgnoreAllConsistentDeviceCodeComponents
                                    )
                                },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.Ink,
                            lineHeight = 20.sp
                        )
                        Switch(
                            checked = isIgnoreAllConsistentDeviceCodeComponents,
                            onCheckedChange = { checked ->
                                setIgnoreAllConsistentDeviceCodeComponents(checked)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = AppColors.Ink,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = AppColors.Titanium2.copy(alpha = 0.35f),
                                uncheckedBorderColor = AppColors.Titanium2
                            )
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
