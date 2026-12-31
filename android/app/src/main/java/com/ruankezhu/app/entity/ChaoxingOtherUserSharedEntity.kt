package com.ruankezhu.app.entity

import android.net.Uri
import androidx.compose.runtime.Immutable
import com.google.mlkit.vision.barcode.common.Barcode
import com.ruankezhu.app.api.ChaoxingOtherUserHelper

@Immutable
data class ChaoxingOtherUserSharedEntity(
    val phoneNumber: String,
    val encryptedPassword: String,
    val userName: String,
    val faceObjectIds: List<String> = emptyList(),
    val deviceCode: String? = null,
    val uniqueId: String? = null,
    val deviceModel: String? = null,
) {
    companion object {
        fun parseFromQRCode(qrcode: Barcode): ChaoxingOtherUserSharedEntity {
            val rawValue = qrcode.rawValue
                ?: throw ChaoxingOtherUserHelper.NotAvailableQRCodeException("二维码不是一个有效的链接")
            return runCatching {
                val url = Uri.parse(rawValue)
                val phoneNumber = url.getQueryParameter("phone")!!
                val password = url.getQueryParameter("pwd")!!
                val userName = url.getQueryParameter("name")!!
                val faceObjectIds = url.getQueryParameter("face")
                    ?.split(',')
                    ?.filter { it.isNotBlank() }
                    ?.distinct()
                    .orEmpty()
                val deviceCode = url.getQueryParameter("dc")?.takeIf { it.isNotEmpty() }
                val uniqueId = url.getQueryParameter("uid")?.takeIf { it.isNotEmpty() }
                val deviceModel = url.getQueryParameter("dm")?.takeIf { it.isNotEmpty() }
                ChaoxingOtherUserSharedEntity(
                    phoneNumber,
                    password,
                    userName,
                    faceObjectIds,
                    deviceCode,
                    uniqueId,
                    deviceModel,
                )
            }.getOrElse {
                throw ChaoxingOtherUserHelper.NotAvailableQRCodeException("此二维码不能作用于添加用户")
            }
        }
    }
}
