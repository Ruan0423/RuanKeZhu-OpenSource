package com.ruankezhu.app.entity

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Deferred

@Immutable
data class ChaoxingGroupSignActivityEntity(
    val signDestination: Deferred<SignDestination>,
    val title: String,
    val activeId: Long,
    val classId: Int,
    val courseId: Long,
    val courseName: String,
    val startTimeTitle: String,
    val activeTypeName: String,
    val isUnsupportedLegacySign: Boolean = false,
    val messageTimestamp: Long = 0L
)