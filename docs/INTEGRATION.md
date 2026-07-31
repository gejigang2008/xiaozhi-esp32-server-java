# ESP32 固件 ↔ Java 服务端 — 对接总览

> 适用：`xiaozhi-esp32-server-java` v5.x + 定制分支 `xiaozhi-esp32`（对接 Java 后端）  
> **协议主文档**：[HARDWARE_API.md](./HARDWARE_API.md) · **兼容矩阵**：[FIRMWARE_COMPAT.md](./FIRMWARE_COMPAT.md)

两个仓库**分开维护**时，以本文作为对接入口；改协议时先改 `HARDWARE_API.md`，再同步固件副本并实现。

---

## 1. 仓库职责

| 仓库 | 负责 | 不负责 |
|------|------|--------|
| **xiaozhi-esp32-server-java** | REST/OTA(8091)、WebSocket 对话(8092)、管理后台、MySQL/Redis、协议服务端实现 | 固件编译、烧录、板级引脚 |
| **xiaozhi-esp32** | 固件源码、板型、IDF 脚本、协议客户端实现 | 用户/设备 DB、LLM 配置、Web 管理台 |

推荐目录布局（同级克隆，路径可自定）：

```
workspace/
├── xiaozhi-esp32-server-java/   ← 本仓库
├── xiaozhi-esp32/               ← 固件（或克隆下方独立仓库）
└── esp-idf-v5.5.2/              ← ESP-IDF（可选，与固件同级）
```

**硬件端 Git 仓库（推荐）：** `git@github.com:gejigang2008/esp32-s3.git`  
克隆：`git clone git@github.com:gejigang2008/esp32-s3.git`

---

## 2. 文档索引（按角色）

### 服务端 / 后台开发（本仓库）

| 文档 | 用途 |
|------|------|
| [INTEGRATION.md](./INTEGRATION.md) | 对接总览（本文） |
| [HARDWARE_API.md](./HARDWARE_API.md) | **协议契约（主文档，变更先发这里）** |
| [FIRMWARE_COMPAT.md](./FIRMWARE_COMPAT.md) | 版本兼容矩阵 |
| [BUSINESS_FLOW.md](./BUSINESS_FLOW.md) §4 | 设备接入时序图 |
| [WINDOWS_DEPLOYMENT.md](./WINDOWS_DEPLOYMENT.md) §8 | HOST_IP、防火墙 |
| [USER_MANUAL.md](./USER_MANUAL.md) §7 | 设备接入要点 |
| [FIRMWARE-BUILD.md](./FIRMWARE-BUILD.md) | 跳转到固件仓库编译说明 |

### 固件 / 硬件开发（xiaozhi-esp32）

| 文档 | 用途 |
|------|------|
| `docs/JAVA对接指南.md` | 固件侧对接总览（含分叉改动与上游合并检查） |
| `docs/BUILD.md` | 编译、烧录、脚本 |
| `docs/HARDWARE_API.md` | 协议副本（与本文库同步） |
| `main/boards/esp32-s3-devkitc-1/README.md` | DevKitC-1 接线 |

### 勿用于 Java 后端的官方固件文档

以下文档描述**官方云端**（`api.tenclass.net`、MQTT+UDP 等），对接本 Java 项目时**不要**作为依据：

- `xiaozhi-esp32/docs/websocket.md`
- `xiaozhi-esp32/docs/mqtt-udp.md`

对接 Java 时以本仓库 **HARDWARE_API.md** 为准。

---

## 3. 运行时拓扑

```
                    ┌─────────────────────────────┐
                    │  xiaozhi-esp32-server-java  │
                    │  :8091 server  :8092 dialogue│
                    └─────────────┬───────────────┘
                                  │
         OTA / 激活 / 管理 API     │    WebSocket 语音 + MCP
              :8091               │         :8092
                                  │
                           ┌──────▼──────┐
                           │   ESP32     │
                           │  (固件)      │
                           └─────────────┘
```

| 流量 | 端口 | 说明 |
|------|------|------|
| OTA、激活轮询 | **8091** | 设备**不能**用 localhost |
| 语音、MCP | **8092** | 路径 `/ws/xiaozhi/v1/` |
| 管理后台 | **8084** | 仅浏览器，设备不访问 |

---

## 4. 环境配置边界

| 配置 | 设置位置 | 开发环境 | 生产（域名） |
|------|----------|----------|--------------|
| 服务端对外 IP/域名 | Java：`HOST_IP` 或 `xiaozhi.server.domain` | 局域网 IP | 配置域名后 OTA/WS 为 https/wss |
| OTA 初始 URL | 固件：`sdkconfig.defaults.xiaozhi-java` | `scripts/configure-firmware.ps1` 生成 | 须与 Java 对外 OTA 地址一致 |
| WebSocket 地址 | **不下发在固件里写死** | OTA 响应 `websocket.url` | 同上 |
| 双进程 | Java `bin/start-all.bat` | server + dialogue 必须都起 | 同左 |

---

## 5. 协议变更流程

1. 在本仓库修改 **HARDWARE_API.md**（写清变更、兼容说明）
2. 更新 **FIRMWARE_COMPAT.md** 矩阵（若破坏兼容）
3. 实现 Java 端代码（`DeviceAppService`、`MessageHandler` 等）
4. 运行 `.\bin\sync-hardware-api.ps1` 同步到 `xiaozhi-esp32/docs/HARDWARE_API.md`（或手动复制并改固件文首说明）
5. 在固件仓库实现客户端，更新 `docs/JAVA对接指南.md` §4 如有新分叉
6. 按下方 **联调验收清单** 回归

---

## 6. 联调验收清单

部署前（Java）：

- [ ] `8091`、`8092` 均已启动，日志打印 OTA / WebSocket 地址
- [ ] `HOST_IP` 为设备可达的局域网 IP（非 `127.0.0.1`）
- [ ] 防火墙放行 `8091`、`8092`
- [ ] 管理端已配置 **默认 AI 角色** 且绑定 LLM

烧录前（固件）：

- [ ] 已执行 `scripts/configure-firmware.ps1`，`OTA_URL` 与 Java `HOST_IP` 一致
- [ ] 板型为 `esp32-s3-devkitc-1`（或矩阵中声明的其他已测板型）
- [ ] `build/xiaozhi.bin` 编译成功

设备侧：

- [ ] OTA 返回 `activation.code`（未绑定时）
- [ ] 后台输入设备码绑定成功
- [ ] `POST /api/device/ota/activate` 返回 **200**，body 为纯文本 `success`
- [ ] 再次 OTA 响应含 `websocket.url`（`:8092`）
- [ ] WebSocket `hello` 交换成功，有 `session_id`
- [ ] 唤醒/按键后有 `listen` → 上行 Opus → 下行 `tts` + 音频
- [ ] （可选）MCP 工具可控制板载能力（如 LED）

---

## 7. 快速命令

**启动 Java（示例）**

```powershell
cd xiaozhi-esp32-server-java
$env:HOST_IP = "192.168.1.100"
.\bin\start-all.bat
```

**编译烧录固件（示例）**

```powershell
cd xiaozhi-esp32
.\scripts\configure-firmware.ps1 -ServerIp 192.168.1.100
.\scripts\build-firmware.ps1 -Flash -Port COM3
```
