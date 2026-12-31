# 如安课助 · 桌面端

桌面端由浏览器扩展和 Electron 应用组成。扩展负责在课程页面显示工具面板，桌面应用负责管理浏览器、课程任务、题库和 AI 配置。两者可以分开开发。

| 位置 | 内容 |
| --- | --- |
| `packages/` | 扩展核心、平台脚本和共享工具 |
| `extension/` | 扩展清单、入口及本地生成的脚本 |
| `honghueasystudy_desktop/packages/` | Electron 主进程、桌面界面、远程控制台和共享接口 |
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
pnpm dev
```

开发脚本会将扩展同步到应用资源目录。只调试界面可运行 `pnpm dev:web`。完整打包可回到 `desktop/` 执行 `pnpm build:desktop`。Linux x64 打包还需准备 `honghueasystudy_desktop/bin/ocr/linux-x64/ocr.zip`。

## 可选的云端挂载

课程管理、浏览器扩展和本地监听可以独立使用。题库与 AI 接口由使用者自行配置。

如需微助教或对分易云端挂载，先部署[个人挂载服务](../server/README.md)。完全退出桌面端后，在启动进程的环境中设置以下变量。

| 变量 | 值 |
| --- | --- |
| `RKZ_MOUNT_URL` | 自建服务的 HTTPS 地址，不含 `/v1/mount` |
| `RKZ_MOUNT_TOKEN` | 服务端的 `MOUNT_TOKEN`，请勿填写主密钥 |

启动后在「签到」中选择对应平台，确认账号与课程或坐标后开启挂载。关闭软件不会终止云端任务。令牌能访问整个实例，请不要将其写入源码、打包配置或共享的启动脚本。

本端基于 [鸿鹄易学](https://github.com/HONGHUTECHNOLOGY/honghueasystudy) 改编，详见 [MIT 许可](LICENSE)。
