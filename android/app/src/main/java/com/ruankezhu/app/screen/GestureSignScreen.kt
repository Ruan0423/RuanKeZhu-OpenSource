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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.github.ihsg.patternlocker.DefaultLockerNormalCellView
import com.github.ihsg.patternlocker.OnPatternChangeListener
import com.github.ihsg.patternlocker.PatternLockerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingCourseHelper
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.api.ChaoxingHttpRequesterPool
import com.ruankezhu.app.components.CaptchaHandlerDialog
import com.ruankezhu.app.components.CaptchaHandlerParams
import com.ruankezhu.app.components.CenterCircularProgressIndicator
import com.ruankezhu.app.components.CommonCardTip
import com.ruankezhu.app.components.GetLocationComponent
import com.ruankezhu.app.components.NetworkExceptionComponent
import com.ruankezhu.app.components.NewFeatureTipsCard
import com.ruankezhu.app.components.NotReadyToSignNoticeComponent
import com.ruankezhu.app.components.OldSignVersionWarningTips
import com.ruankezhu.app.components.OtherUserSelectorComponent
import com.ruankezhu.app.components.SignOutRedirectTips
import com.ruankezhu.app.components.SignPotentialWarningTips
import com.ruankezhu.app.components.cloneSessionGuard
import com.ruankezhu.app.components.httpClientGuard
import com.ruankezhu.app.components.toChaoxingLocationSignEntity
import com.ruankezhu.app.entity.ChaoxingLocationSignEntity
import com.ruankezhu.app.entity.ChaoxingSignActivityEntity
import com.ruankezhu.app.entity.ChaoxingSignActivityStatus
import com.ruankezhu.app.entity.ChaoxingSignOutEntity
import com.ruankezhu.app.entity.ChaoxingSignResult
import com.ruankezhu.app.entity.ChaoxingSignStatus
import com.ruankezhu.app.entity.SignDestination
import com.ruankezhu.app.signer.ChaoxingGestureSigner
import com.ruankezhu.app.signer.ChaoxingSignHandler
import com.ruankezhu.app.signer.ChaoxingSigner
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.utilities.displaySnackbar
import com.ruankezhu.app.utilities.saveSelectedLocation
import com.ruankezhu.app.utilities.snackbarReport
import com.ruankezhu.app.ui.theme.AirBackground
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.GlassPill
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.LargeTileShape
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton
import kotlin.time.Duration.Companion.milliseconds


@Serializable
data class GestureSignDestination(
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
        ): GestureSignDestination {
            return GestureSignDestination(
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
fun GestureSignScreen(
    destination: GestureSignDestination,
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
    var isWeChatSignForbidden by remember { mutableStateOf(false) }
    var isSignForOther by remember { mutableStateOf(false) }
    val signer = remember(client) {
        ChaoxingGestureSigner(
            client,
            destination
        )
    }
    var captchaValidateParams by remember {
        mutableStateOf<CaptchaHandlerParams<ChaoxingGestureSigner>>(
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
    var isMapRequired by remember { mutableStateOf(false) }
    val snackbarHost = LocalSnackbarHostState.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isFetchedFailure by remember { mutableStateOf<Result<*>?>(null) }
    val hapticFeedback = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        isFetchedFailure = runCatching {
            signoffData = if (destination.isCloneSession) {
                ChaoxingHttpClient.cloneInstance!!.let { client ->
                    ChaoxingGestureSigner(
                        client,
                        destination
                    ).let {
                        isWeChatSignForbidden =
                            it.getSignInfo().getInteger("openCheckWeChatFlag") == 1
                        signActivityStatus = it.preSign(context)
                        isMapRequired = it.isPositionRequired()
                        it.getGestureSignInfo()
                    }
                }
            } else {
                isWeChatSignForbidden =
                    signer.getSignInfo().getInteger("openCheckWeChatFlag") == 1
                signActivityStatus = signer.preSign(context)
                isMapRequired = signer.isPositionRequired()
                signer.getGestureSignInfo()
            }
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
    Crossfade(isFetchedFailure) { v ->
        if (v == null) {
            CenterCircularProgressIndicator()
        } else if (v.isFailure) {
            NetworkExceptionComponent(v.exceptionOrNull()!!) {
                coroutineScope.launch {
                    isFetchedFailure = runCatching {
                        signoffData = if (destination.isCloneSession) {
                            ChaoxingHttpClient.cloneInstance!!.let { client ->
                                ChaoxingGestureSigner(
                                    client,
                                    destination
                                ).let {
                                    isWeChatSignForbidden =
                                        it.getSignInfo().getInteger("openCheckWeChatFlag") == 1
                                    signActivityStatus = it.preSign(context)
                                    isMapRequired = it.isPositionRequired()
                                    it.getGestureSignInfo()
                                }
                            }
                        } else {
                            isWeChatSignForbidden =
                                signer.getSignInfo().getInteger("openCheckWeChatFlag") == 1
                            signActivityStatus = signer.preSign(context)
                            isMapRequired = signer.isPositionRequired()
                            signer.getGestureSignInfo()
                        }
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
                    var isCheckingStatus by remember { mutableStateOf(false) }
                    var text by remember { mutableStateOf("") }
                    val isDisplayAutoFetchGestureTips = remember { mutableStateOf(false) }
                    var locationData by remember { mutableStateOf<ChaoxingLocationSignEntity?>(null) }
                    LaunchedEffect(Unit) {
                        context.chaoxingDataStore.data.first().let { data ->
                            isDisplayAutoFetchGestureTips.value =
                                !data.learntTooltips.fetchGestureSignCodeDirectly
                            if (data.containsClassSelectedLocation(destination.classId)) {
                                locationData = data.getClassSelectedLocationOrThrow(
                                    destination.classId
                                ).toChaoxingLocationSignEntity()
                            }
                        }
                    }
                    var isMapGetting by remember { mutableStateOf(false) }
                    var pendingAutoSignAction by remember { mutableStateOf<(() -> Unit)?>(null) }
                    val signStatus = remember { mutableListOf(ChaoxingSignStatus(hapticFeedback)) }
                    val userSelections = remember { mutableStateListOf(isSignForOther.not()) }
                    val isSigning = remember { mutableStateOf(false) }
                    AnimatedVisibility(
                        isCheckingStatus.not(),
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
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            InnerTile(
                                shape = LargeTileShape,
                                padding = PaddingValues(14.dp)
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_pattern_locking),
                                    null,
                                    tint = AppColors.Ink,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                "请绘制签到图案",
                                color = AppColors.Ink,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 20.sp,
                                modifier = Modifier.padding(0.dp, 4.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            if (isWeChatSignForbidden) {
                                CommonCardTip(
                                    icon = R.drawable.ic_face_slightly_frowning,
                                    containerColor = AppColors.Ink,
                                    text = "新版本中获取手势签到图案的方法依赖于微信客户端，由于老师在发布签到时禁止了通过微信进行签到，故此签到仍然无法破解获取手势码。"
                                )
                            } else {
                                NewFeatureTipsCard(
                                    isDisplayAutoFetchGestureTips,
                                    tipsText = "在新版本中，我们破解了手势签到的签到图案，现在支持一键获取手势图案了！",
                                    modifier = Modifier.padding(12.dp, 0.dp)
                                ) {
                                    context.chaoxingDataStore.updateData {
                                        it.toBuilder().setLearntTooltips(
                                            it.learntTooltips.toBuilder()
                                                .setFetchGestureSignCodeDirectly(true)
                                                .build()
                                        ).build()
                                    }
                                }
                            }
                            if (destination.isOldSignVersion) {
                                CommonCardTip(
                                    icon = R.drawable.ic_face_slightly_smiling,
                                    containerColor = AppColors.Ink,
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                buildAnnotatedString {
                                                    append("对于学习通的部分老版本签到，可以不绘制手势，点击")
                                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                                        append("绕过")
                                                    }
                                                    append("按钮以直接进行签到")
                                                },
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp,
                                                fontWeight = FontWeight.W500,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            GlassPill(
                                                modifier = Modifier
                                                    .clip(PillShape)
                                                    .clickable {
                                                        text = ""
                                                        isCheckingStatus = true
                                                    },
                                                padding = PaddingValues(
                                                    horizontal = 14.dp,
                                                    vertical = 8.dp
                                                )
                                            ) {
                                                Text(
                                                    "绕过",
                                                    color = AppColors.Ink,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            AppCard(padding = PaddingValues(16.dp)) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                val patternLockerView = remember {
                                    PatternLockerView(context).apply {
                                        (normalCellView as? DefaultLockerNormalCellView?)?.let {
                                            it.styleDecorator.lineWidth = 15f
                                            it.styleDecorator.normalColor = AppColors.Titanium2.toArgb()
                                            it.styleDecorator.hitColor = AppColors.Ink.toArgb()
                                        }
                                        setOnPatternChangedListener(object :
                                            OnPatternChangeListener {
                                            override fun onChange(
                                                view: PatternLockerView,
                                                hitIndexList: List<Int>
                                            ) {
                                                hapticFeedback.performHapticFeedback(
                                                    HapticFeedbackType.SegmentFrequentTick
                                                )
                                            }

                                            override fun onClear(view: PatternLockerView) {
                                                view.updateStatus(false)
                                            }

                                            override fun onComplete(
                                                view: PatternLockerView,
                                                hitIndexList: List<Int>
                                            ) {
                                                val currentGestureOrderCode =
                                                    hitIndexList.joinToString("") { (it + 1).toString() }
                                                coroutineScope.launch {
                                                    runCatching {
                                                        if (signer.checkSignGesture(
                                                                currentGestureOrderCode
                                                            )
                                                        ) {
                                                            hapticFeedback.performHapticFeedback(
                                                                HapticFeedbackType.Confirm
                                                            )
                                                            text = currentGestureOrderCode
                                                            isCheckingStatus = true
                                                            snackbarHost.displaySnackbar(
                                                                "签到码验证成功",
                                                                coroutineScope
                                                            )
                                                        } else {
                                                            hapticFeedback.performHapticFeedback(
                                                                HapticFeedbackType.Reject
                                                            )
                                                            snackbarHost.displaySnackbar(
                                                                "签到码错误，请重新输入",
                                                                coroutineScope
                                                            )
                                                            view.updateStatus(true)
                                                            coroutineScope.launch {
                                                                delay(600.milliseconds)
                                                                view.clearHitState()
                                                            }
                                                        }
                                                    }.onFailure {
                                                        it.snackbarReport(
                                                            snackbarHost,
                                                            coroutineScope,
                                                            "签到码验证失败",
                                                            hapticFeedback
                                                        )
                                                        view.updateStatus(true)
                                                    }
                                                }
                                            }

                                            override fun onStart(view: PatternLockerView) {
                                                view.updateStatus(false)
                                            }
                                        })
                                    }
                                }
                                AndroidView(
                                    {
                                        patternLockerView
                                    }, modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                ) { view ->
                                    view.requestLayout()
                                }
                                if (!isWeChatSignForbidden) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    PrimaryGlassButton(
                                        text = "自动获取手势图案",
                                        onClick = {
                                            coroutineScope.launch {
                                                runCatching {
                                                    text = signer.getGestureSignCode()
                                                    hapticFeedback.performHapticFeedback(
                                                        HapticFeedbackType.Confirm
                                                    )
                                                    isCheckingStatus = true
                                                    snackbarHost.displaySnackbar(
                                                        "手势图案获取成功",
                                                        coroutineScope
                                                    )
                                                }.onFailure {
                                                    it.snackbarReport(
                                                        snackbarHost,
                                                        coroutineScope,
                                                        "获取手势图案失败",
                                                        hapticFeedback
                                                    )
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                            }
                        }
                    }
                    val signHandler = remember {
                        ChaoxingSignHandler<String>(
                            context = context, userSelections = userSelections,
                            signStatus = signStatus,
                            onSelfSigning = { value ->
                                runCatching {
                                    if (signer.sign(value, locationData)) {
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
                                            locationData,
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
                                    if (it is ChaoxingSigner.WrongPositionException &&
                                        it.isAlreadyDisabledRandomizedLocation
                                    ) locationData = null
                                }
                            }, onOtherUserSigning = { value, session, bypassChecking, _ ->
                                runCatching {
                                    ChaoxingHttpRequesterPool.getRequester(
                                        context,
                                        session.phoneNumber
                                    )
                                        .let { client ->
                                            ChaoxingGestureSigner(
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
                                                if (sign(value, locationData)) {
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
                                                        locationData,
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
                                    if (it is ChaoxingSigner.WrongPositionException &&
                                        it.isAlreadyDisabledRandomizedLocation
                                    ) locationData = null
                                }
                            },
                            onSigningFinished = { _, _, _ ->
                                locationData?.saveSelectedLocation(
                                    context, destination.classId, coroutineScope
                                ) {
                                    locationData = it
                                }
                            }, onAllSigningFinished = { _ ->
                                isSigning.value = false
                            }, destination = destination
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(0f)
                    ) {
                        Column(modifier = Modifier.padding(8.dp, 4.dp, 8.dp, 0.dp)) {
                            OtherUserSelectorComponent(
                                navToOtherUser = { navToOtherUserDestination() },
                                signStatus = signStatus,
                                isCurrentAlreadySigned = isSignForOther,
                                userSelections = userSelections,
                                isCloneSession = destination.isCloneSession,
                                isSigning = isSigning,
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
                                    if (isMapRequired) {
                                        InnerTile(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(0.dp, 6.dp),
                                            padding = PaddingValues(12.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        "签到位置：",
                                                        color = AppColors.Titanium,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                    Text(
                                                        locationData?.address ?: "尚未选择位置",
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
                                                            isMapGetting = true
                                                        },
                                                    padding = PaddingValues(
                                                        horizontal = 12.dp,
                                                        vertical = 8.dp
                                                    )
                                                ) {
                                                    Text(
                                                        if (locationData == null) "选择位置" else "重新获取位置",
                                                        color = AppColors.Ink,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }, onRetrySignAction = { index, session, bypassChecking ->
                                    signHandler.retryOtherUserSigning(
                                        session,
                                        index,
                                        bypassChecking,
                                        hapticFeedback,
                                        coroutineScope,
                                        snackbarHost
                                    ).onFailure {
                                        if (it is ChaoxingSigner.WrongPositionException &&
                                            it.isAlreadyDisabledRandomizedLocation
                                        ) locationData = null
                                    }
                                }
                            ) { isSelf, otherUserSessionList, _ ->
                                if (!isCheckingStatus) {
                                    coroutineScope.launch {
                                        snackbarHost.currentSnackbarData?.dismiss()
                                        snackbarHost.showSnackbar(
                                            "请先输入正确的图案签到码",
                                            withDismissAction = true
                                        )
                                    }
                                    return@OtherUserSelectorComponent
                                }
                                if (isMapRequired && locationData == null) {
                                    pendingAutoSignAction = {
                                        isSigning.value = true
                                        signHandler.startSigning(
                                            text,
                                            isSelf,
                                            otherUserSessionList,
                                            hapticFeedback,
                                            coroutineScope,
                                            snackbarHost
                                        )
                                    }
                                    isMapGetting = true
                                    return@OtherUserSelectorComponent
                                }
                                isSigning.value = true
                                signHandler.startSigning(
                                    text,
                                    isSelf,
                                    otherUserSessionList,
                                    hapticFeedback,
                                    coroutineScope,
                                    snackbarHost
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(1f)
                        ) {
                            AnimatedVisibility(
                                isMapGetting,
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
                                GetLocationComponent(
                                    classId = destination.classId,
                                    confirmButtonText = {
                                        Text("设置")
                                    }) {
                                    isMapGetting = false
                                    locationData = it
                                    pendingAutoSignAction?.invoke()
                                    pendingAutoSignAction = null
                                }
                                BackHandler(isMapGetting) {
                                    pendingAutoSignAction = null
                                    isSigning.value = false
                                    isMapGetting = false
                                }
                            }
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
