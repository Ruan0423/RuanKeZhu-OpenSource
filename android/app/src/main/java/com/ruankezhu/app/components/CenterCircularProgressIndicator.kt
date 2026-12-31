package com.ruankezhu.app.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ruankezhu.app.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds


@Composable
fun CenterCircularProgressIndicator(
    modifier: Modifier = Modifier,
    isDelay: Boolean = true,
    color: Color = AppColors.Ink,
    trackColor: Color = AppColors.Hair
) {
    var isShow by remember { mutableStateOf(isDelay.not()) }
    if (isDelay) {
        LaunchedEffect(Unit) {
            delay(500.milliseconds)
            isShow = true
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        if (isShow) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .then(modifier),
                color = color,
                trackColor = trackColor,
                strokeWidth = 3.dp
            )
        }
    }
}
