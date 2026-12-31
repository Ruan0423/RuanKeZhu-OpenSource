package com.ruankezhu.app.entity

import androidx.compose.runtime.Immutable

@Immutable
data class ChaoxingQRCodeDetailEntity(
    val isPositionRequired: Boolean,
    val isQRCodeRefreshed: Boolean
)
