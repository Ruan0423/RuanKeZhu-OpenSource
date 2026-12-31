package com.ruankezhu.app.utilities

open class ChaoxingPredictableException(
    override val message: String?,
    throwable: Throwable? = null
) : Throwable(message, throwable) {
    class ApplicationIllegalChannelException(cause: Throwable? = null) :
        Exception("Illegal channel detected. Please check your app version and channel.", cause)
}

open class ChaoxingParseDataException(
    message: String? = null,
    throwable: Throwable? = null,
    val data: String? = null
) : ChaoxingPredictableException(message, throwable)

fun Throwable.getPredictableMessage(): String {
    return if (this is ChaoxingPredictableException) {
        val message = this.message ?: this.toString()
        val errorMsg = generateSequence(this as Throwable) { it.cause }
            .filterIsInstance<ChaoxingParseDataException>()
            .firstOrNull()
            ?.getDataErrorMsg()
        if (errorMsg.isNullOrBlank() || message.contains(errorMsg)) {
            message
        } else {
            "$message：$errorMsg"
        }
    } else {
        "预期外错误: ${this::class.java.name}: ${this.localizedMessage ?: this.toString()}"
    }
}

class ChaoxingFaceSignException(message: String, throwable: Throwable? = null) :
    ChaoxingParseDataException("人脸验证失败: $message", throwable)

open class ChaoxingFaceImageException(message: String, throwable: Throwable? = null) :
    ChaoxingPredictableException(message, throwable)

class ChaoxingAntiCheatFaceDuplicatedUseException(throwable: Throwable? = null) :
    ChaoxingFaceImageException("同一张人脸照片多次使用被学习通拦截", throwable)

class ChaoxingCaptchaCancelledException(throwable: Throwable? = null) :
    ChaoxingPredictableException("已取消验证码验证", throwable)

class ChaoxingDeviceCodeDuplicatedSignException(throwable: Throwable? = null) :
    ChaoxingParseDataException("同一设备不允许重复签到", throwable)

class ChaoxingUserSessionOutdatedException(
    message: String = "登录状态已过期，请重新登录",
    throwable: Throwable? = null,
    data: String? = null
) : ChaoxingParseDataException(message, throwable, data)