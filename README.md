<div align="center">
  <img src="desktop/icon/icon.png" width="92" alt="如安课助">
  <h1>如安课助 · RuanKeZhu</h1>
  <p><strong>一台电脑管多门网课，一部手机看课堂活动，自己的题库随课查。</strong></p>
  <p>桌面端 · 浏览器扩展 · Android · 个人云端挂载</p>
  <p>
    <a href="#快速开始">快速开始</a> ·
    <a href="desktop/README.md">桌面端教程</a> ·
    <a href="desktop/tikuadapter/README.md">自建题库</a> ·
    <a href="android/README.md">安卓端</a> ·
    <a href="server/README.md">挂载服务</a> ·
    <a href="#qq-交流群">QQ 交流群</a>
  </p>
</div>

如安课助是一套开源的网课学习与课堂活动助手。你可以在桌面端给学习通、智慧树等平台分别保存登录环境和课程计划，在课程页面选中题干查询自己的题库，出门后用安卓端查看课堂活动。

**无需注册如安课助账号，也能直接使用桌面端、扩展和安卓端。** 题库、AI 和云端挂载可以分别启用。只想管理课程，就从桌面端开始。

## 能帮你做什么

| 你的使用场景 | 如安课助能做的事 |
| --- | --- |
| 几个平台来回切，账号和进度容易混 | 每个平台首次打开时创建独立浏览器环境，分别管理登录状态、课程和定时计划 |
| 一门课有几十个视频、文档和章节 | 在支持的平台按章节连续学习，管理播放、静音、倍速和任务切换。遇到需要本人确认的步骤，按页面提示处理 |
| 做练习时想查自己的复习资料 | 在悬浮面板输入或划选题干，查看不同题库返回的候选答案。支持题库缓存、TikuAdapter 和自定义接口 |
| 需要 AI 辅助分析练习题 | 配置兼容 OpenAI Chat Completions 的模型，处理单选、多选、判断、填空。支持图片输入的模型还可接收题图 |
| 课程和签到分散在不同 App | 集中查看学习通、微助教、对分易的账号与活动，按平台选择本地监听、手动处理或个人挂载 |
| 想在手机上看电脑端的任务 | 使用桌面端的远程控制台配对手机浏览器，查看页面、切换标签页和管理任务。电脑需保持运行 |

### 桌面端界面预览

下图汇总了「刷课」和「自动签到」两个页面的入口。点击各平台卡片进入独立工作区。

<img src="desktop/docs/platforms.png" width="810" alt="桌面端五个课程平台和三个签到平台的入口预览">

### 平台支持

| 平台 | 课程与练习 | 课堂活动 |
| --- | --- | --- |
| 超星学习通 | 章节任务、视频、文档、作业与练习 | 课程活动、群聊提醒、普通、拍照、位置、手势、二维码和签到码，本地监听 |
| 智慧树 / 知到 | 共享课、翻转课、视频与章节练习 | — |
| 职教云、智慧职教 | 分别提供课程工作区，支持课程学习与任务管理 | — |
| 继续教育在线学习平台 | 进入未完成章节、保持播放，遇到人脸验证时暂停提醒 | — |
| 微助教 | — | 主页链接绑定、常用坐标、实时监听、个人挂载。二维码活动需本人扫码 |
| 对分易 | — | 课程与班级选择、签到码、二维码、位置、实时监听和个人挂载 |

浏览器扩展还包含中国大学 MOOC、雨课堂、U 校园、讯飞智课、易班优课和实验室安全学习等[平台脚本](desktop/packages/scripts/src/projects)。易班优课还可按需启用[内置的 466 条学生手册题库](desktop/README.md#题库与搜题)。不同平台支持的任务有所区别，以当前页面实际匹配到的脚本为准。

## 快速开始

当前仓库提供源码。根据使用场景选一条路径即可，三个目录无需一起部署。

| 我想先用 | 从哪里开始 | 需要准备 |
| --- | --- | --- |
| 课程管理、多浏览器、定时任务 | [桌面端](desktop/README.md) | Node.js、Corepack、Chrome 或 Edge |
| 在现有浏览器中使用悬浮工具 | [独立扩展](desktop/README.md#构建扩展) | 构建一次扩展，加载到浏览器 |
| 在手机上查看课堂活动 | [安卓端](android/README.md) | JDK 21、Android SDK 37、ARM64 手机 |
| 用自己积累的题目搜题 | [题库部署与配置](desktop/tikuadapter/README.md) | 独立运行的 TikuAdapter |
| 关闭客户端后继续微助教、对分易任务 | [个人挂载服务](server/README.md) | Go 1.22+、可访问的 HTTPS 地址 |

先获取源码，以下各节命令都从仓库根目录开始。

```bash
git clone https://github.com/Ruan0423/RuanKeZhu-OpenSource.git
cd RuanKeZhu-OpenSource
```

### 电脑上跑通第一门课

安装 Node.js 22.13+ 和 Corepack 后，在有图形界面的电脑上执行以下命令。两个工作区会分别使用各自锁定的 pnpm 版本。

```bash
cd desktop
corepack enable
pnpm install --frozen-lockfile
pnpm build:ext
cd honghueasystudy_desktop
pnpm install --frozen-lockfile
pnpm dev
```

1. 打开 **软件设置**，选择本机 Chrome 或 Edge 的可执行文件。
2. 回到 **刷课**，选择课程平台，在新建的独立浏览器中登录自己的教学平台账号。
3. 在 **自动刷课** 中选择课程，再点 **开始刷课**。第一次建议只选一门课，观察章节进度和页面悬浮面板。
4. 确认运行正常后，再按需配置定时任务。要使用桌面端的课程计划、自动程序和远程控制，请从桌面端启动浏览器。

> **第一次试用答题功能**，请在自己的练习环境中核对「通用 → 全局设置 → 答题完成后」。超星章节测试可选「不保存也不提交」。搜到答案不代表答案正确。

### 把自己的题库带进课程页面

已经在服务器上部署了 TikuAdapter？可以通过 SSH 将它转发到电脑本地，无需把题库管理页开放到公网。

```bash
# 在运行桌面端的电脑上执行，替换用户名和服务器地址，保持终端开启
ssh -N -o ExitOnForwardFailure=yes -L 127.0.0.1:8060:127.0.0.1:8060 user@your-server
```

题库和桌面端在同一台电脑时跳过转发。打开 **题库与 AI → 测试本地连接 → 添加本地题库 → 保存题库**，重启课程浏览器，在悬浮面板的 **在线搜题** 中查询已收录的题目。

默认预设只查本地库。想从零部署、导入配置、添加其他来源或排查空结果，请看 **[TikuAdapter 完整教程](desktop/tikuadapter/README.md)**。

<details>
<summary>查看题库配置面板</summary>

<img src="desktop/tikuadapter/panel.png" width="760" alt="添加本地题库、测试本地连接及保存题库按钮">

</details>

### 在安卓手机上使用

```bash
cd android
./gradlew :app:assembleDebug
```

Windows 使用 `gradlew.bat :app:assembleDebug`。将 `app/build/outputs/apk/debug/app-debug.apk` 安装到 Android 8.0 及以上的 ARM64 设备。打开「签到」选择平台，学习通直接登录，微助教按教程绑定主页链接，对分易登录后选择课程和班级。地图功能及正式签名见[安卓端说明](android/README.md)。

### 哪些功能需要服务器

- **本地使用**。课程管理、独立扩展与课堂本地监听无需自建后端。使用教学平台仍需网络连接。
- **题库与 AI**。TikuAdapter 管理题目和答案，AI 请求发往你填写的模型接口，两者独立配置。只想用本地资料时，不启用外部题库和 AI。
- **个人云端挂载**。[Go 服务](server/README.md)只负责微助教、对分易挂载。安卓端在「挂载配置」填写 HTTPS 地址和令牌，桌面端使用 [两个环境变量](desktop/README.md#可选的云端挂载)。关闭客户端不会停止已启动的任务，请在平台页面手动停止。

每个挂载实例仅供一人使用。请只连接自己信任的服务器，妥善保管平台会话与令牌。请遵守课程、考试及平台规则，只在获准的场景使用相关功能。

## 反馈与贡献

遇到平台改版或脚本失效，欢迎[提交 Issue](https://github.com/Ruan0423/RuanKeZhu-OpenSource/issues)。请附上操作系统、客户端、平台名称、复现步骤和脱敏截图。不要上传 Cookie、账号密码、题库数据库、API Key 或签名文件。

如果如安课助帮你省下了反复切换平台和整理配置的时间，欢迎点一个 **Star**，也欢迎贡献平台适配、题库模板和使用教程。

## QQ 交流群

**AI与技术交流分享 · 1098126345**。欢迎交流部署经验、反馈问题或分享改进。

<img src="QQqun.jpg" width="245" alt="AI与技术交流分享 QQ 群二维码，群号 1098126345">

## 项目来源与致谢

如安课助把课程脚本、桌面浏览器管理、安卓课堂助手和个人挂载服务整合在一起。不同模块的开发起点和参考资料各不相同。

| 模块 | 来源与贡献 |
| --- | --- |
| 桌面端、浏览器扩展 | 在 [鸿鹄易学 Honghu EasyStudy](https://github.com/HONGHUTECHNOLOGY/honghueasystudy) 基础上改编。早期脚本与答题框架可追溯到 [OCSJS](https://github.com/ocsjs/ocsjs)，保留原作者版权声明 |
| 安卓学习通模块 | 基于 [aquamarine5/ChaoxingSignFaker](https://github.com/aquamarine5/ChaoxingSignFaker) 改编，详见 [NOTICE](android/NOTICE) |
| 微助教与对分易 | 微助教接入参考了作者早期的 WZJ-Sign 实现。对分易 App 接口参考 [Cool-11/duifenyi-auto-sign](https://github.com/Cool-11/duifenyi-auto-sign) 的 v1.6.4 实现 |
| 题库适配 | 可选接入 [DokiDoki1103/tikuAdapter](https://github.com/DokiDoki1103/tikuAdapter)。本仓库提供桌面端配置和部署示例，题库程序及数据独立维护 |
| 三端整合 | 如安课助维护跨平台签到入口、桌面端统一答题配置、安卓挂载设置，以及独立的 Go 挂载服务 |

感谢上游作者和所有贡献者。桌面端沿用 [MIT](desktop/LICENSE)，安卓端与服务端分别沿用 [AGPL-3.0](android/LICENSE) 和 [AGPL-3.0](server/LICENSE)。第三方库、字体和其他资源遵循各自许可。
