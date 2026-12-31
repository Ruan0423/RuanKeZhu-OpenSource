package com.ruankezhu.app.screen

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ruankezhu.app.R
import com.ruankezhu.app.api.CloudMountApi
import com.ruankezhu.app.api.DuifenyiHelper
import com.ruankezhu.app.api.DuifenyiMonitor
import com.ruankezhu.app.api.DuifenyiMonitorStatus
import com.ruankezhu.app.components.CloudMountCard
import com.ruankezhu.app.components.DuifenyiMonitorCard
import com.ruankezhu.app.components.DuifenyiTutorialDialog
import com.ruankezhu.app.datastore.DuifenyiAccount
import com.ruankezhu.app.datastore.DuifenyiCourse
import com.ruankezhu.app.entity.CloudMountCookie
import com.ruankezhu.app.entity.CloudMountStatus
import com.ruankezhu.app.entity.DuifenyiLoginExpiredException
import com.ruankezhu.app.entity.DuifenyiSignStatus
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.SignMonitorPresence
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.utilities.displaySnackbar
import com.ruankezhu.app.utilities.requirePredictable
import com.ruankezhu.app.utilities.snackbarReport
import com.ruankezhu.app.ui.theme.AirBackground
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.GlassPill
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.InputShape
import com.ruankezhu.app.ui.theme.PageTitle
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton

@Composable
fun DuifenyiScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    val snackbarHost = LocalSnackbarHostState.current
    val coroutineScope = rememberCoroutineScope()
    var account by remember { mutableStateOf(DuifenyiAccount.getDefaultInstance()) }
    var isLoadingAccount by remember { mutableStateOf(true) }
    var loginInput by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isLoggingIn by remember { mutableStateOf(false) }
    var isSigning by remember { mutableStateOf(false) }
    var isQuerying by remember { mutableStateOf(false) }
    var signInput by rememberSaveable { mutableStateOf("") }
    var resultText by remember { mutableStateOf("") }
    var signStatus by remember { mutableStateOf<DuifenyiSignStatus?>(null) }
    var selectedCourseId by rememberSaveable { mutableStateOf("") }
    var selectedClassId by rememberSaveable { mutableStateOf("") }
    var delayText by rememberSaveable { mutableStateOf("0") }
    var isCourseMenuExpanded by remember { mutableStateOf(false) }
    var mountStatus by remember { mutableStateOf<CloudMountStatus?>(null) }
    var isMountBusy by remember { mutableStateOf(false) }
    var isMountRunning by remember { mutableStateOf(false) }
    var monitorStatus by remember { mutableStateOf(DuifenyiMonitorStatus()) }
    var isMonitorRunning by remember { mutableStateOf(false) }
    var isTutorialVisible by rememberSaveable { mutableStateOf(false) }

    val monitor = remember {
        DuifenyiMonitor(context.applicationContext) { status ->
            monitorStatus = status
            isMonitorRunning = status.isListening
            SignMonitorPresence.isDuifenyiMonitorRunning = status.isListening
        }
    }

    fun selectedCourse(): DuifenyiCourse? =
        account.coursesList.firstOrNull {
            it.courseId == selectedCourseId && it.classId == selectedClassId
        }
            ?: account.coursesList.firstOrNull { it.classId == selectedClassId }
            ?: account.coursesList.firstOrNull()

    fun currentDelaySeconds(): Int = delayText.toIntOrNull()?.coerceIn(0, 120) ?: 0

    fun expireLogin() {
        if (monitorStatus.state != DuifenyiMonitor.STATE_LOGIN_EXPIRED) {
            monitor.stop()
        }
        isMonitorRunning = false
        SignMonitorPresence.isDuifenyiMonitorRunning = false
        coroutineScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { DuifenyiHelper.clearAccount(context) }
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
            }
            account = DuifenyiAccount.getDefaultInstance()
            selectedCourseId = ""
            selectedClassId = ""
            resultText = ""
            signStatus = null
            mountStatus = null
            isMountRunning = false
            loginInput = ""
            password = ""
            snackbarHost.displaySnackbar("对分易登录已失效，请重新登录", coroutineScope)
        }
    }

    fun handleFailure(throwable: Throwable, prefix: String) {
        if (throwable is CancellationException) throw throwable
        if (throwable is DuifenyiLoginExpiredException) {
            expireLogin()
        } else {
            throwable.snackbarReport(snackbarHost, coroutineScope, prefix, hapticFeedback)
        }
    }

    fun login() {
        if (isLoggingIn) return
        if (loginInput.isBlank()) {
            snackbarHost.displaySnackbar("请输入对分易账号", coroutineScope)
            return
        }
        if (password.isEmpty()) {
            snackbarHost.displaySnackbar("请输入对分易密码", coroutineScope)
            return
        }
        coroutineScope.launch {
            isLoggingIn = true
            runCatching {
                DuifenyiHelper.loginWithPassword(context, loginInput, password)
            }.onSuccess { loggedInAccount ->
                account = loggedInAccount
                val selected = loggedInAccount.coursesList.firstOrNull {
                    it.courseId == loggedInAccount.selectedCourseId &&
                            it.classId == loggedInAccount.selectedClassId
                } ?: loggedInAccount.coursesList.firstOrNull()
                selectedCourseId = selected?.courseId.orEmpty()
                selectedClassId = selected?.classId.orEmpty()
                delayText = loggedInAccount.delaySeconds.coerceIn(0, 120).toString()
                loginInput = ""
                password = ""
                resultText = ""
                signStatus = null
                monitorStatus = DuifenyiMonitorStatus()
                isMonitorRunning = false
                SignMonitorPresence.isDuifenyiMonitorRunning = false
                snackbarHost.displaySnackbar("对分易登录成功", coroutineScope)
            }.onFailure { throwable ->
                handleFailure(throwable, "登录失败")
            }
            isLoggingIn = false
        }
    }

    fun logout() {
        val uid = account.uid
        monitor.stop()
        isMonitorRunning = false
        SignMonitorPresence.isDuifenyiMonitorRunning = false
        coroutineScope.launch {
            if (CloudMountApi.isConfigured && uid.isNotBlank()) {
                runCatching {
                    CloudMountApi.stop(CloudMountApi.PLATFORM_DFY, uid)
                }.onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                }
            }
            runCatching {
                withContext(Dispatchers.IO) { DuifenyiHelper.clearAccount(context) }
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                throwable.snackbarReport(
                    snackbarHost,
                    coroutineScope,
                    "退出登录失败",
                    hapticFeedback
                )
            }
            account = DuifenyiAccount.getDefaultInstance()
            selectedCourseId = ""
            selectedClassId = ""
            resultText = ""
            signStatus = null
            mountStatus = null
            isMountRunning = false
            delayText = "0"
            loginInput = ""
            password = ""
            snackbarHost.displaySnackbar("已退出对分易账号", coroutineScope)
        }
    }

    fun selectCourse(course: DuifenyiCourse) {
        if (isMonitorRunning) return
        selectedCourseId = course.courseId
        selectedClassId = course.classId
        coroutineScope.launch {
            runCatching {
                DuifenyiHelper.saveSelection(
                    context,
                    course.courseId,
                    course.classId,
                    currentDelaySeconds()
                )
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
            }
        }
    }

    fun submitSign() {
        if (isSigning) return
        if (isMountRunning) {
            snackbarHost.displaySnackbar("请先停止云端挂载", coroutineScope)
            return
        }
        val content = signInput.trim()
        if (content.isEmpty()) {
            snackbarHost.displaySnackbar("请输入签到码或二维码内容", coroutineScope)
            return
        }
        coroutineScope.launch {
            isSigning = true
            runCatching {
                if (content.length == 4) {
                    DuifenyiHelper.signWithCode(context, content)
                } else {
                    DuifenyiHelper.signWithQr(context, content)
                }
            }.onSuccess { result ->
                resultText = result.message
                if (result.isSuccess) {
                    signInput = ""
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                } else {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Reject)
                }
                snackbarHost.displaySnackbar(result.message, coroutineScope)
            }.onFailure { throwable ->
                handleFailure(throwable, "签到失败")
            }
            isSigning = false
        }
    }

    fun querySign() {
        if (isQuerying) return
        if (isMountRunning) {
            snackbarHost.displaySnackbar("请先停止云端挂载", coroutineScope)
            return
        }
        val course = selectedCourse()
        if (course == null || course.classId.isBlank() || course.courseId.isBlank()) {
            snackbarHost.displaySnackbar("请先选择课程", coroutineScope)
            return
        }
        coroutineScope.launch {
            isQuerying = true
            runCatching {
                DuifenyiHelper.checkSignStatus(context, course.courseId, course.classId)
            }.onSuccess { status ->
                signStatus = status
                resultText = if (!status.isActive) {
                    "当前无签到"
                } else {
                    "${status.typeText}，剩余 ${status.remainingSeconds} 秒"
                }
            }.onFailure { throwable ->
                handleFailure(throwable, "查询签到失败")
            }
            isQuerying = false
        }
    }

    fun signWithClassroom() {
        if (isSigning) return
        if (isMountRunning) {
            snackbarHost.displaySnackbar("请先停止云端挂载", coroutineScope)
            return
        }
        val status = signStatus
        val longitude = status?.longitude
        val latitude = status?.latitude
        if (longitude == null || latitude == null) {
            snackbarHost.displaySnackbar("未获取到教室坐标，无法定位签到", coroutineScope)
            return
        }
        coroutineScope.launch {
            isSigning = true
            runCatching {
                DuifenyiHelper.signWithLocation(context, longitude, latitude)
            }.onSuccess { result ->
                resultText = result.message
                if (result.isSuccess) {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                } else {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Reject)
                }
                snackbarHost.displaySnackbar(result.message, coroutineScope)
            }.onFailure { throwable ->
                handleFailure(throwable, "定位签到失败")
            }
            isSigning = false
        }
    }

    fun startMount() {
        if (isMountBusy) return
        monitor.stop()
        isMonitorRunning = false
        val course = selectedCourse()
        if (course == null || course.classId.isBlank()) {
            snackbarHost.displaySnackbar("请先选择课程", coroutineScope)
            return
        }
        if (account.uid.isBlank()) {
            snackbarHost.displaySnackbar("请先登录对分易", coroutineScope)
            return
        }
        val delaySeconds = currentDelaySeconds()
        coroutineScope.launch {
            isMountBusy = true
            runCatching {
                val storedAccount = withContext(Dispatchers.IO) {
                    context.chaoxingDataStore.data.first().duifenyiAccount
                }
                requirePredictable(storedAccount.uid.isNotBlank()) { "请先登录对分易" }
                val cookies = storedAccount.cookiesList.map { cookie ->
                    CloudMountCookie(
                        host = cookie.host,
                        name = cookie.name,
                        value = cookie.value
                    )
                }
                DuifenyiHelper.saveSelection(
                    context,
                    course.courseId,
                    course.classId,
                    delaySeconds
                )
                CloudMountApi.startDfy(
                    storedAccount.uid,
                    cookies,
                    course.courseId,
                    course.courseName,
                    course.classId,
                    delaySeconds,
                    storedAccount.accessToken,
                    storedAccount.refreshToken,
                    storedAccount.accessExpiresAt,
                    storedAccount.refreshExpiresAt
                )
            }.onSuccess { status ->
                mountStatus = status
                isMountRunning = status.isRunning &&
                        status.state != CloudMountApi.STATE_STOPPED &&
                        status.state != CloudMountApi.STATE_LOGIN_EXPIRED
                snackbarHost.displaySnackbar(
                    when (status.state) {
                        CloudMountApi.STATE_LOGIN_EXPIRED -> "登录已失效，请重新登录"
                        CloudMountApi.STATE_ERROR -> status.message.ifBlank { "云端挂载开启失败" }
                        else -> "云端挂载已开启"
                    },
                    coroutineScope
                )
            }.onFailure { throwable ->
                handleFailure(throwable, "开启挂载失败")
            }
            isMountBusy = false
        }
    }

    suspend fun stopMountNow(): Boolean {
        if (account.uid.isBlank()) return true
        return runCatching {
            CloudMountApi.stop(CloudMountApi.PLATFORM_DFY, account.uid)
        }.onSuccess { status ->
            mountStatus = status
            isMountRunning = false
            runCatching {
                DuifenyiHelper.syncCloudSession(context, status)
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
            }
        }.onFailure { throwable ->
            handleFailure(throwable, "停止挂载失败")
        }.isSuccess
    }

    fun stopMount() {
        if (isMountBusy) return
        if (account.uid.isBlank()) return
        coroutineScope.launch {
            isMountBusy = true
            if (stopMountNow()) {
                snackbarHost.displaySnackbar("云端挂载已停止", coroutineScope)
            }
            isMountBusy = false
        }
    }

    fun startMonitor() {
        if (isMonitorRunning) return
        if (isMountBusy) {
            snackbarHost.displaySnackbar("正在处理云端挂载，请稍候", coroutineScope)
            return
        }
        if (isMountRunning) {
            snackbarHost.displaySnackbar("请先停止云端挂载", coroutineScope)
            return
        }
        val course = selectedCourse()
        if (account.uid.isBlank()) {
            snackbarHost.displaySnackbar("请先登录对分易", coroutineScope)
            return
        }
        if (course == null || course.classId.isBlank() || course.courseId.isBlank()) {
            snackbarHost.displaySnackbar("请先选择课程", coroutineScope)
            return
        }
        val courseId = course.courseId
        val classId = course.classId
        val delaySeconds = currentDelaySeconds()
        coroutineScope.launch {
            runCatching {
                DuifenyiHelper.saveSelection(
                    context,
                    course.courseId,
                    course.classId,
                    delaySeconds
                )
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
            }
            hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
            isMonitorRunning = true
            monitor.start(courseId, classId, delaySeconds)
        }
    }

    fun stopMonitor() {
        monitor.stop()
        isMonitorRunning = false
    }

    fun updateDelayText(value: String) {
        val digits = value.filter { it.isDigit() }
        delayText = when {
            digits.isEmpty() -> ""
            digits.length > 3 -> digits.take(3)
            else -> digits
        }
    }

    LaunchedEffect(Unit) {
        runCatching {
            val stored = withContext(Dispatchers.IO) {
                context.chaoxingDataStore.data.first().duifenyiAccount
            }
            account = stored
            val selected = stored.coursesList.firstOrNull {
                it.courseId == stored.selectedCourseId &&
                        it.classId == stored.selectedClassId
            } ?: stored.coursesList.firstOrNull { it.classId == stored.selectedClassId }
                ?: stored.coursesList.firstOrNull()
            selectedCourseId = selected?.courseId.orEmpty()
            selectedClassId = selected?.classId.orEmpty()
            delayText = if (stored.uid.isBlank()) "0"
            else stored.delaySeconds.coerceIn(0, 120).toString()
        }.onFailure { throwable ->
            if (throwable is CancellationException) throw throwable
        }
        isLoadingAccount = false
    }

    LaunchedEffect(account.uid) {
        if (!CloudMountApi.isConfigured || account.uid.isBlank()) return@LaunchedEffect
        val status = runCatching {
            CloudMountApi.getStatus(CloudMountApi.PLATFORM_DFY, account.uid)
        }.getOrNull() ?: return@LaunchedEffect
        mountStatus = status
        runCatching {
            DuifenyiHelper.syncCloudSession(context, status)
        }.onFailure { throwable ->
            if (throwable is CancellationException) throw throwable
        }
        isMountRunning = status.isRunning &&
                status.state != CloudMountApi.STATE_STOPPED &&
                status.state != CloudMountApi.STATE_LOGIN_EXPIRED
        if (status.state == CloudMountApi.STATE_LOGIN_EXPIRED) {
            snackbarHost.displaySnackbar("对分易登录已失效，请重新登录", coroutineScope)
        }
    }

    LaunchedEffect(account.uid, isMountRunning) {
        if (!CloudMountApi.isConfigured || account.uid.isBlank() || !isMountRunning) {
            return@LaunchedEffect
        }
        var isNetworkErrorReported = false
        var isLoginExpiredReported = false
        while (true) {
            delay(10_000)
            val result = runCatching {
                CloudMountApi.getStatus(CloudMountApi.PLATFORM_DFY, account.uid)
            }
            val status = result.getOrNull()
            if (status == null) {
                val throwable = result.exceptionOrNull() ?: break
                if (throwable is CancellationException) throw throwable
                if (!isNetworkErrorReported) {
                    isNetworkErrorReported = true
                    throwable.snackbarReport(
                        snackbarHost,
                        coroutineScope,
                        "查询挂载状态失败",
                        hapticFeedback
                    )
                }
                continue
            }
            isNetworkErrorReported = false
            mountStatus = status
            runCatching {
                DuifenyiHelper.syncCloudSession(context, status)
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
            }
            if (status.state == CloudMountApi.STATE_LOGIN_EXPIRED && !isLoginExpiredReported) {
                isLoginExpiredReported = true
                snackbarHost.displaySnackbar(
                    "对分易登录已失效，请重新登录",
                    coroutineScope
                )
            }
            if (!status.isRunning ||
                status.state == CloudMountApi.STATE_STOPPED ||
                status.state == CloudMountApi.STATE_LOGIN_EXPIRED
            ) {
                isMountRunning = false
                break
            }
        }
    }

    LaunchedEffect(monitorStatus.state) {
        if (monitorStatus.state == DuifenyiMonitor.STATE_LOGIN_EXPIRED) {
            expireLogin()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            SignMonitorPresence.isDuifenyiMonitorRunning = false
            monitor.close()
        }
    }

    if (isLoadingAccount) {
        AirBackground(modifier = modifier) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = AppColors.Ink)
            }
        }
        return
    }

    AirBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp, 4.dp, 16.dp, 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                PageTitle(
                    title = "对分易",
                    modifier = Modifier.weight(1f)
                )
                GlassPill(
                    modifier = Modifier
                        .clip(PillShape)
                        .clickable { isTutorialVisible = true },
                    padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        "使用教程",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppColors.Ink
                    )
                }
            }
            if (account.uid.isBlank()) {
                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "登录对分易",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.Ink
                        )
                        OutlinedTextField(
                            value = loginInput,
                            onValueChange = { loginInput = it },
                            label = { Text("对分易账号") },
                            singleLine = true,
                            enabled = !isLoggingIn,
                            shape = InputShape,
                            colors = duifenyiFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("密码") },
                            singleLine = true,
                            enabled = !isLoggingIn,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            shape = InputShape,
                            colors = duifenyiFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        PrimaryGlassButton(
                            text = if (isLoggingIn) "登录中" else "登录",
                            onClick = { login() },
                            enabled = !isLoggingIn && loginInput.isNotBlank() &&
                                    password.isNotEmpty(),
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .widthIn(min = 180.dp)
                        )
                    }
                }
            } else {
                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    joinDfyNonBlank(
                                        listOf(
                                            account.name,
                                            account.studentNumber,
                                            account.collegeName
                                        ),
                                        " · "
                                    ).ifBlank { "对分易账号" },
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.Ink
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    account.loginName.takeIf { it.isNotBlank() }
                                        ?.let { "登录名：$it" } ?: "已登录",
                                    fontSize = 13.sp,
                                    color = AppColors.Titanium
                                )
                            }
                            OutlinedButton(
                                onClick = { logout() },
                                enabled = !isLoggingIn && !isSigning && !isQuerying,
                                shape = PillShape,
                                border = BorderStroke(1.dp, AppColors.Titanium2.copy(alpha = 0.3f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = AppColors.Ink,
                                    disabledContentColor = AppColors.Titanium2
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text("退出", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        Text(
                            "课程",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.Titanium
                        )
                        Box {
                            OutlinedButton(
                                onClick = {
                                    if (account.coursesList.isNotEmpty()) isCourseMenuExpanded = true
                                },
                                enabled = account.coursesList.isNotEmpty() &&
                                        !isQuerying && !isMonitorRunning,
                                shape = InputShape,
                                border = BorderStroke(1.dp, AppColors.Titanium2.copy(alpha = 0.3f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = AppColors.Tile,
                                    contentColor = AppColors.Ink,
                                    disabledContentColor = AppColors.Titanium2
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    selectedCourse()?.let { courseDisplayName(it) }
                                        ?: "暂无课程",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    painterResource(R.drawable.ic_arrow_down),
                                    contentDescription = null,
                                    tint = AppColors.Ink,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = isCourseMenuExpanded,
                                onDismissRequest = { isCourseMenuExpanded = false }
                            ) {
                                account.coursesList.forEach { course ->
                                    DropdownMenuItem(
                                        text = { Text(courseDisplayName(course)) },
                                        onClick = {
                                            isCourseMenuExpanded = false
                                            selectCourse(course)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "手动签到",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.Ink
                        )
                        OutlinedTextField(
                            value = signInput,
                            onValueChange = { signInput = it },
                            label = { Text("签到码 / 二维码内容") },
                            singleLine = true,
                            enabled = !isSigning && !isQuerying && !isMountRunning,
                            shape = InputShape,
                            colors = duifenyiFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "4 位内容按签到码处理，其他内容按二维码参数处理。",
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = AppColors.Titanium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { submitSign() },
                                enabled = !isSigning && !isQuerying && !isMountRunning &&
                                        signInput.isNotBlank(),
                                shape = PillShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.Ink,
                                    contentColor = Color.White,
                                    disabledContainerColor = AppColors.Titanium2.copy(alpha = 0.25f),
                                    disabledContentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                if (isSigning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                } else {
                                    Text("签到", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                            OutlinedButton(
                                onClick = { querySign() },
                                enabled = !isSigning && !isQuerying && !isMountRunning,
                                shape = PillShape,
                                border = BorderStroke(1.dp, AppColors.Titanium2.copy(alpha = 0.3f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = AppColors.Ink,
                                    disabledContentColor = AppColors.Titanium2
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                if (isQuerying) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = AppColors.Ink
                                    )
                                } else {
                                    Text("查询当前签到", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                        if (resultText.isNotBlank()) {
                            InnerTile(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "结果：$resultText",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AppColors.Ink
                                )
                            }
                        }
                        val status = signStatus
                        if (status != null && status.isActive) {
                            if (status.latitude != null && status.longitude != null) {
                                Text(
                                    "教室坐标：${status.longitude}, ${status.latitude}",
                                    fontSize = 12.sp,
                                    color = AppColors.Titanium
                                )
                                PrimaryGlassButton(
                                    text = "使用教室坐标签到",
                                    onClick = { signWithClassroom() },
                                    enabled = !isSigning && !isQuerying && !isMountRunning,
                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                )
                            } else if (status.checkType == "3") {
                                Text(
                                    "未获取到教室坐标，无法定位签到",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AppColors.Ember
                                )
                            }
                        }
                    }
                }

                val course = selectedCourse()
                CloudMountCard(
                    status = mountStatus,
                    isConfigured = CloudMountApi.isConfigured,
                    isBusy = isMountBusy,
                    canStart = account.uid.isNotBlank() &&
                            course != null && course.classId.isNotBlank() &&
                            course.courseId.isNotBlank(),
                    onStart = { startMount() },
                    onStop = { stopMount() },
                    configSummary = course?.let {
                        "课程/班级：${courseDisplayName(it)}  延迟：${currentDelaySeconds()} 秒"
                    }
                )
            }

            val monitorCourse = selectedCourse()
            val isMonitorEnabled = account.uid.isNotBlank() &&
                    monitorCourse != null &&
                    monitorCourse.classId.isNotBlank() &&
                    monitorCourse.courseId.isNotBlank() &&
                    !isMountBusy &&
                    !isMountRunning
            val monitorHint = when {
                account.uid.isBlank() -> "请先登录对分易"
                monitorCourse == null || monitorCourse.classId.isBlank() ||
                        monitorCourse.courseId.isBlank() -> "请先选择课程"
                isMountRunning -> "请先停止云端挂载"
                isMountBusy -> "正在处理云端挂载，请稍候"
                else -> ""
            }
            DuifenyiMonitorCard(
                status = monitorStatus,
                isRunning = isMonitorRunning,
                isEnabled = isMonitorEnabled,
                disabledHint = monitorHint,
                delayText = delayText,
                onDelayChange = { updateDelayText(it) },
                onStart = { startMonitor() },
                onStop = { stopMonitor() },
                configSummary = monitorCourse?.let {
                    "课程/班级：${courseDisplayName(it)}"
                }
            )
        }
    }

    if (isTutorialVisible) {
        DuifenyiTutorialDialog(onDismissRequest = { isTutorialVisible = false })
    }
}

private fun courseDisplayName(course: DuifenyiCourse): String =
    listOf(course.courseName, course.className)
        .filter { it.isNotBlank() }
        .joinToString(" / ")
        .ifBlank { "未命名课程" }

private fun joinDfyNonBlank(values: List<String>, separator: String): String =
    values.filter { it.isNotBlank() }.joinToString(separator)

@Composable
private fun duifenyiFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AppColors.Ink,
    unfocusedBorderColor = AppColors.Titanium2.copy(alpha = 0.35f),
    disabledBorderColor = AppColors.Titanium2.copy(alpha = 0.2f),
    focusedContainerColor = AppColors.Tile,
    unfocusedContainerColor = AppColors.Tile,
    disabledContainerColor = AppColors.Tile,
    cursorColor = AppColors.Ink,
    focusedLabelColor = AppColors.Ink,
    unfocusedLabelColor = AppColors.Titanium,
    focusedTextColor = AppColors.Ink,
    unfocusedTextColor = AppColors.Ink,
    disabledTextColor = AppColors.Titanium
)
