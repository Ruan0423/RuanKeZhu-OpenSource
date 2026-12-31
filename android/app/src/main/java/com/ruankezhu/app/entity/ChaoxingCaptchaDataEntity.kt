package com.ruankezhu.app.entity

import androidx.compose.runtime.Immutable

@Immutable
data class ChaoxingCaptchaDataEntity(
    val captchaId: String,
    val type: String,
    val version: String,
    val token: String,
    val captchaKey: String,
    val iv: String,
    val shadeImageUrl: String,
    val cutoutImageUrl: String
)
