package com.ruankezhu.app.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingActivityHelper
import com.ruankezhu.app.api.ChaoxingSignHelper
import com.ruankezhu.app.entity.ChaoxingSignOutEntity
import com.ruankezhu.app.entity.SignDestination
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.snackbarReport
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.CardShape
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.SmallTileShape
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SignOutRedirectTips(
    signoffData: ChaoxingSignOutEntity,
    onRedirect: (SignDestination) -> Unit
) {
    val hapticFeedback = LocalHapticFeedback.current
    val snackbarHostState = LocalSnackbarHostState.current
    with(signoffData) {
        val status = if (signInId != null) {
            ChaoxingActivityHelper.SignRedirectStatus.SIGN_OUT
        } else if (signOffPublishTime != null) {
            if (signOffId == null)
                ChaoxingActivityHelper.SignRedirectStatus.SIGN_IN_BUT_SIGN_OUT_UNPUBLISHED
            else ChaoxingActivityHelper.SignRedirectStatus.SIGN_IN_AND_SIGN_OUT_PUBLISHED
        } else {
            ChaoxingActivityHelper.SignRedirectStatus.COMMON
        }
        val coroutineScope = rememberCoroutineScope()
        if (status != ChaoxingActivityHelper.SignRedirectStatus.COMMON)
            Card(
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    coroutineScope.launch {
                        runCatching {
                            onRedirect(
                                ChaoxingSignHelper.getRedirectDestination(
                                    if (status == ChaoxingActivityHelper.SignRedirectStatus.SIGN_OUT) signInId!! else signOffId!!,
                                    classId,
                                    courseId
                                )
                            )
                        }.onFailure {
                            it.printStackTrace()
                            it.snackbarReport(
                                snackbarHostState,
                                coroutineScope,
                                "跳转失败",
                                hapticFeedback
                            )
                        }
                    }
                },
                enabled = status != ChaoxingActivityHelper.SignRedirectStatus.SIGN_IN_BUT_SIGN_OUT_UNPUBLISHED,
                shape = CardShape,
                colors = CardDefaults.cardColors(
                    containerColor = AppColors.SurfaceWhite,
                    disabledContainerColor = AppColors.Tile
                ),
                border = BorderStroke(0.8.dp, AppColors.Hair),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(2.dp, 6.dp)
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
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            painterResource(
                                if (status == ChaoxingActivityHelper.SignRedirectStatus.SIGN_OUT)
                                    R.drawable.ic_calendar_arrow_up else R.drawable.ic_calendar_arrow_down
                            ),
                            contentDescription = "Info",
                            tint = AppColors.Ember,
                            modifier = Modifier
                                .size(22.dp)
                                .align(Alignment.Center)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    val dateFormatter = remember {
                        SimpleDateFormat(
                            "yyyy-MM-dd HH:mm:ss",
                            Locale.getDefault()
                        )
                    }
                    Text(
                        when (status) {
                            ChaoxingActivityHelper.SignRedirectStatus.SIGN_OUT -> "这是一个签退活动，请确保已经签到了本签退活动的主签到活动。\n点击跳转到主签到活动进行签到。"
                            ChaoxingActivityHelper.SignRedirectStatus.SIGN_IN_AND_SIGN_OUT_PUBLISHED -> "此签到已发布签退活动。\n点击跳转到签退活动进行签退。"
                            ChaoxingActivityHelper.SignRedirectStatus.SIGN_IN_BUT_SIGN_OUT_UNPUBLISHED -> "此签到活动设置了签退活动，将在${
                                dateFormatter.format(Date(signOffPublishTime!!))
                            }发布，请发布后及时签退。"
                        }, color = AppColors.Ink,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.W500
                    )
                }
            }
    }
}