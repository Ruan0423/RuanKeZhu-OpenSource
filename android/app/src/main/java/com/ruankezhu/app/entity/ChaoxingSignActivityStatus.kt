package com.ruankezhu.app.entity

import androidx.compose.runtime.Immutable

@Immutable
enum class ChaoxingSignActivityStatus {
    READY_TO_SIGN,
    ALREADY_SIGNED,
    EXPIRED,
}