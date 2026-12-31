package com.ruankezhu.app.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ruankezhu.app.api.CloudMountApi
import kotlinx.serialization.Serializable

@Serializable
object MountSettingsDestination

@Composable
fun MountSettingsScreen() {
    var url by remember { mutableStateOf(CloudMountApi.baseUrl) }
    var token by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("云端挂载", style = MaterialTheme.typography.headlineMedium)
        Text("微助教和对分易可连接个人服务器。开启挂载会向该服务器发送对应平台的会话凭据，请只填写自己信任的 HTTPS 地址。")
        OutlinedTextField(url, { url = it }, label = { Text("服务器地址") }, singleLine = true)
        OutlinedTextField(token, { token = it }, label = { Text("挂载访问令牌") },
            singleLine = true, visualTransformation = PasswordVisualTransformation())
        Button(onClick = {
            if (CloudMountApi.configure(url, token)) {
                result = "已应用，返回签到页即可管理挂载。"
                token = ""
            } else result = "请检查 HTTPS 地址和令牌（至少 32 个字符）。"
        }) { Text("应用到本次运行") }
        TextButton(onClick = {
            CloudMountApi.disconnect()
            token = ""
            result = "已清除本机令牌。"
        }) { Text("清除令牌") }
        Text(result)
        Text("令牌仅保存在内存。退出应用或清除令牌不会停止服务器上的任务，请先在对应平台停止挂载。")
    }
}
