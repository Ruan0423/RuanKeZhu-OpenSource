package com.ruankezhu.app.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.utilities.LocalImageLoader
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.SmallTileShape

@Composable
fun CloneSessionTips(onExitCloning: () -> Unit) {
    val userEntity = ChaoxingHttpClient.cloneInstance?.userEntity
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp, 9.dp, 16.dp, 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InnerTile(
                shape = SmallTileShape,
                padding = PaddingValues(0.dp),
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_square_stack),
                    contentDescription = null,
                    tint = AppColors.Ink,
                    modifier = Modifier
                        .size(18.dp)
                        .align(Alignment.Center)
                )
            }
            AsyncImage(
                userEntity?.pic,
                imageLoader = LocalImageLoader.current,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(9.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "当前正在克隆的用户：",
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = AppColors.Titanium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row {
                    Text(
                        userEntity?.name ?: "未知用户",
                        color = AppColors.Ink,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Visible,
                        modifier = Modifier.alignByBaseline()
                    )
                    Text(
                        " (${userEntity?.fidList?.firstOrNull()?.second ?: "未知学校"})",
                        color = AppColors.Titanium2,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .alignByBaseline()
                    )
                }
            }
            OutlinedButton(
                onClick = onExitCloning,
                shape = PillShape,
                border = BorderStroke(1.dp, AppColors.Hair),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = AppColors.GlassFill,
                    contentColor = AppColors.Ink
                ),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Text(
                    "退出克隆",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        HorizontalDivider(modifier = Modifier.padding(12.dp, 0.dp), color = AppColors.Hair)
    }
}


@Composable
fun cloneSessionGuard(
    isCloneSession: Boolean,
    onCloneInvalid: () -> Unit
): Boolean {
    val context = LocalContext.current
    val isInvalid = isCloneSession && ChaoxingHttpClient.cloneInstance == null
    SideEffect(isInvalid) {
        if (isInvalid) {
            Toast.makeText(context, "克隆登录已失效，请重新进入克隆模式", Toast.LENGTH_SHORT).show()
            onCloneInvalid()
        }
    }
    return !isInvalid
}
