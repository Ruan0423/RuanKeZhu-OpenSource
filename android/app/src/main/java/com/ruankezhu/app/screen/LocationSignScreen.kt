package com.ruankezhu.app.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.baidu.mapapi.model.CoordUtil
import com.baidu.mapapi.model.LatLng
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import com.ruankezhu.app.api.ChaoxingCloudDriveHelper
import com.ruankezhu.app.api.ChaoxingCourseHelper
import com.ruankezhu.app.api.ChaoxingFaceHelper
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.api.ChaoxingHttpRequesterPool
import com.ruankezhu.app.components.CaptchaHandlerDialog
import com.ruankezhu.app.components.CaptchaHandlerParams
import com.ruankezhu.app.components.CenterCircularProgressIndicator
import com.ruankezhu.app.components.DONT_SAVE_NEARBY_DISTANCE
import com.ruankezhu.app.components.FaceRecognitionComponent
import com.ruankezhu.app.components.FaceRecognitionNewFeatureTips
import com.ruankezhu.app.components.GetLocationComponent
import com.ruankezhu.app.components.NetworkExceptionComponent
import com.ruankezhu.app.components.NotReadyToSignNoticeComponent
import com.ruankezhu.app.components.OldSignVersionWarningTips
import com.ruankezhu.app.components.OtherUserSelectorComponent
import com.ruankezhu.app.components.SaveFaceImagesDialog
import com.ruankezhu.app.components.SaveFavoriteLocationDialog
import com.ruankezhu.app.components.SignOutRedirectTips
import com.ruankezhu.app.components.SignPotentialWarningTips
import com.ruankezhu.app.components.cloneSessionGuard
import com.ruankezhu.app.components.httpClientGuard
import com.ruankezhu.app.components.toChaoxingLocation
import com.ruankezhu.app.components.toChaoxingLocationSignEntity
import com.ruankezhu.app.datastore.ChaoxingOtherUserSession
import com.ruankezhu.app.entity.ChaoxingLocationDetailEntity
import com.ruankezhu.app.entity.ChaoxingLocationSignEntity
import com.ruankezhu.app.entity.ChaoxingSignActivityEntity
import com.ruankezhu.app.entity.ChaoxingSignActivityStatus
import com.ruankezhu.app.entity.ChaoxingSignOutEntity
import com.ruankezhu.app.entity.ChaoxingSignResult
import com.ruankezhu.app.entity.ChaoxingSignStatus
import com.ruankezhu.app.entity.ChaoxingUploadedFaceInformation
import com.ruankezhu.app.entity.SignDestination
import com.ruankezhu.app.signer.ChaoxingLocationSigner
import com.ruankezhu.app.signer.ChaoxingSignHandler
import com.ruankezhu.app.signer.ChaoxingSigner
import com.ruankezhu.app.utilities.ChaoxingPredictableException
import com.ruankezhu.app.utilities.FaceRecognitionImageStatus
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.ui.theme.AirBackground
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.GlassPill
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.utilities.rememberFaceRecognitionData
import com.ruankezhu.app.utilities.saveSelectedLocation
import com.ruankezhu.app.utilities.snackbarReport

@Immutable
@Serializable
data class GetLocationDestination(
    override val activeId: Long,
    override val classId: Int,
    override val courseId: Long,
    val extContent: String,
    val startTime: Long?,
    override val endTime: Long?,
    val isLate: Boolean,
    override val isCloneSession: Boolean,
    override val isOldSignVersion: Boolean = false,
    override val chatId: Long? = null
) : SignDestination {
    companion object {
        fun parseFromSignActivityEntity(
            activityEntity: ChaoxingSignActivityEntity,
            isLate: Boolean,
            isCloneSession: Boolean
        ): GetLocationDestination {
            return GetLocationDestination(
                activityEntity.id,
                activityEntity.course.classId,
                activityEntity.course.courseId,
                activityEntity.ext,
                activityEntity.startTime,
                activityEntity.endTime,
                isLate,
                isCloneSession
            )
        }
    }
}

@Composable
fun LocationSignScreen(
    destination: GetLocationDestination,
    navToCourseDetailDestination: () -> Unit,
    navToOtherSign: (SignDestination) -> Unit,
    navToOtherUserDestination: () -> Unit
) {
    if (!cloneSessionGuard(
            destination.isCloneSession,
            onCloneInvalid = navToCourseDetailDestination
        )
    ) return
    val client = httpClientGuard(onNavigateBack = navToCourseDetailDestination) ?: return
    var signActivityStatus by remember { mutableStateOf<ChaoxingSignActivityStatus?>(null) }
    var isSignForOther by remember { mutableStateOf(false) }
    var signInfo by remember { mutableStateOf<ChaoxingLocationDetailEntity?>(null) }
    val signer = remember(client) {
        ChaoxingLocationSigner(
            client,
            destination
        )
    }
    var captchaValidateParams by remember {
        mutableStateOf<CaptchaHandlerParams<ChaoxingLocationSigner>>(
            null
        )
    }
    if (captchaValidateParams != null) {
        CaptchaHandlerDialog(
            captchaValidateParams!!.first,
            captchaValidateParams!!.second,
            onDismiss = {
                captchaValidateParams = null
            })
    }
    var signoffData by remember { mutableStateOf<ChaoxingSignOutEntity?>(null) }
    val snackbarHost = LocalSnackbarHostState.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    var selectedLocation by remember { mutableStateOf<ChaoxingLocationSignEntity?>(null) }
    var isFetchedFailure by remember { mutableStateOf<Result<*>?>(null) }
    val faceRecognitionData = rememberFaceRecognitionData()
    var isFaceRequired by remember { mutableStateOf(false) }
    val isDisplayFaceRecognitionImageNewFeatureTips = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        context.chaoxingDataStore.data.first().let {
            isDisplayFaceRecognitionImageNewFeatureTips.value =
                !it.learntTooltips.saveFaceRecognitionImagesToLocal
            if (it.containsClassSelectedLocation(destination.classId)) {
                selectedLocation =
                    it.getClassSelectedLocationOrThrow(destination.classId)
                        .toChaoxingLocationSignEntity()
            }
        }
        isFetchedFailure = runCatching {
            val data = if (destination.isCloneSession) {
                ChaoxingHttpClient.cloneInstance!!.let { client ->
                    ChaoxingLocationSigner(
                        client,
                        destination
                    ).let {
                        isFaceRequired = it.isFaceRequired()
                        signActivityStatus = it.preSign(context)
                        it.getLocationSignInfo()
                    }
                }
            } else {
                isFaceRequired = signer.isFaceRequired()
                signActivityStatus = signer.preSign(context)
                signer.getLocationSignInfo()
            }
            signInfo = data.first
            signoffData = data.second
        }.onFailure {
            it.snackbarReport(
                snackbarHost,
                coroutineScope,
                "获取签到信息失败",
                hapticFeedback
            )
        }
    }
    AirBackground {
    Crossfade(isFetchedFailure) { f ->
        if (f == null) {
            CenterCircularProgressIndicator()
        } else if (f.isFailure) {
            NetworkExceptionComponent(f.exceptionOrNull()!!) {
                coroutineScope.launch {
                    isFetchedFailure = runCatching {
                        val data = if (destination.isCloneSession) {
                            ChaoxingHttpClient.cloneInstance!!.let { client ->
                                ChaoxingLocationSigner(
                                    client,
                                    destination
                                ).let {
                                    isFaceRequired = it.isFaceRequired()
                                    signActivityStatus = it.preSign(context)
                                    it.getLocationSignInfo()
                                }
                            }
                        } else {
                            isFaceRequired = signer.isFaceRequired()
                            signActivityStatus = signer.preSign(context)
                            signer.getLocationSignInfo()
                        }
                        signInfo = data.first
                        signoffData = data.second
                    }.onFailure {
                        it.snackbarReport(
                            snackbarHost,
                            coroutineScope,
                            "获取签到信息失败",
                            hapticFeedback
                        )
                    }
                }
                isFetchedFailure = null
            }
        } else {
            Crossfade(signActivityStatus) { c ->
                if (c != null && c != ChaoxingSignActivityStatus.READY_TO_SIGN) {
                    Box(modifier = Modifier.padding(8.dp, 0.dp, 8.dp, 8.dp)) {
                        NotReadyToSignNoticeComponent(
                            onSignForOtherUser = {
                                signActivityStatus = ChaoxingSignActivityStatus.READY_TO_SIGN
                                isSignForOther = true
                            }, onDismiss = {
                                signActivityStatus = ChaoxingSignActivityStatus.READY_TO_SIGN
                            }, isExpiredSign = c == ChaoxingSignActivityStatus.EXPIRED
                        ) { navToCourseDetailDestination() }

                        if (destination.startTime != null)
                            SignPotentialWarningTips(
                                destination.startTime,
                                destination.endTime,
                                destination.isLate,
                                isPadding = true
                            )
                    }
                } else if (c == ChaoxingSignActivityStatus.READY_TO_SIGN) {
                    var isGetLocation by remember { mutableStateOf(false) }
                    val signStatus = remember { mutableListOf(ChaoxingSignStatus(hapticFeedback)) }
                    var isSelfForSign by remember { mutableStateOf(false) }
                    val isSigning = remember { mutableStateOf(false) }
                    var otherUserSessionForSignList by remember {
                        mutableStateOf<List<ChaoxingOtherUserSession?>>(
                            emptyList()
                        )
                    }
                    val userSelections = remember { mutableStateListOf(isSignForOther.not()) }
                    var isFaceImageCaptured by remember { mutableStateOf(false) }
                    var showFaceSaveDialog by remember { mutableStateOf(false) }
                    var signedLocation by remember {
                        mutableStateOf<ChaoxingLocationSignEntity?>(
                            null
                        )
                    }
                    var isShowSaveFavoriteDialog by remember { mutableStateOf(false) }
                    if (isShowSaveFavoriteDialog) {
                        signedLocation?.let { signed ->
                            SaveFavoriteLocationDialog(
                                signed,
                                onDismiss = {
                                    isShowSaveFavoriteDialog = false
                                }
                            )
                        }
                    }
                    if (showFaceSaveDialog) {
                        SaveFaceImagesDialog(
                            faceRecognitionData,
                            otherUserSessionForSignList
                        ) {
                            showFaceSaveDialog = false
                        }
                    }
                    val signHandler = remember(isFaceRequired) {
                        ChaoxingSignHandler<ChaoxingLocationSignEntity>(
                            context = context, userSelections = userSelections,
                            signStatus = signStatus,
                            onSelfSigning = { value ->
                                val selfPhoneNumber =
                                    ChaoxingHttpClient.instance!!.phoneNumber
                                runCatching {
                                    val faceInformation =
                                        if (isFaceRequired) {
                                            faceRecognitionData.faceImageObjectIds.getOrPut(
                                                selfPhoneNumber
                                            ) {
                                                val (originalImage, stylizedImage) =
                                                    faceRecognitionData.capturedBitmaps.remove(
                                                        selfPhoneNumber
                                                    )
                                                        ?: throw ChaoxingPredictableException(
                                                            "未拍摄人脸照片，无法上传"
                                                        )
                                                faceRecognitionData.signUsedFaceBitmaps[selfPhoneNumber] =
                                                    stylizedImage
                                                ChaoxingUploadedFaceInformation(
                                                    ChaoxingCloudDriveHelper.uploadImage(
                                                        ChaoxingHttpClient.instance!!,
                                                        stylizedImage
                                                    ),
                                                    originalImage,
                                                    stylizedImage
                                                )
                                            }
                                        } else null
                                    if (signer.sign(
                                            value,
                                            faceInformation,
                                            context
                                        )
                                    ) {
                                        val resolution =
                                            suspendCancellableCoroutine { continuation ->
                                                captchaValidateParams =
                                                    signer to { captchaResult ->
                                                        if (continuation.isActive)
                                                            continuation.resumeWith(captchaResult)
                                                    }
                                            }
                                        signer.sign(
                                            value,
                                            faceInformation,
                                            context,
                                            resolution.validate
                                        )
                                        return@runCatching ChaoxingSignResult(
                                            isCaptchaSigning = true,
                                            isCaptchaResolvedByModel = resolution.resolvedByModel
                                        )
                                    } else return@runCatching ChaoxingSignResult(
                                        isCaptchaSigning = false,
                                        isCaptchaResolvedByModel = false
                                    )
                                }.onFailure {
                                    if (it is ChaoxingSigner.WrongPositionException) selectedLocation =
                                        null
                                }
                            },
                            onOtherUserSigning = { value, session, bypassChecking, _ ->
                                runCatching {
                                    (if (isFaceRequired) ChaoxingHttpRequesterPool.getClient(
                                        context,
                                        session.phoneNumber
                                    ) else ChaoxingHttpRequesterPool.getRequester(
                                        context,
                                        session.phoneNumber
                                    ))
                                        .let { client ->
                                            ChaoxingLocationSigner(
                                                client,
                                                if (isAlwaysForceSign || bypassChecking || (destination.isOldSignVersion && destination.courseId > 0L)) destination.copy(
                                                    classId = ChaoxingCourseHelper.getClassIdFromCourseId(
                                                        client,
                                                        destination.courseId
                                                    ).getOrNull() ?: destination.classId
                                                ) else destination,
                                                signer.getSignInfo()
                                            ).run {
                                                if (!(isAlwaysForceSign || bypassChecking)) checkSignStatusThrowException(
                                                    context
                                                )
                                                val faceInformation =
                                                    if (isFaceRequired) {
                                                        faceRecognitionData.faceImageObjectIds.getOrPut(
                                                            session.phoneNumber
                                                        ) {
                                                            val (originalImage, stylizedImage) =
                                                                faceRecognitionData.capturedBitmaps.remove(
                                                                    session.phoneNumber
                                                                )
                                                                    ?: throw ChaoxingPredictableException(
                                                                        "未拍摄${session.name}的人脸照片，无法上传"
                                                                    )
                                                            faceRecognitionData.signUsedFaceBitmaps[session.phoneNumber] =
                                                                stylizedImage
                                                            ChaoxingUploadedFaceInformation(
                                                                ChaoxingCloudDriveHelper.uploadImage(
                                                                    client,
                                                                    stylizedImage
                                                                ),
                                                                originalImage,
                                                                stylizedImage
                                                            )
                                                        }
                                                    } else null
                                                if (sign(
                                                        value,
                                                        faceInformation,
                                                        context
                                                    )
                                                ) {
                                                    val resolution =
                                                        suspendCancellableCoroutine { continuation ->
                                                            captchaValidateParams =
                                                                this to { captchaResult ->
                                                                    if (continuation.isActive) {
                                                                        continuation.resumeWith(
                                                                            captchaResult
                                                                        )
                                                                    }
                                                                }
                                                        }
                                                    sign(
                                                        value,
                                                        faceInformation,
                                                        context,
                                                        resolution.validate
                                                    )
                                                    return@runCatching ChaoxingSignResult(
                                                        isCaptchaSigning = true,
                                                        isCaptchaResolvedByModel = resolution.resolvedByModel
                                                    )
                                                } else return@runCatching ChaoxingSignResult(
                                                    isCaptchaSigning = false,
                                                    isCaptchaResolvedByModel = false
                                                )
                                            }
                                        }
                                }.onFailure {
                                    if (it is ChaoxingSigner.WrongPositionException) selectedLocation =
                                        null
                                }
                            },
                            destination = destination,
                            onSigningFinished = { value, _, _ ->
                                value.saveSelectedLocation(
                                    context, destination.classId, coroutineScope
                                ) {
                                    selectedLocation = it
                                }
                                coroutineScope.launch(Dispatchers.IO) {
                                    context.chaoxingDataStore.updateData {
                                        it.toBuilder().apply {
                                            val signedLocationProto =
                                                value.toChaoxingLocation()
                                            setPreferences(
                                                it.preferences.toBuilder()
                                                    .setLastSignedLocation(signedLocationProto)
                                                    .build()
                                            )
                                            putClassRememberedLocation(
                                                destination.classId,
                                                signedLocationProto
                                            )
                                        }.build()
                                    }
                                }
                            },
                            onAllSigningFinished = { isSuccessful ->
                                isSigning.value = false
                                if (isSuccessful) {
                                    signedLocation?.let { target ->
                                        coroutineScope.launch {
                                            val isAlreadySaved =
                                                context.chaoxingDataStore.data.first().let { data ->
                                                    data.locationsList.any {
                                                        it.latitude == target.latitude && it.longitude == target.longitude
                                                    } || data.dontSaveNearbyPositionList.any {
                                                        CoordUtil.getDistance(
                                                            CoordUtil.ll2point(
                                                                LatLng(
                                                                    target.latitude,
                                                                    target.longitude
                                                                )
                                                            ),
                                                            CoordUtil.ll2point(
                                                                LatLng(it.latitude, it.longitude)
                                                            )
                                                        ) < DONT_SAVE_NEARBY_DISTANCE
                                                    }
                                                }
                                            if (isAlreadySaved.not()) {
                                                isShowSaveFavoriteDialog = true
                                            }
                                        }
                                    }
                                    if (faceRecognitionData.newImagePhones.isNotEmpty()) {
                                        showFaceSaveDialog = true
                                    }
                                }
                            },
                            faceRecognitionData = faceRecognitionData.takeIf { isFaceRequired }
                        )
                    }
                    val startSigningWithSelectedLocation = {
                        val savedLocation = selectedLocation
                        if (savedLocation == null) isGetLocation = true
                        else signHandler.startSigning(
                            savedLocation,
                            isSelfForSign,
                            otherUserSessionForSignList,
                            hapticFeedback,
                            coroutineScope,
                            snackbarHost
                        )
                    }

                    Column(modifier = Modifier.padding(8.dp, 4.dp, 8.dp, 0.dp)) {
                        Spacer(modifier = Modifier.height(6.dp))
                        OtherUserSelectorComponent(
                            navToOtherUser = { navToOtherUserDestination() },
                            signStatus = signStatus,
                            isCurrentAlreadySigned = isSignForOther,
                            isSigning = isSigning,
                            userSelections = userSelections,
                            prefixTipsContent = {
                                if (destination.isOldSignVersion)
                                    OldSignVersionWarningTips()
                                if (signoffData != null)
                                    SignOutRedirectTips(
                                        signoffData!!
                                    ) {
                                        navToOtherSign(it)
                                    }
                                if (destination.startTime != null)
                                    SignPotentialWarningTips(
                                        destination.startTime,
                                        destination.endTime,
                                        destination.isLate
                                    )
                                if (isFaceRequired) {
                                    FaceRecognitionNewFeatureTips(
                                        isDisplayFaceRecognitionImageNewFeatureTips
                                    )
                                }
                                if (selectedLocation != null) {
                                    InnerTile(
                                        modifier = Modifier.fillMaxWidth(),
                                        padding = PaddingValues(12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    "选定的签到位置：",
                                                    color = AppColors.Titanium,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Text(
                                                    selectedLocation!!.address,
                                                    color = AppColors.Ink,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            GlassPill(
                                                modifier = Modifier
                                                    .clip(PillShape)
                                                    .clickable {
                                                        hapticFeedback.performHapticFeedback(
                                                            HapticFeedbackType.ContextClick
                                                        )
                                                        isGetLocation = true
                                                    },
                                                padding = PaddingValues(
                                                    horizontal = 12.dp,
                                                    vertical = 8.dp
                                                )
                                            ) {
                                                Text(
                                                    "重新获取位置",
                                                    color = AppColors.Ink,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            faceRecognitionData = faceRecognitionData.takeIf { isFaceRequired },
                            isCloneSession = destination.isCloneSession,
                            onRetrySignAction = { index, session, bypassChecking ->
                                signHandler.retryOtherUserSigning(
                                    session,
                                    index,
                                    bypassChecking,
                                    hapticFeedback,
                                    coroutineScope,
                                    snackbarHost
                                ).onFailure {
                                    if (it is ChaoxingSigner.WrongPositionException) selectedLocation =
                                        null
                                }
                            }
                        ) { isSelf, otherUserSessionList, _ ->
                            isSigning.value = true
                            isSelfForSign = isSelf
                            otherUserSessionForSignList = otherUserSessionList
                            coroutineScope.launch {
                                if (isFaceRequired) {
                                    val selectedPhoneNumbers = buildList {
                                        if (isSelf) add(ChaoxingHttpClient.instance!!.phoneNumber)
                                        addAll(
                                            otherUserSessionList.filterNotNull()
                                                .map { it.phoneNumber })
                                    }
                                    val storedImages =
                                        ChaoxingFaceHelper.storedFaceRecognitionImages.getValue(
                                            context
                                        )
                                    selectedPhoneNumbers.forEach { phoneNumber ->
                                        val images = storedImages[phoneNumber].orEmpty()
                                        val candidate =
                                            if (phoneNumber in faceRecognitionData.failedPhoneNumbers)
                                                images.filter {
                                                    !it.isFailureBefore && it.useCount > 0
                                                }.randomOrNull()
                                            else images.randomOrNull()
                                        candidate?.let { image ->
                                            faceRecognitionData.storedFaceImageObjectIds[phoneNumber] =
                                                image.objectId
                                            withContext(Dispatchers.IO) {
                                                BitmapFactory.decodeFile(
                                                    ChaoxingFaceHelper.getFaceImageFile(
                                                        context,
                                                        image.objectId
                                                    ).path
                                                )
                                            }?.let { storedBitmap ->
                                                faceRecognitionData.faceImageObjectIds[phoneNumber] =
                                                    ChaoxingUploadedFaceInformation(
                                                        image.objectId,
                                                        storedBitmap,
                                                        storedBitmap
                                                    )
                                            }
                                        }
                                    }
                                }
                                if (isFaceRequired && (
                                            (isSelf && ChaoxingHttpClient.instance!!.phoneNumber !in faceRecognitionData.faceImageObjectIds.keys) ||
                                                    otherUserSessionList.any { it != null && it.phoneNumber !in faceRecognitionData.faceImageObjectIds.keys }
                                            )
                                )
                                    isFaceImageCaptured = true
                                else startSigningWithSelectedLocation()
                            }
                        }
                    }
                    AnimatedVisibility(
                        isFaceImageCaptured, enter = slideInHorizontally(
                            initialOffsetX = { it },
                            animationSpec = tween(300)
                        ),
                        exit = slideOutHorizontally(
                            animationSpec = tween(400),
                            targetOffsetX = { (it * 1.5).toInt() }
                        )
                    ) {
                        FaceRecognitionComponent(
                            mutableListOf<Pair<String, String>>().apply {
                                if (isSelfForSign && !faceRecognitionData.faceImageObjectIds.containsKey(
                                        ChaoxingHttpClient.instance!!.phoneNumber
                                    )
                                ) add(ChaoxingHttpClient.instance!!.phoneNumber to ChaoxingHttpClient.instance!!.name)
                                otherUserSessionForSignList.forEach {
                                    if (it != null && !faceRecognitionData.faceImageObjectIds.containsKey(
                                            it.phoneNumber
                                        )
                                    ) add(it.phoneNumber to it.name)
                                }
                            }, onCancel = {
                                isSigning.value = false
                                isFaceImageCaptured = false
                            }) { bitmaps, isUseProfileImage ->
                            bitmaps.forEach { (string, images) ->
                                faceRecognitionData.setStatus(
                                    if (isUseProfileImage) FaceRecognitionImageStatus.UseProfileImage
                                    else FaceRecognitionImageStatus.NewImageAdded,
                                    string,
                                    otherUserSessionForSignList
                                )
                                faceRecognitionData.capturedBitmaps[string] = images
                                if (!isUseProfileImage) {
                                    faceRecognitionData.newImagePhones.add(string)
                                }
                            }
                            startSigningWithSelectedLocation()
                            isFaceImageCaptured = false
                        }
                    }
                    AnimatedVisibility(
                        isGetLocation,
                        enter =
                            slideInHorizontally(
                                initialOffsetX = { it },
                                animationSpec = tween(300)
                            ) + fadeIn(
                                animationSpec = tween(300)
                            ),
                        exit =
                            slideOutHorizontally(
                                animationSpec = tween(300),
                                targetOffsetX = { it }) +
                                    fadeOut(animationSpec = tween(300)),
                        modifier = Modifier.zIndex(1f)
                    ) {
                        BackHandler(isGetLocation) {
                            isSigning.value = false
                            isGetLocation = false
                        }
                        GetLocationComponent(
                            signInfo,
                            classId = destination.classId,
                            confirmButtonText = {
                                Text("签到")
                            }) { result ->
                            isGetLocation = false
                            selectedLocation = result
                            signedLocation = result
                            signHandler.startSigning(
                                result,
                                isSelfForSign,
                                otherUserSessionForSignList,
                                hapticFeedback,
                                coroutineScope,
                                snackbarHost
                            )
                        }
                    }
                } else {
                    CenterCircularProgressIndicator()
                }
            }
        }
    }
    }
}
