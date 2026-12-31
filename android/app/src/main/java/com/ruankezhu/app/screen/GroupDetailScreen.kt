package com.ruankezhu.app.screen

import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.api.ChaoxingIMHelper
import com.ruankezhu.app.api.ChaoxingSignHelper
import com.ruankezhu.app.components.CenterCircularProgressIndicator
import com.ruankezhu.app.components.NetworkExceptionComponent
import com.ruankezhu.app.entity.ChaoxingEasemobIMGroup
import com.ruankezhu.app.entity.ChaoxingGroupSignActivityEntity
import com.ruankezhu.app.entity.SignDestination
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.GlassCircleButton
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.isDevelopedMode
import com.ruankezhu.app.utilities.snackbarReport

@Immutable
@Serializable
data class GroupDetailDestination(
    val groups: List<ChaoxingEasemobIMGroup>,
    val isCloneSession: Boolean = false
)

@Composable
fun GroupDetailScreen(
    groupDetail: GroupDetailDestination,
    navToGroupListDestination: () -> Unit,
    onSignAction: (SignDestination) -> Unit
) {
    Column(
        modifier = Modifier
            .padding(16.dp, 16.dp, 16.dp, 0.dp)
            .fillMaxSize()
    ) {
        val coroutineScope = rememberCoroutineScope()
        var messages by remember { mutableStateOf<List<ChaoxingGroupSignActivityEntity>?>(null) }
        val snackbarHostState = LocalSnackbarHostState.current
        val hapticFeedback = LocalHapticFeedback.current
        var isFetchedFailure by remember { mutableStateOf<Result<*>?>(null) }
        val httpClient = ChaoxingHttpClient.getClientInstanceOrClone(groupDetail.isCloneSession)!!
        LaunchedEffect(Unit) {
            isFetchedFailure = runCatching {
                messages = ChaoxingIMHelper.fetchIMHistoryMessages(
                    groupDetail.groups,
                    httpClient,
                    httpClient.getIMConfig(),
                    coroutineScope,
                    groupDetail.isCloneSession
                )
            }.onFailure {
                it.snackbarReport(
                    snackbarHostState,
                    coroutineScope,
                    "获取消息记录失败",
                    hapticFeedback
                )
            }
        }
        Crossfade(isFetchedFailure) { v ->
            when {
                v == null -> {
                    CenterCircularProgressIndicator()
                }

                v.isFailure -> {
                    NetworkExceptionComponent(v.exceptionOrNull()!!) {
                        coroutineScope.launch {
                            isFetchedFailure = runCatching {
                                messages = ChaoxingIMHelper.fetchIMHistoryMessages(
                                    groupDetail.groups,
                                    httpClient,
                                    httpClient.getIMConfig(),
                                    coroutineScope,
                                    groupDetail.isCloneSession
                                )
                            }.onFailure {
                                it.snackbarReport(
                                    snackbarHostState,
                                    coroutineScope,
                                    "获取消息记录失败",
                                    hapticFeedback
                                )
                            }
                        }
                        isFetchedFailure = null
                    }
                }

                else -> {
                    val groups = groupDetail.groups
                    val chatName = groups.first().chatName
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    navToGroupListDestination()
                                }
                        ) {
                            GlassCircleButton(
                                iconRes = R.drawable.ic_arrow_left,
                                contentDescription = "返回",
                                onClick = {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    navToGroupListDestination()
                                },
                                size = 40.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                "群聊名称：${chatName}" + if (groups.size > 1) " (x${groups.size})" else "",
                                color = AppColors.Ink,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 18.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                            )
                        }
                        if (groups.size > 1) {
                            InnerTile(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                                padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_info),
                                        contentDescription = null,
                                        tint = AppColors.Titanium,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "此群组名称在群聊列表里面出现了${groups.size}次，已将所有群组的签到活动合并显示。",
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = AppColors.Titanium
                                    )
                                }
                            }
                        }
                        if (messages!!.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_package_open),
                                    null,
                                    tint = AppColors.Titanium2
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    "该群聊暂无可用签到活动",
                                    color = AppColors.Titanium
                                )
                            }
                        } else {
                            LazyColumn {
                                item {
                                    Spacer(modifier = Modifier.height(12.dp))
                                }
                                items(messages!!, key = {
                                    it.activeId
                                }) { message ->
                                    Column {
                                        AppCard(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    hapticFeedback.performHapticFeedback(
                                                        HapticFeedbackType.ContextClick
                                                    )
                                                    coroutineScope.launch {
                                                        runCatching { message.signDestination.await() }
                                                            .onSuccess { onSignAction(it) }
                                                            .onFailure {
                                                                it.snackbarReport(
                                                                    snackbarHostState,
                                                                    coroutineScope,
                                                                    "获取签到信息失败",
                                                                    hapticFeedback
                                                                )
                                                            }
                                                    }
                                                },
                                            padding = PaddingValues(14.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                InnerTile(
                                                    modifier = Modifier.size(36.dp),
                                                    padding = PaddingValues(8.dp)
                                                ) {
                                                    Icon(
                                                        painter = ChaoxingSignHelper.getPredictedSignIcon(
                                                            message.activeTypeName
                                                        ),
                                                        contentDescription = null,
                                                        tint = AppColors.Ink,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        message.title,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 16.sp,
                                                        color = AppColors.Ink
                                                    )
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(
                                                        "开始时间：${message.startTimeTitle}",
                                                        fontSize = 12.sp,
                                                        lineHeight = 16.sp,
                                                        color = AppColors.Titanium
                                                    )
                                                }
                                            }
                                            if (isDevelopedMode)
                                                Text(
                                                    "activeId：${message.activeId}",
                                                    fontSize = 10.sp,
                                                    lineHeight = 12.sp,
                                                    color = AppColors.Titanium2,
                                                    modifier = Modifier.padding(top = 8.dp)
                                                )
                                        }
                                        Spacer(modifier = Modifier.height(12.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}