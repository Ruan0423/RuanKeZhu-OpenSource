package com.ruankezhu.app.screen

import android.util.Log
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.api.ChaoxingIMHelper
import com.ruankezhu.app.components.NetworkExceptionComponent
import com.ruankezhu.app.entity.ChaoxingEasemobIMGroup
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.GlassCircleButton
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.InnerTileShape
import com.ruankezhu.app.ui.theme.InputShape
import com.ruankezhu.app.utilities.LocalImageLoader
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.utilities.snackbarReport

@Serializable
data class GroupListDestination(
    val isCloneSession: Boolean
)

@Composable
fun GroupListScreen(
    destination: GroupListDestination,
    navToGroupDetail: (GroupDetailDestination) -> Unit,
    navBack: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .padding(16.dp, 16.dp, 16.dp, 0.dp)
            .fillMaxSize()
    ) {
        val coroutineScope = rememberCoroutineScope()
        val context = LocalContext.current
        val snackbarHostState = LocalSnackbarHostState.current
        val hapticFeedback = LocalHapticFeedback.current
        var imGroupsInfo by rememberSaveable(
            stateSaver = Saver(
                save = { list ->
                    list?.let {
                        Json.encodeToString(
                            ListSerializer(ChaoxingEasemobIMGroup.serializer()),
                            it
                        )
                    }
                },
                restore = { value ->
                    Json.decodeFromString(
                        ListSerializer(ChaoxingEasemobIMGroup.serializer()),
                        value
                    )
                }
            )
        ) { mutableStateOf<List<ChaoxingEasemobIMGroup>?>(null) }
        var isFetchedFailure by remember { mutableStateOf<Result<*>?>(null) }
        val preferredGroupIds = remember { mutableStateListOf<String>() }

        LaunchedEffect(Unit) {
            isFetchedFailure = runCatching {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val datastoreData = context.chaoxingDataStore.data.first()
                        preferredGroupIds.addAll(datastoreData.preferGroupIdList)
                    }
                }
                if (imGroupsInfo == null)
                    imGroupsInfo = ChaoxingIMHelper.getEasemobIMGroups(
                        ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)!!,
                        ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)!!
                            .getIMConfig()
                    )
            }.onFailure {
                if (it is CancellationException) return@onFailure
                it.snackbarReport(
                    snackbarHostState,
                    coroutineScope,
                    "获取群列表失败",
                    hapticFeedback
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    navBack()
                }
                .padding(bottom = 8.dp)
        ) {
            GlassCircleButton(
                iconRes = R.drawable.ic_arrow_left,
                contentDescription = "返回",
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    navBack()
                },
                size = 40.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            InnerTile(
                modifier = Modifier.size(36.dp),
                padding = PaddingValues(8.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_users_round),
                    contentDescription = "群聊列表",
                    tint = AppColors.Ink,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                "当前正从群聊列表中查找签到",
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                color = AppColors.Ink
            )
        }
        Crossfade(isFetchedFailure) { v ->
            when {
                v == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                    ) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "此过程加载时间较久\n请耐心等待...",
                                color = AppColors.Titanium,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }

                v.isFailure -> {
                    NetworkExceptionComponent(v.exceptionOrNull()!!) {
                        coroutineScope.launch {
                            isFetchedFailure = runCatching {
                                imGroupsInfo = ChaoxingIMHelper.getEasemobIMGroups(
                                    ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)!!,
                                    ChaoxingHttpClient.getClientInstanceOrClone(destination.isCloneSession)!!
                                        .getIMConfig()
                                )
                            }.onFailure {
                                if (it is CancellationException) return@onFailure
                                it.snackbarReport(
                                    snackbarHostState,
                                    coroutineScope,
                                    "获取群列表失败",
                                    hapticFeedback
                                )
                            }

                        }
                        isFetchedFailure = null
                    }
                }

                imGroupsInfo!!.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.align(Alignment.Center)) {
                            Icon(
                                painterResource(R.drawable.ic_circle_question_mark),
                                null,
                                tint = AppColors.Titanium2
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "暂无课程，请检查登录的学习通账号是否正确。",
                                color = AppColors.Titanium
                            )
                        }
                    }
                }

                else -> {
                    var searchQuery by rememberSaveable { mutableStateOf("") }
                    val displayGroups =
                        (if (searchQuery.isBlank()) imGroupsInfo!!
                        else imGroupsInfo!!.filter {
                            it.chatName.contains(searchQuery, ignoreCase = true)
                        }).sortedByDescending { preferredGroupIds.contains(it.id) }
                    val groupedGroups = remember(displayGroups) {
                        displayGroups.groupBy { it.chatName }.values.toList()
                    }
                    val searchFieldColors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = AppColors.GlassFill,
                        unfocusedContainerColor = AppColors.GlassFill,
                        focusedBorderColor = AppColors.Ink,
                        unfocusedBorderColor = AppColors.Titanium2,
                        focusedTextColor = AppColors.Ink,
                        unfocusedTextColor = AppColors.Ink,
                        cursorColor = AppColors.Ink,
                        focusedLeadingIconColor = AppColors.Ink,
                        unfocusedLeadingIconColor = AppColors.Titanium,
                        focusedTrailingIconColor = AppColors.Titanium,
                        unfocusedTrailingIconColor = AppColors.Titanium,
                        focusedPlaceholderColor = AppColors.Titanium2,
                        unfocusedPlaceholderColor = AppColors.Titanium2
                    )
                    LazyColumn {
                        stickyHeader(key = "group_search") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Surface(
                                    color = AppColors.Air.copy(alpha = 0.92f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp, bottom = 3.dp),
                                        placeholder = { Text("搜索群聊名称") },
                                        leadingIcon = {
                                            Icon(
                                                painterResource(R.drawable.ic_search),
                                                contentDescription = "搜索"
                                            )
                                        },
                                        trailingIcon = {
                                            if (searchQuery.isNotEmpty()) {
                                                IconButton(onClick = {
                                                    hapticFeedback.performHapticFeedback(
                                                        HapticFeedbackType.ContextClick
                                                    )
                                                    searchQuery = ""
                                                }) {
                                                    Icon(
                                                        painterResource(R.drawable.ic_x),
                                                        contentDescription = "清除搜索"
                                                    )
                                                }
                                            }
                                        },
                                        singleLine = true,
                                        shape = InputShape,
                                        colors = searchFieldColors
                                    )
                                }
                            }
                        }
                        if (searchQuery.isNotBlank() && groupedGroups.isEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(vertical = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_circle_question_mark),
                                        null,
                                        tint = AppColors.Titanium2
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        "没有找到与“$searchQuery”匹配的群聊",
                                        color = AppColors.Titanium
                                    )
                                }
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(5.dp))
                        }
                        items(groupedGroups, key = {
                            it.first().chatName
                        }) { group ->
                            val item = group.first()
                            val isPreferred = preferredGroupIds.contains(item.id)
                            val starTint by animateColorAsState(
                                targetValue = if (isPreferred) AppColors.Jade else AppColors.Titanium2
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(
                                        placementSpec = spring(
                                            stiffness = Spring.StiffnessMediumLow,
                                            visibilityThreshold = IntOffset.VisibilityThreshold
                                        ),
                                        fadeInSpec = spring(
                                            stiffness = Spring.StiffnessMedium
                                        ),
                                        fadeOutSpec = spring(
                                            stiffness = Spring.StiffnessMedium
                                        )
                                    )
                            ) {
                                AppCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            navToGroupDetail(
                                                GroupDetailDestination(
                                                    group,
                                                    destination.isCloneSession
                                                )
                                            )
                                        },
                                    padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Start,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        GroupAvatar(imageUrl = item.imageUrl)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = item.chatName,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 16.sp,
                                                color = AppColors.Ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .padding(start = 12.dp)
                                                    .weight(1f, fill = false)
                                            )
                                            if (group.size > 1) {
                                                Text(
                                                    text = "(x${group.size})",
                                                    fontSize = 11.sp,
                                                    lineHeight = 14.sp,
                                                    color = AppColors.Titanium2,
                                                    modifier = Modifier.padding(start = 2.dp)
                                                )
                                            }
                                        }
                                        Icon(
                                            painterResource(R.drawable.ic_star_fill),
                                            contentDescription = if (isPreferred) "取消星标" else "星标置顶",
                                            tint = starTint,
                                            modifier = Modifier.clickable {
                                                hapticFeedback.performHapticFeedback(
                                                    HapticFeedbackType.ContextClick
                                                )
                                                coroutineScope.launch(Dispatchers.IO) {
                                                    if (isPreferred) {
                                                        context.chaoxingDataStore.updateData { dataStore ->
                                                            dataStore.toBuilder().apply {
                                                                val newList =
                                                                    preferGroupIdList.filterNot { it == item.id }
                                                                clearPreferGroupId()
                                                                addAllPreferGroupId(newList)
                                                            }.build()
                                                        }
                                                        preferredGroupIds.remove(item.id)
                                                    } else {
                                                        context.chaoxingDataStore.updateData {
                                                            it.toBuilder()
                                                                .addPreferGroupId(item.id)
                                                                .build()
                                                        }
                                                        preferredGroupIds.add(item.id)
                                                    }
                                                }
                                            })
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupAvatar(
    imageUrl: String?,
    size: Dp = 50.dp
) {
    val imageLoader = LocalImageLoader.current
    val shape = InnerTileShape
    var isLoadFailed by remember(imageUrl) { mutableStateOf(false) }
    val showPlaceholder = imageUrl.isNullOrBlank() || isLoadFailed
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(AppColors.Tile, shape)
            .then(
                if (showPlaceholder) Modifier.border(
                    1.dp,
                    AppColors.Titanium2,
                    shape
                ) else Modifier
            )
    ) {
        if (!showPlaceholder) {
            AsyncImage(
                model = imageUrl,
                modifier = Modifier.fillMaxSize(),
                imageLoader = imageLoader,
                contentDescription = null,
                contentScale = ContentScale.FillHeight,
                onError = {
                    Log.w(
                        "GroupListScreen",
                        "Error loading image: ${it.result}"
                    )
                    isLoadFailed = true
                }
            )
        }
    }
}

