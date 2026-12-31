# 如安课助 · 安卓端

使用 Kotlin 和 Jetpack Compose 构建。支持查看学习通课堂活动、管理常用位置、使用本地监听，并可通过自建服务管理微助教与对分易挂载。

## 本地构建

安装 JDK 21 和 Android SDK Platform 37，设置 `ANDROID_HOME`，或在本目录的 `local.properties` 中设置 `sdk.dir`。当前面向 Android 8.0 及以上的 ARM64 设备。

```bash
cd android
./gradlew :app:assembleDebug
```

Windows 使用 `gradlew.bat`。调试包位于 `app/build/outputs/apk/debug/app-debug.apk`，使用本地调试签名，构建后不会自动上传。

## 连接自建服务

打开「挂载配置」，输入[个人挂载服务](../server/README.md)的 HTTPS 地址和 `MOUNT_TOKEN`，点击「应用到本次运行」。返回签到页，选择微助教或对分易管理任务。令牌仅保存在内存中，进程退出后需要重新输入。清除本机令牌不会停止云端任务。

## 可选的构建配置

将 `release.properties.example` 复制为 `release.properties`，按需设置以下内容。

| release.properties 字段 | 用途 |
| --- | --- |
| `serverBaseUrl` | 挂载设置页预填的 HTTPS 地址，默认是无效占位域名 |
| `baiduMapKey`、`tencentMapKey` | 按需申请地图 SDK 的客户端 Key，也可写入 local.properties |
| `versionCode`、`versionName` | 构建版本号和显示版本 |

地图服务需按提供方要求绑定包名 `com.ruankezhu.app` 和实际签名指纹。客户端配置会进入 APK，切勿写入挂载令牌或服务端主密钥。

## 正式签名

自行生成并妥善备份签名库，复制 `keystore.properties.example` 为 `keystore.properties`，填写路径、别名和口令。运行 `./gradlew :app:assembleRelease` 生成正式包。需要本地版本元数据时使用 `:app:publishApk`，输出位于 `app/build/outputs/release-artifacts/`。

本端改编自 [ChaoxingSignFaker](https://github.com/aquamarine5/ChaoxingSignFaker)，详见 [NOTICE](NOTICE) 与 [AGPL-3.0](LICENSE)。
