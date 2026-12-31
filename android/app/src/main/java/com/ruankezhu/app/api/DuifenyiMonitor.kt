package com.ruankezhu.app.api

import android.content.Context
import com.ruankezhu.app.entity.DuifenyiLoginExpiredException
import com.ruankezhu.app.entity.DuifenyiRateLimitedException
import com.ruankezhu.app.entity.DuifenyiSignResult
import com.ruankezhu.app.entity.DuifenyiSignStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.min
import kotlin.random.Random

data class DuifenyiMonitorStatus(
    val isListening: Boolean = false,
    val state: String = DuifenyiMonitor.STATE_STOPPED,
    val message: String = "",
    val lastMessage: String = "",
    val pollCount: Int = 0,
    val remainingSeconds: Int = 0,
    val countdown: Int = 0,
    val signCount: Int = 0,
    val lastCheckAt: String = ""
)

class DuifenyiMonitor(
    context: Context,
    private val onStatus: (DuifenyiMonitorStatus) -> Unit
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val signed = mutableSetOf<String>()
    private val firstSeenAt = mutableMapOf<String, Long>()
    private var lastAttemptId = ""
    private var lastAttemptAt = 0L
    private var rateLimitedUntil = 0L
    private var consecutiveErrors = 0
    private var job: Job? = null
    private var isSigning = false
    private var isRunning = false
    private var status = DuifenyiMonitorStatus()

    fun start(courseId: String, classId: String, delaySeconds: Int) {
        stopInternal(false)
        signed.clear()
        firstSeenAt.clear()
        lastAttemptId = ""
        lastAttemptAt = 0L
        rateLimitedUntil = 0L
        consecutiveErrors = 0
        isSigning = false
        isRunning = true
        status = DuifenyiMonitorStatus(
            isListening = true,
            state = STATE_LISTENING,
            message = "正在监听签到",
            countdown = POLL_MIN_SECONDS
        )
        emit()
        val delay = delaySeconds.coerceIn(0, 120)
        job = scope.launch {
            while (isActive && isRunning) {
                val waitSeconds = poll(courseId, classId, delay)
                var remaining = waitSeconds
                while (remaining > 0 && isActive && isRunning) {
                    status = status.copy(countdown = remaining)
                    emit()
                    delay(1_000)
                    remaining--
                }
                if (isActive && isRunning) {
                    status = status.copy(countdown = 0)
                    emit()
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

    private suspend fun poll(courseId: String, classId: String, delaySeconds: Int): Int {
        val now = System.currentTimeMillis()
        if (now < rateLimitedUntil) {
            val remaining = ((rateLimitedUntil - now) / 1_000).toInt().coerceAtLeast(1)
            status = status.copy(
                state = STATE_LISTENING,
                message = "请求过于频繁，静默 $remaining 秒",
                remainingSeconds = 0
            )
            emit()
            return min(remaining, POLL_MAX_SECONDS)
        }
        status = status.copy(
            state = STATE_LISTENING,
            message = "正在检查签到",
            pollCount = status.pollCount + 1,
            lastCheckAt = currentTimeText(),
            countdown = 0
        )
        emit()
        if (status.pollCount == 1 || status.pollCount % LOGIN_CHECK_EVERY == 0) {
            if (!checkLogin()) return POLL_MAX_SECONDS
        }
        val statusResult = runCatching {
            DuifenyiHelper.checkSignStatus(appContext, courseId, classId)
        }
        val signStatus = statusResult.getOrNull()
        if (signStatus == null) {
            val throwable = statusResult.exceptionOrNull()
            if (throwable is CancellationException) throw throwable
            if (throwable is DuifenyiLoginExpiredException) {
                stopWithLoginExpired()
                return POLL_MAX_SECONDS
            }
            if (throwable is DuifenyiRateLimitedException) {
                rateLimitedUntil = System.currentTimeMillis() + RATE_LIMIT_SILENCE_MILLIS
                status = status.copy(
                    state = STATE_LISTENING,
                    message = "请求过于频繁，静默 ${RATE_LIMIT_SILENCE_SECONDS} 秒",
                    remainingSeconds = 0
                )
                emit()
                return RATE_LIMIT_DELAY_SECONDS
            }
            consecutiveErrors++
            val message = throwable?.message.orEmpty()
            val isNoActivity = message.contains("没有签到活动")
            status = status.copy(
                state = if (isNoActivity) STATE_LISTENING else STATE_ERROR,
                message = if (isNoActivity) {
                    "正在监听…（当前没有签到活动）"
                } else {
                    "轮询失败：$message"
                },
                remainingSeconds = 0
            )
            emit()
            return if (isNoActivity) {
                consecutiveErrors = 0
                nextPollSeconds()
            } else {
                backoffSeconds()
            }
        }
        consecutiveErrors = 0
        status = status.copy(remainingSeconds = signStatus.remainingSeconds)
        if (!signStatus.isActive) {
            firstSeenAt.clear()
            status = status.copy(
                state = STATE_LISTENING,
                message = "正在监听…（当前没有签到活动）",
                remainingSeconds = 0
            )
            emit()
            return nextPollSeconds()
        }
        val activityId = signStatus.activityId.ifBlank { signStatus.checkId }
        if (activityId.isBlank()) {
            status = status.copy(
                state = STATE_LISTENING,
                message = "正在监听…（签到数据不完整）"
            )
            emit()
            return nextPollSeconds()
        }
        if (signed.contains(activityId)) {
            status = status.copy(
                state = STATE_SUCCESS,
                message = "本次签到已完成，继续监听下一次"
            )
            emit()
            return nextPollSeconds()
        }
        if (signStatus.isAttended) {
            signed.add(activityId)
            status = status.copy(
                state = STATE_SUCCESS,
                message = "该签到已完成，继续监听下一次"
            )
            emit()
            return nextPollSeconds()
        }
        if (signStatus.classId.isNotBlank() && !signStatus.classId.contains(classId)) {
            status = status.copy(
                state = STATE_LISTENING,
                message = "检测到非本班签到，已忽略"
            )
            emit()
            return nextPollSeconds()
        }
        val createAt = parseTime(signStatus.createAt)
        if (createAt != null &&
            Duration.between(createAt, LocalDateTime.now()).toMinutes() > STALE_ACTIVITY_MINUTES
        ) {
            signed.add(activityId)
            status = status.copy(
                state = STATE_LISTENING,
                message = "签到活动已过期，已忽略"
            )
            emit()
            return nextPollSeconds()
        }
        val firstSeen = firstSeenAt.getOrPut(activityId) { System.currentTimeMillis() }
        val elapsedSeconds = ((System.currentTimeMillis() - firstSeen) / 1_000).toInt()
        if (elapsedSeconds < delaySeconds) {
            val remainingDelay = delaySeconds - elapsedSeconds
            status = status.copy(
                state = STATE_WAITING,
                message = "检测到${signStatus.typeText}，$remainingDelay 秒后自动签到"
            )
            emit()
            return nextPollSeconds()
        }
        val nowMillis = System.currentTimeMillis()
        if (lastAttemptId == activityId && nowMillis - lastAttemptAt < SIGN_RETRY_COOLDOWN_MILLIS) {
            status = status.copy(
                state = STATE_LISTENING,
                message = "签到未成功，稍后将重试"
            )
            emit()
            return nextPollSeconds()
        }
        val type = signStatus.checkType.trim()
        when (type) {
            "1", "4" -> if (signStatus.checkCode.isBlank()) {
                status = status.copy(
                    state = STATE_LISTENING,
                    message = "签到数据不完整（缺少签到码），等待下一轮"
                )
                emit()
                return nextPollSeconds()
            }
            "2" -> if (signStatus.qrToken.isBlank() && signStatus.qrState.isBlank()) {
                status = status.copy(
                    state = STATE_LISTENING,
                    message = "签到数据不完整（缺少二维码参数），等待下一轮"
                )
                emit()
                return nextPollSeconds()
            }
            "3" -> if (signStatus.longitude == null || signStatus.latitude == null) {
                status = status.copy(
                    state = STATE_ERROR,
                    message = "定位签到缺少教室坐标"
                )
                emit()
                return nextPollSeconds()
            }
            else -> {
                status = status.copy(
                    state = STATE_LISTENING,
                    message = "未知签到类型：$type，继续监听"
                )
                emit()
                return nextPollSeconds()
            }
        }
        if (isSigning) return nextPollSeconds()
        lastAttemptId = activityId
        lastAttemptAt = nowMillis
        isSigning = true
        status = status.copy(
            state = STATE_SIGNING,
            message = "开始签到（${signStatus.typeText}，剩余 ${signStatus.remainingSeconds} 秒）"
        )
        emit()
        val signResult = runCatching { performSign(signStatus) }
        isSigning = false
        val value = signResult.getOrNull()
        if (value == null) {
            val throwable = signResult.exceptionOrNull()
            if (throwable is CancellationException) throw throwable
            if (throwable is DuifenyiLoginExpiredException) {
                stopWithLoginExpired()
                return POLL_MAX_SECONDS
            }
            if (throwable is DuifenyiRateLimitedException) {
                rateLimitedUntil = System.currentTimeMillis() + RATE_LIMIT_SILENCE_MILLIS
                status = status.copy(
                    state = STATE_LISTENING,
                    message = "请求过于频繁，静默 ${RATE_LIMIT_SILENCE_SECONDS} 秒",
                    lastMessage = throwable.message.orEmpty()
                )
                emit()
                return RATE_LIMIT_DELAY_SECONDS
            }
            val message = throwable?.message ?: "签到失败"
            status = status.copy(
                state = STATE_ERROR,
                message = "签到请求失败：$message",
                lastMessage = message
            )
            emit()
            return nextPollSeconds()
        }
        if (value.isSuccess) {
            signed.add(activityId)
            firstSeenAt.remove(activityId)
            status = status.copy(
                state = STATE_SUCCESS,
                signCount = status.signCount + 1,
                message = "签到成功：${value.message}",
                lastMessage = value.message
            )
        } else {
            status = status.copy(
                state = STATE_LISTENING,
                message = "签到未成功：${value.message}",
                lastMessage = value.message
            )
        }
        emit()
        return nextPollSeconds()
    }

    private suspend fun checkLogin(): Boolean {
        val profileResult = runCatching { DuifenyiHelper.getProfile(appContext) }
        val throwable = profileResult.exceptionOrNull() ?: return true
        if (throwable is CancellationException) throw throwable
        if (throwable is DuifenyiLoginExpiredException) {
            stopWithLoginExpired()
            return false
        }
        status = status.copy(
            state = STATE_ERROR,
            message = "登录状态检查失败：${throwable.message ?: "未知错误"}"
        )
        emit()
        return true
    }

    private suspend fun performSign(signStatus: DuifenyiSignStatus): DuifenyiSignResult =
        when (signStatus.checkType.trim()) {
            "1", "4" -> DuifenyiHelper.signWithCode(appContext, signStatus.checkCode)
            "2" -> DuifenyiHelper.signWithQr(
                appContext,
                signStatus.qrToken.ifBlank { signStatus.qrState }
            )
            "3" -> {
                val longitude = signStatus.longitude
                val latitude = signStatus.latitude
                if (longitude == null || latitude == null) {
                    DuifenyiSignResult(false, "定位签到缺少教室坐标")
                } else {
                    DuifenyiHelper.signWithLocation(appContext, longitude, latitude)
                }
            }
            else -> DuifenyiSignResult(false, "未知签到类型：${signStatus.checkType}")
        }

    private fun nextPollSeconds(): Int =
        Random.nextInt(POLL_MIN_SECONDS, POLL_MAX_SECONDS + 1)

    private fun backoffSeconds(): Int {
        val seconds = min(POLL_MIN_SECONDS + consecutiveErrors * 3, POLL_MAX_SECONDS)
        return seconds.coerceAtLeast(POLL_MIN_SECONDS)
    }

    private fun parseTime(value: String): LocalDateTime? {
        if (value.isBlank()) return null
        val normalized = value.replace('T', ' ').trim()
        TIME_PATTERNS.forEach { pattern ->
            val parsed = runCatching {
                LocalDateTime.parse(normalized, DateTimeFormatter.ofPattern(pattern))
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun stopInternal(isNotify: Boolean) {
        isRunning = false
        job?.cancel()
        job = null
        isSigning = false
        rateLimitedUntil = 0L
        consecutiveErrors = 0
        if (isNotify) {
            status = status.copy(
                isListening = false,
                state = STATE_STOPPED,
                message = "监听已停止",
                countdown = 0,
                remainingSeconds = 0
            )
            emit()
        }
    }

    private fun stopWithLoginExpired() {
        isRunning = false
        job?.cancel()
        job = null
        isSigning = false
        status = status.copy(
            isListening = false,
            state = STATE_LOGIN_EXPIRED,
            message = "对分易登录已失效，请重新登录",
            countdown = 0,
            remainingSeconds = 0
        )
        emit()
    }

    private fun emit() {
        onStatus(status)
    }

    private fun currentTimeText(): String = LocalTime.now().format(timeFormatter)

    companion object {
        const val STATE_LISTENING = "listening"
        const val STATE_WAITING = "waiting"
        const val STATE_SIGNING = "signing"
        const val STATE_SUCCESS = "success"
        const val STATE_ERROR = "error"
        const val STATE_LOGIN_EXPIRED = "login_expired"
        const val STATE_STOPPED = "stopped"
        private const val POLL_MIN_SECONDS = 3
        private const val POLL_MAX_SECONDS = 5
        private const val LOGIN_CHECK_EVERY = 15
        private const val SIGN_RETRY_COOLDOWN_MILLIS = 10_000L
        private const val RATE_LIMIT_SILENCE_SECONDS = 15
        private const val RATE_LIMIT_SILENCE_MILLIS =
            RATE_LIMIT_SILENCE_SECONDS * 1_000L
        private const val RATE_LIMIT_DELAY_SECONDS = RATE_LIMIT_SILENCE_SECONDS
        private const val STALE_ACTIVITY_MINUTES = 30L
        private val TIME_PATTERNS = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy/MM/dd HH:mm"
        )
    }
}
