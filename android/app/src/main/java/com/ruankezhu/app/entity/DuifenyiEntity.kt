package com.ruankezhu.app.entity

import com.ruankezhu.app.utilities.ChaoxingPredictableException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DuifenyiCourseDto(
    @SerialName("TermID") val termId: String = "",
    @SerialName("TermName") val termName: String = "",
    @SerialName("CourseID") val courseId: String = "",
    @SerialName("CourseName") val courseName: String = "",
    @SerialName("TClassID") val classId: String = "",
    @SerialName("ClassName") val className: String = ""
) {
    val displayName: String
        get() = listOf(courseName, className)
            .filter { it.isNotBlank() }
            .joinToString(" / ")
            .ifBlank { "未命名课程" }
}

data class DuifenyiProfile(
    val uid: String,
    val name: String,
    val studentNumber: String,
    val collegeName: String,
    val loginName: String
)

data class DuifenyiAppSession(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: Long,
    val refreshExpiresAt: Long,
    val userId: String,
    val loginName: String,
    val userName: String,
    val userTypeId: String
)

data class DuifenyiAppLoginResult(
    val session: DuifenyiAppSession,
    val profile: DuifenyiProfile
)

class DuifenyiRateLimitedException(message: String) :
    ChaoxingPredictableException(message)

class DuifenyiAppUnavailableException(message: String, throwable: Throwable? = null) :
    ChaoxingPredictableException(message, throwable)

data class DuifenyiSignStatus(
    val isActive: Boolean,
    val classId: String = "",
    val checkType: String = "",
    val remainingSeconds: Int = 0,
    val checkId: String = "",
    val checkCode: String = "",
    val qrState: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val activityId: String = "",
    val roomId: String = "",
    val qrToken: String = "",
    val validAt: String = "",
    val createAt: String = "",
    val isAttended: Boolean = false
) {
    val typeText: String
        get() = when (checkType.trim()) {
            "1" -> "签到码签到"
            "2" -> "二维码签到"
            "3" -> "定位签到"
            "4" -> "汉字签到"
            else -> "未知签到"
        }
}

data class DuifenyiSignResult(
    val isSuccess: Boolean,
    val message: String
)
