package com.ruankezhu.app.entity

import androidx.compose.runtime.Immutable

@Immutable
data class ChaoxingLocationDetailEntity(
    val latitude: Double?,
    val longitude: Double?,
    val locationRange: Int?
) {
    fun isAvailable(): Boolean {
        return latitude != null && longitude != null
    }
}