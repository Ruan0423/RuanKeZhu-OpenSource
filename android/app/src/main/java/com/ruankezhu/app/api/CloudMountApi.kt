package com.ruankezhu.app.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.ruankezhu.app.entity.CloudMountCookie
import com.ruankezhu.app.entity.CloudMountDfyConfig
import com.ruankezhu.app.entity.CloudMountDfyStartRequest
import com.ruankezhu.app.entity.CloudMountStartRequest
import com.ruankezhu.app.entity.CloudMountStatus
import com.ruankezhu.app.entity.CloudMountStopRequest
import com.ruankezhu.app.entity.CloudMountWzjConfig
import com.ruankezhu.app.utilities.requirePredictable
import java.net.URLEncoder

import com.ruankezhu.app.BuildConfig
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

object CloudMountApi {
    const val PLATFORM_WZJ = "wzj"
    const val PLATFORM_DFY = "dfy"
    const val STATE_LISTENING = "listening"
    const val STATE_WAITING = "waiting"
    const val STATE_SIGNING = "signing"
    const val STATE_SUCCESS = "success"
    const val STATE_LOGIN_EXPIRED = "login_expired"
    const val STATE_STOPPED = "stopped"
    const val STATE_ERROR = "error"

    private data class Connection(val url: String, val token: String)
    @Volatile private var connection = Connection(BuildConfig.WZJ_DFY_MOUNT_BASE_URL, "")
    val baseUrl get() = connection.url
    val isConfigured get() = connection.token.isNotEmpty()
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()

    fun configure(address: String, secret: String): Boolean {
        val url = address.trim().toHttpUrlOrNull() ?: return false
        val token = secret.trim()
        if (!url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            url.query != null || url.fragment != null || token.length < 32 ||
            token.any { it.code !in 33..126 }) return false
        connection = Connection(url.toString().trimEnd('/'), token)
        return true
    }

    fun disconnect() {
        connection = connection.copy(token = "")
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun startWzj(
        openid: String,
        latitude: Double,
        longitude: Double,
        delaySeconds: Int = 10
    ): CloudMountStatus = withContext(Dispatchers.IO) {
        requireConfigured()
        requirePredictable(openid.isNotBlank()) { "微助教账号未绑定" }
        val request = CloudMountStartRequest(
            platform = PLATFORM_WZJ,
            accountId = openid,
            config = CloudMountWzjConfig(
                openid = openid,
                latitude = latitude,
                longitude = longitude,
                delaySeconds = delaySeconds.coerceIn(0, 120)
            )
        )
        val body = json.encodeToString(CloudMountStartRequest.serializer(), request)
        post("/v1/mount/start", body)
    }

    suspend fun startDfy(
        uid: String,
        cookies: List<CloudMountCookie>,
        courseId: String,
        courseName: String,
        classId: String,
        delaySeconds: Int,
        accessToken: String = "",
        refreshToken: String = "",
        accessExpiresAt: Long = 0,
        refreshExpiresAt: Long = 0
    ): CloudMountStatus = withContext(Dispatchers.IO) {
        requireConfigured()
        requirePredictable(uid.isNotBlank()) { "对分易账号未登录" }
        requirePredictable(classId.isNotBlank()) { "请先选择课程" }
        requirePredictable(accessToken.isNotBlank() || cookies.isNotEmpty()) {
            "缺少登录凭证，请重新登录"
        }
        val request = CloudMountDfyStartRequest(
            platform = PLATFORM_DFY,
            accountId = uid,
            config = CloudMountDfyConfig(
                uid = uid,
                cookies = cookies,
                courseId = courseId,
                courseName = courseName,
                classId = classId,
                delaySeconds = delaySeconds.coerceIn(0, 120),
                accessToken = accessToken,
                refreshToken = refreshToken,
                accessExpiresAt = accessExpiresAt,
                refreshExpiresAt = refreshExpiresAt
            )
        )
        val body = json.encodeToString(CloudMountDfyStartRequest.serializer(), request)
        post("/v1/mount/start", body)
    }

    suspend fun stop(platform: String, accountId: String): CloudMountStatus =
        withContext(Dispatchers.IO) {
            requireConfigured()
            requirePredictable(accountId.isNotBlank()) { "账号信息不存在" }
            val request = CloudMountStopRequest(platform = platform, accountId = accountId)
            val body = json.encodeToString(CloudMountStopRequest.serializer(), request)
            post("/v1/mount/stop", body)
        }

    suspend fun getStatus(platform: String, accountId: String): CloudMountStatus =
        withContext(Dispatchers.IO) {
            requireConfigured()
            requirePredictable(accountId.isNotBlank()) { "账号信息不存在" }
            val path = "/v1/mount/status?platform=${encodeQuery(platform)}" +
                    "&accountId=${encodeQuery(accountId)}"
            requestStatus(path, null)
        }

    private fun post(path: String, body: String): CloudMountStatus = requestStatus(path, body)

    private fun requestStatus(path: String, body: String?): CloudMountStatus {
        val target = connection
        requirePredictable(target.token.isNotEmpty()) { "请先配置挂载服务器" }
        val request = Request.Builder().url(target.url + path)
            .header("Authorization", "Bearer " + target.token)
        if (body != null) request.post(body.toRequestBody("application/json".toMediaType()))
        return client.newCall(request.build()).execute().use { response ->
            val root = json.parseToJsonElement(response.body.string()).jsonObject
            requirePredictable(response.isSuccessful && root["ok"]?.jsonPrimitive?.booleanOrNull == true) {
                root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: "挂载请求失败"
            }
            json.decodeFromJsonElement(CloudMountStatus.serializer(), root.getValue("data"))
        }
    }

    private fun requireConfigured() {
        requirePredictable(isConfigured) { "云端挂载未配置" }
    }

    private fun encodeQuery(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8") }.getOrDefault(value)
}
