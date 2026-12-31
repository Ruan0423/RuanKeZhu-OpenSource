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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingActivityHelper
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.api.ChaoxingIMHelper
import com.ruankezhu.app.components.CenterCircularProgressIndicator
import com.ruankezhu.app.components.CourseSignActivityColumnCard
import com.ruankezhu.app.components.NetworkExceptionComponent
import com.ruankezhu.app.entity.ChaoxingCourseActivitiesEntity
import com.ruankezhu.app.entity.ChaoxingCourseEntity
import com.ruankezhu.app.entity.ChaoxingEasemobIMGroup
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.GlassCircleButton
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.PrimaryGlassButton
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.checkPredictable
import com.ruankezhu.app.utilities.requirePredictable
import com.ruankezhu.app.utilities.snackbarReport
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

@Serializable
data class CourseDetailDestination(
    val courses: List<ChaoxingCourseEntity>
)

@Composable
fun CourseDetailScreen(
    destination: CourseDetailDestination,
    navToSignerDestination: (Any) -> Unit,
    navToNonCloningListDestination: () -> Unit,
    navToGroupDetailDestination: (GroupDetailDestination) -> Unit,
    navToListDestination: () -> Unit
) {
    var activitiesData by remember { mutableStateOf<ChaoxingCourseActivitiesEntity?>(null) }
    val context = LocalContext.current
    val snackbarHost = LocalSnackbarHostState.current
    val hapticFeedback = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val activitiesListState = rememberLazyListState()
    var isFetchedFailure by remember { mutableStateOf<Result<*>?>(null) }
    var partialFailureCount by remember { mutableIntStateOf(0) }
    val courses = destination.courses
    val courseEntity = courses.firstOrNull()
    if (courseEntity == null) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("课程数据缺失，请返回重试")
        }
        return
    }
    val isCloneSession = courseEntity.isCloneSession
    var imGroupsForCourse by remember { mutableStateOf<List<ChaoxingEasemobIMGroup>>(emptyList()) }
    LaunchedEffect(Unit) {
        runCatching {
            ChaoxingIMHelper.getEasemobIMGroupsByClassIds(
                context,
                courses.map { it.classId.toLong() }
            )
        }.onSuccess {
            imGroupsForCourse = it
        }
    }
    LaunchedEffect(Unit) {
        isFetchedFailure = runCatching {
            if (activitiesData == null) {
                val client = ChaoxingHttpClient.getClientInstanceOrClone(isCloneSession)
                requirePredictable(client != null) { "登录会话已失效，请重新登录" }
                partialFailureCount = 0
                activitiesData = ChaoxingActivityHelper.getActivitiesEntity(
                    client,
                    courses,
                    onPartialFailure = { partialFailureCount = it }
                )
                checkPredictable(activitiesData != null) { "获取签到信息失败" }
            }
        }.onFailure {
            it.snackbarReport(
                snackbarHost,
                coroutineScope,
                "获取签到信息失败",
                hapticFeedback
            )
        }
    }
    Column(
        modifier = Modifier
            .padding(16.dp, 16.dp, 16.dp, 0.dp)
            .fillMaxSize()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    navToListDestination()
                }
        ) {
            GlassCircleButton(
                iconRes = R.drawable.ic_arrow_left,
                contentDescription = "返回",
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    navToListDestination()
                },
                size = 40.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                "课程名称：${courseEntity.courseName}" + if (courses.size > 1) " (x${courses.size})" else "",
                style = MaterialTheme.typography.titleLarge,
                color = AppColors.Ink
            )
        }
        if (courses.size > 1) {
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
                        "此课程名称在课程列表里面出现了${courses.size}次，已将所有班级的签到活动合并显示。",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = AppColors.Titanium
                    )
                }
            }
        }
        if (partialFailureCount > 0) {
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
                        painterResource(R.drawable.ic_x),
                        contentDescription = null,
                        tint = AppColors.Ember,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "有${partialFailureCount}个班级的签到活动获取失败，已显示其余班级的签到活动。",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = AppColors.Titanium
                    )
                }
            }
        }

        if (imGroupsForCourse.isNotEmpty()) {
            PrimaryGlassButton(
                text = "找不到签到？去对应的群聊看看",
                iconRes = R.drawable.ic_users_round,
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    navToGroupDetailDestination(
                        GroupDetailDestination(imGroupsForCourse, isCloneSession)
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
        }

        Crossfade(isFetchedFailure, modifier = Modifier.weight(1f)) { v ->
            if (v == null) {
                CenterCircularProgressIndicator()
            } else if (v.isFailure) {
                NetworkExceptionComponent(v.exceptionOrNull()!!) {
                    coroutineScope.launch {
                        isFetchedFailure = runCatching {
                            if (activitiesData == null) {
                                val client =
                                    ChaoxingHttpClient.getClientInstanceOrClone(isCloneSession)
                                requirePredictable(client != null) { "登录会话已失效，请重新登录" }
                                partialFailureCount = 0
                                activitiesData = ChaoxingActivityHelper.getActivitiesEntity(
                                    client,
                                    courses,
                                    onPartialFailure = { partialFailureCount = it }
                                )
                                checkPredictable(activitiesData != null) { "获取签到信息失败" }
                                activitiesListState.animateScrollToItem(0)
                            }
                        }.onFailure {
                            it.snackbarReport(
                                snackbarHost,
                                coroutineScope,
                                "获取签到信息失败",
                                hapticFeedback
                            )
                        }
                    }
                    isFetchedFailure = null
                }
            } else {
                var pullToRefreshState by remember { mutableStateOf(false) }
                val nowYear = remember { LocalDate.now().year }
                val yearDateFormatter =
                    remember {
                        DateTimeFormatter.ofPattern(
                            "yyyy-MM-dd HH:mm:ss",
                            Locale.getDefault()
                        )
                    }
                val normalDateFormatter =
                    remember { DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.getDefault()) }
                PullToRefreshBox(
                    modifier = Modifier.fillMaxSize(),
                    isRefreshing = pullToRefreshState,
                    onRefresh = {
                        pullToRefreshState = true
                        coroutineScope.launch {
                            runCatching {
                                val client =
                                    ChaoxingHttpClient.getClientInstanceOrClone(isCloneSession)
                                requirePredictable(client != null) { "登录会话已失效，请重新登录" }
                                partialFailureCount = 0
                                activitiesData = ChaoxingActivityHelper.getActivitiesEntity(
                                    client,
                                    courses,
                                    onPartialFailure = { partialFailureCount = it }
                                )
                                checkPredictable(activitiesData != null) { "获取签到信息失败" }
                            }.onFailure {
                                it.snackbarReport(
                                    snackbarHost,
                                    coroutineScope,
                                    "获取签到信息失败",
                                    hapticFeedback
                                )
                            }
                            delay(500.milliseconds)
                            pullToRefreshState = false
                        }
                    }
                ) {
                    val currentActivitiesData = activitiesData
                    if (currentActivitiesData == null) {
                        CenterCircularProgressIndicator()
                    } else if (currentActivitiesData.signActivities.isEmpty()) {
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
                            Text("该课程暂无签到活动", color = AppColors.Titanium)
                        }
                    } else {
                        LazyColumn(
                            state = activitiesListState,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item {
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                            items(
                                items = currentActivitiesData.signActivities,
                                key = { it.id }
                            ) { activity ->
                                CourseSignActivityColumnCard(activity, { startTimestamp ->
                                    Instant.ofEpochMilli(startTimestamp)
                                        .atZone(ZoneId.systemDefault()).let {
                                            if (it.year == nowYear) {
                                                normalDateFormatter.format(it)
                                            } else {
                                                yearDateFormatter.format(it)
                                            }
                                        }
                                }, isCloneSession, isMerged = courses.size > 1) { destination ->
                                    navToSignerDestination(destination)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
