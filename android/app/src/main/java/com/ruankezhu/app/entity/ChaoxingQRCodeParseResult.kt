package com.ruankezhu.app.entity

import androidx.compose.runtime.Immutable

@Immutable
data class ChaoxingQRCodeParseResult(
    val aid: Long?,
    val code: String?,
    val enc: String?
) {
    val isStaticQRCode: Boolean get() = enc.isNullOrBlank()
}
