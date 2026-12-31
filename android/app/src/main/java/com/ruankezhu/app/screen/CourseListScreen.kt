package com.ruankezhu.app.screen

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingCourseHelper
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.api.ChaoxingIMHelper
import com.ruankezhu.app.api.ChaoxingIMListener
import com.ruankezhu.app.api.ChaoxingLessonHelper
import com.ruankezhu.app.api.ChaoxingRecommendHelper
import com.ruankezhu.app.api.ChaoxingSignHelper
import com.ruankezhu.app.components.BlockedContent
import com.ruankezhu.app.components.CenterCircularProgressIndicator
import com.ruankezhu.app.components.ChaoxingMonitorStatusCard
import com.ruankezhu.app.components.ChaoxingTutorialCard
import com.ruankezhu.app.components.CourseInfoColumnCard
import com.ruankezhu.app.components.MonitorStatusItem
import com.ruankezhu.app.components.MonitorStatusKind
import com.ruankezhu.app.components.NetworkExceptionComponent
import com.ruankezhu.app.components.NewFeatureTipsCard
import com.ruankezhu.app.components.QRCodeScanComponent
import com.ruankezhu.app.components.SnackbarAlertDialog
import com.ruankezhu.app.datastore.ChaoxingCourseClass
import com.ruankezhu.app.entity.ChaoxingCourseEntity
import com.ruankezhu.app.entity.ChaoxingGroupSignActivityEntity
import com.ruankezhu.app.entity.RecommendActivityEntity
import com.ruankezhu.app.entity.SignDestination
import com.ruankezhu.app.signer.ChaoxingQRCodeSigner
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.FontGilroy
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.InputShape
import com.ruankezhu.app.ui.theme.LargeTileShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton
import com.ruankezhu.app.utilities.ChaoxingPredictableException
import com.ruankezhu.app.utilities.LocalImageLoader
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.SignMonitorPresence
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.utilities.disableCode
import com.ruankezhu.app.utilities.disableComposableCode
import com.ruankezhu.app.utilities.displaySnackbar
import com.ruankezhu.app.utilities.getPredictableMessage
import com.ruankezhu.app.utilities.getThisOrCauseNetworkExceptionMessage
import com.ruankezhu.app.utilities.isDevelopedMode
import com.ruankezhu.app.utilities.reportIgnored
import com.ruankezhu.app.utilities.requirePredictable
import com.ruankezhu.app.utilities.snackbarReport
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@Serializable
data class CourseListDestination(
    val isCloneSession: Boolean = false
)

@Serializable
object SignGraphDestination

private const val SORT_TOP = 100
private const val SORT_STAR = 10
private const val SORT_UNFAVOURED = 5
private const val SORT_COMMON = 0

private val LESSON_SIGN_ACTIVITIES_POLL_INTERVAL = 5.seconds
private val LESSON_SIGN_ACTIVITIES_POLL_TIMEOUT = 2.minutes

private enum class LocalListenerPhase {
    Starting,
    Running,
    Failed
}

private enum class LessonPollPhase {
    Starting,
    Running,
    Finished,
    Failed
}

@Composable
fun CourseListScreen(
    destination: CourseListDestination,
    navToDetailDestination: (CourseDetailDestination) -> Unit,
    navToSignActivityDestination: (SignDestination) -> Unit,
    navToLoginDestination: () -> Unit,
    navToGroupDestination: (isCloneSession: Boolean) -> Unit,
    navToOtherUserDestination: () -> Unit,
    navToFavoriteLocationSettingDestination: () -> Unit,
    navToFaceManagementDestination: () -> Unit,
) {
    val imageLoader = LocalImageLoader.current
    val activeClient = ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)
    val courseCacheKey = "${activeClient?.phoneNumber}:${activeClient?.configuredFid}"
    var savedCourseCacheKey by rememberSaveable { mutableStateOf(courseCacheKey) }
    val activitiesData =
        rememberSaveable(saver = ChaoxingCourseEntity.Saver) { mutableStateListOf() }
    val preferredClassIds = rememberSaveable {
        mutableListOf<Int>()
    }
    val hapticFeedback = LocalHapticFeedback.current
    val context = LocalContext.current
    val snackbarHost = LocalSnackbarHostState.current
    var recommendActivities by remember { mutableStateOf<List<RecommendActivityEntity>?>(null) }
    var lessonSignActivities by remember { mutableStateOf<List<RecommendActivityEntity>?>(null) }
    var imSignReminders by remember { mutableStateOf<List<ChaoxingGroupSignActivityEntity>?>(null) }
    var isFetchedFailure by remember { mutableStateOf<Result<*>?>(null) }
    val coroutineScope = rememberCoroutineScope()
    val activityTimeFormatter = remember {
        DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
    }
    val isCaptchaAutoResolveLearntTooltip = rememberSaveable { mutableStateOf(false) }
    var isQRCodeScanning by remember { mutableStateOf(false) }
    val isQRCodeScanPause = remember { mutableStateOf(false) }
    val isQRCodeResolving = remember { mutableStateOf(false) }
    val closeQRCodeScanner = {
        isQRCodeScanning = false
        isQRCodeResolving.value = false
        isQRCodeScanPause.value = false
    }
    var localListenerPhase by remember { mutableStateOf(LocalListenerPhase.Starting) }
    var lessonPollPhase by remember { mutableStateOf(LessonPollPhase.Starting) }
    var isImConnected by remember { mutableStateOf(false) }
    var isMonitorInfoVisible by remember { mutableStateOf(false) }
    LaunchedEffect(courseCacheKey) {
        if (savedCourseCacheKey != courseCacheKey) {
            activitiesData.clear()
            preferredClassIds.clear()
            lessonSignActivities = null
            imSignReminders = null
            recommendActivities = null
            isFetchedFailure = null
            localListenerPhase = LocalListenerPhase.Starting
            lessonPollPhase = LessonPollPhase.Starting
            isImConnected = false
            savedCourseCacheKey = courseCacheKey
        }
        withContext(Dispatchers.IO) {
            disableCode {
                recommendActivities =
                    ChaoxingRecommendHelper.checkRecommendedActivities(context)
            } //TODO: recommend
            launch {
                runCatching {
                    val schedule = context.chaoxingDataStore.data.first().classSchedule
                    if (schedule.lastFetchTimestamp +
                        ChaoxingLessonHelper.LESSONS_CACHE_INTERVAL <
                        System.currentTimeMillis() || schedule.lessonsList.isEmpty()
                    ) {
                        ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)
                            ?.let { ChaoxingLessonHelper.refreshLessons(it, context) }
                    }
                }.onFailure {
                    it.snackbarReport(snackbarHost, coroutineScope, "刷新课表失败", hapticFeedback)
                }
            }
            if (activitiesData.isEmpty()) {
                isFetchedFailure = runCatching {
                    val datastoreData = context.chaoxingDataStore.data.first()
                    disableCode {
                        datastoreData.apply {
                            if (version <= 0) {
                                ChaoxingHttpClient.instance?.let { httpClient ->
                                    ChaoxingCourseHelper.getAllCourse(
                                        httpClient,
                                        context,
                                        destination.isCloneSession,
                                        navToLoginDestination
                                    ).let { data ->
                                        context.chaoxingDataStore.updateData { dataStore ->
                                            dataStore.toBuilder().apply {
                                                addAllPreferCourseClass(preferClassIdList.map { classId ->
                                                    ChaoxingCourseClass.newBuilder()
                                                        .setClassId(classId)
                                                        .setCourseId(data.first { it.classId == classId }.courseId)
                                                        .build()
                                                })
                                                setVersion(1)
                                            }.build()
                                        }
                                    }
                                }
                            }
                        }
                    } //TODO: Recommend preferred class
                    isCaptchaAutoResolveLearntTooltip.value =
                        !datastoreData.learntTooltips.sliderCaptchaAutoResolveByModel
                    preferredClassIds.addAll(
                        datastoreData.preferClassIdList.reversed()
                    )
                    ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)
                        ?.let { httpClient ->
                            val fetchedCourses = ChaoxingCourseHelper.getAllCourse(
                                httpClient,
                                context,
                                destination.isCloneSession,
                                navToLoginDestination
                            )
                            activitiesData.addAll(fetchedCourses.filter {
                                preferredClassIds.contains(it.classId)
                            }.map { it.apply { isPreferred.value = true } } + fetchedCourses.filter {
                                !preferredClassIds.contains(it.classId)
                            })
                            launch {
                                runCatching {
                                    ChaoxingIMHelper.refreshIMGroupClassIds(context, fetchedCourses)
                                }
                            }
                        }
                }.onFailure {
                    it.snackbarReport(
                        snackbarHost,
                        coroutineScope,
                        "获取课程列表失败",
                        hapticFeedback
                    )
                }
            }
            launch {
                lessonPollPhase = LessonPollPhase.Running
                val result = runCatching {
                    val deadlineTimestamp = System.currentTimeMillis() +
                            LESSON_SIGN_ACTIVITIES_POLL_TIMEOUT.inWholeMilliseconds
                    while (true) {
                        val httpClient =
                            ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)
                                ?: break
                        val fetchedActivities =
                            ChaoxingLessonHelper.checkCurrentLessonSignActivities(
                                httpClient, context, activitiesData.toList()
                            )
                        lessonSignActivities = fetchedActivities
                        if (fetchedActivities.isNotEmpty()) break
                        if (System.currentTimeMillis() >= deadlineTimestamp) break
                        delay(LESSON_SIGN_ACTIVITIES_POLL_INTERVAL)
                    }
                }
                if (result.isSuccess) {
                    lessonPollPhase = LessonPollPhase.Finished
                } else {
                    val error = result.exceptionOrNull()
                    if (error is CancellationException) throw error
                    lessonPollPhase = LessonPollPhase.Failed
                    error?.snackbarReport(
                        snackbarHost,
                        coroutineScope,
                        "检测课表签到事件失败",
                        hapticFeedback
                    )
                }
            }
            this@withContext.launch {
                localListenerPhase = LocalListenerPhase.Starting
                val httpClient =
                    ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)
                if (httpClient == null) {
                    localListenerPhase = LocalListenerPhase.Failed
                    return@launch
                }
                val listenerScope: CoroutineScope = this
                val imUsername = httpClient.userEntity.uid.toString()
                val imPassword = ChaoxingIMHelper.resolveImPassword(
                    httpClient.userEntity.imEncryptedPassword
                )
                runCatching {
                    ChaoxingIMListener.ensureInit(context)
                    withTimeout(20.seconds) {
                        ChaoxingIMListener.ensureLogin(imUsername, imPassword)
                    }
                    localListenerPhase = LocalListenerPhase.Running
                    isImConnected = ChaoxingIMListener.isConnectedNow()
                    ChaoxingIMListener.signReminderEvents.collect { event ->
                        if (event.imUsername != imUsername) return@collect
                        val entity = ChaoxingIMHelper.buildSignActivityEntity(
                            listenerScope,
                            event.activity,
                            event.receivedTimestamp,
                            event.chatId,
                            destination.isCloneSession
                        )
                        imSignReminders =
                            (imSignReminders.orEmpty() + entity).distinctBy { it.activeId }
                    }
                }.onFailure {
                    if (it is CancellationException) throw it
                    localListenerPhase = LocalListenerPhase.Failed
                    it.snackbarReport(
                        snackbarHost,
                        coroutineScope,
                        "监听 IM 签到提醒失败",
                        hapticFeedback
                    )
                }
            }
        }
    }
    LaunchedEffect(localListenerPhase) {
        SignMonitorPresence.isChaoxingRealtimeListening =
            localListenerPhase == LocalListenerPhase.Running
        if (localListenerPhase == LocalListenerPhase.Running) {
            try {
                while (isActive) {
                    isImConnected = ChaoxingIMListener.isConnectedNow()
                    delay(2.seconds)
                }
            } finally {
                SignMonitorPresence.isChaoxingRealtimeListening = false
            }
        }
    }
    val localImStatus = when {
        localListenerPhase == LocalListenerPhase.Failed ->
            MonitorStatusItem("本地实时监听", MonitorStatusKind.ERROR, "启动失败")
        localListenerPhase == LocalListenerPhase.Starting ->
            MonitorStatusItem("本地实时监听", MonitorStatusKind.WARNING, "连接中")
        isImConnected ->
            MonitorStatusItem("本地实时监听", MonitorStatusKind.ACTIVE, "监听中 · 已连接")
        else ->
            MonitorStatusItem("本地实时监听", MonitorStatusKind.WARNING, "已断开 · 重连中")
    }
    val lessonPollStatus = when (lessonPollPhase) {
        LessonPollPhase.Starting ->
            MonitorStatusItem("课表签到检测", MonitorStatusKind.WARNING, "准备中")
        LessonPollPhase.Running ->
            MonitorStatusItem("课表签到检测", MonitorStatusKind.WARNING, "检测中")
        LessonPollPhase.Finished ->
            MonitorStatusItem("课表签到检测", MonitorStatusKind.IDLE, "已结束")
        LessonPollPhase.Failed ->
            MonitorStatusItem("课表签到检测", MonitorStatusKind.ERROR, "检测失败")
    }
    Box(modifier = Modifier.fillMaxSize()) {
        BlockedContent {
            Column(
                modifier = Modifier
                    .padding(16.dp, 0.dp, 16.dp, 0.dp)
            ) {
                ChaoxingMonitorStatusCard(
                    items = listOf(localImStatus, lessonPollStatus),
                    onInfoClick = { isMonitorInfoVisible = true },
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                )
                if (isMonitorInfoVisible) {
                    AlertDialog(
                        onDismissRequest = { isMonitorInfoVisible = false },
                        title = { Text("监听状态说明") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("本地实时监听：打开本页后自动启动，依靠学习通群消息发现签到。离开本页或 App 被系统回收后停止。")
                                Text("课表签到检测：本页打开期间，对当前课表课程轮询可用签到活动，最长约 2 分钟。")
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { isMonitorInfoVisible = false }) {
                                Text("知道了")
                            }
                        }
                    )
                }
                Crossfade(isFetchedFailure, modifier = Modifier.weight(1f)) { v ->
                    if (activitiesData.isNotEmpty()) {
                        var pullToRefreshState by remember { mutableStateOf(false) }
                        PullToRefreshBox(
                            isRefreshing = pullToRefreshState,
                            onRefresh = {
                                pullToRefreshState = true
                                coroutineScope.launch(Dispatchers.IO) {
                                    isFetchedFailure = runCatching {
                                        ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)
                                            ?.let { httpClient ->
                                                ChaoxingCourseHelper.getAllCourse(
                                                    httpClient,
                                                    context,
                                                    destination.isCloneSession,
                                                    navToLoginDestination
                                                )
                                                    .apply {
                                                        val newActivities = this.filter {
                                                            preferredClassIds.contains(it.classId)
                                                        }.map {
                                                            it.apply {
                                                                isPreferred.value = true
                                                            }
                                                        } + this.filter {
                                                            !preferredClassIds.contains(it.classId)
                                                        }
                                                        activitiesData.clear()
                                                        activitiesData.addAll(newActivities)
                                                    }
                                            }
                                        ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)
                                            ?.let {
                                                lessonSignActivities =
                                                    ChaoxingLessonHelper.checkCurrentLessonSignActivities(
                                                        it, context, activitiesData.toList()
                                                    )
                                            }
                                    }.onFailure {
                                        it.snackbarReport(
                                            snackbarHost,
                                            coroutineScope,
                                            "获取课程列表失败",
                                            hapticFeedback
                                        )
                                    }
                                    delay(500.milliseconds)
                                    pullToRefreshState = false
                                }
                            }
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                disableComposableCode {
                                    AnimatedVisibility(
                                        recommendActivities != null,
                                        enter = fadeIn() + slideInVertically(),
                                        modifier = Modifier.padding(top = 4.dp)
                                    ) {
                                        recommendActivities?.forEachIndexed { index, item ->
                                            AppCard(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        hapticFeedback.performHapticFeedback(
                                                            HapticFeedbackType.ContextClick
                                                        )
                                                        coroutineScope.launch {
                                                            runCatching { item.destination.await() }
                                                                .onSuccess {
                                                                    navToSignActivityDestination(
                                                                        it
                                                                    )
                                                                }
                                                                .onFailure {
                                                                    it.snackbarReport(
                                                                        snackbarHost,
                                                                        coroutineScope,
                                                                        "获取签到活动信息失败",
                                                                        hapticFeedback
                                                                    )
                                                                }
                                                        }
                                                    },
                                                padding = PaddingValues(16.dp)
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
                                                            painterResource(R.drawable.ic_brain_circuit),
                                                            null,
                                                            tint = AppColors.Ink,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Column {
                                                        Text(
                                                            "根据平时的签到习惯推断出可能会点击的签到活动：",
                                                            fontSize = 13.sp,
                                                            lineHeight = 18.sp,
                                                            color = AppColors.Titanium
                                                        )
                                                        Spacer(modifier = Modifier.height(2.dp))
                                                        Text(
                                                            buildAnnotatedString {
                                                                withStyle(
                                                                    SpanStyle(
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = AppColors.Ink
                                                                    )
                                                                ) {
                                                                    append(item.className)
                                                                }
                                                                append(" 在 ")
                                                                withStyle(
                                                                    SpanStyle(
                                                                        fontFamily = FontGilroy
                                                                    )
                                                                ) {
                                                                    append(
                                                                        activityTimeFormatter.format(
                                                                            Instant.ofEpochMilli(
                                                                                item.startTime
                                                                            )
                                                                        )
                                                                    )
                                                                }
                                                                append(" 的 ")
                                                                withStyle(SpanStyle(color = AppColors.Ink)) {
                                                                    append(item.activityName)
                                                                }
                                                            },
                                                            fontSize = 14.sp,
                                                            lineHeight = 20.sp,
                                                            color = AppColors.Ink
                                                        )
                                                    }
                                                }
                                            }
                                            if (index != recommendActivities?.lastIndex) {
                                                Spacer(modifier = Modifier.padding(vertical = 8.dp))
                                            }

                                        }
                                    }
                                } //TODO: Recommend

                                var debouncePreviousTime by remember { mutableLongStateOf(0L) }
                                var searchQuery by rememberSaveable { mutableStateOf("") }
                                val filteredActivities =
                                    if (searchQuery.isBlank()) activitiesData
                                    else activitiesData.filter {
                                        it.courseName.contains(searchQuery, ignoreCase = true) ||
                                                (it.teacherName?.contains(
                                                    searchQuery,
                                                    ignoreCase = true
                                                ) == true) ||
                                                (it.schools?.contains(
                                                    searchQuery,
                                                    ignoreCase = true
                                                ) == true)
                                    }
                                val groupedCourses = remember(filteredActivities.toList()) {
                                    filteredActivities.groupBy { it.courseName to it.courseId }.values.toList()
                                }
                                val searchFieldColors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = AppColors.GlassFill,
                                    unfocusedContainerColor = AppColors.GlassFill,
                                    focusedBorderColor = AppColors.Ink,
                                    unfocusedBorderColor = AppColors.Titanium2,
                                    focusedTextColor = AppColors.Ink,
                                    unfocusedTextColor = AppColors.Ink,
                                    cursorColor = AppColors.Ink,
                                    focusedLeadingIconColor = AppColors.Ink,
                                    unfocusedLeadingIconColor = AppColors.Titanium,
                                    focusedTrailingIconColor = AppColors.Titanium,
                                    unfocusedTrailingIconColor = AppColors.Titanium,
                                    focusedPlaceholderColor = AppColors.Titanium2,
                                    unfocusedPlaceholderColor = AppColors.Titanium2
                                )
                                LazyColumn {
                                    item {
                                        Spacer(modifier = Modifier.height(4.dp))
                                    }
                                    item {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            CourseQuickAction(
                                                iconRes = R.drawable.ic_users_round,
                                                label = "从群聊列表\n查找签到",
                                                onClick = {
                                                    hapticFeedback.performHapticFeedback(
                                                        HapticFeedbackType.ContextClick
                                                    )
                                                    navToGroupDestination(destination.isCloneSession)
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                            CourseQuickAction(
                                                iconRes = R.drawable.ic_scan_qr_code,
                                                label = "扫描签到二维码\n快速跳转",
                                                onClick = {
                                                    hapticFeedback.performHapticFeedback(
                                                        HapticFeedbackType.ContextClick
                                                    )
                                                    isQRCodeScanPause.value = false
                                                    isQRCodeResolving.value = false
                                                    isQRCodeScanning = true
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                            CourseQuickAction(
                                                iconRes = R.drawable.ic_user_round_plus,
                                                label = "代签管理",
                                                onClick = {
                                                    hapticFeedback.performHapticFeedback(
                                                        HapticFeedbackType.ContextClick
                                                    )
                                                    navToOtherUserDestination()
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                            CourseQuickAction(
                                                iconRes = R.drawable.ic_map_pin,
                                                label = "GPS收藏",
                                                onClick = {
                                                    hapticFeedback.performHapticFeedback(
                                                        HapticFeedbackType.ContextClick
                                                    )
                                                    navToFavoriteLocationSettingDestination()
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                            CourseQuickAction(
                                                iconRes = R.drawable.ic_scan_face,
                                                label = "人脸管理",
                                                subLabel = "人脸认证需要",
                                                onClick = {
                                                    hapticFeedback.performHapticFeedback(
                                                        HapticFeedbackType.ContextClick
                                                    )
                                                    navToFaceManagementDestination()
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                    }
                                    item {
                                        AnimatedVisibility(
                                            imSignReminders?.isNotEmpty() == true,
                                            enter = fadeIn() + slideInVertically(),
                                            modifier = Modifier.padding(bottom = 8.dp)
                                        ) {
                                            SignActivityPromptCard(
                                                title = "根据 IM 实时通知发现的签到提醒：",
                                                items = imSignReminders?.map { item ->
                                                    SignActivityPromptItem(
                                                        item.courseName,
                                                        item.startTimeTitle,
                                                        item.title,
                                                        ChaoxingSignHelper.getPredictedSignIconRes(
                                                            item.activeTypeName
                                                        ),
                                                        item.signDestination
                                                    )
                                                } ?: emptyList(),
                                                onNavigateToSignActivity = navToSignActivityDestination
                                            )
                                        }
                                    }
                                    item {
                                        AnimatedVisibility(
                                            lessonSignActivities?.isNotEmpty() == true,
                                            enter = fadeIn() + slideInVertically(),
                                            modifier = Modifier.padding(bottom = 8.dp)
                                        ) {
                                            SignActivityPromptCard(
                                                title = "根据当前课表推断的签到事件：",
                                                items = lessonSignActivities?.map { item ->
                                                    SignActivityPromptItem(
                                                        item.className,
                                                        activityTimeFormatter.format(
                                                            Instant.ofEpochMilli(item.startTime)
                                                        ),
                                                        item.activityName,
                                                        null,
                                                        item.destination
                                                    )
                                                } ?: emptyList(),
                                                onNavigateToSignActivity = navToSignActivityDestination
                                            )
                                        }
                                    }
                                    item {
                                        ChaoxingTutorialCard()
                                    }
                                    stickyHeader(key = "course_search") {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Surface(
                                                color = AppColors.Air.copy(alpha = 0.92f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                OutlinedTextField(
                                                    value = searchQuery,
                                                    onValueChange = { searchQuery = it },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(top = 4.dp, bottom = 3.dp),
                                                    placeholder = { Text("搜索课程名称 / 老师 / 学校") },
                                                    leadingIcon = {
                                                        Icon(
                                                            painterResource(R.drawable.ic_search),
                                                            contentDescription = "搜索"
                                                        )
                                                    },
                                                    trailingIcon = {
                                                        if (searchQuery.isNotEmpty()) {
                                                            IconButton(onClick = {
                                                                hapticFeedback.performHapticFeedback(
                                                                    HapticFeedbackType.ContextClick
                                                                )
                                                                searchQuery = ""
                                                            }) {
                                                                Icon(
                                                                    painterResource(R.drawable.ic_x),
                                                                    contentDescription = "清除搜索"
                                                                )
                                                            }
                                                        }
                                                    },
                                                    singleLine = true,
                                                    shape = InputShape,
                                                    colors = searchFieldColors
                                                )
                                            }
                                        }
                                    }
                                    if (searchQuery.isNotBlank() && groupedCourses.isEmpty()) {
                                        item {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(vertical = 24.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    painterResource(R.drawable.ic_circle_question_mark),
                                                    null,
                                                    tint = AppColors.Titanium2
                                                )
                                                Spacer(modifier = Modifier.height(8.dp))
                                                Text(
                                                    "没有找到与“$searchQuery”匹配的课程",
                                                    color = AppColors.Titanium
                                                )
                                            }
                                        }
                                    }
                                    item {
                                        Spacer(modifier = Modifier.height(5.dp))
                                    }
                                    items(
                                        groupedCourses,
                                        key = { "${it.first().courseId}_${it.first().courseName}" }) { group ->
                                        val data = group.first()
                                        val groupClassIds =
                                            remember(group) { group.map { it.classId }.toSet() }
                                        Column(
                                            modifier = Modifier.animateItem(
                                                placementSpec = spring(
                                                    stiffness = Spring.StiffnessMediumLow,
                                                    visibilityThreshold = IntOffset.VisibilityThreshold
                                                ),
                                                fadeInSpec = spring(
                                                    stiffness = Spring.StiffnessMedium
                                                ),
                                                fadeOutSpec = spring(
                                                    stiffness = Spring.StiffnessMedium
                                                )
                                            )
                                        ) {
                                            CourseInfoColumnCard(
                                                data,
                                                imageLoader,
                                                mergedCount = group.size,
                                                mergedClassIds = remember(group) { group.map { it.classId } },
                                                onPreferredResort = { isPreferred ->
                                                    hapticFeedback.performHapticFeedback(
                                                        HapticFeedbackType.ContextClick
                                                    )
                                                    if (isPreferred)
                                                        coroutineScope.launch {
                                                            val classIdsToAdd =
                                                                groupClassIds.filterNot {
                                                                    preferredClassIds.contains(it)
                                                                }
                                                            context.chaoxingDataStore.updateData {
                                                                it.toBuilder()
                                                                    .addAllPreferClassId(
                                                                        classIdsToAdd
                                                                    )
                                                                    .build()
                                                            }
                                                            preferredClassIds.addAll(classIdsToAdd)
                                                            group.forEach {
                                                                it.isPreferred.value = true
                                                            }
                                                            activitiesData.sortByDescending {
                                                                if (groupClassIds.contains(it.classId))
                                                                    return@sortByDescending SORT_TOP
                                                                if (preferredClassIds.contains(
                                                                        it.classId
                                                                    )
                                                                ) return@sortByDescending SORT_STAR
                                                                else return@sortByDescending SORT_COMMON
                                                            }
                                                        }
                                                    else {
                                                        coroutineScope.launch {
                                                            context.chaoxingDataStore.updateData { dataStore ->
                                                                dataStore.toBuilder().apply {
                                                                    val newList =
                                                                        preferClassIdList.filterNot {
                                                                            groupClassIds.contains(
                                                                                it
                                                                            )
                                                                        }
                                                                    clearPreferClassId()
                                                                    addAllPreferClassId(newList)
                                                                }.build()
                                                            }
                                                            preferredClassIds.removeAll(
                                                                groupClassIds
                                                            )
                                                            group.forEach {
                                                                it.isPreferred.value = false
                                                            }
                                                            activitiesData.sortByDescending {
                                                                if (groupClassIds.contains(it.classId))
                                                                    return@sortByDescending SORT_UNFAVOURED
                                                                if (preferredClassIds.contains(
                                                                        it.classId
                                                                    )
                                                                ) return@sortByDescending SORT_STAR
                                                                else return@sortByDescending SORT_COMMON
                                                            }
                                                        }
                                                    }
                                                }
                                            ) {
                                                val currentTime = System.currentTimeMillis()
                                                if (currentTime - debouncePreviousTime < 1000)
                                                    return@CourseInfoColumnCard
                                                debouncePreviousTime = currentTime
                                                hapticFeedback.performHapticFeedback(
                                                    HapticFeedbackType.ContextClick
                                                )
                                                navToDetailDestination(CourseDetailDestination(group))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else if (v == null) {
                        CenterCircularProgressIndicator()
                    } else if (v.isFailure) {
                        NetworkExceptionComponent(v.exceptionOrNull()!!) {
                            coroutineScope.launch {
                                isFetchedFailure = runCatching {
                                    ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)
                                        ?.let { httpClient ->
                                            ChaoxingCourseHelper.getAllCourse(
                                                httpClient,
                                                context,
                                                destination.isCloneSession,
                                                navToLoginDestination
                                            )
                                                .apply {
                                                    activitiesData.addAll(this.filter {
                                                        preferredClassIds.contains(it.classId)
                                                    }.map {
                                                        it.apply {
                                                            isPreferred.value = true
                                                        }
                                                    } + this.filter {
                                                        !preferredClassIds.contains(it.classId)
                                                    })
                                                }
                                        }
                                    ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)
                                        ?.let {
                                            lessonSignActivities =
                                                ChaoxingLessonHelper.checkCurrentLessonSignActivities(
                                                    it, context, activitiesData.toList()
                                                )
                                        }
                                }.onFailure {
                                    it.snackbarReport(
                                        snackbarHost,
                                        coroutineScope,
                                        "获取课程列表失败",
                                        hapticFeedback
                                    )
                                }
                            }
                            isFetchedFailure = null
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_circle_question_mark),
                                    null,
                                    tint = AppColors.Titanium2
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    "暂无课程，请检查登录的学习通账号是否正确。",
                                    color = AppColors.Titanium
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                PrimaryGlassButton(
                                    text = "刷新",
                                    iconRes = R.drawable.ic_refresh_rounded,
                                    onClick = {
                                        hapticFeedback.performHapticFeedback(
                                            HapticFeedbackType.ContextClick
                                        )
                                        coroutineScope.launch {
                                            isFetchedFailure = null
                                            isFetchedFailure = runCatching {
                                                ChaoxingHttpClient.getClientInstanceOrClone(
                                                    destination.isCloneSession
                                                )?.let { httpClient ->
                                                    ChaoxingCourseHelper.getAllCourse(
                                                        httpClient,
                                                        context,
                                                        destination.isCloneSession,
                                                        navToLoginDestination
                                                    ).apply {
                                                        activitiesData.clear()
                                                        activitiesData.addAll(
                                                            this.filter {
                                                                preferredClassIds.contains(it.classId)
                                                            }.map {
                                                                it.apply {
                                                                    isPreferred.value = true
                                                                }
                                                            } + this.filter {
                                                                !preferredClassIds.contains(it.classId)
                                                            }
                                                        )
                                                    }
                                                }
                                            }.onFailure {
                                                it.snackbarReport(
                                                    snackbarHost,
                                                    coroutineScope,
                                                    "获取课程列表失败",
                                                    hapticFeedback
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            isQRCodeScanning,
            enter = slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = tween(300)
            ),
            exit = slideOutHorizontally(
                animationSpec = tween(400),
                targetOffsetX = { (it * 1.5).toInt() }
            )
        ) {
            BackHandler(isQRCodeScanning, closeQRCodeScanner)
            QRCodeScanComponent(
                isPause = isQRCodeScanPause,
                isLoading = isQRCodeResolving,
                onClose = closeQRCodeScanner,
                onScanResult = { barcode ->
                    if (isQRCodeScanPause.value) return@QRCodeScanComponent
                    isQRCodeScanPause.value = true
                    isQRCodeResolving.value = true
                    coroutineScope.launch {
                        runCatching {
                            val parseResult = ChaoxingQRCodeSigner.parseQRCode(barcode)
                            val httpClient = ChaoxingHttpClient.getClientInstanceOrClone(
                                destination.isCloneSession
                            ) ?: throw ChaoxingPredictableException("请先登录后再扫描签到二维码")
                            ChaoxingSignHelper.getScannedQRCodeDestination(
                                httpClient,
                                parseResult,
                                destination.isCloneSession
                            )
                        }.onSuccess { scannedDestination ->
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                            isQRCodeResolving.value = false
                            isQRCodeScanning = false
                            navToSignActivityDestination(scannedDestination)
                        }.onFailure { throwable ->
                            (throwable as? ChaoxingQRCodeSigner.QRCodeParseException)?.let {
                                if (isDevelopedMode)
                                    snackbarHost.displaySnackbar(it.rawValue, coroutineScope)
                            } ?: throwable.reportIgnored()
                            throwable.snackbarReport(
                                snackbarHost,
                                coroutineScope,
                                "无法识别该签到二维码",
                                hapticFeedback
                            )
                            isQRCodeResolving.value = false
                            delay(1.seconds)
                            isQRCodeScanPause.value = false
                        }
                    }
                }
            ) {}
        }
    }
}

private data class SignActivityPromptItem(
    val className: String,
    val timeText: String,
    val activityName: String,
    val iconRes: Int?,
    val destination: Deferred<SignDestination>
)

@Composable
private fun SignActivityPromptCard(
    title: String,
    items: List<SignActivityPromptItem>,
    onNavigateToSignActivity: (SignDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val hapticFeedback = LocalHapticFeedback.current
    val snackbarHost = LocalSnackbarHostState.current
    val coroutineScope = rememberCoroutineScope()
    AppCard(
        modifier = modifier.fillMaxWidth(),
        padding = PaddingValues(16.dp)
    ) {
        items.forEach { item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                InnerTile(
                    modifier = Modifier.size(36.dp),
                    padding = PaddingValues(7.dp)
                ) {
                    Icon(
                        item.iconRes?.let { painterResource(it) }
                            ?: painterResource(R.drawable.ic_lightbulb),
                        null,
                        tint = AppColors.Ink,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp)
                ) {
                    Text(
                        title,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.Ink
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.Ink
                                )
                            ) {
                                append(item.className)
                            }
                            append(" 在 ")
                            withStyle(
                                SpanStyle(
                                    fontFamily = FontGilroy
                                )
                            ) {
                                append(item.timeText)
                            }
                            append(" 的 ")
                            withStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.Ink
                                )
                            ) {
                                append(item.activityName)
                            }
                        },
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = AppColors.Titanium,
                        style = TextStyle.Default.copy(
                            lineBreak = LineBreak(
                                strategy = LineBreak.Strategy.HighQuality,
                                strictness = LineBreak.Strictness.Strict,
                                wordBreak = LineBreak.WordBreak.Default
                            )
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    PrimaryGlassButton(
                        text = "前往签到",
                        iconRes = R.drawable.ic_clipboard_pen_line,
                        onClick = {
                            hapticFeedback.performHapticFeedback(
                                HapticFeedbackType.ContextClick
                            )
                            coroutineScope.launch {
                                runCatching { item.destination.await() }
                                    .onSuccess {
                                        onNavigateToSignActivity(it)
                                    }
                                    .onFailure {
                                        it.snackbarReport(
                                            snackbarHost,
                                            coroutineScope,
                                            "获取签到活动信息失败",
                                            hapticFeedback
                                        )
                                    }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun CourseQuickAction(
    @DrawableRes iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subLabel: String? = null
) {
    InnerTile(
        modifier = modifier.height(80.dp).clip(LargeTileShape).clickable(onClick = onClick),
        shape = LargeTileShape,
        padding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                painterResource(iconRes),
                contentDescription = null,
                tint = AppColors.Ink,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                label,
                color = AppColors.Ink,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
            if (subLabel != null) {
                Text(
                    subLabel,
                    color = AppColors.Titanium2,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}
