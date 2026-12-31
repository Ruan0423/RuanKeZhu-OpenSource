package com.ruankezhu.app.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.ruankezhu.app.R
import com.ruankezhu.app.api.ChaoxingDeviceInfoHelper
import com.ruankezhu.app.api.ChaoxingHttpClient
import com.ruankezhu.app.entity.ChaoxingClientInfo
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.CardShape
import com.ruankezhu.app.ui.theme.InnerTile
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.SmallTileShape
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.utilities.displaySnackbar
import com.ruankezhu.app.utilities.isDevelopedMode
import com.ruankezhu.app.utilities.snackbarReport

lateinit var chaoxingClientInfo: ChaoxingClientInfo

@Composable
private fun ClientOptionRow(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    isEnabled: Boolean,
    onSelect: () -> Unit
) {
    val hapticFeedback = LocalHapticFeedback.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        RadioButton(
            selected = isSelected,
            enabled = isEnabled,
            onClick = {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                onSelect()
            }
        )
        Column(
            modifier = Modifier
                .clickable(enabled = isEnabled) { onSelect() }
                .fillMaxWidth()
        ) {
            Text(title)
            Text(
                subtitle,
                fontSize = 12.sp,
                color = AppColors.Titanium,
                lineHeight = 16.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizeClientCard(onClose: (() -> Unit)? = null) {
    var isShowDialog by remember { mutableStateOf(false) }
    val hapticFeedback = LocalHapticFeedback.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    Card(
        onClick = {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
            isShowDialog = true
        },
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = AppColors.SurfaceWhite),
        border = BorderStroke(0.8.dp, AppColors.Hair),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InnerTile(
                shape = SmallTileShape,
                padding = PaddingValues(0.dp),
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_settings),
                    contentDescription = "settings",
                    modifier = Modifier
                        .size(24.dp)
                        .align(Alignment.Center),
                    tint = AppColors.Ink
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    "自定义学校单位和客户端",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = AppColors.Ink
                )
                Text(
                    "如果你在使用时出现课程列表不匹配或者学校使用的学习通是学校定制版，请点击修改成正确的配置，否则请勿修改此设置。",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = AppColors.Titanium
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
    if (isShowDialog) {
        val client = ChaoxingHttpClient.getClientInstanceOrClone()
        var selectedFid by remember(client) { mutableStateOf(client?.configuredFid) }
        var isSchoolExpanded by remember(client) { mutableStateOf(false) }
        var isSaving by remember { mutableStateOf(false) }
        var selectedOption by remember {
            mutableStateOf(chaoxingClientInfo.takeIf { !it.isCustom })
        }
        var customUserAgent by remember {
            mutableStateOf(
                if (selectedOption == null) chaoxingClientInfo.userAgentTemplate else ""
            )
        }
        var customPackageName by remember {
            mutableStateOf(
                if (selectedOption == null) chaoxingClientInfo.packageName
                else ChaoxingClientInfo.DEFAULT.packageName
            )
        }
        SnackbarAlertDialog(onDismissRequest = {
            if (!isSaving) {
                isShowDialog = false
                onClose?.invoke()
            }
        }, title = {
            Text("修改学校单位和客户端")
        }, text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (client != null) {
                    val schools = client.userEntity.fidList
                    ExposedDropdownMenuBox(
                        expanded = isSchoolExpanded,
                        onExpandedChange = { if (!isSaving) isSchoolExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = schools.firstOrNull { it.first == selectedFid }?.second
                                ?: "未选择学校单位",
                            onValueChange = {},
                            readOnly = true,
                            enabled = !isSaving && schools.isNotEmpty(),
                            label = { Text("学校单位") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(
                                    ExposedDropdownMenuAnchorType.PrimaryNotEditable,
                                    enabled = !isSaving && schools.isNotEmpty()
                                ),
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(isSchoolExpanded)
                            },
                            supportingText = if (isDevelopedMode) {
                                { Text("fid=$selectedFid", color = AppColors.Titanium2, fontSize = 11.sp) }
                            } else null
                        )
                        ExposedDropdownMenu(
                            expanded = isSchoolExpanded,
                            onDismissRequest = { isSchoolExpanded = false }
                        ) {
                            schools.forEach { (fid, name) ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(name)
                                            if (isDevelopedMode) {
                                                Text(
                                                    "fid=$fid",
                                                    color = AppColors.Titanium2,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        selectedFid = fid
                                        isSchoolExpanded = false
                                    },
                                    enabled = !isSaving,
                                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
                Text("如果你的学校使用了定制版的学习通，可以在这里选择对应的选项来模拟此客户端，或者输入完整的 UserAgent 来模拟其他版本的客户端。")
                Spacer(modifier = Modifier.height(16.dp))
                ChaoxingClientInfo.presets.forEach { info ->
                    ClientOptionRow(
                        title = info.displayName,
                        subtitle = info.packageName,
                        isSelected = selectedOption == info,
                        isEnabled = !isSaving,
                        onSelect = { selectedOption = info }
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    RadioButton(
                        selected = selectedOption == null,
                        enabled = !isSaving,
                        onClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                            selectedOption = null
                        }
                    )
                    Text(
                        "自定义 USER_AGENT", modifier = Modifier
                            .clickable(enabled = !isSaving) {
                                selectedOption = null
                            }
                            .fillMaxWidth())
                }
                if (selectedOption == null) {
                    OutlinedTextField(
                        value = customUserAgent,
                        enabled = !isSaving,
                        onValueChange = { customUserAgent = it },
                        label = { Text("输入自定义 UserAgent") },
                        isError = !ChaoxingDeviceInfoHelper.isValidUserAgent(customUserAgent),
                        supportingText = if (!ChaoxingDeviceInfoHelper.isValidUserAgent(customUserAgent)) {
                            { Text("UserAgent只能包含可打印ASCII字符") }
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace)
                    )
                    OutlinedTextField(
                        value = customPackageName,
                        enabled = !isSaving,
                        onValueChange = { customPackageName = it },
                        label = { Text("输入应用包名（可选）") },
                        placeholder = {
                            Text(ChaoxingClientInfo.DEFAULT.packageName)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace)
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painterResource(R.drawable.ic_triangle_alert),
                            contentDescription = "warning",
                            tint = AppColors.Ember
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "如果你不知道具体的UserAgent是什么，或者不知道什么是UserAgent时，请勿进行自定义操作，否则将无法正常签到。",
                            fontSize = 11.sp,
                            lineHeight = 13.sp
                        )
                    }
                }
            }
        }, confirmButton = {
            val snackbarHostState = LocalSnackbarHostState.current
            Button(
                shape = PillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.InkGlass,
                    contentColor = Color.White
                ),
                enabled = !isSaving &&
                        (selectedOption != null || ChaoxingDeviceInfoHelper.isValidUserAgent(customUserAgent)),
                onClick = {
                    if (isSaving) return@Button
                    if (selectedOption == null && !ChaoxingDeviceInfoHelper.isValidUserAgent(customUserAgent)) {
                        snackbarHostState.displaySnackbar(
                            "UserAgent只能包含可打印ASCII字符",
                            coroutineScope
                        )
                        return@Button
                    }
                    isSaving = true
                    isSchoolExpanded = false
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    val fidToSave = selectedFid
                    val userAgentPreference = selectedOption?.identity
                        ?: customUserAgent.ifBlank { ChaoxingClientInfo.DEFAULT.identity }
                    val packageNamePreference = customPackageName
                    coroutineScope.launch {
                        val result = runCatching {
                            if (client != null && fidToSave != null && fidToSave != client.configuredFid) {
                                client.updateConfiguredFid(context, fidToSave)
                            }
                            context.chaoxingDataStore.updateData { dataStore ->
                                dataStore.toBuilder().apply {
                                    preferences = preferences.toBuilder()
                                        .setCustomizedUserAgent(userAgentPreference)
                                        .setCustomizedPackageName(packageNamePreference)
                                        .build()
                                }.build()
                            }
                            chaoxingClientInfo = ChaoxingClientInfo.resolve(
                                userAgentPreference,
                                packageNamePreference
                            )
                        }
                        isSaving = false
                        result.getOrElse { exception ->
                            if (exception is CancellationException || exception is Error) {
                                throw exception
                            }
                            exception.snackbarReport(
                                snackbarHostState,
                                coroutineScope,
                                prefixTips = "保存学校单位和客户端失败",
                                hapticFeedback = hapticFeedback
                            )
                            return@launch
                        }
                        isShowDialog = false
                        onClose?.invoke()
                    }
                }
            ) {
                Text(if (isSaving) "保存中…" else "确定")
            }
        })
    }
}
