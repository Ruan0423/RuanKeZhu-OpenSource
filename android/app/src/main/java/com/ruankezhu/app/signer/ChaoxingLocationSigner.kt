package com.ruankezhu.app.signer

import android.content.Context
import com.alibaba.fastjson2.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import com.ruankezhu.app.api.ChaoxingActivityHelper.NO_SIGN_OFF_EVENT
import com.ruankezhu.app.api.ChaoxingHttpRequester
import com.ruankezhu.app.entity.ChaoxingLocationDetailEntity
import com.ruankezhu.app.entity.ChaoxingLocationSignEntity
import com.ruankezhu.app.entity.ChaoxingSignOutEntity
import com.ruankezhu.app.entity.ChaoxingUploadedFaceInformation
import com.ruankezhu.app.screen.GetLocationDestination
import com.ruankezhu.app.utilities.checkResponseThrowException

class ChaoxingLocationSigner(
    client: ChaoxingHttpRequester,
    private val destination: GetLocationDestination,
    baseSignInfo: JSONObject? = null
) : ChaoxingSigner(
    client,
    destination.activeId,
    destination.classId,
    destination.courseId,
    destination.extContent,
    baseSignInfo,
    destination.isOldSignVersion,
    destination.chatId
) {
    suspend fun getLocationSignInfo(): Pair<ChaoxingLocationDetailEntity, ChaoxingSignOutEntity> {
        getSignInfo().let { jsonResult ->
            return ChaoxingLocationDetailEntity(
                jsonResult.getDouble("locationLatitude"),
                jsonResult.getDouble("locationLongitude"),
                jsonResult.getInteger("locationRange")
            ) to ChaoxingSignOutEntity(
                jsonResult.getLong("signInId"),
                jsonResult.getLong("signOutId"),
                jsonResult.getLong("signOutPublishTimeStamp").let { time ->
                    if (time == NO_SIGN_OFF_EVENT) null else time
                },
                destination.classId,
                destination.courseId
            )
        }
    }

    suspend fun sign(
        signLocation: ChaoxingLocationSignEntity,
        faceInformation: ChaoxingUploadedFaceInformation? = null,
        context: Context,
        captchaValidate: String? = null
    ): Boolean =
        withContext(Dispatchers.IO) {
            if (isOldSignVersion) {
                return@withContext client.newCall(
                    Request.Builder().url(URL_SIGN_OLD)
                        .post(
                            FormBody.Builder()
                                .add("address", signLocation.address)
                                .add("activeId", destination.activeId.toString())
                                .add("uid", client.puid.toString())
                                .add("clientip", "")
                                .add("useragent", "")
                                .add("latitude", signLocation.randomizedLatitude.toString())
                                .add("longitude", signLocation.randomizedLongitude.toString())
                                .add("fid", "")
                                .add("ifTiJiao", "1")
                                .build()
                        ).build()
                ).execute().use {
                    it.checkResponseThrowException()
                    return@use it.checkSignResult(signLocation)
                }
            }
            val requestLocation = signLocation.toRequestLocation()
            val request = Request.Builder().url(
                URL_SIGN_NO_PARAMETER.newBuilder()
                    .addQueryParameter("name", client.name)
                    .addQueryParameter("address", signLocation.address)
                    .addQueryParameter("activeId", destination.activeId.toString())
                    .addCourseIdParameter()
                    .addQueryParameter("uid", client.puid.toString())
                    .addQueryParameter("clientip", "")
                    .addQueryParameter("latitude", requestLocation.latitude.toString())
                    .addQueryParameter("longitude", requestLocation.longitude.toString())
                    .addQueryParameter("fid", client.configuredFid.toString())
                    .addQueryParameter("appType", "15")
                    .addQueryParameter("ifTiJiao", "1")
                    .addValidateQueryParameter(captchaValidate)
                    .addQueryParameter("deviceCode", client.deviceCode)
                    .addQueryParameter("vpProbability", "-1")
                    .addQueryParameter("vpStrategy", "")
                    .addEnc2Parameter(signEnc2)
                    .addLocationResultParameter(requestLocation)
                    .addFaceRecognitionParameter(
                        faceInformation,
                        context,
                        isCourseIdParameterAdded = true
                    )
                    .build()
            ).header(
                "Referer", getOriginPreSignUrl().toString()
            ).postSignForm().build()
            executeSignRequest(request, captchaValidate, faceInformation, context, signLocation)
        }

    @Deprecated(
        "Use sign instead",
        ReplaceWith("sign(signLocation, faceInformation, context, captchaValidate)")
    )
    suspend fun signWithCaptcha(
        signLocation: ChaoxingLocationSignEntity,
        validateValue: String,
        faceInformation: ChaoxingUploadedFaceInformation? = null,
        context: Context
    ) = sign(signLocation, faceInformation, context, validateValue)

    override val notSignedPageMarkers: List<String> = listOf("恭喜你已完成签")
}
