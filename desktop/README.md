# 如安课助 · 桌面端

桌面端由浏览器扩展和 Electron 应用组成。扩展负责在课程页面显示工具面板，桌面应用负责管理浏览器、课程任务、题库和 AI 配置。两者可以分开开发。

[首次启动](#首次启动) · [题库与搜题](#题库与搜题) · [AI 配置](#配置-ai) · [自建题库教程](tikuadapter/README.md) · [项目首页](../README.md)

| 位置 | 内容 |
| --- | --- |
| `packages/` | 扩展核心、平台脚本和共享工具 |
| `extension/` | 扩展清单、入口及本地生成的脚本 |
| `honghueasystudy_desktop/packages/` | Electron 主进程、桌面界面、远程控制台和共享接口 |
| [tikuadapter/](tikuadapter/README.md) | 题库部署说明、SQLite 配置与 systemd 服务模板 |
| `website/` | 语言包和静态资源 |

## 构建扩展

建议使用 Node.js 22.13+ 和 Corepack。两个工作区分别锁定 pnpm 11 和 10，在各自目录执行安装命令。

```bash
cd desktop
corepack enable
pnpm install --frozen-lockfile
pnpm build:ext
```

在 Chromium 系浏览器的扩展管理页启用开发者模式，选择「加载已解压的扩展程序」，指向本目录下的 `extension/`。构建会重新生成桥接密钥和脚本，改动扩展后请重新构建并刷新扩展。

## 启动桌面应用

完成上一步后，在 `desktop/` 下执行以下命令。首次安装可能需要下载 Electron。

```bash
cd honghueasystudy_desktop
pnpm install --frozen-lockfile
pnpm --filter @honghu-desktop/remote build
pnpm dev
```

上面的构建命令会生成手机远程控制台。开发脚本会将扩展同步到应用资源目录。启动后可按[手机配对步骤](../README.md#手机远控)连接。只调试界面可运行 `pnpm dev:web`。完整打包可回到 `desktop/` 执行 `pnpm build:desktop`。Linux x64 打包还需准备 `honghueasystudy_desktop/bin/ocr/linux-x64/ocr.zip`。

## 首次启动

1. 在「软件设置」中选择电脑上已安装的 Chrome 或 Edge。只想使用扩展时，在浏览器地址栏打开 `chrome://extensions` 或 `edge://extensions`，用开发者模式加载 `desktop/extension/`。
2. 回到「刷课」选择平台。首次进入时，桌面端会为该平台创建独立浏览器环境。在里面登录自己的教学平台账号。
3. 展开「自动刷课」选择课程，点击「开始刷课」。先跑通一门课，再配置多个平台或定时计划。自动程序和远程控制依赖桌面端启动的浏览器。
4. 只需要签到助手时，直接进入「自动签到」选择学习通、微助教或对分易，无需配置答题接口。

![课程与签到入口预览](docs/platforms.png)

## 题库与搜题

桌面端的「题库与 AI」页面集中管理答案来源。可以只使用一种，也可以自行组合。

| 来源 | 适合的场景 | 如何启用 |
| --- | --- | --- |
| 本地 TikuAdapter | 使用自己的练习资料，在多个平台复用 | 连接 8060 端口，添加本地预设 |
| 自定义题库 | 已有检索接口，需要自定义 URL、请求头与返回格式 | 在「题库配置（JSON）」中填入配置数组 |
| 易班优课学生手册题库 | 对照已收录的学生手册练习 | 在易班优课脚本中勾选「启用学生手册题库」，默认关闭。[内置数据](packages/scripts/src/projects/yooc-bank.json)含 466 条，仅用于该脚本 |
| AI 接口 | 需要模型辅助分析题目 | 在「AI 配置」中填写自己的服务信息 |

### 连接 TikuAdapter

如果你的题库部署在另一台主机，先在运行如安课助的电脑上执行以下命令，并保持终端开启。同机运行可跳过这一步。

```bash
ssh -N -o ExitOnForwardFailure=yes -L 127.0.0.1:8060:127.0.0.1:8060 user@your-server
```

打开 **题库与 AI**，点击 **测试本地连接**，再点击 **添加本地题库 → 保存题库**。重启由桌面端管理的课程浏览器，新配置会同步至启用了「使用桌面端统一配置」的实例。

![桌面端本地题库预设](tikuadapter/panel.png)

- **还没部署服务**。请按[从零部署题库](tikuadapter/README.md#新建题库服务)安装。桌面端提供配置，题库进程需单独启动。
- **已有接口**。参考[可直接导入的 JSON](honghueasystudy_desktop/packages/web/src/config/tikuadapter.json)修改检索地址和请求头。连接测试只检查本机预设。配置中可执行的 `handler` 仅从可信来源导入。
- **开始查询**。进入悬浮面板「在线搜题」，输入已收录的题目或开启「划词搜索」。能连通但没有答案时，先[用完整题干和选项验证命中](tikuadapter/README.md#验证一次真实命中)。
- **单独配置某个浏览器**。在该浏览器的「通用 → 全局设置」中取消勾选「使用桌面端统一配置」，再编辑本浏览器的题库和 AI。独立扩展直接使用自己的配置。

## 配置 AI

在「题库与 AI → AI 配置」填写兼容 OpenAI Chat Completions 的服务。下面的地址仅用于演示格式，需替换成自己的服务。

| 字段 | 怎么填 |
| --- | --- |
| AI 接口地址 | 可填写 `https://ai.example.invalid/v1` 或完整的 `https://ai.example.invalid/v1/chat/completions`。不要填聊天网页地址 |
| AI 模型 | 填服务商控制台中实际可用的模型 ID。含图题目需使用支持图片输入的模型 |
| API Key | 填该模型服务的密钥，勿填写挂载令牌或题库管理密码 |
| 允许 AI 联网搜索 | 按需开启，当前实现面向 DeepSeek 官方接口 |

点击「测试连接」发送一条简短测试消息。成功后点「保存 AI 配置」，重启课程浏览器。独立扩展在自己的 AI 面板填写配置并启用。返回 401 时先核对密钥与服务地址，返回 404 时检查接口路径与模型 ID。

**数据会发送到哪里？** 多个启用的答案源可能同时收到题目。只希望查询个人资料时，保留本地题库并关闭其他来源。两块表单共用保存操作。「清空题库」不会清除 AI 配置。

首次验证请使用自己的练习题。在超星章节测试中，可在「通用 → 全局设置 → 答题完成后」选择「不保存也不提交」，自行核对匹配结果。

## 可选的云端挂载

课程管理、浏览器扩展和本地监听可以独立使用。题库与 AI 接口由使用者自行配置。

如需微助教或对分易云端挂载，先部署[个人挂载服务](../server/README.md)。完全退出桌面端后，在启动进程的环境中设置以下变量。

| 变量 | 值 |
| --- | --- |
| `RKZ_MOUNT_URL` | 自建服务的 HTTPS 地址，不含 `/v1/mount` |
| `RKZ_MOUNT_TOKEN` | 服务端的 `MOUNT_TOKEN`，请勿填写主密钥 |

启动后在「自动签到」中选择对应平台，确认账号与课程或坐标后开启挂载。关闭软件不会终止云端任务。令牌能访问整个实例，请不要将其写入源码、打包配置或共享的启动脚本。

本端基于 [鸿鹄易学](https://github.com/HONGHUTECHNOLOGY/honghueasystudy) 改编，详见 [MIT 许可](LICENSE)。
