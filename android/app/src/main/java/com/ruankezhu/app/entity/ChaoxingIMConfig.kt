package com.ruankezhu.app.entity

import androidx.compose.runtime.Immutable

@Deprecated(
    "The service of im.chaoxing.com is no longer available. Please use the new interface based on easecdn.com.",
    replaceWith = ReplaceWith("ChaoxingEasemobIMConfig")
)
@Immutable
data class ChaoxingIMConfig(
    val imImgUrl: String,
    val imName: String,
    val imToken: String,
    val imTuid: String,
    val imPuid: String,
    val imFid: String
)
