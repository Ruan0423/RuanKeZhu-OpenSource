# 如安课助 · 个人挂载服务

一个 Go 进程负责微助教与对分易的云端挂载。客户端关闭后，服务端继续处理已启动的任务。再次打开客户端可查询状态或停止任务。微助教二维码签到仍需本人扫码。

**每个实例只供一人使用。** 同一个令牌可以读取和操作该实例中的所有任务，部分状态响应包含平台会话凭据。请为不同使用者分别部署实例，使用独立的数据目录、令牌和主密钥。

## 启动

需要 Go 1.22 或更高版本、Bash 和 OpenSSL。SQLite 使用纯 Go 驱动。从仓库根目录执行以下命令，首次启动自动生成两份独立的随机值。

```bash
cd server
umask 077
if [ ! -e .env ]; then
  {
    echo 'HTTP_ADDR=127.0.0.1:8080'
    echo "MOUNT_TOKEN=$(openssl rand -hex 32)"
    echo "APP_MASTER_KEY=$(openssl rand -base64 32)"
  } > .env
fi
./run.sh
```

另开终端运行 `curl -fsS http://127.0.0.1:8080/healthz`。看到 `{"ok":true,"data":"ok"}` 表示服务已启动。

| 配置 | 用途 |
| --- | --- |
| `HTTP_ADDR` | 默认仅监听 127.0.0.1:8080 |
| `MOUNT_TOKEN` | 访问令牌。只将此值交给自己的[桌面端](../desktop/README.md)或[安卓端](../android/README.md) |
| `APP_MASTER_KEY` | Base64 编码的 32 字节随机主密钥，只留在服务端，单独备份 |

在服务前配置 HTTPS 反向代理，保留请求的 `Authorization` 头。两个客户端都使用 HTTPS 地址。关闭代理对请求体、认证头和查询参数的记录。请勿将端口直接暴露到公网。

## 接口

除健康检查外，每次请求均需携带 `Authorization: Bearer <MOUNT_TOKEN>`。POST 请求使用 JSON。平台字段 `platform` 可填 `wzj` 或 `dfy`，`accountId` 为对应平台的账号标识。

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/healthz` | 健康检查 |
| POST | `/v1/mount/start` | 客户端提交 platform、accountId、config，启动或替换任务 |
| GET | `/v1/mount/status` | 按 platform 和 accountId 查询状态 |
| POST | `/v1/mount/stop` | 按 platform 和 accountId 停止任务并移除记录 |

## 数据与维护

任务配置加密保存在 `data/mount.db`，平台和账号标识用于索引。启动时恢复任务。备份前先停止进程并妥善保管整个数据目录。轮换访问令牌后需重启服务并更新客户端，主密钥保持不变。遗失主密钥将无法恢复已有任务。

`run.sh` 仅加载本地可信的 Bash 配置文件。也可执行 `go test ./...` 和 `go build -o bin/ruankezhu-server ./cmd/server`，从本目录运行二进制时需自行注入环境变量。

本端沿用 [AGPL-3.0](LICENSE)。
