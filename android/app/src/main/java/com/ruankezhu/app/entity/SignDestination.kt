package com.ruankezhu.app.entity

import androidx.compose.runtime.Immutable

@Immutable
interface SignDestination {
    val activeId: Long
    val classId: Int
    val courseId: Long
    val endTime: Long?
    val isCloneSession: Boolean
    val isOldSignVersion: Boolean get() = false
    val chatId: Long? get() = null
}