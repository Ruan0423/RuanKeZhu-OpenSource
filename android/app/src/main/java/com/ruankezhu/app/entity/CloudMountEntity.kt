package com.ruankezhu.app.entity

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CloudMountEnvelope<T>(
    @SerialName("ok") val isOk: Boolean = false,
    val data: T? = null,
    val error: String? = null
)

@Serializable
data class CloudMountStatus(
    @SerialName("running") val isRunning: Boolean = false,
    val state: String = "",
    val message: String = "",
    val signCount: Int = 0,
    val lastSignAt: String = "",
    val lastActiveAt: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val dfyAccessToken: String = "",
    val dfyRefreshToken: String = "",
    val dfyAccessExpiresAt: Long = 0,
    val dfyRefreshExpiresAt: Long = 0
)

@Serializable
data class CloudMountCookie(
    val host: String,
    val name: String,
    val value: String
)

@Serializable
data class CloudMountStartRequest(
    val platform: String,
    val accountId: String,
    val config: CloudMountWzjConfig
)

@Serializable
data class CloudMountDfyStartRequest(
    val platform: String,
    val accountId: String,
    val config: CloudMountDfyConfig
)

@Serializable
data class CloudMountWzjConfig(
    val openid: String,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val delaySeconds: Int = 10
)

@Serializable
data class CloudMountDfyConfig(
    val uid: String,
    val cookies: List<CloudMountCookie> = emptyList(),
    val courseId: String = "",
    val courseName: String = "",
    val classId: String,
    val delaySeconds: Int = 0,
    val accessToken: String = "",
    val refreshToken: String = "",
    val accessExpiresAt: Long = 0,
    val refreshExpiresAt: Long = 0
)

@Serializable
data class CloudMountStopRequest(
    val platform: String,
    val accountId: String
)
