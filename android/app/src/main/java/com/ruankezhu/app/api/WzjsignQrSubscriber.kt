package com.ruankezhu.app.api

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import com.ruankezhu.app.utilities.ChaoxingPredictableException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class WzjsignQrSubscriber(
    private val onQrUrl: (String) -> Unit,
    private val onError: (Throwable) -> Unit,
    private val onEnded: () -> Unit = {}
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
    private val idCounter = AtomicInteger(1)
    private val okHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
    private var webSocket: WebSocket? = null
    private var heartbeatScope: CoroutineScope? = null
    private var heartbeatJob: Job? = null
    private var clientId: String? = null
    private var courseId: Long = 0
    private var signId: Long = 0
    private var timeoutMillis: Long = 10000
    private var isClosed = false
    private var isErrorReported = false
    private var isQrReceived = false
    private var isEndNotified = false
    private var sessionId = 0

    fun start(courseId: Long, signId: Long) {
        close()
        this.courseId = courseId
        this.signId = signId
        isClosed = false
        isErrorReported = false
        isQrReceived = false
        isEndNotified = false
        sessionId++
        val currentSession = sessionId
        heartbeatScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val request = Request.Builder().url(SERVER_URL).build()
        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
                if (currentSession != sessionId) return
                webSocket.send(
                    buildJsonObject {
                        put("channel", "/meta/handshake")
                        put("version", "1.0")
                        put("supportedConnectionTypes", kotlinx.serialization.json.buildJsonArray {
                            add(JsonPrimitive("websocket"))
                        })
                        put("id", idCounter.getAndIncrement().toString())
                    }.toString()
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (currentSession != sessionId) return
                handleMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) {
                if (currentSession != sessionId) return
                reportError(ChaoxingPredictableException("二维码订阅连接失败", t))
                notifyEnded()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (currentSession != sessionId) return
                heartbeatJob?.cancel()
                if (!isQrReceived) {
                    reportError(ChaoxingPredictableException("二维码订阅已断开"))
                }
                notifyEnded()
            }
        })
    }

    fun close() {
        isClosed = true
        sessionId++
        heartbeatJob?.cancel()
        heartbeatJob = null
        heartbeatScope?.cancel()
        heartbeatScope = null
        webSocket?.close(1000, null)
        webSocket = null
        clientId = null
    }

    private fun handleMessage(text: String) {
        val elements = runCatching {
            json.parseToJsonElement(text) as? JsonArray
        }.getOrNull() ?: return
        elements.forEach { element ->
            val obj = element as? JsonObject ?: return@forEach
            val data = obj["data"] as? JsonObject
            val qrUrl = data?.get("qrUrl").textOrNull()
            if (!qrUrl.isNullOrBlank()) {
                isQrReceived = true
                onQrUrl(qrUrl)
                return@forEach
            }
            val channel = obj["channel"].textOrNull()
            val isSuccessful = (obj["successful"] as? JsonPrimitive)?.content == "true"
            when {
                channel == "/meta/handshake" && isSuccessful -> {
                    clientId = obj["clientId"].textOrNull()
                    timeoutMillis =
                        ((obj["advice"] as? JsonObject)?.get("timeout") as? JsonPrimitive)
                            ?.contentOrNull?.toLongOrNull() ?: 10000
                    sendConnect()
                    sendSubscribe()
                    startHeartbeat()
                }

                channel == "/meta/handshake" -> handleTerminalError(
                    ChaoxingPredictableException("二维码订阅握手失败")
                )

                channel == "/meta/subscribe" && !isSuccessful -> handleTerminalError(
                    ChaoxingPredictableException("二维码频道订阅失败")
                )
            }
        }
    }

    private fun sendConnect() {
        val currentClientId = clientId ?: return
        webSocket?.send(
            buildJsonObject {
                put("channel", "/meta/connect")
                put("clientId", currentClientId)
                put("connectionType", "websocket")
                put("id", idCounter.getAndIncrement().toString())
            }.toString()
        )
    }

    private fun sendSubscribe() {
        val currentClientId = clientId ?: return
        webSocket?.send(
            buildJsonObject {
                put("channel", "/meta/subscribe")
                put("clientId", currentClientId)
                put("subscription", "/attendance/$courseId/$signId/qr")
                put("id", idCounter.getAndIncrement().toString())
            }.toString()
        )
    }

    private fun startHeartbeat() {
        if (heartbeatJob != null) return
        val scope = heartbeatScope ?: return
        heartbeatJob = scope.launch {
            while (isActive && !isClosed) {
                delay((timeoutMillis / 2).coerceIn(1000, 30000))
                if (isClosed) break
                sendConnect()
            }
        }
    }

    private fun reportError(throwable: Throwable) {
        if (isClosed || isErrorReported || isQrReceived) return
        isErrorReported = true
        onError(throwable)
    }

    private fun handleTerminalError(throwable: Throwable) {
        reportError(throwable)
        notifyEnded()
        heartbeatJob?.cancel()
        heartbeatJob = null
        webSocket?.close(1000, null)
        webSocket = null
    }

    private fun notifyEnded() {
        if (isClosed || isEndNotified) return
        isEndNotified = true
        onEnded()
    }

    private fun kotlinx.serialization.json.JsonElement?.textOrNull(): String? =
        (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private companion object {
        const val SERVER_URL = "wss://www.teachermate.com.cn/faye"
    }
}
