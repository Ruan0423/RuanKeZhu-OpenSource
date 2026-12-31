package com.ruankezhu.app.utilities

import java.security.MessageDigest

object Md5Helper {
    fun md5(str: String): String =
        MessageDigest.getInstance("MD5").digest(str.toByteArray()).toHexString()
}
