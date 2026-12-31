package com.ruankezhu.app.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.utilities.getThisOrCauseNetworkExceptionMessage
import com.ruankezhu.app.ui.theme.AirBackground
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton

@Composable
fun httpClientGuard(onNavigateBack: () -> Unit): ChaoxingHttpClient? {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var client by remember { mutableStateOf(ChaoxingHttpClient.instance) }
    var isRetrying by remember { mutableStateOf(false) }
    var retryFailure by remember { mutableStateOf<Throwable?>(null) }
    val currentClient = client ?: ChaoxingHttpClient.instance
    if (currentClient != null) return currentClient

    AirBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                InnerTile(
                    shape = CircleShape,
                    padding = PaddingValues(0.dp),
                    modifier = Modifier.size(84.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_wifi_off),
                        contentDescription = null,
                        modifier = Modifier
                            .size(36.dp)
                            .align(Alignment.Center),
                        tint = AppColors.Ink
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    "登录状态未就绪",
                    fontSize = 20.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = AppColors.Ink
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    retryFailure?.let {
                        it.getThisOrCauseNetworkExceptionMessage()
                            ?: it.localizedMessage
                            ?: "网络连接失败，请检查网络后重试。"
                    } ?: "网络连接失败或登录已过期，请检查网络后重试。",
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center,
                    color = AppColors.Titanium
                )
                Spacer(Modifier.height(20.dp))
                if (isRetrying) {
                    CircularProgressIndicator(color = AppColors.Ink)
                } else {
                    PrimaryGlassButton(text = "重试", onClick = {
                    coroutineScope.launch {
                        isRetrying = true
                        retryFailure = null
                        runCatching {
                            withContext(Dispatchers.IO) {
                                ChaoxingHttpClient.instance
                                    ?: ChaoxingHttpClient.loadFromDataStore(
                                        context.chaoxingDataStore.data.first(),
                                        context
                                    )
                            }
                        }.onSuccess {
                            client = it
                        }.onFailure {
                            if (it is CancellationException) throw it
                            retryFailure = it
                        }
                        isRetrying = false
                    }
                })
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onNavigateBack,
                    shape = PillShape,
                    border = BorderStroke(1.dp, AppColors.Hair),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Ink)
                ) {
                    Text("返回")
                }
            }
        }
        }
    }
    return null
}
