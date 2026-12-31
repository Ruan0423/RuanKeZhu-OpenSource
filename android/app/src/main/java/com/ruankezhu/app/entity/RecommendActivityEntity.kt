package com.ruankezhu.app.entity

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Deferred

@Immutable
data class RecommendActivityEntity(
    val destination: Deferred<SignDestination>,
    val startTime: Long,
    val className: String,
    val classId: Int,
    val courseId: Long,
    val activityName: String
)
