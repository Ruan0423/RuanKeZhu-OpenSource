package com.ruankezhu.app.api

import android.content.Context
import android.net.Uri
import android.text.Html
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import com.ruankezhu.app.datastore.DuifenyiAccount
import com.ruankezhu.app.datastore.DuifenyiCourse as DuifenyiCourseProto
import com.ruankezhu.app.entity.CloudMountStatus
import com.ruankezhu.app.entity.DuifenyiAppLoginResult
import com.ruankezhu.app.entity.DuifenyiAppSession
import com.ruankezhu.app.entity.DuifenyiAppUnavailableException
import com.ruankezhu.app.entity.DuifenyiCourseDto
import com.ruankezhu.app.entity.DuifenyiLoginExpiredException
import com.ruankezhu.app.entity.DuifenyiProfile
import com.ruankezhu.app.entity.DuifenyiSignResult
import com.ruankezhu.app.entity.DuifenyiSignStatus
import com.ruankezhu.app.utilities.ChaoxingPredictableException
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.utilities.requirePredictable
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

object DuifenyiHelper {
    private const val HOST = "https://www.duifene.com"
    private const val USER_AGENT =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148 MicroMessenger/8.0.40(0x1800282a) NetType/WIFI Language/zh_CN"
    private const val SIGN_REFERER =
        "https://www.duifene.com/_CheckIn/MB/CheckInStudent.aspx?moduleid=16&pasd="
    private val VOID_TAGS = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input",
        "link", "meta", "param", "source", "track", "wbr"
    )

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val loginPattern = Regex(
        "登录已失效|请重新登录|请先登录|LoginInfo\\.ashx|P\\.aspx\\?authtype|login\\.aspx",
        RegexOption.IGNORE_CASE
    )

    private const val AUTH_MODE_APP = "app"
    private const val AUTH_MODE_WEB = "web"

    private val clientMutex = Mutex()
    private val appMutex = Mutex()

    @Volatile
    private var client: OkHttpClient? = null

    @Volatile
    private var cookieJar: DuifenyiCookieJar? = null

    fun reset() {
        client = null
        cookieJar = null
    }

    suspend fun loginWithPassword(
        context: Context,
        username: String,
        password: String
    ): DuifenyiAccount = withContext(Dispatchers.IO) {
        val loginName = username.trim()
        requirePredictable(loginName.isNotEmpty()) { "请输入对分易账号" }
        requirePredictable(password.isNotEmpty()) { "请输入对分易密码" }
        val appResult = runCatching { DuifenyiAppApi.login(loginName, password) }
        appResult.exceptionOrNull()?.let { throwable ->
            if (throwable is CancellationException) throw throwable
        }
        if (appResult.isSuccess) {
            val app = appResult.getOrThrow()
            val webSession = runCatching { createWebSession(loginName, password) }
                .onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                }
                .getOrNull()
            return@withContext saveLoginAccount(
                context,
                app,
                webSession,
                AUTH_MODE_APP
            )
        }
        val appError = appResult.exceptionOrNull()
        val webResult = runCatching { createWebSession(loginName, password) }
        val webError = webResult.exceptionOrNull()
        if (webError is CancellationException) throw webError
        if (webResult.isSuccess) {
            return@withContext saveLoginAccount(
                context,
                null,
                webResult.getOrThrow(),
                AUTH_MODE_WEB
            )
        }
        val appMessage = appError?.message?.ifBlank { null } ?: "未知错误"
        val webMessage = webError?.message?.ifBlank { null } ?: "未知错误"
        throw ChaoxingPredictableException(
            "对分易登录失败：$appMessage；网页登录失败：$webMessage"
        )
    }

    suspend fun getProfile(context: Context): DuifenyiProfile = withContext(Dispatchers.IO) {
        val account = context.chaoxingDataStore.data.first().duifenyiAccount
        withAppOrFallback(
            context,
            { api ->
                val profile = api.validateSession()
                profile.copy(
                    uid = profile.uid.ifBlank { account.uid },
                    name = profile.name.ifBlank { account.name },
                    studentNumber = account.studentNumber,
                    collegeName = account.collegeName,
                    loginName = profile.loginName.ifBlank { account.loginName }
                )
            },
            { fetchProfile(ensureClient(context)) }
        )
    }

    suspend fun getCourses(context: Context): List<DuifenyiCourseDto> =
        withContext(Dispatchers.IO) {
            withAppOrFallback(
                context,
                { api -> api.fetchCourses() },
                { fetchCourses(ensureClient(context)) }
            )
        }

    suspend fun checkSignStatus(
        context: Context,
        courseId: String,
        classId: String
    ): DuifenyiSignStatus = withContext(Dispatchers.IO) {
        requirePredictable(courseId.isNotBlank()) { "请先选择课程" }
        requirePredictable(classId.isNotBlank()) { "请先选择课程" }
        withAppOrFallback(
            context,
            { api -> api.fetchActiveCheckIn(courseId) ?: DuifenyiSignStatus(false) },
            { checkSignStatusWeb(context, classId) }
        )
    }

    suspend fun signWithCode(context: Context, code: String): DuifenyiSignResult =
        withContext(Dispatchers.IO) {
            val trimmed = code.trim()
            requirePredictable(trimmed.isNotEmpty()) { "请输入签到码" }
            withAppOrFallback(
                context,
                { api -> api.signWithCode(trimmed) },
                { signWithCodeWeb(context, trimmed) }
            )
        }

    suspend fun signWithQr(context: Context, content: String): DuifenyiSignResult =
        withContext(Dispatchers.IO) {
            val state = extractQrState(content)
            requirePredictable(state.isNotBlank()) { "请输入二维码内容" }
            withAppOrFallback(
                context,
                { api -> api.signWithQr(state.ifBlank { content.trim() }) },
                { signWithQrWeb(context, state) }
            )
        }

    suspend fun signWithLocation(
        context: Context,
        longitude: Double,
        latitude: Double
    ): DuifenyiSignResult = withContext(Dispatchers.IO) {
        val (offsetLongitude, offsetLatitude) = offsetLocation(longitude, latitude)
        withAppOrFallback(
            context,
            { api -> api.signWithLocation(offsetLongitude, offsetLatitude) },
            { signWithLocationWeb(context, longitude, latitude) }
        )
    }

    private suspend fun checkSignStatusWeb(
        context: Context,
        classId: String
    ): DuifenyiSignStatus {
        val url = "$HOST/_CheckIn/MB/TeachCheckIn.aspx?classid=" +
                "$classId&temps=0&checktype=1&isrefresh=0&timeinterval=0&roomid=0&match="
        val body = executePage(
            ensureClient(context),
            Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", url)
                .get()
                .build()
        )
        return parseSignStatus(body)
    }

    private suspend fun signWithCodeWeb(
        context: Context,
        code: String
    ): DuifenyiSignResult {
        val httpClient = ensureClient(context)
        val account = context.chaoxingDataStore.data.first().duifenyiAccount
        val uid = account.uid.takeIf { it.isNotBlank() } ?: fetchUserId(httpClient)
        val body = executePage(
            httpClient,
            Request.Builder()
                .url("$HOST/_CheckIn/CheckIn.ashx")
                .header("User-Agent", USER_AGENT)
                .header("Referer", SIGN_REFERER)
                .post(
                    FormBody.Builder()
                        .add("action", "studentcheckin")
                        .add("studentid", uid)
                        .add("checkincode", code)
                        .build()
                )
                .build()
        )
        updateCookies(context)
        return parseSignJson(body)
    }

    private suspend fun signWithQrWeb(
        context: Context,
        state: String
    ): DuifenyiSignResult {
        val encodedState = URLEncoder.encode(state, Charsets.UTF_8.name())
        val body = executePage(
            ensureClient(context),
            Request.Builder()
                .url("$HOST/_CheckIn/MB/QrCodeCheckOK.aspx?state=$encodedState")
                .header("User-Agent", USER_AGENT)
                .header("Referer", SIGN_REFERER)
                .get()
                .build()
        )
        updateCookies(context)
        val message = htmlTextById(body, "DivOK")
        if (message.isBlank()) {
            throw ChaoxingPredictableException("当前登录方式无法完成二维码签到，请重新登录后重试")
        }
        return DuifenyiSignResult(
            isSuccess = message.contains("签到成功") || message.contains("已签到"),
            message = message
        )
    }

    private suspend fun signWithLocationWeb(
        context: Context,
        longitude: Double,
        latitude: Double
    ): DuifenyiSignResult {
        val httpClient = ensureClient(context)
        val account = context.chaoxingDataStore.data.first().duifenyiAccount
        val uid = account.uid.takeIf { it.isNotBlank() } ?: fetchUserId(httpClient)
        val randomizedLongitude = longitude + Random.nextDouble(-0.000089, 0.000089)
        val randomizedLatitude = latitude + Random.nextDouble(-0.000089, 0.000089)
        val body = executePage(
            httpClient,
            Request.Builder()
                .url("$HOST/_CheckIn/CheckInRoomHandler.ashx")
                .header("User-Agent", USER_AGENT)
                .header("Referer", SIGN_REFERER)
                .post(
                    FormBody.Builder()
                        .add("action", "signin")
                        .add("sid", uid)
                        .add("longitude", String.format(Locale.US, "%.8f", randomizedLongitude))
                        .add("latitude", String.format(Locale.US, "%.8f", randomizedLatitude))
                        .build()
                )
                .build()
        )
        updateCookies(context)
        return parseSignJson(body)
    }

    suspend fun saveSelection(
        context: Context,
        courseId: String,
        classId: String,
        delaySeconds: Int
    ) {
        context.chaoxingDataStore.updateData { dataStore ->
            dataStore.toBuilder().setDuifenyiAccount(
                dataStore.duifenyiAccount.toBuilder()
                    .setSelectedCourseId(courseId)
                    .setSelectedClassId(classId)
                    .setDelaySeconds(delaySeconds.coerceIn(0, 120))
                    .build()
            ).build()
        }
    }

    suspend fun clearAccount(context: Context) {
        reset()
        context.chaoxingDataStore.updateData { dataStore ->
            dataStore.toBuilder().clearDuifenyiAccount().build()
        }
    }

    private data class WebLoginSession(
        val client: OkHttpClient,
        val cookieJar: DuifenyiCookieJar,
        val profile: DuifenyiProfile,
        val courses: List<DuifenyiCourseDto>
    )

    private suspend fun createWebSession(
        username: String,
        password: String
    ): WebLoginSession {
        val (newClient, newJar) = buildClient(emptyList())
        runCatching {
            executeRaw(
                newClient,
                Request.Builder()
                    .url("$HOST/")
                    .header("User-Agent", USER_AGENT)
                    .get()
                    .build()
            )
        }.onFailure { throwable ->
            if (throwable is CancellationException) throw throwable
        }
        val body = executeRaw(
            newClient,
            Request.Builder()
                .url("$HOST/AppCode/LoginInfo.ashx")
                .header("User-Agent", USER_AGENT)
                .header("Referer", "$HOST/AppGate.aspx")
                .post(
                    FormBody.Builder()
                        .add("action", "loginmb")
                        .add("loginname", username)
                        .add("password", password)
                        .build()
                )
                .build()
        )
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        val msgbox = root.string("msgbox")
        if (msgbox != "登录成功") {
            throw ChaoxingPredictableException(msgbox.ifBlank { "账号或密码错误" })
        }
        val profile = fetchProfile(newClient)
        val courses = fetchCourses(newClient)
        return WebLoginSession(newClient, newJar, profile, courses)
    }

    private suspend fun saveLoginAccount(
        context: Context,
        app: DuifenyiAppLoginResult?,
        web: WebLoginSession?,
        authMode: String
    ): DuifenyiAccount {
        val appApi = app?.let {
            DuifenyiAppApi(it.session) { updated -> saveAppSession(context, updated) }
        }
        val appCourses = appApi?.let { api ->
            runCatching { api.fetchCourses() }
                .onFailure { throwable ->
                    if (throwable is CancellationException) throw throwable
                }
                .getOrNull()
        }
        val session = appApi?.currentSession() ?: app?.session
        val courses = appCourses?.takeIf { it.isNotEmpty() } ?: web?.courses.orEmpty()
        val uid = session?.userId?.takeIf { it.isNotBlank() }
            ?: app?.profile?.uid?.takeIf { it.isNotBlank() }
            ?: web?.profile?.uid?.takeIf { it.isNotBlank() }
            ?: throw DuifenyiLoginExpiredException()
        val name = session?.userName?.takeIf { it.isNotBlank() }
            ?: app?.profile?.name?.takeIf { it.isNotBlank() }
            ?: web?.profile?.name.orEmpty()
        val loginName = session?.loginName?.takeIf { it.isNotBlank() }
            ?: app?.profile?.loginName?.takeIf { it.isNotBlank() }
            ?: web?.profile?.loginName.orEmpty()
        val builder = DuifenyiAccount.newBuilder()
            .setUid(uid)
            .setName(name)
            .setStudentNumber(web?.profile?.studentNumber.orEmpty())
            .setCollegeName(web?.profile?.collegeName.orEmpty())
            .setLoginName(loginName)
            .setAuthMode(authMode)
            .setUserTypeId(session?.userTypeId.orEmpty())
            .setDelaySeconds(0)
        if (session != null) {
            builder.setAccessToken(session.accessToken)
                .setRefreshToken(session.refreshToken)
                .setAccessExpiresAt(session.accessExpiresAt)
                .setRefreshExpiresAt(session.refreshExpiresAt)
        }
        courses.forEach { course ->
            builder.addCourses(
                DuifenyiCourseProto.newBuilder()
                    .setTermId(course.termId)
                    .setTermName(course.termName)
                    .setCourseId(course.courseId)
                    .setCourseName(course.courseName)
                    .setClassId(course.classId)
                    .setClassName(course.className)
                    .build()
            )
        }
        courses.firstOrNull()?.let { first ->
            builder.setSelectedCourseId(first.courseId).setSelectedClassId(first.classId)
        }
        web?.cookieJar?.snapshot()?.let { builder.addAllCookies(it) }
        val account = builder.build()
        context.chaoxingDataStore.updateData { dataStore ->
            dataStore.toBuilder().setDuifenyiAccount(account).build()
        }
        clientMutex.withLock {
            client = web?.client
            cookieJar = web?.cookieJar
        }
        return account
    }

    private suspend fun saveAppSession(
        context: Context,
        session: DuifenyiAppSession
    ) {
        context.chaoxingDataStore.updateData { dataStore ->
            val account = dataStore.duifenyiAccount
            dataStore.toBuilder().setDuifenyiAccount(
                account.toBuilder()
                    .setAccessToken(session.accessToken)
                    .setRefreshToken(session.refreshToken)
                    .setAccessExpiresAt(session.accessExpiresAt)
                    .setRefreshExpiresAt(session.refreshExpiresAt)
                    .setUid(session.userId.ifBlank { account.uid })
                    .setName(session.userName.ifBlank { account.name })
                    .setLoginName(session.loginName.ifBlank { account.loginName })
                    .setUserTypeId(session.userTypeId.ifBlank { account.userTypeId })
                    .build()
            ).build()
        }
    }

    suspend fun syncCloudSession(context: Context, status: CloudMountStatus) {
        if (status.dfyAccessToken.isBlank() || status.dfyRefreshToken.isBlank()) return
        saveAppSession(
            context,
            DuifenyiAppSession(
                accessToken = status.dfyAccessToken,
                refreshToken = status.dfyRefreshToken,
                accessExpiresAt = status.dfyAccessExpiresAt,
                refreshExpiresAt = status.dfyRefreshExpiresAt,
                userId = "",
                loginName = "",
                userName = "",
                userTypeId = ""
            )
        )
    }

    private fun DuifenyiAccount.toAppSession(): DuifenyiAppSession =
        DuifenyiAppSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            accessExpiresAt = accessExpiresAt,
            refreshExpiresAt = refreshExpiresAt,
            userId = uid,
            loginName = loginName,
            userName = name,
            userTypeId = userTypeId
        )

    private fun authModeOf(account: DuifenyiAccount): String {
        val isTokenPresent = account.accessToken.isNotBlank() &&
                account.refreshToken.isNotBlank()
        return when {
            account.authMode == AUTH_MODE_WEB -> AUTH_MODE_WEB
            account.authMode == AUTH_MODE_APP && isTokenPresent -> AUTH_MODE_APP
            account.authMode.isBlank() && isTokenPresent -> AUTH_MODE_APP
            else -> AUTH_MODE_WEB
        }
    }

    private suspend fun <T> withAppApi(
        context: Context,
        block: suspend (DuifenyiAppApi) -> T
    ): T = appMutex.withLock {
        val account = context.chaoxingDataStore.data.first().duifenyiAccount
        requirePredictable(account.accessToken.isNotBlank() && account.refreshToken.isNotBlank()) {
            "对分易登录已失效，请重新登录"
        }
        val api = DuifenyiAppApi(account.toAppSession()) { updated ->
            saveAppSession(context, updated)
        }
        block(api)
    }

    private suspend fun <T> withAppOrFallback(
        context: Context,
        appBlock: suspend (DuifenyiAppApi) -> T,
        webBlock: suspend () -> T
    ): T {
        val account = context.chaoxingDataStore.data.first().duifenyiAccount
        if (authModeOf(account) == AUTH_MODE_WEB) return webBlock()
        val result = runCatching { withAppApi(context, appBlock) }
        val error = result.exceptionOrNull()
        if (error is CancellationException) throw error
        if (error != null && isFallbackCandidate(error) && account.cookiesList.isNotEmpty()) {
            updateAuthMode(context, AUTH_MODE_WEB)
            return webBlock()
        }
        return result.getOrThrow()
    }

    private suspend fun updateAuthMode(context: Context, authMode: String) {
        context.chaoxingDataStore.updateData { dataStore ->
            dataStore.toBuilder().setDuifenyiAccount(
                dataStore.duifenyiAccount.toBuilder().setAuthMode(authMode).build()
            ).build()
        }
    }

    private fun isFallbackCandidate(throwable: Throwable): Boolean {
        if (throwable is DuifenyiAppUnavailableException) return true
        if (throwable is DuifenyiLoginExpiredException) return true
        val message = throwable.message.orEmpty()
        return listOf("禁止访问", "HTTP 403", "HTTP 404", "HTTP 405", "非 JSON", "App 接口")
            .any { message.contains(it) }
    }

    private fun offsetLocation(longitude: Double, latitude: Double): Pair<Double, Double> {
        val distance = Random.nextDouble(3.0, 18.0)
        val direction = Random.nextDouble(0.0, 2.0 * Math.PI)
        val north = distance * sin(direction)
        val east = distance * cos(direction)
        val longitudeScale = maxOf(
            abs(111320.0 * cos(Math.toRadians(latitude))),
            1.0
        )
        return (longitude + east / longitudeScale) to (latitude + north / 111132.92)
    }

    private suspend fun ensureClient(context: Context): OkHttpClient {
        client?.let { return it }
        return clientMutex.withLock {
            client ?: run {
                val cookies = context.chaoxingDataStore.data.first().duifenyiAccount.cookiesList
                val (newClient, newJar) = buildClient(cookies)
                client = newClient
                cookieJar = newJar
                newClient
            }
        }
    }

    private fun buildClient(cookies: List<com.ruankezhu.app.datastore.HttpCookie>):
            Pair<OkHttpClient, DuifenyiCookieJar> {
        val jar = DuifenyiCookieJar(cookies)
        return OkHttpClient.Builder()
            .cookieJar(jar)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build() to jar
    }

    private fun fetchProfile(httpClient: OkHttpClient): DuifenyiProfile {
        val body = executeRaw(
            httpClient,
            Request.Builder()
                .url("$HOST/_UserCenter/PC/PersonalDetials.aspx")
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
        )
        val name = htmlTextById(body, "aUserName")
        val profileUid = inputValueById(body, "HFUserID")
            ?: inputValueById(body, "hidUID")
        if (name.isBlank()) throw DuifenyiLoginExpiredException()
        val uid = runCatching { fetchUserId(httpClient) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: profileUid
        if (uid.isNullOrBlank()) throw DuifenyiLoginExpiredException()
        return DuifenyiProfile(
            uid = uid,
            name = name,
            studentNumber = htmlTextById(body, "aUserNO"),
            collegeName = htmlTextById(body, "aSchool"),
            loginName = htmlTextById(body, "aLoginName")
        )
    }

    private fun fetchCourses(httpClient: OkHttpClient): List<DuifenyiCourseDto> {
        val body = executeRaw(
            httpClient,
            Request.Builder()
                .url("$HOST/_UserCenter/CourseInfo.ashx")
                .header("User-Agent", USER_AGENT)
                .header("Referer", "$HOST/_UserCenter/PC/CenterStudent.aspx")
                .post(
                    FormBody.Builder()
                        .add("action", "getstudentcourse")
                        .add("classtypeid", "2")
                        .build()
                )
                .build()
        )
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull()
        if (root is JsonArray) {
            val courses = root.mapNotNull { element ->
                runCatching {
                    json.decodeFromJsonElement(DuifenyiCourseDto.serializer(), element)
                }.getOrNull()
            }
            requirePredictable(courses.isNotEmpty() || root.isEmpty()) {
                "对分易课程列表解析失败"
            }
            return courses
        }
        val message = (root as? JsonObject).string("msgbox", "msg", "error")
        if (message.isNotBlank() || loginPattern.containsMatchIn(body.take(20000))) {
            throw DuifenyiLoginExpiredException()
        }
        throw ChaoxingPredictableException("对分易课程列表解析失败")
    }

    private fun fetchUserId(httpClient: OkHttpClient): String {
        val body = executeRaw(
            httpClient,
            Request.Builder()
                .url("$HOST/_UserCenter/MB/index.aspx")
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
        )
        return inputValueById(body, "hidUID")?.takeIf { it.isNotBlank() }
            ?: throw DuifenyiLoginExpiredException()
    }

    private fun executeRaw(httpClient: OkHttpClient, request: Request): String =
        httpClient.newCall(request).execute().use { response ->
            if (response.code == 401 || response.code == 403) {
                throw DuifenyiLoginExpiredException()
            }
            if (!response.isSuccessful) {
                throw ChaoxingPredictableException("对分易请求失败（HTTP ${response.code}）")
            }
            response.body.string()
        }

    private fun executePage(httpClient: OkHttpClient, request: Request): String =
        httpClient.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (response.code == 401 || response.code == 403) {
                throw DuifenyiLoginExpiredException()
            }
            if (!response.isSuccessful) {
                throw ChaoxingPredictableException("对分易请求失败（HTTP ${response.code}）")
            }
            if (loginPattern.containsMatchIn(body.take(20000))) {
                throw DuifenyiLoginExpiredException()
            }
            body
        }

    private suspend fun updateCookies(context: Context) {
        val currentJar = cookieJar ?: return
        val cookies = currentJar.snapshot()
        context.chaoxingDataStore.updateData { dataStore ->
            dataStore.toBuilder().setDuifenyiAccount(
                dataStore.duifenyiAccount.toBuilder()
                    .clearCookies()
                    .addAllCookies(cookies)
                    .build()
            ).build()
        }
    }

    private fun parseSignJson(body: String): DuifenyiSignResult {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        val message = root.string("msgbox", "msg", "message", "errMsg", "Msg")
            .ifBlank { cleanHtmlText(body).take(100) }
        val isSuccess = message.contains("签到成功") || message.contains("已签到") ||
                message == "1"
        return DuifenyiSignResult(
            isSuccess = isSuccess,
            message = message.ifBlank { if (isSuccess) "签到成功" else "对分易签到失败" }
        )
    }

    private fun parseSignStatus(body: String): DuifenyiSignStatus {
        if (!body.contains("HFChecktype", ignoreCase = true)) {
            return DuifenyiSignStatus(false)
        }
        val checkType = firstValue(
            body,
            listOf("HFChecktype", "HFCheckType", "checkType", "checktype")
        ).orEmpty()
        val normalizedType = checkType.trim().lowercase()
        val isActive = normalizedType.isNotEmpty() &&
                normalizedType !in setOf("0", "false", "null", "undefined", "-1")
        if (!isActive) return DuifenyiSignStatus(false)
        val qrState = firstValue(
            body,
            listOf(
                "HFQrCodeState",
                "HFQRCodeState",
                "HFCheckQrState",
                "HFCheckQRState",
                "QRCodeState",
                "QrCodeState",
                "qrState"
            )
        ) ?: Regex("""QrCodeCheckOK\.aspx\?state=([^"'&\s<>]+)""")
            .find(body)?.groupValues?.getOrNull(1)
        return DuifenyiSignStatus(
            isActive = true,
            classId = firstValue(
                body,
                listOf("HFClassID", "HFClassId", "HFClassid", "classid")
            ).orEmpty(),
            checkType = normalizedType,
            remainingSeconds = firstValue(body, listOf("HFSeconds", "seconds"))
                ?.toIntOrNull() ?: 0,
            checkId = firstValue(
                body,
                listOf("HFCheckId", "HFCheckID", "HFCheckinId", "HFCheckInID", "CheckId", "checkId")
            ).orEmpty(),
            checkCode = firstValue(
                body,
                listOf("HFCheckCodeKey", "HFCheckCode", "HFCheckNumber", "CheckCode", "checkincode")
            ).orEmpty(),
            qrState = qrState.orEmpty(),
            latitude = firstValue(
                body,
                listOf(
                    "HFRoomLatitude",
                    "HFClassRoomLatitude",
                    "ClassRoomLatitude",
                    "HFCheckLatitude",
                    "CheckLatitude",
                    "latitude"
                )
            )?.toDoubleOrNull(),
            longitude = firstValue(
                body,
                listOf(
                    "HFRoomLongitude",
                    "HFClassRoomLongitude",
                    "ClassRoomLongitude",
                    "HFCheckLongitude",
                    "CheckLongitude",
                    "longitude"
                )
            )?.toDoubleOrNull()
        )
    }

    private fun extractQrState(content: String): String {
        val trimmed = content.trim()
        val fromUri = runCatching {
            Uri.parse(trimmed).getQueryParameter("state")
        }.getOrNull()
        if (!fromUri.isNullOrBlank()) return fromUri
        val match = Regex("""state=([^&\s]+)""").find(trimmed)
        if (match != null) {
            return URLDecoder.decode(match.groupValues[1], Charsets.UTF_8.name())
        }
        return trimmed
    }

    private fun firstValue(html: String, names: List<String>): String? =
        names.firstNotNullOfOrNull { name ->
            inputValueById(html, name)?.takeIf { it.isNotBlank() }
                ?: assignedValue(html, name)?.takeIf { it.isNotBlank() }
        }

    private fun inputValueById(html: String, id: String): String? {
        val escaped = Regex.escape(id)
        val patterns = listOf(
            Regex(
                """(?:id|name)\s*=\s*["']$escaped["'][^>]*?\bvalue\s*=\s*["']([^"']*)["']""",
                RegexOption.IGNORE_CASE
            ),
            Regex(
                """\bvalue\s*=\s*["']([^"']*)["'][^>]*?(?:id|name)\s*=\s*["']$escaped["']""",
                RegexOption.IGNORE_CASE
            )
        )
        return patterns.firstNotNullOfOrNull { pattern ->
            pattern.find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    private fun assignedValue(html: String, name: String): String? {
        val escaped = Regex.escape(name)
        val patterns = listOf(
            Regex(
                """(?:var|let|const)\s+$escaped\s*=\s*(?:"([^"]*)"|'([^']*)'|([^;\r\n]*))""",
                RegexOption.IGNORE_CASE
            ),
            Regex(
                """["']$escaped["']\s*:\s*(?:"([^"]*)"|'([^']*)'|([^,}\r\n]*))""",
                RegexOption.IGNORE_CASE
            ),
            Regex(
                """\b$escaped\s*:\s*(?:"([^"]*)"|'([^']*)'|([^,}\r\n]*))""",
                RegexOption.IGNORE_CASE
            )
        )
        patterns.forEach { pattern ->
            val match = pattern.find(html) ?: return@forEach
            val value = (1 until match.groupValues.size)
                .map { match.groupValues[it].trim() }
                .firstOrNull { it.isNotEmpty() }
            if (!value.isNullOrBlank()) return value
        }
        return null
    }

    private fun htmlTextById(html: String, id: String): String {
        val openPattern = Regex(
            """<([a-zA-Z][\w:-]*)\b[^>]*\bid\s*=\s*["']${Regex.escape(id)}["'][^>]*>""",
            RegexOption.IGNORE_CASE
        )
        val open = openPattern.find(html) ?: return ""
        val tagName = open.groupValues[1]
        val startIndex = open.range.last + 1
        val tagPattern = Regex(
            """<\s*(/?)\s*${Regex.escape(tagName)}\b[^>]*>""",
            RegexOption.IGNORE_CASE
        )
        var depth = 1
        var cursor = startIndex
        while (depth > 0) {
            val tag = tagPattern.find(html, cursor) ?: break
            val isClosing = tag.groupValues[1] == "/"
            val isSelfClosing = tag.value.trimEnd().endsWith("/>")
            if (isClosing) {
                depth--
                if (depth == 0) {
                    return cleanHtmlText(html.substring(startIndex, tag.range.first))
                }
            } else if (!isSelfClosing && tagName.lowercase() !in VOID_TAGS) {
                depth++
            }
            cursor = tag.range.last + 1
        }
        return cleanHtmlText(html.substring(startIndex))
    }

    private fun cleanHtmlText(raw: String): String {
        val withoutTags = Regex("<[^>]*>").replace(raw, " ")
        val decoded = runCatching {
            Html.fromHtml(withoutTags, Html.FROM_HTML_MODE_LEGACY).toString()
        }.getOrDefault(withoutTags)
        return decoded.replace(' ', ' ')
            .replace('　', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun JsonObject?.string(vararg names: String): String =
        this?.let { obj ->
            names.firstNotNullOfOrNull { name ->
                (obj[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            }
        } ?: ""
}
