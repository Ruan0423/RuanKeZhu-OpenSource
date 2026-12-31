package com.ruankezhu.app.entity

import com.ruankezhu.app.datastore.ChaoxingOtherUserSession

typealias ImportOtherUserResult = Triple<ChaoxingImportOtherUserResultStatus, String, ChaoxingOtherUserSession>

enum class ChaoxingImportOtherUserResultStatus {
    SUCCESS,
    EXISTED_BUT_UPDATE_PASSWORD,
    EXISTED_BUT_UPDATE_FACE_IMAGES,
    EXISTED_BUT_UPDATE_DEVICE_INFORMATION
}

fun ImportOtherUserResult.getResultTips(): String =
    when (this.first) {
        ChaoxingImportOtherUserResultStatus.SUCCESS -> "$second(手机号:${third.phoneNumber}) 用户成功导入"
        ChaoxingImportOtherUserResultStatus.EXISTED_BUT_UPDATE_PASSWORD -> "已更新 $second(手机号:${third.phoneNumber}) 密码"
        ChaoxingImportOtherUserResultStatus.EXISTED_BUT_UPDATE_FACE_IMAGES -> "已添加 $second(手机号:${third.phoneNumber}) 的人脸照片信息"
        ChaoxingImportOtherUserResultStatus.EXISTED_BUT_UPDATE_DEVICE_INFORMATION -> "已更新 $second(手机号:${third.phoneNumber}) 的设备信息"
    }