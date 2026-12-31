package com.ruankezhu.app.entity

import androidx.compose.runtime.Immutable

@Immutable
data class ChaoxingSignOutEntity(
    val signInId: Long?,
    val signOffId: Long?,
    val signOffPublishTime: Long?,
    val classId: Int,
    val courseId: Long,
)
