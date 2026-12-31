package com.ruankezhu.app.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.ruankezhu.app.datastore.ChaoxingLocation
import com.ruankezhu.app.entity.ChaoxingLocationSignEntity
import com.ruankezhu.app.utilities.chaoxingDataStore
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.PillShape
import com.ruankezhu.app.ui.theme.PrimaryGlassButton

const val DONT_SAVE_NEARBY_DISTANCE = 500.0

fun ChaoxingLocationSignEntity.toChaoxingLocation(label: String = address): ChaoxingLocation {
    return ChaoxingLocation.newBuilder()
        .setAddress(address)
        .setLabel(label)
        .setLatitude(latitude)
        .setLongitude(longitude)
        .build()
}

fun ChaoxingLocation.toChaoxingLocationSignEntity(): ChaoxingLocationSignEntity {
    return ChaoxingLocationSignEntity(latitude, longitude, address)
}

@Composable
fun SaveFavoriteLocationDialog(
    location: ChaoxingLocationSignEntity,
    onDismiss: () -> Unit,
    onSaveToFavorite: (ChaoxingLocation) -> Unit = {},
    label: String? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    var labelInput by remember(location) {
        mutableStateOf(label?.takeIf { it.isNotBlank() } ?: location.address)
    }
    val trimmedLabel = labelInput.trim()
    SnackbarAlertDialog(
        onDismissRequest = {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
            onDismiss()
        },
        text = { _ ->
            Column {
                Text(
                    "位置：${location.address}",
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Ink
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    "经度: ${"%.5f".format(location.longitude)}，纬度: ${
                        "%.5f".format(location.latitude)
                    }",
                    fontSize = 12.sp,
                    color = AppColors.Titanium
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = labelInput,
                    onValueChange = { labelInput = it },
                    label = { Text("收藏标签") },
                    supportingText = { Text("仅用于本应用内显示，不会上传到学习通") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            PrimaryGlassButton(
                text = "是",
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                    val savedLocation = location.toChaoxingLocation(trimmedLabel)
                    coroutineScope.launch(Dispatchers.IO) {
                        context.chaoxingDataStore.updateData {
                            it.toBuilder().addLocations(savedLocation).build()
                        }
                    }
                    onSaveToFavorite(savedLocation)
                    onDismiss()
                },
                enabled = trimmedLabel.isNotBlank()
            )
        },
        dismissButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                        contentColor = AppColors.Titanium
                    ),
                    onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    coroutineScope.launch(Dispatchers.IO) {
                        context.chaoxingDataStore.updateData {
                            it.toBuilder()
                                .addDontSaveNearbyPosition(location.toChaoxingLocation(trimmedLabel.ifBlank { location.address }))
                                .build()
                        }
                    }
                    onDismiss()
                }) {
                    Text("此地点附近不再提醒")
                }
                OutlinedButton(
                    shape = PillShape,
                    border = BorderStroke(1.dp, AppColors.Hair),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AppColors.Ink),
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onDismiss()
                    }
                ) {
                    Text("否")
                }
            }
        },
        title = {
            Text("是否收藏刚才的签到位置？")
        }
    )
}
