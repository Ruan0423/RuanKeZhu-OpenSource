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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ruankezhu.app.api.CloudMountApi
import com.ruankezhu.app.api.WzjsignGeocoder
import com.ruankezhu.app.api.WzjsignHelper
import com.ruankezhu.app.api.WzjsignMonitor
import com.ruankezhu.app.api.WzjsignMonitorStatus
import com.ruankezhu.app.api.WzjsignQrSubscriber
import com.ruankezhu.app.components.CloudMountCard
import com.ruankezhu.app.components.QRCodeDialog
import com.ruankezhu.app.components.SimpleLocationCard
import com.ruankezhu.app.components.WzjsignLinkGuideDialog
import com.ruankezhu.app.components.WzjsignTestClassGuideDialog
import com.ruankezhu.app.components.WzjsignTutorialDialog
import com.ruankezhu.app.datastore.WzjsignAccount
import com.ruankezhu.app.datastore.WzjsignSavedCoord
import com.ruankezhu.app.entity.CloudMountStatus
import com.ruankezhu.app.entity.WzjsignActiveSign
import com.ruankezhu.app.entity.WzjsignLinkExpiredException
import com.ruankezhu.app.utilities.ChaoxingPredictableException
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.SignMonitorPresence
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.utilities.displaySnackbar
import com.ruankezhu.app.utilities.reportIgnored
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
import com.ruankezhu.app.ui.theme.StatusChip
import com.ruankezhu.app.ui.theme.StatusTone
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private const val MAX_SAVED_COORDS = 20
private const val CLOUD_SIGN_DELAY_SECONDS = 10
private val EMAIL_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

@Composable
fun WzjsignScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    val snackbarHost = LocalSnackbarHostState.current
    val coroutineScope = rememberCoroutineScope()
    var account by remember { mutableStateOf(WzjsignAccount.getDefaultInstance()) }
    var isLoadingAccount by remember { mutableStateOf(true) }
    var linkInput by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var latitudeText by rememberSaveable { mutableStateOf("") }
    var longitudeText by rememberSaveable { mutableStateOf("") }
    var activeSigns by remember { mutableStateOf<List<WzjsignActiveSign>>(emptyList()) }
    var isRefreshed by remember { mutableStateOf(false) }
    var isLinkExpired by remember { mutableStateOf(false) }
    var isRecognizing by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isGeocoding by remember { mutableStateOf(false) }
    var isSavingCoord by remember { mutableStateOf(false) }
    var busySignId by remember { mutableLongStateOf(0L) }
    var qrTarget by remember { mutableStateOf<WzjsignActiveSign?>(null) }
    var qrUrl by remember { mutableStateOf<String?>(null) }
    var isQrSubscribing by remember { mutableStateOf(false) }
    var mountStatus by remember { mutableStateOf<CloudMountStatus?>(null) }
    var isMountBusy by remember { mutableStateOf(false) }
    var isMountRunning by remember { mutableStateOf(false) }
    var savedCoords by remember { mutableStateOf<List<WzjsignSavedCoord>>(emptyList()) }
    var selectedCoordId by rememberSaveable { mutableStateOf(0L) }
    var monitorStatus by remember { mutableStateOf(WzjsignMonitorStatus()) }
    var isMonitorRunning by remember { mutableStateOf(false) }
    var isTutorialVisible by remember { mutableStateOf(false) }
    var isLinkGuideVisible by remember { mutableStateOf(false) }
    var isTestClassGuideVisible by remember { mutableStateOf(false) }
    val mountCoordinateSummary = run {
        val latitude = mountStatus?.latitude ?: 0.0
        val longitude = mountStatus?.longitude ?: 0.0
        when {
            latitude != 0.0 || longitude != 0.0 ->
                String.format(
                    Locale.US,
                    "GPS坐标：%.6f, %.6f  延迟：%d 秒",
                    latitude,
                    longitude,
                    CLOUD_SIGN_DELAY_SECONDS
                )

            latitudeText.isNotBlank() && longitudeText.isNotBlank() ->
                "GPS坐标：${latitudeText.trim()}, ${longitudeText.trim()}" +
                        "  延迟：$CLOUD_SIGN_DELAY_SECONDS 秒"

            else -> null
        }
    }


    val qrSubscriber = remember {
        WzjsignQrSubscriber(
            onQrUrl = { url ->
                coroutineScope.launch {
                    qrUrl = url
                    isQrSubscribing = false
                }
            },
            onError = { throwable ->
                coroutineScope.launch {
                    isQrSubscribing = false
                    if (qrTarget != null) {
                        throwable.snackbarReport(
                            snackbarHost,
                            coroutineScope,
                            "获取二维码失败",
                            hapticFeedback
                        )
                    }
                }
            },
            onEnded = {
                coroutineScope.launch {
                    if (qrTarget != null) {
                        val hasQr = qrUrl != null
                        isQrSubscribing = false
                        if (hasQr) {
                            snackbarHost.displaySnackbar(
                                "二维码订阅已结束，请重新获取",
                                coroutineScope
                            )
                        }
                    }
                }
            }
        )
    }

    val monitor = remember {
        WzjsignMonitor(
            onStatus = { status ->
                monitorStatus = status
                isMonitorRunning = status.isListening
                SignMonitorPresence.isWzjsignMonitorRunning = status.isListening
                if (status.state == WzjsignMonitor.STATE_LOGIN_EXPIRED) {
                    isLinkExpired = true
                }
            },
            onQr = { sign, url ->
                qrTarget = sign
                qrUrl = url
                isQrSubscribing = false
            },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            SignMonitorPresence.isWzjsignMonitorRunning = false
            qrSubscriber.close()
            monitor.close()
        }
    }

    suspend fun persistSavedCoords(list: List<WzjsignSavedCoord>) {
        withContext(Dispatchers.IO) {
            context.chaoxingDataStore.updateData { dataStore ->
                dataStore.toBuilder()
                    .clearWzjsignSavedCoords()
                    .addAllWzjsignSavedCoords(list)
                    .build()
            }
        }
    }

    suspend fun upsertCoordinate(
        label: String,
        latitude: Double,
        longitude: Double
    ): WzjsignSavedCoord? {
        if (latitude == 0.0 && longitude == 0.0) return null
        val now = System.currentTimeMillis()
        val existing = savedCoords.firstOrNull {
            abs(it.latitude - latitude) < 0.000001 &&
                    abs(it.longitude - longitude) < 0.000001
        }
        val target: WzjsignSavedCoord
        val nextList: List<WzjsignSavedCoord>
        if (existing != null) {
            target = existing.toBuilder().apply {
                if (label.isNotBlank()) setLabel(label)
                setLastUsedAt(now)
            }.build()
            nextList = savedCoords.map { if (it.id == existing.id) target else it }
        } else {
            if (savedCoords.size >= MAX_SAVED_COORDS) return null
            target = WzjsignSavedCoord.newBuilder()
                .setId((savedCoords.maxOfOrNull { it.id } ?: 0L) + 1)
                .setLabel(label)
                .setLatitude(latitude)
                .setLongitude(longitude)
                .setLastUsedAt(now)
                .build()
            nextList = savedCoords + target
        }
        val sorted = nextList.sortedByDescending { it.lastUsedAt }
        persistSavedCoords(sorted)
        savedCoords = sorted
        return target
    }

    fun recordCoordinate(latitude: Double, longitude: Double) {
        if (latitude == 0.0 && longitude == 0.0) return
        coroutineScope.launch {
            runCatching { upsertCoordinate("", latitude, longitude) }
                .onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                }
        }
    }

    fun saveCurrentCoordinate() {
        if (account.openid.isBlank()) {
            snackbarHost.displaySnackbar("请先识别账号", coroutineScope)
            return
        }
        val latitude = latitudeText.trim().toDoubleOrNull()
        val longitude = longitudeText.trim().toDoubleOrNull()
        if (latitude == null || longitude == null ||
            latitude !in -90.0..90.0 || longitude !in -180.0..180.0
        ) {
            snackbarHost.displaySnackbar("经纬度格式错误 (例如: 30.59,114.37)", coroutineScope)
            return
        }
        if (latitude == 0.0 && longitude == 0.0) {
            snackbarHost.displaySnackbar("坐标不能是 0,0，请填写有效经纬度", coroutineScope)
            return
        }
        coroutineScope.launch {
            isSavingCoord = true
            runCatching {
                val isSame = savedCoords.any {
                    abs(it.latitude - latitude) < 0.000001 &&
                            abs(it.longitude - longitude) < 0.000001
                }
                if (!isSame && savedCoords.size >= MAX_SAVED_COORDS) {
                    throw ChaoxingPredictableException(
                        "最多保存 $MAX_SAVED_COORDS 个坐标，请先删除不用的坐标"
                    )
                }
                upsertCoordinate(address.trim(), latitude, longitude)
            }.onSuccess { coord ->
                if (coord != null) {
                    selectedCoordId = coord.id
                    snackbarHost.displaySnackbar("坐标已保存", coroutineScope)
                }
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                throwable.snackbarReport(
                    snackbarHost,
                    coroutineScope,
                    "保存坐标失败",
                    hapticFeedback
                )
            }
            isSavingCoord = false
        }
    }

    fun applySavedCoordinate(coord: WzjsignSavedCoord) {
        latitudeText = coord.latitude.toString()
        longitudeText = coord.longitude.toString()
        selectedCoordId = coord.id
        snackbarHost.displaySnackbar(
            "已填入坐标：${coord.label.ifBlank { coord.latitude.toString() + "," + coord.longitude }}",
            coroutineScope
        )
        coroutineScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val next = savedCoords.map {
                    if (it.id == coord.id) it.toBuilder().setLastUsedAt(now).build() else it
                }.sortedByDescending { it.lastUsedAt }
                persistSavedCoords(next)
                next
            }.onSuccess { savedCoords = it }
                .onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                }
        }
    }

    fun deleteSelectedCoordinate() {
        val id = selectedCoordId
        if (id == 0L) return
        coroutineScope.launch {
            runCatching {
                val next = savedCoords.filterNot { it.id == id }
                persistSavedCoords(next)
                next
            }.onSuccess { next ->
                savedCoords = next
                selectedCoordId = 0L
                snackbarHost.displaySnackbar("坐标已删除", coroutineScope)
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                throwable.snackbarReport(
                    snackbarHost,
                    coroutineScope,
                    "删除坐标失败",
                    hapticFeedback
                )
            }
        }
    }

    fun geocodeAddress() {
        if (address.isBlank()) {
            snackbarHost.displaySnackbar("请输入地点名称", coroutineScope)
            return
        }
        coroutineScope.launch {
            isGeocoding = true
            runCatching { WzjsignGeocoder.geocode(context, address) }
                .onSuccess { (latitude, longitude) ->
                    latitudeText = latitude.toString()
                    longitudeText = longitude.toString()
                    selectedCoordId = 0L
                    snackbarHost.displaySnackbar("坐标获取成功", coroutineScope)
                }
                .onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                    throwable.snackbarReport(
                        snackbarHost,
                        coroutineScope,
                        "获取坐标失败",
                        hapticFeedback
                    )
                }
            isGeocoding = false
        }
    }

    fun startMonitor() {
        if (isMonitorRunning) return
        if (account.openid.isBlank()) {
            snackbarHost.displaySnackbar("请先识别账号", coroutineScope)
            return
        }
        val rawLatitude = latitudeText.trim().toDoubleOrNull()
        val rawLongitude = longitudeText.trim().toDoubleOrNull()
        val isCoordinateValid = rawLatitude != null && rawLongitude != null &&
                rawLatitude in -90.0..90.0 && rawLongitude in -180.0..180.0
        val latitude = if (isCoordinateValid) rawLatitude else 0.0
        val longitude = if (isCoordinateValid) rawLongitude else 0.0
        if (!isCoordinateValid) {
            snackbarHost.displaySnackbar(
                "未填写有效坐标，普通签到可继续，GPS签到将跳过",
                coroutineScope
            )
        }
        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
        isLinkExpired = false
        isMonitorRunning = true
        recordCoordinate(latitude, longitude)
        monitor.start(account.openid, latitude, longitude)
    }

    fun stopMonitor() {
        monitor.stop()
        isMonitorRunning = false
    }


    fun closeQrDialog() {
        qrSubscriber.close()
        qrTarget = null
        qrUrl = null
        isQrSubscribing = false
    }

    fun saveCoordinates(latitude: Double, longitude: Double) {
        coroutineScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.chaoxingDataStore.updateData { dataStore ->
                        dataStore.toBuilder().setWzjsignAccount(
                            dataStore.wzjsignAccount.toBuilder()
                                .setLatitude(latitude)
                                .setLongitude(longitude)
                                .build()
                        ).build()
                    }
                }
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
            }
        }
    }

    fun refreshSigns() {
        if (isRefreshing || account.openid.isBlank()) return
        coroutineScope.launch {
            isRefreshing = true
            runCatching { WzjsignHelper.getActiveSigns(account.openid) }
                .onSuccess { signs ->
                    activeSigns = signs
                    isRefreshed = true
                    isLinkExpired = false
                    if (signs.isEmpty()) {
                        snackbarHost.displaySnackbar("暂无进行中的签到", coroutineScope)
                    }
                }
                .onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                    if (throwable is WzjsignLinkExpiredException) isLinkExpired = true
                    throwable.snackbarReport(
                        snackbarHost,
                        coroutineScope,
                        "刷新签到失败",
                        hapticFeedback
                    )
                }
            isRefreshing = false
        }
    }

    fun recognizeAccount() {
        if (isRecognizing) return
        coroutineScope.launch {
            isRecognizing = true
            runCatching {
                val openid = WzjsignHelper.parseOpenid(linkInput)
                val info = WzjsignHelper.getStudentInfo(openid)
                val latitude = latitudeText.toDoubleOrNull() ?: 0.0
                val longitude = longitudeText.toDoubleOrNull() ?: 0.0
                val newAccount = WzjsignAccount.newBuilder()
                    .setOpenid(openid)
                    .setName(info.name)
                    .setStudentNumber(info.studentNumber)
                    .setClassName(info.className)
                    .setCollegeName(info.collegeName)
                    .setDepartmentName(info.departmentName)
                    .setLatitude(latitude)
                    .setLongitude(longitude)
                    .build()
                withContext(Dispatchers.IO) {
                    context.chaoxingDataStore.updateData { dataStore ->
                        dataStore.toBuilder().setWzjsignAccount(newAccount).build()
                    }
                }
                newAccount
            }.onSuccess { newAccount ->
                account = newAccount
                activeSigns = emptyList()
                isRefreshed = false
                isLinkExpired = false
                if (newAccount.latitude != 0.0 || newAccount.longitude != 0.0) {
                    latitudeText = newAccount.latitude.toString()
                    longitudeText = newAccount.longitude.toString()
                }
                snackbarHost.displaySnackbar("账号识别成功", coroutineScope)
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                if (throwable is WzjsignLinkExpiredException) isLinkExpired = true
                throwable.snackbarReport(
                    snackbarHost,
                    coroutineScope,
                    "识别账号失败",
                    hapticFeedback
                )
            }
            isRecognizing = false
        }
    }

    fun changeAccount() {
        val openid = account.openid
        monitor.stop()
        coroutineScope.launch {
            if (CloudMountApi.isConfigured && openid.isNotBlank()) {
                runCatching {
                    CloudMountApi.stop(CloudMountApi.PLATFORM_WZJ, openid)
                }.onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                }
            }
            runCatching {
                withContext(Dispatchers.IO) {
                    context.chaoxingDataStore.updateData { dataStore ->
                        dataStore.toBuilder().clearWzjsignAccount().build()
                    }
                }
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                throwable.snackbarReport(
                    snackbarHost,
                    coroutineScope,
                    "清除账号失败",
                    hapticFeedback
                )
            }
            account = WzjsignAccount.getDefaultInstance()
            linkInput = ""
            address = ""
            latitudeText = ""
            longitudeText = ""
            activeSigns = emptyList()
            isRefreshed = false
            isLinkExpired = false
            mountStatus = null
            isMountRunning = false
            isMonitorRunning = false
            SignMonitorPresence.isWzjsignMonitorRunning = false
            monitorStatus = WzjsignMonitorStatus()
            selectedCoordId = 0L
            closeQrDialog()
        }
    }

    fun sign(sign: WzjsignActiveSign) {
        if (busySignId != 0L) return
        val latitude = latitudeText.trim().toDoubleOrNull()
        val longitude = longitudeText.trim().toDoubleOrNull()
        if (sign.isGpsSign &&
            (latitude == null || longitude == null ||
                    latitude !in -90.0..90.0 || longitude !in -180.0..180.0)
        ) {
            snackbarHost.displaySnackbar("请输入有效的经纬度", coroutineScope)
            hapticFeedback.performHapticFeedback(HapticFeedbackType.Reject)
            return
        }
        val signLatitude = if (sign.isGpsSign) latitude!! else 0.0
        val signLongitude = if (sign.isGpsSign) longitude!! else 0.0
        coroutineScope.launch {
            busySignId = sign.signId
            runCatching {
                WzjsignHelper.signIn(
                    account.openid,
                    sign.courseId,
                    sign.signId,
                    signLatitude,
                    signLongitude
                )
            }.onSuccess { result ->
                if (result.isSuccess) {
                    saveCoordinates(signLatitude, signLongitude)
                    recordCoordinate(signLatitude, signLongitude)
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                } else {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Reject)
                }
                snackbarHost.displaySnackbar(result.message, coroutineScope)
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                if (throwable is WzjsignLinkExpiredException) isLinkExpired = true
                throwable.snackbarReport(
                    snackbarHost,
                    coroutineScope,
                    "签到失败",
                    hapticFeedback
                )
            }
            busySignId = 0L
        }
    }

    fun startQrSubscription(sign: WzjsignActiveSign) {
        closeQrDialog()
        qrTarget = sign
        isQrSubscribing = true
        qrSubscriber.start(sign.courseId, sign.signId)
    }

    fun applyCloudCoordinate(status: CloudMountStatus) {
        if (latitudeText.isBlank() && longitudeText.isBlank() &&
            (status.latitude != 0.0 || status.longitude != 0.0)
        ) {
            latitudeText = status.latitude.toString()
            longitudeText = status.longitude.toString()
        }
    }

    fun startMount() {
        if (isMountBusy) return
        val openid = account.openid
        if (openid.isBlank()) return
        val latitude = latitudeText.trim().toDoubleOrNull()
        val longitude = longitudeText.trim().toDoubleOrNull()
        if (latitude == null || longitude == null ||
            latitude !in -90.0..90.0 || longitude !in -180.0..180.0 ||
            (latitude == 0.0 && longitude == 0.0)
        ) {
            snackbarHost.displaySnackbar("开启云端监听前请先填写有效的 GPS 坐标", coroutineScope)
            hapticFeedback.performHapticFeedback(HapticFeedbackType.Reject)
            return
        }
        coroutineScope.launch {
            isMountBusy = true
            runCatching {
                CloudMountApi.startWzj(
                    openid,
                    latitude,
                    longitude,
                    CLOUD_SIGN_DELAY_SECONDS
                )
            }.onSuccess { status ->
                mountStatus = status
                applyCloudCoordinate(status)
                isMountRunning = status.isRunning &&
                        status.state != CloudMountApi.STATE_STOPPED &&
                        status.state != CloudMountApi.STATE_LOGIN_EXPIRED
                saveCoordinates(latitude, longitude)
                recordCoordinate(latitude, longitude)
                snackbarHost.displaySnackbar(
                    when (status.state) {
                        CloudMountApi.STATE_LOGIN_EXPIRED -> "登录已失效，请重新绑定"
                        CloudMountApi.STATE_ERROR -> status.message.ifBlank { "云端自动监听开启失败" }
                        else -> "云端自动监听已开启"
                    },
                    coroutineScope
                )
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                throwable.snackbarReport(
                    snackbarHost,
                    coroutineScope,
                    "开启云端自动监听失败",
                    hapticFeedback
                )
            }
            isMountBusy = false
        }
    }

    fun stopMount() {
        if (isMountBusy) return
        val openid = account.openid
        if (openid.isBlank()) return
        coroutineScope.launch {
            isMountBusy = true
            runCatching {
                CloudMountApi.stop(CloudMountApi.PLATFORM_WZJ, openid)
            }.onSuccess { status ->
                mountStatus = status
                isMountRunning = false
                snackbarHost.displaySnackbar("云端自动监听已停止", coroutineScope)
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                throwable.snackbarReport(
                    snackbarHost,
                    coroutineScope,
                    "停止云端自动监听失败",
                    hapticFeedback
                )
            }
            isMountBusy = false
        }
    }

    LaunchedEffect(Unit) {
        runCatching {
            val dataStore = withContext(Dispatchers.IO) {
                context.chaoxingDataStore.data.first()
            }
            val stored = dataStore.wzjsignAccount
            account = stored
            savedCoords = dataStore.wzjsignSavedCoordsList.sortedByDescending { it.lastUsedAt }
            if (stored.latitude != 0.0 || stored.longitude != 0.0) {
                latitudeText = stored.latitude.toString()
                longitudeText = stored.longitude.toString()
            }
        }.onFailure { throwable ->
            if (throwable is CancellationException) throw throwable
        }
        isLoadingAccount = false
    }

    LaunchedEffect(account.openid) {
        if (!CloudMountApi.isConfigured || account.openid.isBlank()) return@LaunchedEffect
        val status = runCatching {
            CloudMountApi.getStatus(CloudMountApi.PLATFORM_WZJ, account.openid)
        }.getOrNull() ?: return@LaunchedEffect
        mountStatus = status
        applyCloudCoordinate(status)
        isMountRunning = status.isRunning &&
                status.state != CloudMountApi.STATE_STOPPED &&
                status.state != CloudMountApi.STATE_LOGIN_EXPIRED
        if (status.state == CloudMountApi.STATE_LOGIN_EXPIRED) {
            snackbarHost.displaySnackbar("微助教链接已失效，请重新绑定", coroutineScope)
        }
    }

    LaunchedEffect(account.openid, isMountRunning) {
        if (!CloudMountApi.isConfigured || account.openid.isBlank() || !isMountRunning) {
            return@LaunchedEffect
        }
        var isNetworkErrorReported = false
        var isLoginExpiredReported = false
        while (true) {
            delay(10_000)
            val result = runCatching {
                CloudMountApi.getStatus(CloudMountApi.PLATFORM_WZJ, account.openid)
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
                        "查询云端自动监听状态失败",
                        hapticFeedback
                    )
                }
                continue
            }
            isNetworkErrorReported = false
            mountStatus = status
            applyCloudCoordinate(status)
            if (status.state == CloudMountApi.STATE_LOGIN_EXPIRED && !isLoginExpiredReported) {
                isLoginExpiredReported = true
                snackbarHost.displaySnackbar(
                    "微助教链接已失效，请重新绑定后开启云端自动监听",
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
                    title = "微助教签到",
                    modifier = Modifier.weight(1f)
                )
                GlassPill(
                    modifier = Modifier
                        .clip(PillShape)
                        .clickable {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                            isTutorialVisible = true
                        },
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

            if (account.openid.isBlank()) {
                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "绑定微助教",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.Ink,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    isLinkGuideVisible = true
                                },
                                colors = ButtonDefaults.textButtonColors(contentColor = AppColors.Ink)
                            ) {
                                Text("获取方法", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        Text(
                            "粘贴微助教主页链接，识别账号后即可签到。",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = AppColors.Titanium
                        )
                        OutlinedTextField(
                            value = linkInput,
                            onValueChange = { linkInput = it },
                            label = { Text("微助教主页链接") },
                            minLines = 2,
                            maxLines = 3,
                            shape = InputShape,
                            colors = OutlinedTextFieldDefaults.colors(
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
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        PrimaryGlassButton(
                            text = if (isRecognizing) "识别中" else "识别账号",
                            onClick = { recognizeAccount() },
                            enabled = !isRecognizing && linkInput.isNotBlank(),
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .widthIn(min = 180.dp)
                        )
                        if (isLinkExpired) {
                            Text(
                                "主页链接已失效，请重新粘贴主页链接",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppColors.Ember
                            )
                        }
                    }
                }
            } else {
                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    joinNonBlank(
                                        listOf(
                                            account.name,
                                            account.studentNumber,
                                            account.className
                                        ),
                                        " · "
                                    ).ifBlank { "微助教账号" },
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.Ink
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    joinNonBlank(
                                        listOf(account.collegeName, account.departmentName),
                                        " / "
                                    ).ifBlank { "未获取到学校信息" },
                                    fontSize = 13.sp,
                                    color = AppColors.Titanium
                                )
                            }
                            OutlinedButton(
                                onClick = { changeAccount() },
                                enabled = !isRecognizing && !isRefreshing && busySignId == 0L,
                                shape = PillShape,
                                border = BorderStroke(1.dp, AppColors.Titanium2.copy(alpha = 0.3f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = AppColors.Ink,
                                    disabledContentColor = AppColors.Titanium2
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text("更换账号", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        if (isLinkExpired) {
                            Text(
                                "主页链接已失效，请更换账号后重新识别",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppColors.Ember
                            )
                        }
                    }
                }

                SimpleLocationCard(
                    latitude = latitudeText,
                    longitude = longitudeText,
                    address = address,
                    onLatitudeChange = {
                        latitudeText = it
                        selectedCoordId = 0L
                    },
                    onLongitudeChange = {
                        longitudeText = it
                        selectedCoordId = 0L
                    },
                    onAddressChange = { address = it },
                    onLocationReceived = { latitude, longitude ->
                        latitudeText = latitude.toString()
                        longitudeText = longitude.toString()
                        selectedCoordId = 0L
                    },
                    onGeocode = { geocodeAddress() },
                    isGeocoding = isGeocoding,
                    savedCoords = savedCoords,
                    selectedCoordId = selectedCoordId,
                    onSelectSavedCoord = { applySavedCoordinate(it) },
                    onSaveCoordinate = { saveCurrentCoordinate() },
                    onDeleteCoordinate = { deleteSelectedCoordinate() },
                    isSavingCoordinate = isSavingCoord,
                    isEnabled = busySignId == 0L && !isMountBusy
                )

                WzjsignMonitorCard(
                    status = monitorStatus,
                    isRunning = isMonitorRunning,
                    isEnabled = busySignId == 0L && !isMountBusy,
                    onStart = { startMonitor() },
                    onStop = { stopMonitor() }
                )


                PrimaryGlassButton(
                    text = if (isRefreshing) "刷新中" else "刷新当前签到",
                    onClick = { refreshSigns() },
                    enabled = !isRefreshing && busySignId == 0L,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .widthIn(min = 200.dp)
                )

                AppCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "当前签到",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.Ink,
                                modifier = Modifier.weight(1f)
                            )
                            if (activeSigns.isNotEmpty()) {
                                StatusChip(
                                    text = "${activeSigns.size} 个进行中",
                                    tone = StatusTone.Positive
                                )
                            }
                        }
                        if (activeSigns.isEmpty()) {
                            InnerTile(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    if (isRefreshed) "暂无进行中的签到" else "点击上方按钮刷新",
                                    fontSize = 13.sp,
                                    color = AppColors.Titanium
                                )
                            }
                        } else {
                            activeSigns.forEachIndexed { index, sign ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 2.dp),
                                        color = AppColors.Hair
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            sign.displayCourseName.ifBlank { "未命名课程" },
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AppColors.Ink
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            sign.signTypeText,
                                            fontSize = 12.sp,
                                            color = AppColors.Titanium
                                        )
                                    }
                                    if (sign.isQrSign) {
                                        OutlinedButton(
                                            onClick = { startQrSubscription(sign) },
                                            enabled = busySignId == 0L,
                                            shape = PillShape,
                                            border = BorderStroke(1.dp, AppColors.Titanium2.copy(alpha = 0.3f)),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = AppColors.Ink,
                                                disabledContentColor = AppColors.Titanium2
                                            ),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                        ) {
                                            Text("获取二维码", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        }
                                    } else {
                                        Button(
                                            onClick = { sign(sign) },
                                            enabled = busySignId == 0L,
                                            shape = PillShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = AppColors.Ink,
                                                contentColor = Color.White,
                                                disabledContainerColor = AppColors.Titanium2.copy(alpha = 0.25f),
                                                disabledContentColor = Color.White
                                            ),
                                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                                        ) {
                                            if (busySignId == sign.signId) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color.White
                                                )
                                            } else {
                                                Text("签到", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                CloudMountCard(
                    status = mountStatus,
                    isConfigured = CloudMountApi.isConfigured,
                    isBusy = isMountBusy,
                    canStart = account.openid.isNotBlank(),
                    configSummary = mountCoordinateSummary,
                    onStart = { startMount() },
                    onStop = { stopMount() },
                    title = "云端自动监听",
                    startLabel = "开启监听",
                    stopLabel = "停止监听"
                )
            }
        }
    }

    if (qrTarget != null) {
        QRCodeDialog(
            qrUrl = qrUrl,
            isSubscribing = isQrSubscribing,
            onDismissRequest = { closeQrDialog() }
        )
    }

    if (isTutorialVisible) {
        WzjsignTutorialDialog(
            onDismissRequest = { isTutorialVisible = false },
            onOpenLinkGuide = {
                isTutorialVisible = false
                isLinkGuideVisible = true
            },
            onOpenTestClassGuide = {
                isTutorialVisible = false
                isTestClassGuideVisible = true
            }
        )
    }

    if (isLinkGuideVisible) {
        WzjsignLinkGuideDialog(onDismissRequest = { isLinkGuideVisible = false })
    }

    if (isTestClassGuideVisible) {
        WzjsignTestClassGuideDialog(onDismissRequest = { isTestClassGuideVisible = false })
    }
}

@Composable
private fun WzjsignMonitorCard(
    status: WzjsignMonitorStatus,
    isRunning: Boolean,
    isEnabled: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    val hapticFeedback = LocalHapticFeedback.current
    val isError = status.state == WzjsignMonitor.STATE_ERROR ||
            status.state == WzjsignMonitor.STATE_LOGIN_EXPIRED
    val tone = when {
        isError -> StatusTone.Warning
        isRunning || status.state == WzjsignMonitor.STATE_SUCCESS -> StatusTone.Positive
        else -> StatusTone.Neutral
    }
    AppCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "实时监听",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Ink,
                    modifier = Modifier.weight(1f)
                )
                StatusChip(
                    text = monitorStateText(status),
                    tone = tone
                )
            }
            if (isRunning) {
                val countdownAction =
                    if (status.state == WzjsignMonitor.STATE_SIGNING) "后签到" else "后检查"
                InnerTile(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "已检查 ${status.pollCount} 次 · 上次 ${status.lastCheckAt.ifBlank { "—" }}" +
                                " · ${status.countdown}s $countdownAction",
                        fontSize = 12.sp,
                        color = AppColors.Titanium
                    )
                }
            }
            if (status.message.isNotBlank()) {
                Text(
                    status.message,
                    fontSize = 12.sp,
                    color = if (isError) AppColors.Ember else AppColors.Titanium
                )
            }
            Text(
                "本次签到 GPS：${formatActiveGps(status)}",
                fontSize = 12.sp,
                color = AppColors.Titanium
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryGlassButton(
                    text = "开始监听",
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                        onStart()
                    },
                    enabled = isEnabled && !isRunning,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onStop()
                    },
                    enabled = isEnabled && isRunning,
                    shape = PillShape,
                    border = BorderStroke(1.dp, AppColors.Titanium2.copy(alpha = 0.3f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AppColors.Ink,
                        disabledContentColor = AppColors.Titanium2
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                ) {
                    Text("停止监听", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

private fun monitorStateText(status: WzjsignMonitorStatus): String =
    when (status.state) {
        WzjsignMonitor.STATE_LISTENING -> "监听中"
        WzjsignMonitor.STATE_SIGNING -> "正在签到"
        WzjsignMonitor.STATE_SUCCESS -> "签到成功"
        WzjsignMonitor.STATE_QR -> "检测到二维码签到"
        WzjsignMonitor.STATE_ERROR -> "监听异常"
        WzjsignMonitor.STATE_LOGIN_EXPIRED -> "主页链接已失效"
        else -> "已停止"
    }

private fun formatActiveGps(status: WzjsignMonitorStatus): String {
    if (status.latitude == 0.0 && status.longitude == 0.0) return "未设置（0,0）"
    return String.format(Locale.US, "%.6f,%.6f", status.latitude, status.longitude)
}

private fun joinNonBlank(values: List<String>, separator: String): String =
    values.filter { it.isNotBlank() }.joinToString(separator)
