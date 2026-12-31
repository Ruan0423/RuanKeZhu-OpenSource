package com.ruankezhu.app.utilities

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ruankezhu.app.entity.SignPlatform

object SignMonitorPresence {
    var isChaoxingRealtimeListening by mutableStateOf(false)
    var isWzjsignMonitorRunning by mutableStateOf(false)
    var isDuifenyiMonitorRunning by mutableStateOf(false)

    fun isRunning(platform: SignPlatform): Boolean = when (platform) {
        SignPlatform.CHAOXING -> isChaoxingRealtimeListening
        SignPlatform.WEIZHUJIAO -> isWzjsignMonitorRunning
        SignPlatform.DUIFENYI -> isDuifenyiMonitorRunning
    }

    fun isAnyRunning(): Boolean =
        isChaoxingRealtimeListening || isWzjsignMonitorRunning || isDuifenyiMonitorRunning
}
