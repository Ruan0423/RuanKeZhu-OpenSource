package com.ruankezhu.app.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruankezhu.app.R
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import kotlin.math.PI
import kotlin.math.sin

enum class MonitorStatusKind {
    ACTIVE,
    WARNING,
    IDLE,
    ERROR
}

data class MonitorStatusItem(
    val label: String,
    val kind: MonitorStatusKind,
    val detail: String
)

@Composable
fun ChaoxingMonitorStatusCard(
    items: List<MonitorStatusItem>,
    onInfoClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLive = items.any { it.kind == MonitorStatusKind.ACTIVE }
    val radarColor = when {
        items.any { it.kind == MonitorStatusKind.ERROR } -> AppColors.Ember
        isLive -> AppColors.Jade
        items.any { it.kind == MonitorStatusKind.WARNING } -> AppColors.Ember
        else -> AppColors.Titanium
    }
    AppCard(
        modifier = modifier,
        padding = PaddingValues(0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            radarColor.copy(alpha = 0.07f),
                            Color.Transparent
                        )
                    )
                )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp, 12.dp)
            ) {
                MonitorRadar(
                    color = radarColor,
                    isLive = isLive,
                    modifier = Modifier.size(72.dp)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "学习通监听状态",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 22.sp,
                            color = AppColors.Ink
                        )
                        if (isLive) {
                            Spacer(modifier = Modifier.width(6.dp))
                            LiveIndicator(AppColors.Jade)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = onInfoClick,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_info),
                                contentDescription = "监听状态说明",
                                tint = AppColors.Titanium,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    items.forEach { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            MonitorStatusDot(item.kind)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                item.label,
                                fontSize = 13.sp,
                                color = AppColors.Ink,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                item.detail,
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                color = AppColors.Titanium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonitorRadar(
    color: Color,
    isLive: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "monitor-radar")
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing)),
        label = "radar-sweep"
    )
    val twinkle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
        label = "radar-twinkle"
    )
    val sweepAlpha = if (isLive) 0.5f else 0.16f
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    color.copy(alpha = if (isLive) 0.14f else 0.06f),
                    Color.Transparent
                ),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )
        drawCircle(
            color = color.copy(alpha = 0.22f),
            radius = radius,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = color.copy(alpha = 0.14f),
            radius = radius * 0.66f,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = color.copy(alpha = 0.12f),
            radius = radius * 0.36f,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
        rotate(degrees = sweepAngle, pivot = center) {
            drawCircle(
                brush = Brush.sweepGradient(
                    0f to color.copy(alpha = sweepAlpha),
                    62f / 360f to color.copy(alpha = sweepAlpha * 0.08f),
                    88f / 360f to Color.Transparent,
                    1f to Color.Transparent,
                    center = center
                ),
                radius = radius,
                center = center
            )
        }
        val blips = listOf(
            Offset(0.34f, -0.30f),
            Offset(-0.38f, 0.22f),
            Offset(0.30f, 0.40f)
        )
        blips.forEachIndexed { index, fraction ->
            val phase = (twinkle + index * 0.31f) % 1f
            val pulse = ((sin((phase * 2f * PI.toFloat()).toDouble()) + 1.0) / 2.0).toFloat()
            val alpha = 0.35f + 0.65f * pulse
            val dotCenter = Offset(
                center.x + fraction.x * radius,
                center.y + fraction.y * radius
            )
            drawCircle(
                color = color.copy(alpha = alpha * 0.16f),
                radius = 4.dp.toPx(),
                center = dotCenter
            )
            drawCircle(
                color = color.copy(alpha = alpha),
                radius = 1.6.dp.toPx(),
                center = dotCenter
            )
        }
    }
}

@Composable
private fun MonitorStatusDot(kind: MonitorStatusKind) {
    val color = statusColor(kind)
    val isAnimated = kind == MonitorStatusKind.ACTIVE || kind == MonitorStatusKind.WARNING
    val transition = rememberInfiniteTransition(label = "status-dot")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
        label = "status-ping"
    )
    Canvas(modifier = Modifier.size(16.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val dotRadius = 3.2.dp.toPx()
        if (isAnimated) {
            drawCircle(
                color = color.copy(alpha = (1f - progress) * 0.55f),
                radius = dotRadius * (1f + progress * 1.4f),
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )
        }
        drawCircle(
            color = color,
            radius = dotRadius,
            center = center
        )
    }
}

@Composable
private fun LiveIndicator(color: Color) {
    val transition = rememberInfiniteTransition(label = "live-indicator")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
        label = "live-ping"
    )
    Canvas(modifier = Modifier.size(10.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            color = color.copy(alpha = (1f - progress) * 0.6f),
            radius = 3.dp.toPx() * (0.6f + progress),
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = color,
            radius = 2.dp.toPx(),
            center = center
        )
    }
}


@Composable
private fun statusColor(kind: MonitorStatusKind): Color = when (kind) {
    MonitorStatusKind.ACTIVE -> AppColors.Jade
    MonitorStatusKind.WARNING -> AppColors.Ember
    MonitorStatusKind.IDLE -> AppColors.Titanium
    MonitorStatusKind.ERROR -> AppColors.Ember
}
