package com.ruankezhu.app.components

import androidx.annotation.DrawableRes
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruankezhu.app.R
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.CardShape
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.Orange
import com.ruankezhu.app.ui.theme.SmallTileShape

@Composable
fun CommonCardTip(
    @DrawableRes icon: Int,
    containerColor: Color,
    text: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    contentColor: Color = Color.White
) {
    val isWarning = containerColor == Orange || containerColor == AppColors.Ember
    val cardColor = when {
        isWarning -> AppColors.EmberWash
        containerColor == AppColors.Ink -> AppColors.Ink
        else -> AppColors.Tile
    }
    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = cardColor
        ),
        modifier = modifier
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
                    painterResource(icon),
                    contentDescription = "Warning",
                    tint = when {
                        isWarning -> AppColors.Ember
                        containerColor == AppColors.Ink -> Color.White
                        else -> AppColors.Titanium
                    },
                    modifier = Modifier
                        .size(22.dp)
                        .align(Alignment.Center)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            text()
        }
    }
}

@Composable
fun CommonCardTip(
    @DrawableRes icon: Int,
    containerColor: Color,
    text: String,
    modifier: Modifier = Modifier,
    contentColor: Color = Color.White
) = CommonCardTip(
    icon = icon,
    containerColor = containerColor,
    contentColor = contentColor,
    text = {
        Text(
            text,
            color = if (contentColor == Color.White) AppColors.Ink else contentColor,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.fillMaxWidth()
        )
    },
    modifier = modifier
)

@Composable
fun OldSignVersionWarningTips() = CommonCardTip(
    icon = R.drawable.ic_warning,
    containerColor = Orange,
    contentColor = Color.Black,
    text = "目前如安课助测试性的支持了旧版本的签到，可能存在各种问题。由于旧版本签到的样本不足，如果在使用期间遇到任何问题，请检查网络或稍后重试。"
)
