package com.ruankezhu.app

import android.content.Intent
import com.ruankezhu.app.entity.SignDestination
import com.ruankezhu.app.screen.GestureSignDestination
import com.ruankezhu.app.screen.GetLocationDestination
import com.ruankezhu.app.screen.PasswordSignDestination
import com.ruankezhu.app.screen.PhotoSignDestination
import com.ruankezhu.app.screen.QRCodeSignDestination

data class ExternalSignRequest(
    val classId: Int?,
    val courseId: Long?,
    val fid: Int?,
    val activeId: Long?,
    val signType: String?,
    val courseName: String?
)

fun Intent.parseExternalSignRequest(): ExternalSignRequest? =
    when (action) {
        ExternalSignEntry.ACTION_OPEN_SIGN -> ExternalSignRequest(
            classId = if (hasExtra("classId")) getIntExtra("classId", 0) else null,
            courseId = if (hasExtra("courseId")) getLongExtra("courseId", 0L) else null,
            fid = if (hasExtra("fid")) getIntExtra("fid", 0) else null,
            activeId = if (hasExtra("activeId")) getLongExtra("activeId", 0L) else null,
            signType = getStringExtra("signType")?.takeIf { it.isNotBlank() },
            courseName = getStringExtra("courseName")?.takeIf { it.isNotBlank() }
        )

        Intent.ACTION_VIEW -> parseViewSignRequest()
        else -> null
    }

private fun Intent.parseViewSignRequest(): ExternalSignRequest? {
    val uri = data ?: return null
    if (uri.scheme != "ruankezhu" || uri.host != "sign") return null
    return runCatching {
        ExternalSignRequest(
            classId = uri.getQueryParameter("classId")?.toIntOrNull(),
            courseId = uri.getQueryParameter("courseId")?.toLongOrNull(),
            fid = uri.getQueryParameter("fid")?.toIntOrNull(),
            activeId = uri.getQueryParameter("activeId")?.toLongOrNull(),
            signType = uri.getQueryParameter("signType")?.takeIf { it.isNotBlank() },
            courseName = uri.getQueryParameter("courseName")?.takeIf { it.isNotBlank() }
        )
    }.getOrNull()
}

object ExternalSignEntry {
    const val ACTION_OPEN_SIGN =
        "com.ruankezhu.app.action.OPEN_SIGN"

    fun destinationOf(
        activeId: Long,
        classId: Int,
        courseId: Long,
        signType: String
    ): SignDestination? =
        when (signType.lowercase()) {
            "gesture" -> GestureSignDestination(
                activeId, classId, courseId, "", null, null, isLate = false, isCloneSession = false
            )

            "location" -> GetLocationDestination(
                activeId, classId, courseId, "", null, null, isLate = false, isCloneSession = false
            )

            "password" -> PasswordSignDestination(
                activeId, classId, courseId, "", null, null, isLate = false, isCloneSession = false
            )

            "photo" -> PhotoSignDestination(
                activeId, classId, courseId, "", null, null, isLate = false, isCloneSession = false
            )

            "qrcode" -> QRCodeSignDestination(
                activeId, classId, courseId, "", null, null, isLate = false, isCloneSession = false
            )

            else -> null
        }
}
