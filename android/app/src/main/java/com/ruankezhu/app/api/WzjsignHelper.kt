package com.ruankezhu.app.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import com.ruankezhu.app.entity.WzjsignActiveSign
import com.ruankezhu.app.entity.WzjsignLinkExpiredException
import com.ruankezhu.app.entity.WzjsignSignResult
import com.ruankezhu.app.entity.WzjsignStudentInfo
import com.ruankezhu.app.utilities.ChaoxingPredictableException
import com.ruankezhu.app.utilities.requirePredictable
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object WzjsignHelper {
    private const val BASE_URL = "https://v18.teachermate.cn"
    private const val REFERRER_PREFIX = "https://v18.teachermate.cn/wechat-pro/student/edit?openid="
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 5.0; SM-N9100 Build/LRX21V) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/37.0.0.0 Mobile Safari/537.36 > MicroMessenger/6.0.2.56_r958800.520 NetType/WIFI"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val loginPattern = Regex("登录已失效|未登录|请重新登录|请先登录")

    private val okHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun parseOpenid(link: String): String {
        val trimmed = link.trim().trim('"', '\'', ' ')
        requirePredictable(trimmed.isNotEmpty()) { "请输入微助教主页链接" }
        val index = trimmed.indexOf("openid", ignoreCase = true)
        if (index < 0) return trimmed
        var rest = trimmed.substring(index + "openid".length)
        rest = rest.trimStart('=', ':', ' ', '\t')
        val end = rest.indexOfFirst { it in "&# \t\r\n\"" }
        if (end >= 0) rest = rest.substring(0, end)
        val openid = rest.trim()
        requirePredictable(openid.isNotEmpty()) { "主页链接中未找到 openid" }
        return openid
    }

    suspend fun getStudentInfo(openid: String): WzjsignStudentInfo =
        withContext(Dispatchers.IO) {
            requirePredictable(openid.isNotBlank()) { "请先粘贴微助教主页链接" }
            val studentBody = execute(buildRequest("/wechat-api/v2/students", openid).get().build())
            val roleBody =
                execute(buildRequest("/wechat-api/v2/students/role", openid).get().build())
            val name = parseStudentName(studentBody)
            val role = runCatching {
                json.parseToJsonElement(roleBody).jsonArrayOrNull()?.firstOrNull()?.jsonObjectOrNull()
            }.getOrNull()
            if (name.isBlank() && role == null) {
                throw ChaoxingPredictableException("微助教账号信息解析失败，请检查主页链接")
            }
            WzjsignStudentInfo(
                openid = openid,
                name = name.ifBlank { role.stringOf("item_name", "name") },
                studentNumber = role.stringOf(
                    "student_number",
                    "studentNumber",
                    "item_student_number"
                ),
                className = role.stringOf("class_name", "className", "item_class_name"),
                collegeName = role.stringOf(
                    "college_name",
                    "collegeName",
                    "item_college_name"
                ),
                departmentName = role.stringOf(
                    "department_name",
                    "departmentName",
                    "item_department_name"
                )
            )
        }

    suspend fun getActiveSigns(openid: String): List<WzjsignActiveSign> =
        withContext(Dispatchers.IO) {
            requirePredictable(openid.isNotBlank()) { "请先粘贴微助教主页链接" }
            val body =
                execute(buildRequest("/wechat-api/v1/class-attendance/student/active_signs", openid).get().build())
            val root = runCatching { json.parseToJsonElement(body) }.getOrElse { throwable ->
                if (throwable is kotlinx.coroutines.CancellationException) throw throwable
                throw ChaoxingPredictableException("微助教签到列表解析失败")
            }
            extractSignArray(root).mapNotNull { element ->
                val obj = element.jsonObjectOrNull() ?: return@mapNotNull null
                val courseObj = obj["course"].jsonObjectOrNull()
                val signId = (obj["signId"] ?: obj["sign_id"] ?: obj["id"]).longValue()
                    ?: return@mapNotNull null
                val courseId = (obj["courseId"] ?: obj["course_id"])
                    .longValue()
                    ?: courseObj?.let { (it["id"] ?: it["courseId"] ?: it["course_id"]).longValue() }
                    ?: return@mapNotNull null
                if (signId <= 0 || courseId <= 0) return@mapNotNull null
                val isQrType = obj["type"].textValue()?.equals("qr", ignoreCase = true) == true
                val qrValue =
                    (obj["isQR"] ?: obj["isQr"] ?: obj["is_qr"] ?: obj["qr"]).intValue() ?: 0
                WzjsignActiveSign(
                    courseId = courseId,
                    signId = signId,
                    isGpsValue = (obj["isGPS"] ?: obj["isGps"] ?: obj["is_gps"]).intValue() ?: 0,
                    isQrValue = if (isQrType || qrValue != 0) 1 else 0,
                    name = obj.stringOf("name", "courseName", "course_name"),
                    courseName = courseObj.stringOf("name", "courseName", "course_name")
                )
            }
        }

    suspend fun signIn(
        openid: String,
        courseId: Long,
        signId: Long,
        latitude: Double,
        longitude: Double
    ): WzjsignSignResult = withContext(Dispatchers.IO) {
        requirePredictable(openid.isNotBlank()) { "请先粘贴微助教主页链接" }
        val payload = buildJsonObject {
            put("courseId", courseId)
            put("signId", signId)
            put("lat", latitude)
            put("lon", longitude)
        }
        val request = buildRequest("/wechat-api/v1/class-attendance/student-sign-in", openid)
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(jsonMediaType))
            .build()
        val body = execute(request)
        val root = runCatching { json.parseToJsonElement(body).jsonObjectOrNull() }.getOrNull()
        val data = root?.get("data").jsonObjectOrNull()
        val signRank = root.intValue("signRank") ?: data.intValue("signRank") ?: 0
        val message = root.stringOf("msgClient", "msg", "message")
        when {
            signRank > 0 -> WzjsignSignResult(true, signRank, "签到成功，排名第 $signRank")
            message.contains("已签到") || message.contains("签到成功") ->
                WzjsignSignResult(true, 0, message)
            message.isNotBlank() -> WzjsignSignResult(false, 0, message)
            root.booleanValue("success") == true -> WzjsignSignResult(true, 0, "签到成功")
            root.intValue("code") == 0 -> WzjsignSignResult(true, 0, "签到成功")
            else -> WzjsignSignResult(false, 0, "微助教签到失败")
        }
    }

    private fun buildRequest(path: String, openid: String): Request.Builder =
        Request.Builder()
            .url("$BASE_URL$path")
            .header("Openid", openid)
            .header(
                "referrer",
                REFERRER_PREFIX + URLEncoder.encode(openid, Charsets.UTF_8.name())
            )
            .header("User-Agent", USER_AGENT)
            .header("Accept", "*/*")

    private fun execute(request: Request): String =
        okHttpClient.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (response.code == 401 || response.code == 403) {
                throw WzjsignLinkExpiredException()
            }
            if (!response.isSuccessful) {
                throw ChaoxingPredictableException("微助教请求失败（HTTP ${response.code}）")
            }
            if (loginPattern.containsMatchIn(body.take(20000))) {
                throw WzjsignLinkExpiredException()
            }
            body
        }

    private fun parseStudentName(body: String): String {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return ""
        val rows = root.jsonArrayOrNull() ?: return ""
        val firstRow = rows.firstOrNull().jsonArrayOrNull() ?: return ""
        val matched = firstRow.firstOrNull { element ->
            element.jsonObjectOrNull().stringOf("item_name") == "姓名"
        }
        return matched.jsonObjectOrNull().stringOf("item_value").ifBlank {
            firstRow.getOrNull(2).jsonObjectOrNull().stringOf("item_value")
        }
    }

    private fun extractSignArray(root: JsonElement): JsonArray {
        if (root is JsonArray) return root
        if (root !is JsonObject) return JsonArray(emptyList())
        listOf("data", "activeSigns", "active_signs", "result", "list").forEach { key ->
            when (val value = root[key]) {
                is JsonArray -> return value
                is JsonObject -> listOf(
                    "list",
                    "signs",
                    "records",
                    "items",
                    "activeSigns",
                    "active_signs"
                ).forEach { innerKey ->
                    (value[innerKey] as? JsonArray)?.let { return it }
                }

                else -> Unit
            }
        }
        return JsonArray(emptyList())
    }

    private fun JsonElement?.jsonArrayOrNull(): JsonArray? = this as? JsonArray

    private fun JsonElement?.jsonObjectOrNull(): JsonObject? = this as? JsonObject

    private fun JsonObject?.stringOf(vararg names: String): String =
        this?.let { obj ->
            names.firstNotNullOfOrNull { name -> obj[name].textValue() }
        } ?: ""

    private fun JsonObject?.intValue(name: String): Int? = this?.get(name).longValue()?.toInt()

    private fun JsonObject?.booleanValue(name: String): Boolean? =
        when (val value = this?.get(name)) {
            is JsonPrimitive -> when {
                value.isString -> value.content.toBooleanStrictOrNull()
                else -> value.content.toBooleanStrictOrNull()
            }

            else -> null
        }

    private fun JsonElement?.longValue(): Long? {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.contentOrNull?.toLongOrNull()
    }

    private fun JsonElement?.intValue(): Int? {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return when (primitive.content.lowercase()) {
            "true" -> 1
            "false" -> 0
            else -> primitive.content.toIntOrNull()
        }
    }

    private fun JsonElement?.textValue(): String? {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        val value = primitive.contentOrNull?.trim() ?: return null
        return value.takeIf { it.isNotEmpty() && it != "null" }
    }
}
