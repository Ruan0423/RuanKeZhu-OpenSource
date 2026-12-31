# 给如安课助接入自己的题库

桌面端内置 [TikuAdapter 题库预设](../honghueasystudy_desktop/packages/web/src/config/tikuadapter.json)。它把题干、选项和题型转换为检索请求，再把返回的多组候选答案显示在搜题面板里。**预设不包含题目、他人的数据库或共享密钥。**

已经部署好题库的用户可以直接从[连接题库](#连接题库)开始。还没有题库服务的用户先看[新建题库服务](#新建题库服务)。只用 AI 时可以跳过这篇教程，直接配置[模型接口](../README.md#配置-ai)。

## 连接题库

| 题库在哪里 | 在运行桌面端的电脑上怎么做 |
| --- | --- |
| 同一台电脑 | 访问 `http://127.0.0.1:8060/`，能打开题库管理界面就继续下一步 |
| 家里的 Linux 主机或云服务器 | 用下面的 SSH 命令将远端 8060 端口映射到本机 |
| 已有带认证的 HTTPS 检索接口 | 按[自定义连接](#自定义连接)修改 JSON。内置连接测试只检测本机 8060 |

### 通过 SSH 访问自己的服务器

在**运行桌面端的电脑**上打开终端。Windows 可使用装有 OpenSSH 的 PowerShell。替换用户名与主机名，保持窗口开启。

```bash
ssh -N -o ExitOnForwardFailure=yes -L 127.0.0.1:8060:127.0.0.1:8060 user@your-server
```

第一个 `127.0.0.1:8060` 位于你的电脑，第二个位于服务器。SSH 连接成功后即使没有输出也属于正常现象。在电脑上打开 [本地管理页](http://127.0.0.1:8060/)，不需要在公网开放 8060。

### 在桌面端添加预设

1. 进入左侧 **题库与 AI**，点击 **测试本地连接**。桌面端发送一条固定的测试题，不会发送当前课程内容。
2. 点击 **添加本地题库**。JSON 输入框会追加一项名为 `TikuAdapter 本地题库` 的配置。已有同名或同地址配置时会保留原值。
3. 点击 **保存题库**。两个配置区共用保存逻辑，保存前也请检查下方 AI 表单。
4. 关闭并重新启动**由桌面端创建的课程浏览器**。在悬浮面板的「通用 → 全局设置」中确认「使用桌面端统一配置」已勾选。
5. 打开 **在线搜题**，输入一条已收录的题干，查看来源和候选答案。启用「划词搜索」后也可以选中页面文字。

<img src="panel.png" width="780" alt="桌面端题库配置示例，已识别一个 TikuAdapter 本地题库">

单独使用浏览器扩展时，在「通用 → 全局设置 → 题库配置」中使用默认 JSON 解析器粘贴[完整预设](../honghueasystudy_desktop/packages/web/src/config/tikuadapter.json)。复制时保留最外层方括号。已有题库时，将预设中的对象追加到现有数组，避免覆盖其他来源。

## 验证一次真实命中

**连接成功只表示服务能响应。** 新库通常没有题目。先在管理页录入一条自己编写的练习题，再用相同的题干、选项和题型查询。例如，录入一道单选题「一周有几天」，选项为「六天」「七天」，答案为「七天」。在运行桌面端的电脑执行以下命令。

```bash
curl -fsS --max-time 10 \
  'http://127.0.0.1:8060/adapter-service/search?use=local' \
  -H 'Content-Type: application/json' \
  -d '{"question":"一周有几天","options":["六天","七天"],"type":0}'
```

- 返回的 `answer.allAnswer` 包含 `[["七天"]]`，或 `answer.answerText` 为 `七天`，表示查询命中。
- 收到 `"allAnswer":[]` 且 `answerText` 为空，表示请求已处理但没有命中。核对题干、选项、题型及平台字段。单独划词搜题可能只有题干，和整道题的查询结果可能不同。
- 返回 HTML 或提示无法连接，检查 SSH 窗口、端口和服务日志，确认请求路径包含 `/adapter-service/search`。

## 新建题库服务

参考环境为 **Linux x86_64、systemd、SQLite、[TikuAdapter v0.1.0-beta.41](https://github.com/DokiDoki1103/tikuAdapter/releases/tag/v0.1.0-beta.41)**。下面的配置与如安课助 Go 挂载服务相互独立。不要把题库地址填入安卓「挂载配置」。

### 方案一 · 个人电脑临时试用

从上面的版本页下载对应 Windows、macOS 或 Linux 的压缩包，校验后解压到独立目录。在这个目录新建 `config.yaml`，先使用最小配置。

```yaml
mysql: ""
database:
  path: "./tiku.db"
api: []
recordEmptyAnswer: false
```

程序可能监听所有网卡。启动前用系统防火墙阻止外部设备访问 TCP 8060。在解压目录执行 `./tikuAdapter`，Windows 执行 `.\tikuAdapter.exe`。打开 [管理页](http://127.0.0.1:8060/)，按页面指引登录并修改初始口令。测试期间保持程序运行。

### 方案二 · Linux 服务器常驻运行

以下命令适用于全新安装，需有 sudo 权限。已有服务时请先备份数据库和配置，直接使用前面的 SSH 连接步骤即可。**在启动服务前**，确认云安全组和主机防火墙未向外部放行 TCP 8060。示例服务文件额外配置了仅允许回环地址访问，是否生效取决于主机的 systemd 与内核支持。

从仓库根目录执行。下载的归档和程序都保存在临时目录中，不会放进仓库。

```bash
cd desktop/tikuadapter
(
  set -eu
  work=$(mktemp -d)
  archive=tikuAdapter_0.1.0-beta.41_linux_amd64.tar.gz
  base=https://github.com/DokiDoki1103/tikuAdapter/releases/download/v0.1.0-beta.41
  curl -fL "$base/$archive" -o "$work/$archive"
  echo "cd85a937cae6a3224784f354cc6bd7a3c883e79dac8170295b55f86646840c32  $work/$archive" | sha256sum -c -
  tar -xzf "$work/$archive" -C "$work" tikuAdapter
  id tiku >/dev/null 2>&1 || sudo useradd --system --user-group --home-dir /var/lib/tikuadapter --shell /usr/sbin/nologin tiku
  sudo install -d /opt/tikuadapter /etc/tikuadapter
  sudo install -m 0755 "$work/tikuAdapter" /opt/tikuadapter/tikuAdapter
  sudo install -m 0640 -o root -g tiku config.yaml /etc/tikuadapter/config.yaml
  sudo install -m 0644 tikuadapter.service /etc/systemd/system/tikuadapter.service
  sudo systemctl daemon-reload
  sudo systemctl enable --now tikuadapter
  sudo systemctl status tikuadapter --no-pager
)
```

[配置文件](config.yaml)把数据库放在 `/var/lib/tikuadapter/tiku.db`。[服务文件](tikuadapter.service)使用独立的 `tiku` 用户，工作目录为 `/etc/tikuadapter`。首次启动后，通过 SSH 转发访问管理页，修改初始口令，录入有权使用的题目。

```bash
# 查看启动日志
sudo journalctl -u tikuadapter -n 50 --no-pager
# 修改配置后重启
sudo systemctl restart tikuadapter
```

备份时先停止服务，复制整个 `/var/lib/tikuadapter/` 目录和配置文件，再启动服务。数据库与日志可能包含题干和答案，请勿提交到仓库。

## 自定义连接

- **只查本机**。保留预设 URL 尾部的 `?use=local`。如需让题目只留在本机，同时关闭其他题库和 AI。
- **已有外部来源**。允许对外访问的 TikuAdapter 实例可使用 `?use=local,buguake`。这会把题目交给外部服务，需自行确认授权与可用性。上面的 systemd 示例限制了外部网络，默认适合本地库。
- **服务器有 HTTPS 网关**。将预设的 `url` 改为自己的完整检索 URL，例如 `https://tiku.example.invalid/adapter-service/search?use=local`。如网关要求 `X-Tiku-Key`，在 `headers` 中保留 `Content-Type` 并加入自己的请求头。只公开检索路径，管理页仍通过 SSH 访问。用实际搜题结果验证自定义地址。

题库 JSON 中的 `handler` 会作为代码执行。仅导入可信配置，勿展示带密钥的 JSON 截图。多个题库和 AI 可能同时收到题目，不能假定只有本地未命中才调用外部服务。

## 常见问题

| 现象 | 排查方法 |
| --- | --- |
| SSH 提示地址被占用 | 检查本机是否已运行题库。也可把转发左端改为 18060，同时修改预设 URL。本机测试按钮仍只探测 8060 |
| 连接成功，扩展却看不到题库 | 确认已保存、启用桌面端统一配置，并彻底退出后重新启动课程浏览器 |
| 有答案但内容不对 | 核对题型、选项、题库来源和缓存。预设会用 `#` 连接同一组的多个答案 |
| 只想用题库 | 留空 AI 配置，检查扩展中是否已有启用的 AI 答题项。可通过「在线搜题」单独验证题库 |
| 只想用 AI | 使用「清空题库」保留 AI 配置，再按[桌面端教程](../README.md#配置-ai)测试连接 |

[返回桌面端使用说明](../README.md) · [项目首页](../../README.md)
