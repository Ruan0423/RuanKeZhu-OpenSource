package com.ruankezhu.app.entity

data class ChaoxingSignResult(
    val isCaptchaSigning: Boolean,
    val isCaptchaResolvedByModel: Boolean = false
)
