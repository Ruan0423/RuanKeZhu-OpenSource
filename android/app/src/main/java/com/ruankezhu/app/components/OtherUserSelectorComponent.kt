package com.ruankezhu.app.components

import android.content.ClipboardManager
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingAccountHelper
import com.ruankezhu.app.api.ChaoxingFaceHelper
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.api.ChaoxingOtherUserHelper
import com.ruankezhu.app.api.ChaoxingOtherUserHelper.getSessionPuid
import com.ruankezhu.app.datastore.ChaoxingOtherUserSession
import com.ruankezhu.app.datastore.OtherUserTagType
import com.ruankezhu.app.entity.ChaoxingSignResult
import com.ruankezhu.app.entity.ChaoxingSignStatus
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.CardShape
import com.ruankezhu.app.ui.theme.GlassCircleButton
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton
import com.ruankezhu.app.ui.theme.SmallTileShape
import com.ruankezhu.app.screen.TAG_COLOR_UNSPECIFIED
import com.ruankezhu.app.utilities.FaceRecognitionData
import com.ruankezhu.app.utilities.FaceRecognitionImageStatus
import com.ruankezhu.app.utilities.LocalImageLoader
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.OnlyAppDevelopedMode
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.utilities.displaySnackbar
import com.ruankezhu.app.utilities.getThisOrCauseNetworkExceptionMessage
import com.ruankezhu.app.utilities.isDevelopedMode
import com.ruankezhu.app.utilities.reportIgnored
import com.ruankezhu.app.utilities.snackbarReport
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun OtherUserSelectorComponent(
    navToOtherUser: () -> Unit,
    signStatus: MutableList<ChaoxingSignStatus>,
    isCloneSession: Boolean,
    isCurrentAlreadySigned: Boolean,
    isSigning: MutableState<Boolean>,
    userSelections: SnapshotStateList<Boolean>,
    onRetrySignAction: suspend (index: Int, session: ChaoxingOtherUserSession, bypassChecking: Boolean) -> Result<ChaoxingSignResult>,
    hasSignRealtimeParameter: Boolean = false,
    userContent: @Composable ((index: Int) -> Unit)? = null,
    prefixTipsContent: @Composable (() -> Unit),
    suffixContent: @Composable (() -> Unit)? = null,
    faceRecognitionData: FaceRecognitionData? = null,
    onSignAction: (isSelf: Boolean, otherUserSessionList: List<ChaoxingOtherUserSession?>, indexList: List<Int>) -> Unit
) {
    LocalContext.current.let { context ->
        val signUserList = remember { mutableStateListOf<ChaoxingOtherUserSession>() }
        val hapticFeedback = LocalHapticFeedback.current
        val snackbarHost = LocalSnackbarHostState.current
        val coroutineScope = rememberCoroutineScope()
        var tagEntities by remember { mutableStateOf<List<OtherUserTagType>?>(null) }
        var tagContainedUserIndexList by remember { mutableStateOf<List<List<Int>>?>(null) }
        val tagClickState = remember { mutableListOf<MutableState<Boolean>>() }
        var selfPhoneNumber by remember { mutableStateOf<String?>(null) }
        var isIgnoreAllConsistentDeviceCodeComponents by remember { mutableStateOf(false) }
        var success by signStatus[0].isSuccess
        var ignoreExceptionUserIndex by remember {
            mutableStateOf<Pair<Int, ChaoxingOtherUserSession>?>(
                null
            )
        }
        var repairSessionIndex by remember { mutableStateOf<Int?>(null) }
        var repairedSessionForRetry by remember {
            mutableStateOf<Pair<Int, ChaoxingOtherUserSession>?>(
                null
            )
        }

        @OnlyAppDevelopedMode
        var inspectingFaceImagePhoneNumber by remember { mutableStateOf<String?>(null) }
        var inspectedFailedFaceImagePhoneNumber by remember { mutableStateOf<String?>(null) }

        @OnlyAppDevelopedMode
        var inspectedFaceImage by remember { mutableStateOf<Any?>(null) }

        @OnlyAppDevelopedMode
        var isSavingFaceImage by remember { mutableStateOf(false) }
        val imageLoader = LocalImageLoader.current
        val allSelected by remember(isCurrentAlreadySigned) {
            derivedStateOf {
                userSelections.subList(1, userSelections.size)
                    .all { it } && (isCurrentAlreadySigned || userSelections[0])
            }
        }
        if (repairSessionIndex != null) {
            SnackbarAlertDialog(onDismissRequest = {
                repairSessionIndex = null
                repairedSessionForRetry = null
            }, title = {
                Text("修复用户 ${signUserList[repairSessionIndex!!].name} 的登录状态")
            }, icon = {
                Icon(
                    painterResource(R.drawable.ic_wrench),
                    null,
                    tint = AppColors.Ink,
                    modifier = Modifier.size(40.dp)
                )
            }, text = { dialogSnackbarHost ->
                Column {
                    val pendingRetry = repairedSessionForRetry
                    if (pendingRetry != null) {
                        Text("用户 ${pendingRetry.second.name} 已成功修复，点击重试可重新发起签到。")
                        PrimaryGlassButton(
                            text = "重试",
                            onClick = {
                                val retry = repairedSessionForRetry ?: return@PrimaryGlassButton
                                repairedSessionForRetry = null
                                repairSessionIndex = null
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                                signStatus[retry.first + 1].retrying()
                                coroutineScope.launch {
                                    onRetrySignAction(retry.first, retry.second, false)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text("在最近一次的签到过程中检测到用户 ${signUserList[repairSessionIndex!!].name} 的登录状态异常，重新登录后可修复此问题。")
                        var password by remember { mutableStateOf("") }
                        OutlinedTextField(
                            value = signUserList[repairSessionIndex!!].phoneNumber,
                            onValueChange = { },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = false,
                            label = { Text("手机号") }
                        )
                        var isPasswordVisible by remember { mutableStateOf(false) }
                        var errorMessage by remember { mutableStateOf("") }
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("密码") },
                            visualTransformation = if (isPasswordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                            trailingIcon = {
                                Row {
                                    IconButton(onClick = {
                                        val clip =
                                            context.getSystemService(ClipboardManager::class.java)?.primaryClip
                                        val result = if (clip != null && clip.itemCount > 0) {
                                            clip.getItemAt(0).text
                                        } else {
                                            null
                                        }
                                        if (result.isNullOrEmpty()) {
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.Reject)
                                            Toast.makeText(
                                                context,
                                                "读取剪切板失败",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                                            password = result.toString()
                                            isPasswordVisible = true
                                        }
                                    }) {
                                        Icon(painterResource(R.drawable.ic_clipboard_copy), null)
                                    }
                                    IconButton(onClick = {
                                        isPasswordVisible = !isPasswordVisible
                                    }) {
                                        Icon(
                                            if (isPasswordVisible) painterResource(R.drawable.ic_eye) else painterResource(
                                                R.drawable.ic_eye_closed
                                            ), null
                                        )
                                    }
                                }
                            }
                        )
                        if (errorMessage.isNotBlank())
                            Text(
                                errorMessage,
                                color = AppColors.Ember,
                                modifier = Modifier.padding(0.dp, 4.dp)
                            )
                        PrimaryGlassButton(text = "重新登录", modifier = Modifier.fillMaxWidth(), onClick = {
                            coroutineScope.launch {
                                val sessionIndex = repairSessionIndex ?: return@launch
                                val sessionToRepair = signUserList[sessionIndex]
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        ChaoxingOtherUserHelper.repairOtherUserSession(
                                            context,
                                            sessionToRepair,
                                            password
                                        )
                                    }
                                }.onSuccess { repairedSession ->
                                    signUserList[sessionIndex] = repairedSession
                                    signStatus[sessionIndex + 1].isObsoleteSession.value = false
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                                    dialogSnackbarHost.displaySnackbar(
                                        "用户 ${repairedSession.name} 已成功修复",
                                        coroutineScope
                                    )
                                    if (hasSignRealtimeParameter) {
                                        repairedSessionForRetry =
                                            sessionIndex to repairedSession
                                    } else {
                                        repairSessionIndex = null
                                        signStatus[sessionIndex + 1].retrying()
                                        coroutineScope.launch {
                                            onRetrySignAction(
                                                sessionIndex,
                                                repairedSession,
                                                false
                                            )
                                        }
                                    }
                                }.onFailure {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Reject)
                                    it.reportIgnored()
                                    errorMessage = "登录失败：" +
                                            (it.getThisOrCauseNetworkExceptionMessage()
                                                ?: it.message
                                                ?: "未知错误")
                                }
                            }
                        })
                    }
                }
            }, confirmButton = {
                PrimaryGlassButton(text = "关闭", onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    repairSessionIndex = null
                    repairedSessionForRetry = null
                })
            })
        }

        if (ignoreExceptionUserIndex != null) {
            SnackbarAlertDialog(onDismissRequest = {
                ignoreExceptionUserIndex = null
            }, icon = {
                Icon(
                    painterResource(R.drawable.ic_refresh_rounded),
                    null,
                    tint = AppColors.Ink,
                    modifier = Modifier.size(40.dp)
                )
            }, text = {
                Text(buildAnnotatedString {
                    append("如安课助在签到前的检测中判断此用户不在签到班级或已签到过，因此拒绝了此次签到操作，")
                    withStyle(SpanStyle(color = AppColors.Ember)) {
                        append("此时直接重试签到依然会被同样的检测拒绝")
                    }
                    append("。\n如果你认为如安课助的判断存在问题，请点击【强制重试签到】按钮，如安课助会忽略所有应用内的判断条件，直接进行签到，")
                    withStyle(SpanStyle(color = AppColors.Ember)) {
                        append("但这会导致老师的已签名单中出现不在这个班级的学生，或产生重复的签到记录")
                    }
                    append("。")
                })
            }, confirmButton = {
                OutlinedButton(
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        ignoreExceptionUserIndex = null
                    },
                    shape = PillShape,
                    border = BorderStroke(1.dp, AppColors.Hair),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Ink)
                ) {
                    Text("关闭")
                }
            }, dismissButton = {
                var isIgnoreExceptionSigning by remember { mutableStateOf(false) }
                PrimaryGlassButton(
                    text = "强制重试签到",
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        coroutineScope.launch {
                            isIgnoreExceptionSigning = true
                            val data = ignoreExceptionUserIndex!!
                            ignoreExceptionUserIndex = null
                            signStatus[data.first + 1].retrying()
                            onRetrySignAction(
                                data.first,
                                data.second,
                                true
                            )
                            isIgnoreExceptionSigning = false
                        }
                    },
                    enabled = isIgnoreExceptionSigning.not()
                )
            })
        }

        @OnlyAppDevelopedMode if (isDevelopedMode && faceRecognitionData != null && inspectingFaceImagePhoneNumber != null) {
            val phoneNumber = inspectingFaceImagePhoneNumber!!
            SnackbarAlertDialog(onDismissRequest = {
                inspectingFaceImagePhoneNumber = null
            }, title = {
                Text("用户 $phoneNumber 的人脸识别照片")
            }, text = { localSnackbarHost ->
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        ChaoxingFaceHelper.storedFaceRecognitionImages.peekValue()
                            ?.get(phoneNumber).orEmpty()
                            .map { ChaoxingFaceHelper.getFaceImageFile(context, it.objectId) }
                    ) { image ->
                        AsyncImage(
                            model = image,
                            imageLoader = imageLoader,
                            contentDescription = "人脸识别照片",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(110.dp)
                                .aspectRatio(3f / 4f)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    inspectedFaceImage = image
                                },
                            onError = {
                                it.result.throwable.snackbarReport(
                                    localSnackbarHost,
                                    coroutineScope,
                                    "人脸识别照片加载失败",
                                    hapticFeedback
                                )
                            }
                        )
                    }
                }
            }, confirmButton = {
                PrimaryGlassButton(text = "关闭", onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    inspectingFaceImagePhoneNumber = null
                })
            })
        }

        inspectedFaceImage?.let { image ->
            val objectId = when (image) {
                is File -> image.nameWithoutExtension
                is String -> image.substringBefore("/origin").substringAfterLast("/")
                else -> image.toString()
            }
            SnackbarAlertDialog(onDismissRequest = {
                inspectedFaceImage = null
            }, title = {
                Text("人脸照片详情")
            }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AsyncImage(
                        model = image,
                        imageLoader = imageLoader,
                        contentDescription = "人脸识别照片大图",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(3f / 4f)
                    )
                    Text("图片ID: $objectId")
                }
            }, confirmButton = {
                PrimaryGlassButton(text = "关闭", onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    inspectedFaceImage = null
                })
            }, dismissButton = {
                val dialogSnackbarHost = LocalSnackbarHostState.current
                OutlinedButton(
                    enabled = isSavingFaceImage.not(),
                    shape = PillShape,
                    border = BorderStroke(1.dp, AppColors.Hair),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Ink),
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        coroutineScope.launch {
                            isSavingFaceImage = true
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    val bitmap: Bitmap = when (image) {
                                        is File -> BitmapFactory.decodeFile(image.absolutePath)
                                            ?: throw IllegalStateException("读取人脸照片失败")

                                        is String -> {
                                            val result = imageLoader.execute(
                                                ImageRequest.Builder(context).data(image).build()
                                            )
                                            (result as? SuccessResult)?.image?.toBitmap()
                                                ?: ChaoxingHttpClient.instance!!.newCall(
                                                    Request.Builder().url(image).build()
                                                ).execute().use { response ->
                                                    response.body.byteStream().use { stream ->
                                                        BitmapFactory.decodeStream(stream)
                                                            ?: throw IllegalStateException("读取人脸照片失败")
                                                    }
                                                }
                                        }

                                        else -> throw IllegalStateException("读取人脸照片失败")
                                    }
                                    val values = ContentValues().apply {
                                        put(
                                            MediaStore.Images.Media.DISPLAY_NAME,
                                            "face_$objectId.jpg"
                                        )
                                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                            put(
                                                MediaStore.Images.Media.RELATIVE_PATH,
                                                Environment.DIRECTORY_PICTURES
                                            )
                                            put(MediaStore.Images.Media.IS_PENDING, 1)
                                        }
                                    }
                                    val collection =
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                                            MediaStore.Images.Media.getContentUri(
                                                MediaStore.VOLUME_EXTERNAL_PRIMARY
                                            )
                                        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                                    val uri = context.contentResolver.insert(collection, values)
                                        ?: throw IllegalStateException("创建图片文件失败")
                                    context.contentResolver.openOutputStream(uri)?.use { out ->
                                        bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out)
                                    }
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                        values.clear()
                                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                                        context.contentResolver.update(uri, values, null, null)
                                    }
                                }
                            }.onSuccess {
                                dialogSnackbarHost.displaySnackbar(
                                    "人脸照片已保存到相册",
                                    coroutineScope
                                )
                            }.onFailure {
                                it.snackbarReport(
                                    dialogSnackbarHost,
                                    coroutineScope,
                                    "保存人脸照片失败",
                                    hapticFeedback
                                )
                            }
                            isSavingFaceImage = false
                        }
                    }
                ) { Text("保存") }
            })
        }

        if (faceRecognitionData != null) {
            inspectedFailedFaceImagePhoneNumber?.let { phoneNumber ->
                val info = faceRecognitionData.failedImageInfos[phoneNumber]
                val objectId = info?.first
                SnackbarAlertDialog(onDismissRequest = {
                    inspectedFailedFaceImagePhoneNumber = null
                }, title = {
                    Text("本次签到的人脸照片")
                }, text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AsyncImage(
                            model = info?.second
                                ?: objectId?.let {
                                    ChaoxingFaceHelper.getFaceImageFile(
                                        context,
                                        it
                                    )
                                },
                            imageLoader = imageLoader,
                            contentDescription = "本次签到人脸照片",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(3f / 4f)
                        )
                        Text("图片ID: ${objectId ?: "无"}")
                        val record = objectId?.let { id ->
                            ChaoxingFaceHelper.storedFaceRecognitionImages.peekValue()
                                ?.get(phoneNumber)?.firstOrNull { it.objectId == id }
                        }
                        Text("此前是否人脸识别失败过: ${if (record?.isFailureBefore == true) "是" else "否"}")
                        Text("使用次数: ${record?.useCount ?: 0}")
                    }
                }, confirmButton = {
                    PrimaryGlassButton(text = "关闭", onClick = {
                        inspectedFailedFaceImagePhoneNumber = null
                    })
                })
            }
        }

        fun updateTagClickState() {
            tagContainedUserIndexList?.forEachIndexed { tagIndex, userIndexList ->
                if (userIndexList.isNotEmpty() && tagIndex < tagClickState.size) {
                    val allChecked = userIndexList.all { userIndex ->
                        userSelections.getOrNull(userIndex + 1) == true
                    }
                    tagClickState[tagIndex].value = allChecked
                }
            }
        }

        var isDatastoreLoadReady by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) {
                val datastore = context.chaoxingDataStore.data.first()
                tagEntities = datastore.tagsLibraryList
                tagClickState.addAll(List(datastore.tagsLibraryList.size) {
                    mutableStateOf(
                        false
                    )
                })
                selfPhoneNumber = datastore.loginSession.phoneNumber
                isIgnoreAllConsistentDeviceCodeComponents =
                    datastore.preferences.isIgnoreAllConsistentDeviceCodeComponents
                val data = datastore.otherUsersList.filter {
                    it.phoneNumber != datastore.loginSession.phoneNumber
                }
                tagContainedUserIndexList = datastore.tagsLibraryList.map { tagEntity ->
                    buildList {
                        data.mapIndexed { index, otherUserSession ->
                            if (otherUserSession.tagsList.any { it == tagEntity.id })
                                add(index)
                        }
                    }
                }
                if (faceRecognitionData?.imageIconList?.value?.isEmpty() == true) {
                    faceRecognitionData.imageIconList.value = buildList {
                        add(
                            if (datastore.faceRecognitionConfiguresMap[datastore.loginSession.phoneNumber]?.imagesList?.isNotEmpty() == true)
                                mutableStateOf(FaceRecognitionImageStatus.HaveImage)
                            else mutableStateOf(FaceRecognitionImageStatus.NoImage)
                        )
                        data.forEach {
                            add(
                                if (datastore.faceRecognitionConfiguresMap[it.phoneNumber]?.imagesList?.isNotEmpty() == true)
                                    mutableStateOf(FaceRecognitionImageStatus.HaveImage)
                                else mutableStateOf(FaceRecognitionImageStatus.NoImage)
                            )
                        }
                    }
                }
                signStatus.addAll(Array(data.size) {
                    ChaoxingSignStatus(hapticFeedback)
                })
                userSelections.addAll(List(data.size) { false })
                signUserList.addAll(data.let { sessions ->
                    if (isCloneSession) {
                        val clonePhoneNumber =
                            ChaoxingHttpClient.cloneInstance?.phoneNumber
                        if (clonePhoneNumber != null) {
                            sessions.sortedBy { it.phoneNumber != clonePhoneNumber }
                        } else {
                            sessions
                        }
                    } else {
                        sessions
                    }
                })
            }
            isDatastoreLoadReady = true
            success = isCurrentAlreadySigned
            userSelections[0] = isCurrentAlreadySigned != true
        }
        val scrollState = rememberScrollState()
        val scrollViewportCoordinates = remember { mutableStateOf<LayoutCoordinates?>(null) }
        val userRowCoordinates = remember { mutableMapOf<Int, LayoutCoordinates>() }
        val density = LocalDensity.current
        val gapPx = remember { with(density) { 80.dp.toPx() } }
        val showFab by remember {
            derivedStateOf {
                scrollState.maxValue > 0 && scrollState.value < scrollState.maxValue - gapPx
            }
        }

        fun performSign() {
            if (!userSelections.any { it }) {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.Reject)
                snackbarHost.displaySnackbar("请选择要签到的用户", coroutineScope)
                return
            }
            if (signStatus.all { it.isSuccess.value == true }) {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.Reject)
                snackbarHost.displaySnackbar("所有用户均已签到", coroutineScope)
                return
            }
            val indexList = mutableListOf<Int>()
            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
            val isSelf = userSelections[0] && signStatus[0].isSuccess.value != true
            if (isSelf)
                indexList.add(0)
            val otherUserSessionList =
                signUserList.mapIndexed { index, chaoxingOtherUserSession ->
                    if (userSelections[index + 1] && signStatus[1 + index].isSuccess.value != true) {
                        indexList.add(index + 1)
                        chaoxingOtherUserSession
                    } else {
                        null
                    }
                }
            onSignAction(
                isSelf, otherUserSessionList, indexList
            )
            val targetCoordinates = indexList.firstOrNull()?.let(userRowCoordinates::get)
            val viewportCoordinates = scrollViewportCoordinates.value
            if (targetCoordinates != null && viewportCoordinates != null) {
                coroutineScope.launch {
                    val targetScrollPosition = (
                            scrollState.value + targetCoordinates.positionInRoot().y -
                                    viewportCoordinates.positionInRoot().y
                            ).roundToInt().coerceIn(0, scrollState.maxValue)
                    val scrollDistance = abs(targetScrollPosition - scrollState.value)
                    scrollState.animateScrollTo(
                        targetScrollPosition,
                        tween((300 + scrollDistance / 4).coerceIn(350, 900))
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(0f)
        ) {
            Column(
                modifier = Modifier
                    .padding(8.dp, 0.dp)
                    .verticalScroll(scrollState)
                    .onGloballyPositioned { scrollViewportCoordinates.value = it }
            ) {
                prefixTipsContent()

                AnimatedVisibility(
                    isDatastoreLoadReady && signUserList.size < 2,
                    enter = slideInVertically(tween(300), initialOffsetY = { -it }) + fadeIn(
                        tween(
                            300
                        )
                    ),
                    exit = slideOutVertically(tween(300), targetOffsetY = { it }) + fadeOut(
                        tween(
                            300
                        )
                    )
                ) {
                    Card(
                        onClick = {
                            hapticFeedback.performHapticFeedback(
                                HapticFeedbackType.ContextClick
                            )
                            navToOtherUser()
                        },
                        shape = CardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = AppColors.SurfaceWhite
                        ),
                        border = BorderStroke(0.8.dp, AppColors.Hair),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(0.dp, 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(14.dp, 12.dp)
                                .fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            InnerTile(
                                shape = SmallTileShape,
                                padding = PaddingValues(0.dp),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_lightbulb),
                                    contentDescription = "Help",
                                    tint = AppColors.Ink,
                                    modifier = Modifier
                                        .size(24.dp)
                                        .align(Alignment.Center)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                "如果你想给其他用户签到但还没有添加其他用户，可以点击此跳转至添加用户向导。",
                                color = AppColors.Ink,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                suffixContent?.invoke()
                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    "选择要签到的用户：",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = AppColors.Ink,
                    modifier = Modifier.padding(4.dp, 0.dp, 0.dp, 4.dp)
                )
                AppCard(
                    modifier = Modifier.padding(0.dp, 1.dp, 0.dp, 11.dp),
                    padding = PaddingValues(14.dp)
                ) {
                    Row {
                        if (tagEntities != null && tagContainedUserIndexList != null)
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.spacedBy((-8).dp)
                            ) {
                                FilterChip(
                                    selected = allSelected,
                                    onClick = {
                                        hapticFeedback.performHapticFeedback(
                                            HapticFeedbackType.ContextClick
                                        )
                                        val target = !allSelected
                                        if (!isCurrentAlreadySigned) {
                                            userSelections[0] = target
                                        }
                                        for (i in 1 until userSelections.size) {
                                            userSelections[i] = target
                                        }
                                        updateTagClickState()
                                    },
                                    label = {
                                        Text("全选")
                                    },
                                    leadingIcon = {
                                        Icon(
                                            painterResource(R.drawable.ic_list_checks),
                                            null,
                                            tint = AppColors.Titanium,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    border = BorderStroke(1.dp, AppColors.Hair)
                                )
                                if (tagEntities!!.isEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        AssistChip(onClick = {
                                            navToOtherUser()
                                        }, label = {
                                            Text("点击跳转添加标签...")
                                        }, leadingIcon = {
                                            Icon(
                                                painterResource(R.drawable.ic_tag_plus_outline),
                                                null,
                                                modifier = Modifier.size(16.dp),
                                                tint = AppColors.Titanium
                                            )
                                        }, border = BorderStroke(1.dp, AppColors.Hair))
                                    }
                                } else {
                                    tagEntities!!.forEachIndexed { index, type ->
                                        FilterChip(
                                            selected = tagClickState[index].value,
                                            onClick = {
                                                tagClickState[index].value =
                                                    !tagClickState[index].value
                                                hapticFeedback.performHapticFeedback(
                                                    HapticFeedbackType.ContextClick
                                                )
                                                tagContainedUserIndexList!![index].forEach { userIndex ->
                                                    if (userIndex + 1 < userSelections.size)
                                                        userSelections[userIndex + 1] =
                                                            tagClickState[index].value
                                                }
                                            },
                                            label = {
                                                Text(type.name)
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    painterResource(R.drawable.ic_tag),
                                                    null,
                                                    tint = if (type.color == TAG_COLOR_UNSPECIFIED) {
                                                        AppColors.Titanium
                                                    } else {
                                                        Color(type.color)
                                                    }, modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            border = BorderStroke(1.dp, AppColors.Hair)
                                        )
                                    }
                                }
                            }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .onGloballyPositioned { userRowCoordinates[0] = it }
                    ) {
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                            Checkbox(
                                checked = userSelections[0] && signStatus[0].isSuccess.value != true,
                                onCheckedChange = { isChecked ->
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    userSelections[0] = isChecked
                                },
                                enabled = (success == true).not(),
                                modifier = Modifier.padding(
                                    start = 3.dp,
                                    end = 14.dp,
                                    top = 11.dp,
                                    bottom = 11.dp
                                )
                            )
                        }
                        Row(modifier = Modifier.clickable((success == true).not()) {
                            hapticFeedback.performHapticFeedback(
                                HapticFeedbackType.ContextClick
                            )
                            userSelections[0] = userSelections[0].not()
                        }, verticalAlignment = Alignment.CenterVertically) {
                            var selfAvatarModel by remember {
                                mutableStateOf<Any?>(
                                    null
                                )
                            }
                            LaunchedEffect(ChaoxingHttpClient.instance!!.puid) {
                                selfAvatarModel = ChaoxingAccountHelper.getCachedAvatar(
                                    context,
                                    ChaoxingHttpClient.instance!!.puid.toString(),
                                    ChaoxingHttpClient.instance!!.userEntity.pic
                                )
                            }
                            AsyncImage(
                                model = selfAvatarModel,
                                imageLoader = imageLoader,
                                contentDescription = "头像",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(9.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "给自己签到",
                                        fontWeight = FontWeight.Bold,
                                        textDecoration = if (success != true) TextDecoration.None else TextDecoration.LineThrough
                                    )
                                    faceRecognitionData?.imageIconList?.value?.getOrNull(0)
                                        ?.let {
                                            Icon(
                                                painterResource(it.value.resId),
                                                null,
                                                modifier = Modifier
                                                    .padding(start = 4.dp)
                                                    .size(14.dp)
                                                    .clickable {
                                                        hapticFeedback.performHapticFeedback(
                                                            HapticFeedbackType.ContextClick
                                                        )
                                                        inspectingFaceImagePhoneNumber =
                                                            ChaoxingHttpClient.instance!!.phoneNumber
                                                    },
                                                tint = it.value.color.takeOrElse { AppColors.Jade }
                                            )
                                        }
                                    if (faceRecognitionData != null) {
                                        val selfPhone =
                                            ChaoxingHttpClient.instance!!.phoneNumber
                                        if (selfPhone in faceRecognitionData.failedPhoneNumbers) {
                                            Icon(
                                                painterResource(R.drawable.ic_user_square),
                                                contentDescription = "查看本次签到照片",
                                                tint = AppColors.Ember,
                                                modifier = Modifier
                                                    .padding(start = 4.dp)
                                                    .size(14.dp)
                                                    .clickable {
                                                        hapticFeedback.performHapticFeedback(
                                                            HapticFeedbackType.ContextClick
                                                        )
                                                        inspectedFailedFaceImagePhoneNumber =
                                                            selfPhone
                                                    }
                                            )
                                        }
                                    }
                                    if (signStatus[0].isCaptchaResolvedByModel.value) {
                                        Icon(
                                            painterResource(R.drawable.ic_brain_circuit),
                                            contentDescription = "验证码由模型自动识别",
                                            modifier = Modifier
                                                .padding(start = 4.dp)
                                                .size(14.dp),
                                            tint = AppColors.Jade
                                        )
                                    }
                                }
                                Text(
                                    "${ChaoxingHttpClient.instance?.name} ($selfPhoneNumber)",
                                    color = AppColors.Titanium2,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                userContent?.invoke(0)
                                signStatus[0].ResultCard()
                            }
                        }
                    }
                    signUserList.forEachIndexed { index, session ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .onGloballyPositioned { userRowCoordinates[index + 1] = it }
                        ) {
                            (1 + index).let { i ->
                                val successForOtherUser by signStatus[i].isSuccess
                                var isRetrying by remember { mutableStateOf(false) }
                                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                                    Checkbox(
                                        checked = userSelections[i] && signStatus[i].isSuccess.value != true,
                                        onCheckedChange = { isChecked ->
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            userSelections[i] = isChecked
                                            updateTagClickState()
                                        },
                                        enabled = (successForOtherUser == true).not(),
                                        modifier = Modifier.padding(
                                            start = 3.dp,
                                            end = 14.dp,
                                            top = 11.dp,
                                            bottom = 11.dp
                                        )
                                    )
                                }
                                Row(modifier = Modifier.clickable((successForOtherUser == true).not()) {
                                    hapticFeedback.performHapticFeedback(
                                        HapticFeedbackType.ContextClick
                                    )
                                    userSelections[i] = userSelections[i].not()
                                    updateTagClickState()
                                }, verticalAlignment = Alignment.CenterVertically) {
                                    var otherUserAvatarModel by remember {
                                        mutableStateOf<Any?>(
                                            null
                                        )
                                    }
                                    LaunchedEffect(session) {
                                        session.getSessionPuid(context)?.let { puid ->
                                            otherUserAvatarModel =
                                                ChaoxingAccountHelper.getCachedAvatar(
                                                    context,
                                                    puid.toString(),
                                                    ChaoxingAccountHelper.getAvatarUrl(puid)
                                                )
                                        }
                                    }
                                    AsyncImage(
                                        model = otherUserAvatarModel,
                                        imageLoader = imageLoader,
                                        contentDescription = "头像",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = session.name,
                                                color = if (session.isObsoleteSession || signStatus[i].isObsoleteSession.value) AppColors.Ember else AppColors.Ink,
                                                textDecoration = if (successForOtherUser != true) TextDecoration.None else TextDecoration.LineThrough
                                            )
                                            if (isCloneSession && ChaoxingHttpClient.cloneInstance?.phoneNumber == session.phoneNumber)
                                                Icon(
                                                    painterResource(R.drawable.ic_square_stack),
                                                    null,
                                                    tint = LocalContentColor.current,
                                                    modifier = Modifier
                                                        .padding(start = 4.dp)
                                                        .size(16.dp)
                                                )
                                            faceRecognitionData?.imageIconList?.value?.getOrNull(i)
                                                ?.let {
                                                    Icon(
                                                        painterResource(it.value.resId),
                                                        null,
                                                        modifier = Modifier
                                                            .padding(start = 4.dp)
                                                            .size(14.dp)
                                                            .clickable {
                                                                hapticFeedback.performHapticFeedback(
                                                                    HapticFeedbackType.ContextClick
                                                                )
                                                                inspectingFaceImagePhoneNumber =
                                                                    session.phoneNumber
                                                            },
                                                        tint = it.value.color.takeOrElse { AppColors.Jade }
                                                    )
                                                }
                                            if (!isIgnoreAllConsistentDeviceCodeComponents) {
                                                val isDeviceCodeDuplicated =
                                                    session.isDeviceCodeDuplicatedSignBefore
                                                val isDeviceInformationOutdated =
                                                    session.isNotRandomizedDeviceCode && !session.isEnhancedDeviceInformation
                                                Icon(
                                                    painterResource(
                                                        if (isDeviceCodeDuplicated) R.drawable.ic_tablet_smartphone_warning
                                                        else if (isDeviceInformationOutdated) R.drawable.ic_tablet_smartphone_info
                                                        else if (session.isNotRandomizedDeviceCode) R.drawable.ic_tablet_smartphone_check
                                                        else R.drawable.ic_tablet_smartphone_x
                                                    ),
                                                    contentDescription = if (isDeviceCodeDuplicated) "设备码重复签到后已回退为随机设备码"
                                                    else if (isDeviceInformationOutdated) "设备信息未同步，需要重新导入此用户以更新"
                                                    else if (session.isNotRandomizedDeviceCode) "已绑定统一设备码"
                                                    else "使用固定随机设备码",
                                                    modifier = Modifier
                                                        .padding(start = 4.dp)
                                                        .size(14.dp),
                                                    tint = when {
                                                        isDeviceCodeDuplicated -> AppColors.Ember
                                                        isDeviceInformationOutdated -> AppColors.Titanium
                                                        session.isNotRandomizedDeviceCode -> AppColors.Jade
                                                        else -> AppColors.Ember
                                                    }
                                                )
                                            }
                                            if (signStatus[i].isCaptchaResolvedByModel.value) {
                                                Icon(
                                                    painterResource(R.drawable.ic_brain_circuit),
                                                    contentDescription = "验证码由模型自动识别",
                                                    modifier = Modifier
                                                        .padding(start = 4.dp)
                                                        .size(14.dp),
                                                    tint = AppColors.Jade
                                                )
                                            }
                                        }
                                        if (faceRecognitionData != null && session.phoneNumber in faceRecognitionData.failedPhoneNumbers) {
                                            Icon(
                                                painterResource(R.drawable.ic_user_square),
                                                contentDescription = "查看本次签到照片",
                                                tint = AppColors.Ember,
                                                modifier = Modifier
                                                    .padding(start = 4.dp)
                                                    .size(14.dp)
                                                    .clickable {
                                                        hapticFeedback.performHapticFeedback(
                                                            HapticFeedbackType.ContextClick
                                                        )
                                                        inspectedFailedFaceImagePhoneNumber =
                                                            session.phoneNumber
                                                    }
                                            )
                                        }
                                        Text(
                                            session.phoneNumber,
                                            color = AppColors.Titanium2,
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (session.isObsoleteSession || signStatus[i].isObsoleteSession.value)
                                            IconButton(onClick = {
                                                hapticFeedback.performHapticFeedback(
                                                    HapticFeedbackType.ContextClick
                                                )
                                                repairSessionIndex = index
                                            }) {
                                                Icon(
                                                    painterResource(R.drawable.ic_triangle_alert),
                                                    null,
                                                    tint = AppColors.Ember,
                                                    modifier = Modifier
                                                        .size(24.dp)
                                                )
                                            }
                                        userContent?.invoke(1 + index)
                                        val isSessionObsolete =
                                            session.isObsoleteSession || signStatus[i].isObsoleteSession.value
                                        signStatus[i].ResultCard(
                                            onRetry = if (isSessionObsolete) null
                                            else ({
                                                if (signStatus[i].isBypassCheckingRequired) {
                                                    ignoreExceptionUserIndex = index to session
                                                } else if (isRetrying.not()) {
                                                    isRetrying = true
                                                    signStatus[i].retrying()
                                                    coroutineScope.launch {
                                                        runCatching {
                                                            onRetrySignAction(index, session, false)
                                                        }.also {
                                                            isRetrying = false
                                                        }
                                                    }
                                                }
                                            })
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                PrimaryGlassButton(
                    text = "签到",
                    onClick = { performSign() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = isSigning.value.not()
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            AnimatedVisibility(
                visible = showFab,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                GlassCircleButton(
                    iconRes = R.drawable.ic_clipboard_pen_line,
                    contentDescription = "签到",
                    onClick = {
                        if (isSigning.value.not())
                            performSign()
                    },
                    enabled = isSigning.value.not(),
                    size = 56.dp
                )
            }
        }
    }
}
