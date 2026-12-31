package com.ruankezhu.app.entity

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import com.ruankezhu.app.utilities.ChaoxingPredictableException

data class WzjsignStudentInfo(
    val openid: String,
    val name: String,
    val studentNumber: String,
    val className: String,
    val collegeName: String,
    val departmentName: String
)

@Serializable
data class WzjsignActiveSign(
    val courseId: Long = 0,
    val signId: Long = 0,
    @SerialName("isGPS") val isGpsValue: Int = 0,
    @SerialName("isQR") val isQrValue: Int = 0,
    val name: String = "",
    val courseName: String = ""
) {
    val displayCourseName: String
        get() = courseName.takeIf { it.isNotBlank() } ?: name

    val isGpsSign: Boolean
        get() = isGpsValue != 0

    val isQrSign: Boolean
        get() = isQrValue != 0

    val signTypeText: String
        get() = when {
            isQrSign -> "二维码签到"
            isGpsSign -> "GPS签到"
            else -> "普通签到"
        }
}

data class WzjsignSignResult(
    val isSuccess: Boolean,
    val signRank: Int,
    val message: String
)

class WzjsignLinkExpiredException :
    ChaoxingPredictableException("微助教主页链接已失效，请重新粘贴主页链接")

class DuifenyiLoginExpiredException :
    ChaoxingPredictableException("对分易登录已失效，请重新登录")
