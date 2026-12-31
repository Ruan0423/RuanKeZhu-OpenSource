package com.ruankezhu.app.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruankezhu.app.R
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.LargeTileShape

@Composable
fun WzjsignTutorialDialog(
    onDismissRequest: () -> Unit,
    onOpenLinkGuide: () -> Unit,
    onOpenTestClassGuide: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("使用教程", fontWeight = FontWeight.SemiBold, color = AppColors.Ink) },
        text = {
            DialogScrollColumn {
                TutorialTipCard {
                    Text(
                        "首次使用必看",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "第一次使用请先用自己的账号创建一个测试课堂，在测试课堂里发起签到并完整测试一遍，确认能够正常签到后，再用于正式课堂。",
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    TextButton(onClick = onOpenTestClassGuide) {
                        Text("查看「创建测试课堂」步骤")
                    }
                }
                TutorialStep("1", "复制微助教主页链接，粘贴到输入框，点击「识别账号」。")
                TutorialStep("2", "可直接输入教室经纬度，也可以输入地点名称后点击「查坐标」自动获取。")
                TutorialStep("3", "需要 GPS 签到时确认经纬度；普通签到可不填写。")
                TutorialStep("4", "点击「开始监听」，显示「正在监听签到」后等待即可。")
                TutorialSectionTitle("实时监听与云端自动监听")
                Text(
                    "监听在本页面内每 10 秒检查一次签到，发现签到会自动提交；二维码签到会直接弹出二维码，请用微信扫码完成，或复制弹窗中的链接到微信打开。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                Text(
                    "云端挂载由自建服务器轮询。关闭 App 后任务仍可继续，重新打开本页即可查看状态。二维码签到需在现场扫码。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                TutorialWarnCard {
                    Text(
                        "注意",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "二维码签到不建议使用云端自动监听；二维码需要在现场用微信扫描，或复制弹窗中的链接到微信打开。",
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest) { Text("我知道了", color = AppColors.Ink) }
        },
        dismissButton = {
            TextButton(onClick = onOpenLinkGuide) { Text("获取主页链接方法", color = AppColors.Titanium) }
        }
    )
}

@Composable
fun WzjsignLinkGuideDialog(onDismissRequest: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("获取「微助教主页链接」", fontWeight = FontWeight.SemiBold, color = AppColors.Ink) },
        text = {
            DialogScrollColumn {
                TutorialSectionTitle("电脑端（推荐）")
                TutorialStep("1", "打开电脑微信，进入「微助教」服务号，点击菜单里的「全部」。")
                TutorialImage(R.drawable.tutorial_pc_step1)
                TutorialStep("2", "在打开的页面右上角点击「…」，选择「从浏览器打开」。")
                TutorialImage(R.drawable.tutorial_pc_step2)
                TutorialStep("3", "在浏览器里点击地址栏，复制整条链接（通常以 https://v18.teachermate.cn/ 开头）。")
                TutorialStep("4", "回到 App，把链接粘贴到「微助教主页链接」输入框，点击「识别账号」。")
                TutorialSectionTitle("手机端")
                TutorialStep("1", "打开微信「微助教」服务号，点击「全部」。")
                TutorialImage(R.drawable.tutorial_mobile_step1, Modifier.width(180.dp))
                TutorialStep("2", "页面开始加载时，在加载完成前快速点击右上角「…」再点「复制链接」。加载完成后该按钮会消失，手速要快。")
                TutorialImage(R.drawable.tutorial_mobile_step2, Modifier.width(180.dp))
                TutorialStep("3", "回到 App，把链接粘贴到输入框并识别账号。")
                TutorialWarnCard {
                    Text("注意事项", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "1. 复制后不要再进入微助教的任何页面，否则链接会失效、需要重新复制；链接有效期至少 4 小时。\n" +
                                "2. 签到成功前不要关闭页面。\n" +
                                "3. GPS 或普通签到在任意浏览器打开均可；二维码签到建议在微信内打开。\n" +
                                "4. 本方法仅供便利使用，存在一定失效概率，请勿过度依赖。",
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
fun WzjsignTestClassGuideDialog(onDismissRequest: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("创建自己的测试课堂", fontWeight = FontWeight.SemiBold, color = AppColors.Ink) },
        text = {
            DialogScrollColumn {
                TutorialTipCard {
                    Text("为什么建议先测试？", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "首次使用请先用自己的账号创建一个测试课堂，在测试课堂里发起签到并完整走一遍流程。确认能正常签到后，再用于正式课堂。",
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
                TutorialStep("1", "电脑浏览器打开 https://www.teachermate.com.cn/user-login ，微信扫码登录。默认是教师端，不会继承学生端的数据。")
                TutorialStep("2", "在课堂列表点击「添加课堂」。")
                TutorialStep("3", "随便填写课堂名称和时间，点击「保存」。")
                TutorialImage(R.drawable.tutorial_test_class_step2)
                TutorialStep("4", "进入刚创建的课堂，点击「签到」发起一次签到，然后回到 App 输入链接进行测试。")
                TutorialWarnCard {
                    Text("注意", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "测试完成后请及时停止监听或挂载，避免占用；确认测试课堂签到成功后再用于正式课堂。",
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
private fun DialogScrollColumn(content: @Composable ColumnScope.() -> Unit) {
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
private fun TutorialStep(index: String, text: String) {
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
private fun TutorialSectionTitle(text: String) {
    Text(
        text,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = AppColors.Ink,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun TutorialImage(@DrawableRes resourceId: Int, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(resourceId),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 240.dp)
    )
}

@Composable
private fun TutorialTipCard(content: @Composable () -> Unit) {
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
private fun TutorialWarnCard(content: @Composable () -> Unit) {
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
