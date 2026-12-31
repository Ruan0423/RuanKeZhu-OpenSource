package com.ruankezhu.app.screen

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingCloudDriveHelper
import com.ruankezhu.app.api.ChaoxingCourseHelper
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.api.ChaoxingHttpRequesterPool
import com.ruankezhu.app.api.ChaoxingRecommendHelper
import com.ruankezhu.app.components.CameraComponent
import com.ruankezhu.app.components.CaptchaHandlerDialog
import com.ruankezhu.app.components.CaptchaHandlerParams
import com.ruankezhu.app.components.CenterCircularProgressIndicator
import com.ruankezhu.app.components.NetworkExceptionComponent
import com.ruankezhu.app.components.OldSignVersionWarningTips
import com.ruankezhu.app.components.NotReadyToSignNoticeComponent
import com.ruankezhu.app.components.OtherUserSelectorComponent
import com.ruankezhu.app.components.SignOutRedirectTips
import com.ruankezhu.app.components.SignPotentialWarningTips
import com.ruankezhu.app.components.SnackbarAlertDialog
import com.ruankezhu.app.components.cloneSessionGuard
import com.ruankezhu.app.components.httpClientGuard
import com.ruankezhu.app.datastore.ChaoxingOtherUserSession
import com.ruankezhu.app.entity.ChaoxingSignActivityEntity
import com.ruankezhu.app.entity.ChaoxingSignActivityStatus
import com.ruankezhu.app.entity.ChaoxingSignOutEntity
import com.ruankezhu.app.entity.ChaoxingSignResult
import com.ruankezhu.app.entity.ChaoxingSignStatus
import com.ruankezhu.app.entity.SignDestination
import com.ruankezhu.app.signer.ChaoxingPhotoSigner
import com.ruankezhu.app.signer.ChaoxingSignHandler
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.decodePhotoBitmap
import com.ruankezhu.app.utilities.randomizeStylizeImage
import com.ruankezhu.app.utilities.snackbarReport
import com.ruankezhu.app.ui.theme.AirBackground
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.GlassPill
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.LargeTileShape
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton

typealias ChaoxingPhotoActivityEntity = PhotoSignDestination

@Immutable
@Serializable
data class PhotoSignDestination(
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
        ): PhotoSignDestination {
            return PhotoSignDestination(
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

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun PhotoSignScreen(
    destination: PhotoSignDestination,
    navBack: () -> Unit,
    navToOtherSign: (SignDestination) -> Unit,
    navToOtherUserDestination: () -> Unit
) {
    if (!cloneSessionGuard(destination.isCloneSession, onCloneInvalid = navBack)) return
    val client = httpClientGuard(onNavigateBack = navBack) ?: return
    val snackbarHost = LocalSnackbarHostState.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val signer = remember(client) {
        ChaoxingPhotoSigner(
            client,
            destination
        )
    }
    var isImage by remember { mutableStateOf<Boolean?>(null) }
    var signActivityStatus by remember { mutableStateOf<ChaoxingSignActivityStatus?>(null) }
    var isSignSuccess by remember { mutableStateOf(false) }
    var isShowPhotoPicker by remember { mutableStateOf(false) }
    var isForSelf by remember { mutableStateOf(false) }
    var signoffEntity by remember { mutableStateOf<ChaoxingSignOutEntity?>(null) }
    var captchaValidateParams by remember {
        mutableStateOf<CaptchaHandlerParams<ChaoxingPhotoSigner>>(null)
    }
    if (captchaValidateParams != null) {
        CaptchaHandlerDialog(
            captchaValidateParams!!.first,
            captchaValidateParams!!.second,
            onDismiss = {
                captchaValidateParams = null
            })
    }
    val hapticFeedback = LocalHapticFeedback.current
    var isFetchedFailure by remember { mutableStateOf<Result<*>?>(null) }
    LaunchedEffect(Unit) {
        isFetchedFailure = runCatching {
            val data = if (destination.isCloneSession) {
                ChaoxingHttpClient.cloneInstance!!.let { client ->
                    ChaoxingPhotoSigner(
                        client,
                        destination
                    ).let {
                        signActivityStatus = it.preSign(context)
                        it.ifPhotoRequiredLogin()
                    }
                }
            } else {
                signActivityStatus = signer.preSign(context)
                signer.ifPhotoRequiredLogin()
            }
            isImage = data.first
            signoffEntity = data.second
        }.onFailure {
            it.snackbarReport(
                snackbarHost,
                coroutineScope,
                "获取签到信息失败", hapticFeedback
            )
        }
    }
    AirBackground {
    Crossfade(isFetchedFailure) { v ->
        if (v == null) {
            CenterCircularProgressIndicator()
        } else if (v.isFailure) {
            NetworkExceptionComponent(v.exceptionOrNull()!!) {
                coroutineScope.launch {
                    isFetchedFailure = runCatching {
                        val data = if (destination.isCloneSession) {
                            ChaoxingHttpClient.cloneInstance!!.let { client ->
                                ChaoxingPhotoSigner(
                                    client,
                                    destination
                                ).let {
                                    signActivityStatus = it.preSign(context)
                                    it.ifPhotoRequiredLogin()
                                }
                            }
                        } else {
                            signActivityStatus = signer.preSign(context)
                            signer.ifPhotoRequiredLogin()
                        }
                        isImage = data.first
                        signoffEntity = data.second
                    }.onFailure {
                        it.snackbarReport(
                            snackbarHost,
                            coroutineScope,
                            "获取签到信息失败", hapticFeedback
                        )
                    }
                }
            }
        } else {
            Crossfade(signActivityStatus) { c ->
                if (c == ChaoxingSignActivityStatus.READY_TO_SIGN) {
                    Crossfade(isImage) { image ->
                        if (image == false) {
                            Column(
                                modifier = Modifier.padding(8.dp, 4.dp, 8.dp, 0.dp)
                            ) {

                                val isSigning = remember { mutableStateOf(false) }
                                val signStatus =
                                    remember { mutableListOf(ChaoxingSignStatus(hapticFeedback)) }
                                val userSelections =
                                    remember { mutableStateListOf(isForSelf.not()) }
                                val signHandler = remember {
                                    ChaoxingSignHandler<Unit>(
                                        context = context,
                                        onSelfSigning = { _ ->
                                            runCatching {
                                                if (signer.signByClick()) {
                                                    val resolution =
                                                        suspendCancellableCoroutine { continuation ->
                                                            captchaValidateParams =
                                                                signer to { captchaResult ->
                                                                    if (continuation.isActive)
                                                                        continuation.resumeWith(
                                                                            captchaResult
                                                                        )
                                                                }
                                                        }
                                                    signer.signByClick(
                                                        resolution.validate
                                                    )
                                                    return@runCatching ChaoxingSignResult(
                                                        isCaptchaSigning = true,
                                                        isCaptchaResolvedByModel = resolution.resolvedByModel
                                                    )
                                                } else
                                                    return@runCatching ChaoxingSignResult(
                                                        isCaptchaSigning = false,
                                                        isCaptchaResolvedByModel = false
                                                    )
                                            }
                                        },
                                        onOtherUserSigning = { _, session, bypassChecking, _ ->
                                            runCatching {
                                                ChaoxingHttpRequesterPool.getRequester(
                                                    context,
                                                    session.phoneNumber
                                                )
                                                    .let { client ->
                                                        ChaoxingPhotoSigner(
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
                                                            if (signByClick()) {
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
                                                                this.signByClick(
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
                                            }
                                        },
                                        destination = destination,
                                        onSigningFinished = { _, _, _ -> },
                                        onAllSigningFinished = { _ ->
                                            isSigning.value = false
                                        }, userSelections = userSelections,
                                        signStatus = signStatus
                                    )
                                }
                                OtherUserSelectorComponent(
                                    navToOtherUser = {
                                        navToOtherUserDestination()
                                    },
                                    signStatus,
                                    isCurrentAlreadySigned = isForSelf,
                                    userSelections = userSelections,
                                    isSigning = isSigning,
                                    prefixTipsContent = {
                                        if (destination.isOldSignVersion)
                                            OldSignVersionWarningTips()
                                        if (signoffEntity != null)
                                            SignOutRedirectTips(
                                                signoffEntity!!
                                            ) {
                                                navToOtherSign(it)
                                            }
                                        if (destination.startTime != null)
                                            SignPotentialWarningTips(
                                                destination.startTime,
                                                destination.endTime,
                                                destination.isLate
                                            )
                                    },
                                    isCloneSession = destination.isCloneSession,
                                    onRetrySignAction = { index, session, bypassChecking ->
                                        signHandler.retryOtherUserSigning(
                                            session,
                                            index,
                                            bypassChecking,
                                            hapticFeedback,
                                            coroutineScope,
                                            snackbarHost
                                        )
                                    }
                                ) { isSelf, otherUserSessionList, _ ->
                                    isSigning.value = true
                                    signHandler.startSigning(
                                        Unit,
                                        isSelf,
                                        otherUserSessionList,
                                        hapticFeedback,
                                        coroutineScope,
                                        snackbarHost
                                    )
                                }
                            }
                        } else if (image == true) {
                            var isSignForOther by remember { mutableStateOf<Boolean?>(null) }
                            Crossfade(isSignForOther) { value ->
                                when (value) {
                                    null -> {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AppCard(padding = PaddingValues(20.dp)) {
                                                Column(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    InnerTile(
                                                        shape = LargeTileShape,
                                                        padding = PaddingValues(14.dp)
                                                    ) {
                                                        Icon(
                                                            painterResource(R.drawable.ic_image_up),
                                                            null,
                                                            tint = AppColors.Ink,
                                                            modifier = Modifier.size(32.dp)
                                                        )
                                                    }
                                                    Text(
                                                        "这是一个图片签到",
                                                        color = AppColors.Ink,
                                                        fontSize = 18.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    PrimaryGlassButton(
                                                        text = "为自己签到（从图库读取图片）",
                                                        onClick = {
                                                            hapticFeedback.performHapticFeedback(
                                                                HapticFeedbackType.ContextClick
                                                            )
                                                            isSignForOther = false
                                                        },
                                                        enabled = isForSelf.not(),
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    GlassPill(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(PillShape)
                                                            .clickable {
                                                                hapticFeedback.performHapticFeedback(
                                                                    HapticFeedbackType.ContextClick
                                                                )
                                                                isSignForOther = true
                                                            },
                                                        padding = PaddingValues(
                                                            horizontal = 20.dp,
                                                            vertical = 14.dp
                                                        )
                                                    ) {
                                                        Text(
                                                            "为多人签到（拍摄或从图库读取多张图片）",
                                                            color = AppColors.Ink,
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            textAlign = TextAlign.Center,
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    true -> {
                                        val userSelections =
                                            remember { mutableStateListOf(isForSelf.not()) }
                                        val signStatus =
                                            remember {
                                                mutableListOf(
                                                    ChaoxingSignStatus(
                                                        hapticFeedback
                                                    )
                                                )
                                            }
                                        var isCamera by remember { mutableStateOf(false) }
                                        val isSigning = remember { mutableStateOf(false) }
                                        var isSelfForSign by remember { mutableStateOf(false) }
                                        var bitmapList by remember {
                                            mutableStateOf<List<Bitmap>>(
                                                emptyList()
                                            )
                                        }
                                        val otherUserSessionForSignList =
                                            remember {
                                                mutableStateListOf<ChaoxingOtherUserSession?>()
                                            }
                                        var bitmapIndexList by remember {
                                            mutableStateOf<List<Int>>(
                                                emptyList()
                                            )
                                        }

                                        val signHandler = remember {
                                            ChaoxingSignHandler<List<Bitmap>>(
                                                context = context,
                                                onSelfSigning = { value ->
                                                    runCatching {
                                                        ChaoxingCloudDriveHelper.uploadImage(
                                                            ChaoxingHttpClient.instance!!,
                                                            randomizeStylizeImage(value[0])
                                                        ).let { objectId ->
                                                            if (signer.signByImage(objectId)) {
                                                                val resolution =
                                                                    suspendCancellableCoroutine { continuation ->
                                                                        captchaValidateParams =
                                                                            signer to { captchaResult ->
                                                                                if (continuation.isActive)
                                                                                    continuation.resumeWith(
                                                                                        captchaResult
                                                                                    )
                                                                            }
                                                                    }
                                                                signer.signByImage(
                                                                    objectId,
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
                                                },
                                                onOtherUserSigning = { value, session, bypassChecking, index ->
                                                    runCatching {
                                                        ChaoxingHttpRequesterPool.getRequester(
                                                            context,
                                                            session.phoneNumber
                                                        ).let { client ->
                                                            ChaoxingPhotoSigner(
                                                                client,
                                                                if (isAlwaysForceSign || bypassChecking || (destination.isOldSignVersion && destination.courseId > 0L)) destination.copy(
                                                                    classId = ChaoxingCourseHelper.getClassIdFromCourseId(
                                                                        client,
                                                                        destination.courseId
                                                                    ).getOrNull()
                                                                        ?: destination.classId
                                                                ) else destination,
                                                                signer.getSignInfo()
                                                            ).run {
                                                                if (!(isAlwaysForceSign || bypassChecking)) checkSignStatusThrowException(
                                                                    context
                                                                )
                                                                val objectId =
                                                                    ChaoxingCloudDriveHelper.uploadImage(
                                                                        client,
                                                                        randomizeStylizeImage(
                                                                            value[bitmapIndexList.indexOf(
                                                                                index + 1
                                                                            )]
                                                                        )
                                                                    )
                                                                if (signByImage(objectId)) {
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
                                                                    this.signByImage(
                                                                        objectId,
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
                                                    }
                                                },
                                                onSigningFinished = { _, _, _ -> },
                                                onAllSigningFinished = { _ ->
                                                    isSigning.value = false
                                                },
                                                destination = destination,
                                                userSelections = userSelections,
                                                signStatus = signStatus
                                            )
                                        }
                                        BackHandler(isSignForOther == true && !isCamera) {
                                            isSignForOther = null
                                        }
                                        Box(
                                            modifier = Modifier
                                                .zIndex(0f)
                                                .fillMaxSize()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(8.dp, 4.dp, 8.dp, 0.dp)
                                            ) {
                                                OtherUserSelectorComponent(
                                                    navToOtherUser = {
                                                        navToOtherUserDestination()
                                                    },
                                                    signStatus,
                                                    isCloneSession = destination.isCloneSession,
                                                    isCurrentAlreadySigned = isForSelf,
                                                    userSelections = userSelections,
                                                    isSigning = isSigning,
                                                    prefixTipsContent = {
                                                        if (destination.isOldSignVersion)
                                                            OldSignVersionWarningTips()
                                                        if (signoffEntity != null)
                                                            SignOutRedirectTips(
                                                                signoffEntity!!
                                                            ) {
                                                                navToOtherSign(it)
                                                            }
                                                        if (destination.startTime != null)
                                                            SignPotentialWarningTips(
                                                                destination.startTime,
                                                                destination.endTime,
                                                                destination.isLate
                                                            )
                                                    },
                                                    onRetrySignAction = { index, session, bypassChecking ->
                                                        signHandler.retryOtherUserSigning(
                                                            session,
                                                            index,
                                                            bypassChecking,
                                                            hapticFeedback,
                                                            coroutineScope,
                                                            snackbarHost
                                                        )
                                                    },
                                                    userContent = { index ->
                                                        var isShowDialog by remember {
                                                            mutableStateOf(
                                                                false
                                                            )
                                                        }
                                                        val bitmapIndex by remember(index) {
                                                            derivedStateOf {
                                                                bitmapIndexList.indexOf(
                                                                    index
                                                                )
                                                            }
                                                        }
                                                        bitmapIndex.let {
                                                            if (it != -1 && bitmapList.size > it) {
                                                                IconButton(onClick = {
                                                                    hapticFeedback.performHapticFeedback(
                                                                        HapticFeedbackType.ContextClick
                                                                    )
                                                                    isShowDialog = true
                                                                }) {
                                                                    Icon(
                                                                        painterResource(R.drawable.ic_image),
                                                                        null
                                                                    )
                                                                }
                                                                if (isShowDialog) SnackbarAlertDialog(
                                                                    onDismissRequest = {
                                                                        isShowDialog = false
                                                                    },
                                                                    confirmButton = {
                                                                        Button(onClick = {
                                                                            hapticFeedback.performHapticFeedback(
                                                                                HapticFeedbackType.ContextClick
                                                                            )
                                                                            isShowDialog =
                                                                                false
                                                                        }) {
                                                                            Text("关闭")
                                                                        }
                                                                    },
                                                                    text = { _ ->
                                                                        Image(
                                                                            bitmapList[it].asImageBitmap(),
                                                                            null,
                                                                            modifier = Modifier
                                                                                .fillMaxHeight(
                                                                                    0.5f
                                                                                )
                                                                                .padding(
                                                                                    4.dp,
                                                                                    0.dp
                                                                                )
                                                                        )
                                                                    })
                                                            }
                                                        }
                                                    }) { isSelf, otherUserSessionList, indexList ->
                                                    isSelfForSign = isSelf
                                                    isSigning.value = true
                                                    otherUserSessionForSignList.clear()
                                                    otherUserSessionForSignList.addAll(
                                                        otherUserSessionList
                                                    )
                                                    bitmapIndexList = indexList
                                                    isCamera = true
                                                }
                                            }
                                            Column(
                                                modifier = Modifier
                                                    .zIndex(1f)
                                                    .fillMaxSize(),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                AnimatedVisibility(
                                                    isCamera, enter = slideInHorizontally(
                                                        initialOffsetX = { it },
                                                        animationSpec = tween(300)
                                                    ),
                                                    exit = slideOutHorizontally(
                                                        animationSpec = tween(400),
                                                        targetOffsetX = { (it * 1.5).toInt() }
                                                    )
                                                ) {
                                                    BackHandler(isCamera) {
                                                        isSigning.value = false
                                                        isCamera = false
                                                    }
                                                    val combinedUserList by remember {
                                                        derivedStateOf {
                                                            if (isSelfForSign) {
                                                                listOf(
                                                                    ChaoxingHttpClient.instance!!.name,
                                                                ) + otherUserSessionForSignList.filterNotNull()
                                                                    .map { it.name }
                                                            } else {
                                                                otherUserSessionForSignList.filterNotNull()
                                                                    .map { it.name }
                                                            }
                                                        }
                                                    }
                                                    var imageIndex by remember {
                                                        mutableIntStateOf(
                                                            0
                                                        )
                                                    }
                                                    Column(
                                                        modifier = Modifier
                                                            .zIndex(1f)
                                                            .fillMaxSize(),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.Center
                                                    ) {
                                                        CameraComponent(
                                                            pictureCount =
                                                                combinedUserList.size,
                                                            onNextPhoto = {
                                                                imageIndex++
                                                            },
                                                            content = {
                                                                GlassPill(
                                                                    modifier = Modifier.animateContentSize(),
                                                                    padding = PaddingValues(
                                                                        horizontal = 14.dp,
                                                                        vertical = 10.dp
                                                                    )
                                                                ) {
                                                                    Text(
                                                                        "拍摄给 ${combinedUserList[imageIndex]} 签到的图片",
                                                                        color = AppColors.Ink,
                                                                        fontSize = 14.sp,
                                                                        fontWeight = FontWeight.Medium
                                                                    )
                                                                }
                                                            }) { imageList ->
                                                            isCamera = false
                                                            signHandler.startSigning(
                                                                imageList,
                                                                isSelfForSign,
                                                                otherUserSessionForSignList,
                                                                hapticFeedback,
                                                                coroutineScope,
                                                                snackbarHost
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    false -> {
                                        BackHandler(isSignForOther == false) {
                                            isSignForOther = null
                                        }
                                        val isNeedPermission =
                                            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                                        val permissionState = if (isNeedPermission) {
                                            rememberMultiplePermissionsState(listOf(android.Manifest.permission.READ_EXTERNAL_STORAGE))
                                        } else null

                                        if (isNeedPermission && permissionState?.allPermissionsGranted != true) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(16.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AppCard(padding = PaddingValues(20.dp)) {
                                                    Column(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                                    ) {
                                                        Text(
                                                            "请授予应用读取图片权限",
                                                            color = AppColors.Ink,
                                                            fontSize = 16.sp,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        PrimaryGlassButton(
                                                            text = "授予",
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(
                                                                    HapticFeedbackType.ContextClick
                                                                )
                                                                permissionState?.launchMultiplePermissionRequest()
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        } else {
                                            if (isShowPhotoPicker) ChaoxingCloudDriveHelper.GetPhotoFromMediaStore { uri ->
                                                if (uri == null) {
                                                    return@GetPhotoFromMediaStore
                                                }
                                                coroutineScope.launch {
                                                    runCatching {
                                                        val currentHttpClient =
                                                            ChaoxingHttpClient.instance!!
                                                        val bitmap =
                                                            withContext(Dispatchers.IO) {
                                                                context.contentResolver.decodePhotoBitmap(
                                                                    uri
                                                                )
                                                            }
                                                                ?: throw ChaoxingPhotoSigner.ChaoxingPhotoSignException(
                                                                    "无法读取照片"
                                                                )
                                                        randomizeStylizeImage(bitmap).also {
                                                            bitmap.recycle()
                                                        }.let { stylized ->
                                                            ChaoxingCloudDriveHelper.uploadImage(
                                                                currentHttpClient,
                                                                stylized
                                                            ).also { stylized.recycle() }
                                                        }.let { objectId ->
                                                            if (signer.signByImage(objectId)) {
                                                                captchaValidateParams =
                                                                    signer to { captchaResult ->
                                                                        captchaResult.onSuccess { resolution ->
                                                                            signer.signByImage(
                                                                                objectId,
                                                                                resolution.validate
                                                                            )
                                                                            coroutineScope.launch {
                                                                                ChaoxingRecommendHelper.recordRecommendEvent(
                                                                                    context,
                                                                                    destination.classId,
                                                                                    destination.courseId,
                                                                                    ChaoxingHttpClient.instance!!
                                                                                )
                                                                            }
                                                                            isSignSuccess = true
                                                                            hapticFeedback.performHapticFeedback(
                                                                                HapticFeedbackType.Confirm
                                                                            )
                                                                        }.onFailure {
                                                                            it.snackbarReport(
                                                                                snackbarHost,
                                                                                coroutineScope,
                                                                                "验证码校验错误",
                                                                                hapticFeedback
                                                                            )
                                                                        }
                                                                    }
                                                            } else isSignSuccess = true
                                                        }
                                                    }.onFailure {
                                                        it.snackbarReport(
                                                            snackbarHost,
                                                            coroutineScope,
                                                            "签到失败", hapticFeedback
                                                        )
                                                    }
                                                    isShowPhotoPicker = false
                                                }
                                            }
                                            Crossfade(isSignSuccess) { v ->
                                                if (v) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .padding(16.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        AppCard(padding = PaddingValues(24.dp)) {
                                                            Column(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                                verticalArrangement = Arrangement.spacedBy(14.dp)
                                                            ) {
                                                                InnerTile(
                                                                    shape = LargeTileShape,
                                                                    padding = PaddingValues(14.dp)
                                                                ) {
                                                                    Icon(
                                                                        painterResource(R.drawable.ic_check_px80),
                                                                        ""
                                                                    )
                                                                }
                                                                Text(
                                                                    "签到成功",
                                                                    color = AppColors.Jade,
                                                                    fontSize = 22.sp,
                                                                    fontWeight = FontWeight.SemiBold
                                                                )
                                                                PrimaryGlassButton(
                                                                    text = "返回",
                                                                    onClick = {
                                                                        navBack()
                                                                    }
                                                                )
                                                            }
                                                        }
                                                    }
                                                } else {
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .padding(16.dp),
                                                        verticalArrangement = Arrangement.Center,
                                                        horizontalAlignment = Alignment.CenterHorizontally
                                                    ) {
                                                        if (signoffEntity != null)
                                                            SignOutRedirectTips(
                                                                signoffEntity!!
                                                            ) {
                                                                navToOtherSign(it)
                                                            }
                                                        Spacer(modifier = Modifier.height(8.dp))
                                                        AppCard(padding = PaddingValues(20.dp)) {
                                                            PrimaryGlassButton(
                                                                text = "选择图片",
                                                                onClick = {
                                                                    hapticFeedback.performHapticFeedback(
                                                                        HapticFeedbackType.ContextClick
                                                                    )
                                                                    isShowPhotoPicker = true
                                                                },
                                                                modifier = Modifier.fillMaxWidth()
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            CenterCircularProgressIndicator()
                        }
                    }
                } else if (c != null) {
                    Box(
                        modifier = Modifier.padding(8.dp, 0.dp, 8.dp, 8.dp)
                    ) {
                        NotReadyToSignNoticeComponent({
                            signActivityStatus = ChaoxingSignActivityStatus.READY_TO_SIGN
                            isForSelf = true
                        }, onDismiss = {
                            signActivityStatus = ChaoxingSignActivityStatus.READY_TO_SIGN
                        }, isExpiredSign = c == ChaoxingSignActivityStatus.EXPIRED) {
                            navBack()
                        }
                        if (destination.startTime != null)
                            SignPotentialWarningTips(
                                destination.startTime,
                                destination.endTime,
                                destination.isLate,
                                isPadding = true
                            )
                    }
                } else {
                    CenterCircularProgressIndicator()
                }
            }
        }
    }
    }
}
