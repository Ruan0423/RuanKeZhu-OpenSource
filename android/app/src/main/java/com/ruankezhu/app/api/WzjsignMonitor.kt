package com.ruankezhu.app.api

import com.ruankezhu.app.entity.WzjsignActiveSign
import com.ruankezhu.app.entity.WzjsignLinkExpiredException
import com.ruankezhu.app.entity.WzjsignSignResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class WzjsignMonitorStatus(
    val isListening: Boolean = false,
    val state: String = WzjsignMonitor.STATE_STOPPED,
    val message: String = "",
    val lastMessage: String = "",
    val pollCount: Int = 0,
    val countdown: Int = 0,
    val signCount: Int = 0,
    val lastCheckAt: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0
)

class WzjsignMonitor(
    private val onStatus: (WzjsignMonitorStatus) -> Unit,
    private val onQr: (WzjsignActiveSign, String) -> Unit,
    private val onSignDetected: (WzjsignActiveSign) -> Unit = {},
    private val onSignResult: (WzjsignActiveSign, WzjsignSignResult) -> Unit = { _, _ -> },
    private val onQrDetected: (WzjsignActiveSign) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val seen = mutableSetOf<String>()
    private val detected = mutableSetOf<String>()
    private val attemptAt = mutableMapOf<String, Long>()
    private var job: Job? = null
    private var qrSubscriber: WzjsignQrSubscriber? = null
    private var qrSignKey: String? = null
    private var qrRetryJob: Job? = null
    private var qrMissingPollCount = 0
    private var status = WzjsignMonitorStatus()
    private var isRunning = false

    fun start(openid: String, latitude: Double, longitude: Double) {
        stopInternal(false)
        isRunning = true
        seen.clear()
        detected.clear()
        attemptAt.clear()
        qrSignKey = null
        qrMissingPollCount = 0
        status = WzjsignMonitorStatus(
            isListening = true,
            state = STATE_LISTENING,
            message = "正在监听签到",
            countdown = POLL_SECONDS,
            latitude = latitude,
            longitude = longitude
        )
        emit()
        job = scope.launch {
            while (isActive && isRunning) {
                poll(openid, latitude, longitude)
                var remaining = POLL_SECONDS
                while (remaining > 0 && isActive && isRunning) {
                    status = status.copy(countdown = remaining)
                    emit()
                    delay(1_000)
                    remaining--
                }
            }
        }
    }

    fun stop() {
        stopInternal(true)
    }

    fun close() {
        stopInternal(false)
        scope.cancel()
    }

    private suspend fun poll(openid: String, latitude: Double, longitude: Double) {
        status = status.copy(state = STATE_LISTENING, message = "正在检查签到", countdown = 0)
        emit()
        val result = runCatching { WzjsignHelper.getActiveSigns(openid) }
        val signs = result.getOrElse { throwable ->
            if (throwable is CancellationException) throw throwable
            if (throwable is WzjsignLinkExpiredException) {
                stopWithLoginExpired()
                return
            }
            status = status.copy(
                state = STATE_ERROR,
                message = throwable.message ?: "检查签到失败",
                pollCount = status.pollCount + 1,
                lastCheckAt = currentTimeText()
            )
            emit()
            return
        }
        status = status.copy(
            pollCount = status.pollCount + 1,
            lastCheckAt = currentTimeText()
        )
        emit()
        val activeKeys = signs.map { signKey(it) }.toSet()
        val currentQrKey = qrSignKey
        if (currentQrKey != null) {
            if (activeKeys.contains(currentQrKey)) {
                qrMissingPollCount = 0
            } else {
                qrMissingPollCount++
                if (qrMissingPollCount >= QR_MISSING_POLL_LIMIT) {
                    seen.add(currentQrKey)
                    closeQrSubscriber()
                    status = status.copy(state = STATE_LISTENING, message = "二维码签到已结束")
                    emit()
                }
            }
        }
        var isGpsSkipped = false
        for (sign in signs) {
            if (!isRunning) return
            val key = signKey(sign)
            if (seen.contains(key)) continue
            if (sign.isQrSign) {
                if (qrSignKey == key && qrSubscriber != null) continue
                subscribeQr(sign, key)
                continue
            }
            val now = System.currentTimeMillis()
            if (now - (attemptAt[key] ?: 0L) < RETRY_COOLDOWN_MILLIS) continue
            if (detected.add(key)) onSignDetected(sign)
            val courseName = sign.displayCourseName.ifBlank { "未命名课程" }
            if (sign.isGpsSign && !isValidCoordinate(latitude, longitude)) {
                attemptAt[key] = now
                isGpsSkipped = true
                status = status.copy(
                    state = STATE_ERROR,
                    message = "GPS签到需要有效坐标，已跳过：$courseName",
                    countdown = 0
                )
                emit()
                continue
            }
            attemptAt[key] = now
            if (!waitBeforeSign(courseName)) return
            status = status.copy(
                state = STATE_SIGNING,
                message = "正在签到：$courseName",
                countdown = 0
            )
            emit()
            val signResult = runCatching {
                WzjsignHelper.signIn(openid, sign.courseId, sign.signId, latitude, longitude)
            }
            signResult.onSuccess { value ->
                if (value.isSuccess) {
                    seen.add(key)
                    status = status.copy(
                        state = STATE_SUCCESS,
                        signCount = status.signCount + 1,
                        message = value.message,
                        lastMessage = value.message
                    )
                } else {
                    status = status.copy(
                        state = STATE_ERROR,
                        message = value.message,
                        lastMessage = value.message
                    )
                }
                emit()
                onSignResult(sign, value)
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                if (throwable is WzjsignLinkExpiredException) {
                    stopWithLoginExpired()
                    return
                }
                val failureMessage = throwable.message ?: "签到失败"
                status = status.copy(
                    state = STATE_ERROR,
                    message = failureMessage,
                    lastMessage = failureMessage
                )
                emit()
                onSignResult(sign, WzjsignSignResult(false, 0, failureMessage))
            }
            if (!isRunning) return
        }
        if (isRunning && !isGpsSkipped &&
            status.state != STATE_SUCCESS && status.state != STATE_QR
        ) {
            status = status.copy(state = STATE_LISTENING, message = "正在监听签到")
            emit()
        }
    }

    private suspend fun waitBeforeSign(courseName: String): Boolean {
        var remaining = SIGN_DELAY_SECONDS
        status = status.copy(
            state = STATE_SIGNING,
            message = "检测到签到，$SIGN_DELAY_SECONDS 秒后自动签到：$courseName",
            countdown = remaining
        )
        emit()
        while (remaining > 0 && isRunning) {
            delay(1_000)
            remaining--
            if (!isRunning) return false
            status = status.copy(
                state = STATE_SIGNING,
                message = "等待 $remaining 秒后自动签到：$courseName",
                countdown = remaining
            )
            emit()
        }
        return isRunning
    }

    private fun isValidCoordinate(latitude: Double, longitude: Double): Boolean =
        !latitude.isNaN() && !longitude.isNaN() &&
                latitude in -90.0..90.0 &&
                longitude in -180.0..180.0 &&
                !(latitude == 0.0 && longitude == 0.0)

    private fun subscribeQr(sign: WzjsignActiveSign, key: String) {
        stopQrSocket()
        qrRetryJob?.cancel()
        qrRetryJob = null
        qrMissingPollCount = 0
        qrSignKey = key
        if (detected.add(key)) onQrDetected(sign)
        status = status.copy(
            state = STATE_QR,
            message = "检测到二维码签到：${sign.displayCourseName.ifBlank { "未命名课程" }}"
        )
        emit()
        startQrSubscription(sign, key)
    }

    private fun startQrSubscription(sign: WzjsignActiveSign, key: String) {
        qrSubscriber?.close()
        val subscriber = WzjsignQrSubscriber(
            onQrUrl = { url ->
                scope.launch {
                    if (!isRunning || qrSignKey != key || seen.contains(key)) return@launch
                    onQr(sign, url)
                    status = status.copy(
                        state = STATE_QR,
                        message = "二维码已更新，请扫码签到"
                    )
                    emit()
                }
            },
            onError = { throwable ->
                scope.launch {
                    if (throwable is CancellationException) throw throwable
                    if (!isRunning || qrSignKey != key) return@launch
                    status = status.copy(
                        state = STATE_ERROR,
                        message = throwable.message ?: "二维码获取失败",
                        lastMessage = throwable.message ?: "二维码获取失败"
                    )
                    emit()
                }
            },
            onEnded = {
                scope.launch {
                    if (!isRunning || qrSignKey != key || seen.contains(key)) return@launch
                    status = status.copy(
                        state = STATE_QR,
                        message = "二维码连接已断开，正在重新获取"
                    )
                    emit()
                    scheduleQrResubscribe(sign, key)
                }
            }
        )
        qrSubscriber = subscriber
        subscriber.start(sign.courseId, sign.signId)
    }

    private fun scheduleQrResubscribe(sign: WzjsignActiveSign, key: String) {
        if (!isRunning || qrSignKey != key || seen.contains(key)) return
        qrRetryJob?.cancel()
        qrRetryJob = scope.launch {
            delay(QR_RESUBSCRIBE_DELAY_MILLIS)
            if (!isRunning || qrSignKey != key || seen.contains(key)) return@launch
            qrRetryJob = null
            startQrSubscription(sign, key)
        }
    }

    private fun stopInternal(isNotify: Boolean) {
        isRunning = false
        job?.cancel()
        job = null
        closeQrSubscriber()
        if (isNotify) {
            status = status.copy(
                isListening = false,
                state = STATE_STOPPED,
                message = "监听已停止",
                countdown = 0
            )
            emit()
        }
    }

    private fun stopWithLoginExpired() {
        isRunning = false
        job?.cancel()
        job = null
        closeQrSubscriber()
        status = status.copy(
            isListening = false,
            state = STATE_LOGIN_EXPIRED,
            message = "主页链接已失效，请重新识别账号",
            countdown = 0
        )
        emit()
    }

    private fun closeQrSubscriber() {
        qrRetryJob?.cancel()
        qrRetryJob = null
        stopQrSocket()
        qrSignKey = null
        qrMissingPollCount = 0
    }

    private fun stopQrSocket() {
        qrSubscriber?.close()
        qrSubscriber = null
    }

    private fun emit() {
        onStatus(status)
    }

    private fun currentTimeText(): String = LocalTime.now().format(timeFormatter)

    private fun signKey(sign: WzjsignActiveSign): String =
        "${sign.courseId}:${sign.signId}"

    companion object {
        const val STATE_LISTENING = "listening"
        const val STATE_SIGNING = "signing"
        const val STATE_SUCCESS = "success"
        const val STATE_QR = "qrcode"
        const val STATE_ERROR = "error"
        const val STATE_LOGIN_EXPIRED = "login_expired"
        const val STATE_STOPPED = "stopped"
        private const val POLL_SECONDS = 10
        private const val SIGN_DELAY_SECONDS = 10
        private const val RETRY_COOLDOWN_MILLIS = 30_000L
        private const val QR_RESUBSCRIBE_DELAY_MILLIS = 3_000L
        private const val QR_MISSING_POLL_LIMIT = 2
    }
}
