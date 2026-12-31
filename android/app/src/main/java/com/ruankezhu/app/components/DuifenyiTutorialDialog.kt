package com.ruankezhu.app.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.LargeTileShape

@Composable
fun DuifenyiTutorialDialog(onDismissRequest: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("对分易使用教程", fontWeight = FontWeight.SemiBold, color = AppColors.Ink) },
        text = {
            DfyDialogScrollColumn {
                DfyTipCard {
                    Text("支持范围", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "支持签到码签到、二维码签到、定位签到、汉字签到四种类型。使用对分易账号和密码登录。",
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
                DfySectionTitle("登录")
                DfyStep("1", "输入对分易账号和密码登录。登录成功后会自动读取课程列表并保存登录凭证。")
                DfySectionTitle("选择课程")
                DfyStep("2", "登录后点击「课程」下拉框，选择要监听的课程与班级，选择结果会保存在本地。")
                DfySectionTitle("手动签到")
                DfyStep("3", "在「签到码 / 二维码内容」中输入 4 位签到码直接签到；输入其他内容时按二维码参数处理。")
                DfyStep("4", "点击「查询当前签到」可查看当前签到类型与剩余时间；定位签到可点击「使用教室坐标签到」。")
                DfySectionTitle("实时监听")
                Text(
                    "开始监听后每 3~5 秒随机查询一次当前签到。首次检测到签到后，会等待设定的延迟秒数再自动签到，" +
                            "延迟可在本页设置（0~120 秒，默认 0 秒）。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                Text(
                    "自动签到支持签到码、二维码、定位、汉字四种类型；定位签到使用教室坐标并随机偏移。签到失败后 10 秒内不会重复尝试，" +
                            "10 秒后自动重试。遇到接口限流会静默 15 秒，网络异常会逐步退避。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                DfySectionTitle("云端挂载")
                Text(
                    "云端挂载由服务器常驻轮询签到，开启后可以直接关闭 App。服务端会持有并自动刷新登录凭证，" +
                            "重新打开 App 后会同步最新凭证。" +
                            "云端挂载与本地手动签到、查询、实时监听互斥，使用本地功能前请先停止云端挂载。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                DfyWarnCard {
                    Text("注意事项", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "1. 云端挂载需要先在「我的」页登录服务器账号。\n" +
                                "2. 对分易登录态与课程选择保存在本地，重新登录后需重新确认课程。\n" +
                                "3. 云端挂载运行期间请勿在本地签到或开启监听，避免登录凭证互相失效。\n" +
                                "4. 建议先用测试课程完整验证，确认能正常签到后再用于正式课堂。\n" +
                                "5. 使用本工具产生的后果自行承担。",
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest) { Text("我知道了", color = AppColors.Ink) }
        }
    )
}

@Composable
private fun DfyDialogScrollColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 460.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
    }
}

@Composable
private fun DfyStep(index: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            index,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.Ink,
            modifier = Modifier.width(20.dp)
        )
        Text(text, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@Composable
private fun DfySectionTitle(text: String) {
    Text(
        text,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = AppColors.Ink,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun DfyTipCard(content: @Composable () -> Unit) {
    Card(
        shape = LargeTileShape,
        colors = CardDefaults.cardColors(
            containerColor = AppColors.Tile
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            content()
        }
    }
}

@Composable
private fun DfyWarnCard(content: @Composable () -> Unit) {
    Card(
        shape = LargeTileShape,
        colors = CardDefaults.cardColors(
            containerColor = AppColors.EmberWash
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            content()
        }
    }
}
