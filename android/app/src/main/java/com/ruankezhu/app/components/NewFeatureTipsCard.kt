package com.ruankezhu.app.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.ruankezhu.app.R
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors

@Composable
fun NewFeatureTipsCard(
    isDisplay: MutableState<Boolean>,
    tipsText: String,
    modifier: Modifier = Modifier,
    trailingAction: (@Composable () -> Unit)? = null,
    isAnimated: Boolean = true,
    onDismiss: suspend () -> Unit
) {
    NewFeatureTipsCard(
        isDisplay = isDisplay,
        tipsContent = {
            Text(
                tipsText,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = AppColors.Ink
            )
        },
        modifier = modifier,
        trailingAction = trailingAction,
        isAnimated = isAnimated,
        onDismiss = onDismiss
    )
}

@Composable
fun NewFeatureTipsCard(
    isDisplay: MutableState<Boolean>,
    tipsContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    trailingAction: (@Composable () -> Unit)? = null,
    isAnimated: Boolean = true,
    onDismiss: suspend () -> Unit
) {
    val hapticFeedback = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    AnimatedVisibility(
        isDisplay.value,
        enter = if (isAnimated) slideInVertically() + fadeIn() else EnterTransition.None,
        exit = slideOutVertically() + fadeOut()
    ) {
        Column {
            AppCard(
                modifier = modifier,
                padding = PaddingValues(0.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(
                        14.dp, 10.dp
                    )
                ) {
                    Icon(
                        painterResource(R.drawable.ic_sparkles),
                        null,
                        tint = AppColors.Jade,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        tipsContent()
                    }
                    if (trailingAction != null) {
                        trailingAction()
                    }
                    IconButton(
                        onClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                            coroutineScope.launch(Dispatchers.IO) {
                                onDismiss()
                            }
                            isDisplay.value = false
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_x),
                            contentDescription = "关闭提示",
                            tint = AppColors.Titanium
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
