package com.ruankezhu.app.components

import android.Manifest
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baidu.location.BDAbstractLocationListener
import com.baidu.location.BDLocation
import com.baidu.location.LocationClient
import com.baidu.location.LocationClientOption
import com.baidu.mapapi.SDKInitializer
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import kotlinx.coroutines.launch
import com.ruankezhu.app.datastore.WzjsignSavedCoord
import com.ruankezhu.app.ui.theme.AppCard
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.InputShape
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton
import com.ruankezhu.app.ui.theme.StatusChip
import com.ruankezhu.app.ui.theme.StatusTone
import com.ruankezhu.app.utilities.LocalSnackbarHostState
import com.ruankezhu.app.utilities.displaySnackbar
import java.util.Locale

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun SimpleLocationCard(
    latitude: String,
    longitude: String,
    address: String,
    onLatitudeChange: (String) -> Unit,
    onLongitudeChange: (String) -> Unit,
    onAddressChange: (String) -> Unit,
    onLocationReceived: (Double, Double) -> Unit,
    onGeocode: () -> Unit,
    isGeocoding: Boolean,
    savedCoords: List<WzjsignSavedCoord>,
    selectedCoordId: Long,
    onSelectSavedCoord: (WzjsignSavedCoord) -> Unit,
    onSaveCoordinate: () -> Unit,
    onDeleteCoordinate: () -> Unit,
    isSavingCoordinate: Boolean,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true
) {
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    val snackbarHost = LocalSnackbarHostState.current
    val coroutineScope = rememberCoroutineScope()
    val currentOnLocationReceived = rememberUpdatedState(onLocationReceived)
    var isLocating by remember { mutableStateOf(false) }
    var isPendingPermission by remember { mutableStateOf(false) }
    var isMenuExpanded by remember { mutableStateOf(false) }
    val selectedCoord = savedCoords.firstOrNull { it.id == selectedCoordId }
    val locationPermissions = rememberMultiplePermissionsState(
        listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
    )
    val locationClient = remember {
        runCatching {
            SDKInitializer.setAgreePrivacy(context.applicationContext, true)
            if (!SDKInitializer.isInitialized()) SDKInitializer.initialize(context.applicationContext)
            LocationClient.setAgreePrivacy(true)
            LocationClient(context.applicationContext).apply {
                locOption = LocationClientOption().apply {
                    setCoorType("gcj02")
                    setFirstLocType(LocationClientOption.FirstLocType.SPEED_IN_FIRST_LOC)
                    setIsNeedAddress(false)
                    setOnceLocation(true)
                }
            }
        }.getOrNull()
    }

    fun requestLocation() {
        if (!isEnabled) return
        if (!locationPermissions.allPermissionsGranted) {
            isPendingPermission = true
            locationPermissions.launchMultiplePermissionRequest()
            return
        }
        val client = locationClient
        if (client == null) {
            snackbarHost.displaySnackbar("定位组件初始化失败", coroutineScope)
            return
        }
        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
        isLocating = true
        client.stop()
        client.start()
        client.requestLocation()
    }

    LaunchedEffect(locationPermissions.allPermissionsGranted) {
        if (isPendingPermission) {
            isPendingPermission = false
            if (locationPermissions.allPermissionsGranted) requestLocation()
            else snackbarHost.displaySnackbar("请授予定位权限后重试", coroutineScope)
        }
    }

    DisposableEffect(locationClient) {
        val listener = object : BDAbstractLocationListener() {
            override fun onReceiveLocation(location: BDLocation?) {
                locationClient?.stop()
                if (location == null || (location.latitude == 0.0 && location.longitude == 0.0)) {
                    isLocating = false
                    snackbarHost.displaySnackbar("获取当前位置失败，请重试", coroutineScope)
                    return
                }
                isLocating = false
                coroutineScope.launch {
                    currentOnLocationReceived.value(location.latitude, location.longitude)
                }
            }
        }
        locationClient?.registerLocationListener(listener)
        onDispose {
            locationClient?.unRegisterLocationListener(listener)
            locationClient?.stop()
        }
    }

    val isCoordinateSet = latitude.isNotBlank() && longitude.isNotBlank()
    val isSavedCoordSelected = selectedCoordId != 0L
    AppCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "签到位置",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Ink,
                    modifier = Modifier.weight(1f)
                )
                when {
                    isLocating -> StatusChip(text = "定位中", tone = StatusTone.Neutral)
                    isCoordinateSet -> StatusChip(text = "已设置", tone = StatusTone.Positive)
                    else -> StatusChip(text = "未设置", tone = StatusTone.Neutral)
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = address,
                    onValueChange = onAddressChange,
                    label = { Text("地点名称") },
                    singleLine = true,
                    enabled = isEnabled,
                    shape = InputShape,
                    colors = locationFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onGeocode()
                    },
                    enabled = isEnabled && !isGeocoding && address.isNotBlank(),
                    shape = PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.Ink,
                        contentColor = Color.White,
                        disabledContainerColor = AppColors.Titanium2.copy(alpha = 0.25f),
                        disabledContentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    if (isGeocoding) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Text("查坐标", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = latitude,
                    onValueChange = onLatitudeChange,
                    label = { Text("纬度") },
                    singleLine = true,
                    enabled = isEnabled,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = InputShape,
                    colors = locationFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = longitude,
                    onValueChange = onLongitudeChange,
                    label = { Text("经度") },
                    singleLine = true,
                    enabled = isEnabled,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = InputShape,
                    colors = locationFieldColors(),
                    modifier = Modifier.weight(1f)
                )
            }
            PrimaryGlassButton(
                text = if (isLocating) "正在获取当前位置" else "使用当前位置",
                onClick = { requestLocation() },
                enabled = isEnabled && !isLocating,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(min = 200.dp)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    OutlinedButton(
                        onClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                            isMenuExpanded = true
                        },
                        enabled = isEnabled && savedCoords.isNotEmpty(),
                        shape = InputShape,
                        border = BorderStroke(1.dp, AppColors.Titanium2.copy(alpha = 0.3f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = AppColors.Tile,
                            contentColor = AppColors.Ink,
                            disabledContentColor = AppColors.Titanium2
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            selectedCoord?.let { coordLabel(it) }
                                ?: if (savedCoords.isEmpty()) "暂无已保存坐标" else "选择已保存坐标",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    DropdownMenu(
                        expanded = isMenuExpanded,
                        onDismissRequest = { isMenuExpanded = false }
                    ) {
                        savedCoords.forEach { coord ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        coordLabel(coord),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                onClick = {
                                    isMenuExpanded = false
                                    onSelectSavedCoord(coord)
                                }
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                        onSaveCoordinate()
                    },
                    enabled = isEnabled && !isSavingCoordinate,
                    shape = PillShape,
                    border = BorderStroke(1.dp, AppColors.Titanium2.copy(alpha = 0.3f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AppColors.Ink,
                        disabledContentColor = AppColors.Titanium2
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text("保存", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                OutlinedButton(
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onDeleteCoordinate()
                    },
                    enabled = isEnabled && isSavedCoordSelected,
                    shape = PillShape,
                    border = BorderStroke(
                        1.dp,
                        if (isEnabled && isSavedCoordSelected) {
                            AppColors.Ember.copy(alpha = 0.3f)
                        } else {
                            AppColors.Titanium2.copy(alpha = 0.25f)
                        }
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AppColors.Ember,
                        disabledContentColor = AppColors.Titanium2
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text("删除", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
            if (isEnabled) {
                Text(
                    "GPS 签到时使用这里的经纬度；保存时用「地点名称」作为备注名。",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = AppColors.Titanium
                )
            }
        }
    }
}

@Composable
private fun locationFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AppColors.Ink,
    unfocusedBorderColor = AppColors.Titanium2.copy(alpha = 0.35f),
    disabledBorderColor = AppColors.Titanium2.copy(alpha = 0.2f),
    focusedContainerColor = AppColors.Tile,
    unfocusedContainerColor = AppColors.Tile,
    disabledContainerColor = AppColors.Tile,
    cursorColor = AppColors.Ink,
    focusedLabelColor = AppColors.Ink,
    unfocusedLabelColor = AppColors.Titanium,
    focusedTextColor = AppColors.Ink,
    unfocusedTextColor = AppColors.Ink,
    disabledTextColor = AppColors.Titanium
)

private fun coordLabel(coord: WzjsignSavedCoord): String {
    val position = String.format(
        Locale.US,
        "%.5f,%.5f",
        coord.latitude,
        coord.longitude
    )
    val label = coord.label.ifBlank { "未命名" }
    return "$label · $position"
}
