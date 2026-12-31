<div align="center">
  <img src="desktop/icon/icon.png" width="88" alt="如安课助">
  <h1>如安课助 · RuanKeZhu</h1>
  <p>桌面课程管理 · 手机课堂活动 · 个人云端挂载</p>
  <a href="desktop/README.md">桌面端</a> · <a href="android/README.md">安卓端</a> · <a href="server/README.md">服务端</a>
</div>

## 从哪里开始

| 目录 | 主要功能 | 开发环境 |
| --- | --- | --- |
| [desktop](desktop/README.md) | 浏览器扩展、课程任务、题库与 AI 配置、桌面控制台 | Node.js、pnpm、Electron |
| [android](android/README.md) | 课堂活动、本地监听、位置收藏、挂载状态 | JDK 21、Android SDK 37、Kotlin |
| [server](server/README.md) | 微助教与对分易的任务启动、状态查询、停止和恢复 | Go 1.22+、SQLite |

```bash
git clone https://github.com/Ruan0423/RuanKeZhu-OpenSource.git
cd RuanKeZhu-OpenSource
```

桌面端与安卓端都可以独立运行，无需注册如安课助账号。涉及课程或课堂活动时，使用对应教学平台的账号登录。

## 可选的云端挂载

如果希望关闭客户端后仍保留微助教或对分易任务，可以部署个人挂载服务。学习通监听在本地运行。

1. 按[服务端文档](server/README.md)启动服务，确认健康检查通过，并配置 HTTPS。
2. 在安卓端的「挂载配置」中填写服务地址和访问令牌，或为桌面端设置 `RKZ_MOUNT_URL` 和 `RKZ_MOUNT_TOKEN`。
3. 在对应平台页面开启挂载。任务不再需要时，从同一页面停止。关闭客户端不会自动停止云端任务。

**一个服务实例仅供一人使用。** 挂载需要将平台会话凭据发送给服务器，持有令牌的人可以操作该实例中的全部任务。请使用自己控制的服务，勿在仓库、Issue 或群聊中分享令牌、Cookie、数据库或签名文件。

仅在取得授权的账号与课程中使用，并遵守所在机构和平台的规定。

## QQ 交流群

**AI与技术交流分享 · 1098126345**。欢迎交流部署经验、反馈问题或分享改进。

<img src="QQqun.jpg" width="260" alt="AI与技术交流分享 QQ 群二维码，群号 1098126345">

## 项目来源与致谢

如安课助在以下两个开源项目的基础上改编，感谢原作者及参与维护的贡献者。

- **桌面端**基于 [HONGHUTECHNOLOGY/honghueasystudy（鸿鹄易学）](https://github.com/HONGHUTECHNOLOGY/honghueasystudy) 改编，沿用 [MIT 许可](desktop/LICENSE)，保留原版权声明。
- **安卓端**基于 [aquamarine5/ChaoxingSignFaker](https://github.com/aquamarine5/ChaoxingSignFaker) 改编，沿用 [AGPL-3.0 许可](android/LICENSE)，详见 [NOTICE](android/NOTICE)。同源仓库中的[服务端](server/LICENSE)也沿用 AGPL-3.0。

第三方库、字体和资源按各自的许可使用。
