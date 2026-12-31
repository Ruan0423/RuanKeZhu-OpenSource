package com.ruankezhu.app.entity

import androidx.compose.runtime.Immutable

@Immutable
data class ChaoxingUserEntity(
    val uid: Int,
    @Deprecated(
        "Use `ChaoxingHttpClient.configuredFid`",
        replaceWith = ReplaceWith("ChaoxingHttpClient.configuredFid")
    )
    val fid: Int,
    val name: String,
    @Deprecated(
        "Use `fidList` instead",
        replaceWith = ReplaceWith("fidList.map{ it.second }.distinct()"),
        level = DeprecationLevel.ERROR
    )
    val schoolName: List<String>,
    val uname: String?,
    val pic: String,
    @Deprecated("Use ChaoxingHttpClient.puid")
    val puid: Int,
    val phoneNumber: String,
    val imEncryptedPassword: String,
    val clientId: String? = null,
    val fidList: List<Pair<Int, String>>
)
