package com.ruankezhu.app.entity

import android.graphics.Bitmap

data class ChaoxingUploadedFaceInformation(
    val objectId: String,
    val originalImage: Bitmap,
    val stylizedImage: Bitmap
)
