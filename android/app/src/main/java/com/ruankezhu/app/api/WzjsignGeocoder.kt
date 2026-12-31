package com.ruankezhu.app.api

import android.content.Context
import com.baidu.mapapi.SDKInitializer
import com.baidu.mapapi.search.core.SearchResult
import com.baidu.mapapi.search.geocode.GeoCodeOption
import com.baidu.mapapi.search.geocode.GeoCodeResult
import com.baidu.mapapi.search.geocode.GeoCoder
import com.baidu.mapapi.search.geocode.OnGetGeoCoderResultListener
import com.baidu.mapapi.search.geocode.ReverseGeoCodeResult
import com.ruankezhu.app.BuildConfig
import com.ruankezhu.app.utilities.ChaoxingPredictableException
import com.ruankezhu.app.utilities.requirePredictable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object WzjsignGeocoder {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val okHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    suspend fun geocode(context: Context, address: String): Pair<Double, Double> {
        requirePredictable(address.isNotBlank()) { "请输入地点名称" }
        if (BuildConfig.TENCENT_MAP_KEY.isNotBlank()) {
            return geocodeByTencent(address)
        }
        return geocodeByBaidu(context, address)
    }

    private suspend fun geocodeByTencent(address: String): Pair<Double, Double> =
        withContext(Dispatchers.IO) {
            val key = URLEncoder.encode(BuildConfig.TENCENT_MAP_KEY, "UTF-8")
            val keyword = URLEncoder.encode(address.trim(), "UTF-8")
            val url = "https://apis.map.qq.com/ws/geocoder/v1/?address=$keyword&key=$key"
            val request = Request.Builder().url(url).get().build()
            val body = okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw ChaoxingPredictableException("地址解析失败（HTTP ${response.code}）")
                }
                response.body.string()
            }
            val root = runCatching {
                json.parseToJsonElement(body).jsonObject
            }.getOrElse { throwable ->
                if (throwable is CancellationException) throw throwable
                throw ChaoxingPredictableException("地址解析失败，请稍后重试")
            }
            val status = root["status"]?.jsonPrimitive?.contentOrNull
            if (status != "0") {
                val message = root["message"]?.jsonPrimitive?.contentOrNull
                throw ChaoxingPredictableException(
                    when (status) {
                        "110" -> "腾讯地图 Key 未授权当前请求"
                        "120" -> "地址解析频率超限，请稍后重试"
                        "121" -> "坐标转换失败，请稍后重试"
                        "300" -> "腾讯地图 Key 无效或已过期"
                        "301" -> "腾讯地图 Key 请求次数超限"
                        "310" -> "请求参数错误，请检查地点名称"
                        "311" -> "腾讯地图 Key 格式错误"
                        else -> message?.takeIf { it.isNotBlank() }
                            ?: "未找到该地点，请输入更完整的地址"
                    }
                )
            }
            val location = root["result"]?.jsonObject?.get("location")?.jsonObject
            val longitude = location?.get("lng")?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            val latitude = location?.get("lat")?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            if (latitude == null || longitude == null) {
                throw ChaoxingPredictableException("未找到该地点，请输入更完整的地址")
            }
            latitude to longitude
        }

    private suspend fun geocodeByBaidu(
        context: Context,
        address: String
    ): Pair<Double, Double> = withContext(Dispatchers.Main.immediate) {
        SDKInitializer.setAgreePrivacy(context.applicationContext, true)
        if (!SDKInitializer.isInitialized()) {
            SDKInitializer.initialize(context.applicationContext)
        }
        suspendCancellableCoroutine { continuation ->
            val isDestroyed = AtomicBoolean(false)
            val geoCoder = GeoCoder.newInstance()
            fun destroyOnce() {
                if (isDestroyed.compareAndSet(false, true)) {
                    geoCoder.destroy()
                }
            }
            geoCoder.setOnGetGeoCodeResultListener(object : OnGetGeoCoderResultListener {
                override fun onGetGeoCodeResult(result: GeoCodeResult?) {
                    destroyOnce()
                    if (result == null ||
                        result.error != SearchResult.ERRORNO.NO_ERROR ||
                        result.location == null
                    ) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(
                                ChaoxingPredictableException("未找到该地点，请输入更完整的地址")
                            )
                        }
                        return
                    }
                    if (continuation.isActive) {
                        continuation.resume(
                            result.location.latitude to result.location.longitude
                        )
                    }
                }

                override fun onGetReverseGeoCodeResult(result: ReverseGeoCodeResult?) = Unit
            })
            continuation.invokeOnCancellation { destroyOnce() }
            val isStarted = geoCoder.geocode(
                GeoCodeOption().address(address.trim())
            )
            if (!isStarted) {
                destroyOnce()
                if (continuation.isActive) {
                    continuation.resumeWithException(
                        ChaoxingPredictableException("地址解析失败，请稍后重试")
                    )
                }
            }
        }
    }
}
