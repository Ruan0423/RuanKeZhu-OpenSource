package com.ruankezhu.app.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.ruankezhu.app.api.ChaoxingSignHelper
import com.ruankezhu.app.entity.ChaoxingSignActivityEntity
import com.ruankezhu.app.entity.SignDestination
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.SmallTileShape
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.isDevelopedMode


@Composable
fun CourseSignActivityColumnCard(
    activity: ChaoxingSignActivityEntity,
    getFormattedStartTime: (Long) -> String,
    isCloneSession: Boolean,
    isMerged: Boolean = false,
    onSignAction: (SignDestination) -> Unit
) {
    val isAvailable = remember(activity) { activity.status == 1 }
    val context = LocalContext.current
    val snackbarHost = LocalSnackbarHostState.current
    val hapticFeedback = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    ChaoxingSignHelper.getSignDestination(
                        context,
                        activity,
                        !isAvailable,
                        isCloneSession
                    )?.let {
                        onSignAction(it)
                    }
                }) {
            val currentTime = remember { System.currentTimeMillis() }
            BadgedBox(badge = {
                if (currentTime - activity.startTime <= 600000 && isAvailable) {
                    Box(contentAlignment = Alignment.Center) {
                        Badge(
                            containerColor = AppColors.Air,
                            modifier = Modifier
                                .size(16.dp)
                                .zIndex(0f)
                        )
                        Badge(
                            containerColor = AppColors.Ember,
                            modifier = Modifier
                                .size(10.dp)
                                .zIndex(10f)
                        )
                    }
                }
            }) {
                InnerTile(
                    shape = SmallTileShape,
                    padding = PaddingValues(0.dp),
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = ChaoxingSignHelper.getSignIcon(activity),
                        contentDescription = null,
                        tint = if (isAvailable) AppColors.Ink else AppColors.Titanium2,
                        modifier = Modifier
                            .size(22.dp)
                            .align(Alignment.Center)
                    )
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column {
                Text(activity.nameOne, fontWeight = FontWeight.SemiBold, color = AppColors.Ink)
                Text(
                    "开始时间：${getFormattedStartTime(activity.startTime)}",
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    color = AppColors.Titanium
                )
                Text(
                    "结束时间：${activity.nameFour.ifEmpty { "手动结束" }}",
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    color = AppColors.Titanium
                )
            }
        }
        if (isDevelopedMode)
            Text(
                if (isMerged) {
                    "activeId：${activity.id}, otherId：${activity.otherId},\nclassId：${activity.course.classId}"
                } else {
                    "activeId：${activity.id}, otherId：${activity.otherId}"
                },
                fontSize = 10.sp,
                lineHeight = 12.sp,
                color = AppColors.Titanium2,
                modifier = Modifier.padding(start = 52.dp)
            )
        Spacer(modifier = Modifier.height(16.dp))
    }
}