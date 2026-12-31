package com.ruankezhu.app.api

import com.ruankezhu.app.entity.DuifenyiAppLoginResult
import com.ruankezhu.app.entity.DuifenyiAppSession
import com.ruankezhu.app.entity.DuifenyiAppUnavailableException
import com.ruankezhu.app.entity.DuifenyiCourseDto
import com.ruankezhu.app.entity.DuifenyiLoginExpiredException
import com.ruankezhu.app.entity.DuifenyiProfile
import com.ruankezhu.app.entity.DuifenyiRateLimitedException
import com.ruankezhu.app.entity.DuifenyiSignResult
import com.ruankezhu.app.entity.DuifenyiSignStatus
import com.ruankezhu.app.utilities.ChaoxingPredictableException
import com.ruankezhu.app.utilities.requirePredictable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

class DuifenyiAppApi(
    private var session: DuifenyiAppSession,
    private val onSessionUpdated: suspend (DuifenyiAppSession) -> Unit
) {
    private val refreshMutex = Mutex()

    fun currentSession(): DuifenyiAppSession = session

    suspend fun validateSession(): DuifenyiProfile {
        request("GET", courseListPath())
        return DuifenyiProfile(
            uid = session.userId,
            name = session.userName,
            studentNumber = "",
            collegeName = "",
            loginName = session.loginName
        )
    }

    suspend fun fetchCourses(): List<DuifenyiCourseDto> {
        val root = request("GET", courseListPath())
        requireSuccess(root, "未返回课程列表")
        val courses = (root["data"] as? JsonObject)
            ?.get("courses") as? JsonArray
            ?: throw ChaoxingPredictableException("对分易课程数据格式异常")
        return courses.flatMap { element ->
            val raw = element as? JsonObject ?: return@flatMap emptyList()
            val courseId = raw.string("courseID")
            val courseName = raw.string("courseName").trim()
            if (courseId.isBlank() || courseId == "0") return@flatMap emptyList()
            val classes = runCatching { fetchClasses(courseId) }.getOrDefault(emptyList())
            if (classes.isEmpty()) {
                listOf(
                    DuifenyiCourseDto(
                        courseId = courseId,
                        courseName = courseName,
                        classId = "0"
                    )
                )
            } else {
                classes.map { (classId, className) ->
                    DuifenyiCourseDto(
                        courseId = courseId,
                        courseName = courseName,
                        classId = classId,
                        className = className
                    )
                }
            }
        }
    }

    suspend fun fetchActiveCheckIn(courseId: String): DuifenyiSignStatus? {
        val root = request(
            "GET",
            "/CK/GetModelByInProgress/${encodePath(courseId)}"
        )
        return parseActivityRoot(root)
    }

    suspend fun fetchCheckIn(activityId: String): DuifenyiSignStatus? {
        val root = request("GET", "/CK/GetCheckIn/${encodePath(activityId)}")
        return parseActivityRoot(root)
    }

    suspend fun fetchRoomCoordinates(roomId: String): Pair<Double, Double>? {
        if (roomId.isBlank() || roomId == "0") return null
        val root = request("GET", "/CK/room/GetCheckInRoomById/${encodePath(roomId)}")
        requireSuccess(root, "读取教室坐标失败")
        val data = root["data"] as? JsonObject ?: return null
        val longitude = data.double("longitude") ?: return null
        val latitude = data.double("latitude") ?: return null
        return longitude to latitude
    }

    suspend fun signWithCode(code: String): DuifenyiSignResult =
        sign("/CK/StudentCheckIn", buildJsonObject { put("checkInCode", code) })

    suspend fun signWithQr(token: String): DuifenyiSignResult =
        sign("/CK/QrCodeCheckIn", buildJsonObject { put("checkInCode", token) })

    suspend fun signWithLocation(
        longitude: Double,
        latitude: Double
    ): DuifenyiSignResult = sign(
        "/CK/CheckInSignInLocation",
        buildJsonObject {
            put("latitude", latitude)
            put("longitude", longitude)
        }
    )

    private suspend fun sign(path: String, body: JsonObject): DuifenyiSignResult {
        val root = request("POST", path, body)
        return parseSignResult(root)
    }

    private fun courseListPath(): String = when (session.userTypeId) {
        "1" -> "/Course/GetTeacherCourseList"
        "3" -> "/Course/GetAssistantCourseList"
        else -> "/Course/GetStudentCourseList"
    }

    private suspend fun fetchClasses(courseId: String): List<Pair<String, String>> {
        val root = request(
            "GET",
            "/Class/GetClassListByCourseID/${encodePath(courseId)}/${encodePath(session.userTypeId)}"
        )
        if (!root.boolean("success")) return emptyList()
        val data = root["data"] as? JsonArray ?: return emptyList()
        return data.mapNotNull { element ->
            val raw = element as? JsonObject ?: return@mapNotNull null
            val classId = raw.string("classId")
            if (classId.isBlank() || classId == "0") return@mapNotNull null
            classId to raw.string("className")
        }
    }

    private suspend fun request(
        method: String,
        path: String,
        body: JsonObject? = null,
        allowRefresh: Boolean = true
    ): JsonObject = withContext(Dispatchers.IO) {
        ensureFresh()
        val request = buildRequest(method, path, body, session.accessToken)
        val (code, text) = execute(request)
        if (code == 401 && allowRefresh) {
            refreshSession()
            return@withContext request(method, path, body, allowRefresh = false)
        }
        if (code == 401) throw DuifenyiLoginExpiredException()
        classifyHttp(code)
        parseObject(text)
    }

    private suspend fun ensureFresh() {
        val now = System.currentTimeMillis()
        if (session.refreshExpiresAt > now &&
            now < session.accessExpiresAt - REFRESH_AHEAD_MILLIS
        ) {
            return
        }
        refreshSession()
    }

    private suspend fun refreshSession() {
        refreshMutex.withLock {
            val now = System.currentTimeMillis()
            if (session.refreshExpiresAt > now &&
                now < session.accessExpiresAt - REFRESH_AHEAD_MILLIS
            ) {
                return
            }
            if (session.refreshToken.isBlank() || session.refreshExpiresAt <= now) {
                throw DuifenyiLoginExpiredException()
            }
            val url = "$HOST/Auth/RefreshAccessToken" +
                    "?OldToken=${encodeQuery(session.accessToken)}" +
                    "&RefreshToken=${encodeQuery(session.refreshToken)}"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${session.accessToken}")
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            val (code, text) = execute(request)
            if (code == 400 || code == 401 || code == 403) {
                throw DuifenyiLoginExpiredException()
            }
            if (code !in 200..299) {
                throw ChaoxingPredictableException("对分易登录续期失败（HTTP $code）")
            }
            val root = parseObject(text)
            if (!root.boolean("success")) throw DuifenyiLoginExpiredException()
            val data = root["data"] as? JsonObject ?: throw DuifenyiLoginExpiredException()
            val accessToken = data.string("token", "accessToken")
            val refreshToken = data.string("refreshToken")
            if (accessToken.isBlank()) throw DuifenyiLoginExpiredException()
            val userInfo = data["userInfo"] as? JsonObject
            val refreshExpiresAt = if (refreshToken.isNotBlank()) {
                now + REFRESH_TOKEN_LIFETIME_MILLIS
            } else {
                session.refreshExpiresAt
            }
            val updated = session.copy(
                accessToken = accessToken,
                refreshToken = refreshToken.ifBlank { session.refreshToken },
                accessExpiresAt = now + ACCESS_TOKEN_LIFETIME_MILLIS,
                refreshExpiresAt = refreshExpiresAt,
                userId = userInfo?.string("userId").orEmpty().ifBlank { session.userId },
                loginName = userInfo?.string("userLogin").orEmpty().ifBlank { session.loginName },
                userName = userInfo?.string("userName").orEmpty().ifBlank { session.userName },
                userTypeId = userInfo?.string("userTypeID").orEmpty().ifBlank { session.userTypeId }
            )
            session = updated
            onSessionUpdated(updated)
        }
    }

    private fun parseActivityRoot(root: JsonObject): DuifenyiSignStatus? {
        val data = root["data"] as? JsonObject
        if (data == null || data.isEmpty()) {
            val message = root.string("message")
            if (RATE_LIMIT_MARKERS.any { message.contains(it) }) {
                throw DuifenyiRateLimitedException(message.ifBlank { "签到过于频繁" })
            }
            if (!root.boolean("success") && !isEmptyMessage(message)) {
                throw ChaoxingPredictableException(
                    message.ifBlank { "读取当前签到失败" }
                )
            }
            return null
        }
        val body = data["checkIn"] as? JsonObject ?: data
        val activityId = body.string("id")
        if (activityId.isBlank() || activityId == "0") return null
        val qrToken = data.string("qrCode").ifBlank { body.string("qrCode") }
        val validDate = body.string("validDate")
        return DuifenyiSignStatus(
            isActive = true,
            classId = body.string("tClassID"),
            checkType = body.string("checkInType"),
            remainingSeconds = remainingSeconds(validDate),
            checkId = activityId,
            checkCode = body.string("checkInCode"),
            qrState = qrToken,
            activityId = activityId,
            roomId = body.string("roomID"),
            qrToken = qrToken,
            validAt = validDate,
            createAt = body.string("createrDate", "createDate"),
            isAttended = isAttended(body)
        )
    }

    private fun parseSignResult(root: JsonObject): DuifenyiSignResult {
        val message = root.string("message", "msgbox")
        if (RATE_LIMIT_MARKERS.any { message.contains(it) }) {
            throw DuifenyiRateLimitedException(message.ifBlank { "签到过于频繁" })
        }
        val isFailure = message.contains("未成功") || message.contains("失败")
        val isSuccessText = SUCCESS_MARKERS.any { message.contains(it) }
        val isSuccess = when {
            isFailure -> false
            isSuccessText -> true
            root.boolean("success") -> true
            else -> false
        }
        return DuifenyiSignResult(
            isSuccess = isSuccess,
            message = message.ifBlank { if (isSuccess) "签到成功" else "对分易签到失败" }
        )
    }

    private fun isAttended(body: JsonObject): Boolean =
        body.string("checkInStatus") == "1" ||
                body.string("statusID") == "1" ||
                body.string("statusName") == "出勤"

    private fun buildRequest(
        method: String,
        path: String,
        body: JsonObject?,
        accessToken: String
    ): Request {
        val builder = Request.Builder()
            .url(HOST + path)
            .header("Authorization", "Bearer $accessToken")
            .header("User-Agent", USER_AGENT)
        return when (method) {
            "POST" -> builder
                .header("Content-Type", "application/json")
                .post((body ?: buildJsonObject { }).toString().toRequestBody(JSON_MEDIA))
                .build()

            else -> builder.get().build()
        }
    }

    private fun execute(request: Request): Pair<Int, String> = runCatching {
        client.newCall(request).execute().use { response ->
            response.code to response.body.string()
        }
    }.getOrElse { throwable ->
        throw DuifenyiAppUnavailableException(
            "对分易 App 接口连接失败：${throwable.localizedMessage ?: throwable::class.java.simpleName}",
            throwable
        )
    }

    private fun classifyHttp(code: Int) {
        if (code == 403 || code == 404 || code == 405) {
            throw DuifenyiAppUnavailableException("对分易 App 接口不可用（HTTP $code）")
        }
        if (code !in 200..299) {
            throw ChaoxingPredictableException("对分易请求失败（HTTP $code）")
        }
    }

    private fun parseObject(text: String): JsonObject =
        runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: throw DuifenyiAppUnavailableException("对分易返回了非 JSON 数据")

    private fun requireSuccess(root: JsonObject, fallback: String) {
        if (root.boolean("success")) return
        throw ChaoxingPredictableException(root.string("message").ifBlank { fallback })
    }

    private fun remainingSeconds(value: String): Int {
        val instant = parseTime(value) ?: return 0
        return Duration.between(Instant.now(), instant).seconds.coerceAtLeast(0).toInt()
    }

    private fun parseTime(value: String): Instant? {
        val text = value.trim()
        if (text.isEmpty()) return null
        Regex("""/Date\((-?\d+)""").find(text)?.let { match ->
            return runCatching { Instant.ofEpochMilli(match.groupValues[1].toLong()) }.getOrNull()
        }
        val normalized = text.replace("Z", "+00:00")
        runCatching { return OffsetDateTime.parse(normalized).toInstant() }
        runCatching {
            return LocalDateTime.parse(normalized)
                .atZone(ZoneId.systemDefault())
                .toInstant()
        }
        TIME_FORMATS.forEach { format ->
            runCatching {
                return LocalDateTime.parse(text, format)
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
            }
        }
        return null
    }

    companion object {
        const val ACCESS_TOKEN_LIFETIME_SECONDS = 30L * 60L
        const val REFRESH_TOKEN_LIFETIME_SECONDS = 7L * 24L * 60L * 60L
        private const val HOST = "https://dfapp.duifene.com"
        private const val USER_AGENT = "okhttp/4.12.0"
        private const val REFRESH_AHEAD_SECONDS = 5L * 60L
        private const val ACCESS_TOKEN_LIFETIME_MILLIS =
            ACCESS_TOKEN_LIFETIME_SECONDS * 1000L
        private const val REFRESH_TOKEN_LIFETIME_MILLIS =
            REFRESH_TOKEN_LIFETIME_SECONDS * 1000L
        private const val REFRESH_AHEAD_MILLIS = REFRESH_AHEAD_SECONDS * 1000L
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private val SUCCESS_MARKERS =
            listOf("签到成功", "已签到", "已经签到", "请勿重复签到")
        private val RATE_LIMIT_MARKERS = listOf("过于频繁", "请求频繁", "频繁")
        private val TIME_FORMATS = listOf(
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm", Locale.US),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
        )
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
        private val client by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }

        suspend fun login(
            username: String,
            password: String
        ): DuifenyiAppLoginResult = withContext(Dispatchers.IO) {
            requirePredictable(username.isNotBlank()) { "请输入对分易账号" }
            requirePredictable(password.isNotEmpty()) { "请输入对分易密码" }
            val body = buildJsonObject {
                put("username", username.trim())
                put("password", password)
            }
            val request = Request.Builder()
                .url("$HOST/Auth/login")
                .header("Content-Type", "application/json")
                .header("User-Agent", USER_AGENT)
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .build()
            val (code, text) = runCatching {
                client.newCall(request).execute().use { response ->
                    response.code to response.body.string()
                }
            }.getOrElse { throwable ->
                throw DuifenyiAppUnavailableException(
                    "对分易 App 登录连接失败：${throwable.localizedMessage ?: throwable::class.java.simpleName}",
                    throwable
                )
            }
            if (code == 403 || code == 404 || code == 405) {
                throw DuifenyiAppUnavailableException("对分易 App 登录接口不可用（HTTP $code）")
            }
            if (code == 401) {
                throw ChaoxingPredictableException("对分易账号或密码错误")
            }
            if (code !in 200..299) {
                throw ChaoxingPredictableException("对分易登录失败（HTTP $code）")
            }
            val root = runCatching { json.parseToJsonElement(text) as? JsonObject }
                .getOrNull()
                ?: throw DuifenyiAppUnavailableException("对分易登录返回了非 JSON 数据")
            if (!root.boolean("success")) {
                throw ChaoxingPredictableException(
                    root.string("message").ifBlank { "对分易登录失败" }
                )
            }
            val data = root["data"] as? JsonObject
                ?: throw ChaoxingPredictableException("对分易登录响应缺少数据")
            val accessToken = data.string("token", "accessToken")
            val refreshToken = data.string("refreshToken")
            if (accessToken.isBlank() || refreshToken.isBlank()) {
                throw ChaoxingPredictableException("对分易登录响应缺少令牌")
            }
            val userInfo = data["userInfo"] as? JsonObject
            val userId = userInfo?.string("userId").orEmpty()
            val loginName = userInfo?.string("userLogin").orEmpty().ifBlank { username.trim() }
            val userName = userInfo?.string("userName").orEmpty()
            val userTypeId = userInfo?.string("userTypeID").orEmpty().ifBlank { "2" }
            val now = System.currentTimeMillis()
            val session = DuifenyiAppSession(
                accessToken = accessToken,
                refreshToken = refreshToken,
                accessExpiresAt = now + ACCESS_TOKEN_LIFETIME_MILLIS,
                refreshExpiresAt = now + REFRESH_TOKEN_LIFETIME_MILLIS,
                userId = userId,
                loginName = loginName,
                userName = userName,
                userTypeId = userTypeId
            )
            DuifenyiAppLoginResult(
                session = session,
                profile = DuifenyiProfile(
                    uid = userId,
                    name = userName,
                    studentNumber = "",
                    collegeName = "",
                    loginName = loginName
                )
            )
        }

        private fun encodeQuery(value: String): String =
            URLEncoder.encode(value, Charsets.UTF_8.name())

        private fun encodePath(value: String): String = encodeQuery(value)

        private fun isEmptyMessage(message: String): Boolean =
            listOf("没有", "暂无", "不存在", "未找到", "无进行中", "未开始")
                .any { message.contains(it) }
    }
}

private fun JsonObject?.string(vararg names: String): String =
    this?.let { obj ->
        names.firstNotNullOfOrNull { name ->
            (obj[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        }
    } ?: ""

private fun JsonObject.boolean(name: String): Boolean =
    (this[name] as? JsonPrimitive)?.booleanOrNull == true

private fun JsonObject.double(name: String): Double? =
    (this[name] as? JsonPrimitive)?.doubleOrNull
        ?: (this[name] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
