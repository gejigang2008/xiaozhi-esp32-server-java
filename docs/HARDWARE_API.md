# 硬件端对接接口说明（ESP32 ↔ Java 服务端）

> **职责划分**：本文件描述 **Java 服务端对外协议**（OTA / WebSocket）。固件编译、烧录、IDF 脚本在 **`xiaozhi-esp32`** 仓库，见 `docs/BUILD.md`。  
> 固件侧副本：`xiaozhi-esp32/docs/HARDWARE_API.md`（与本文保持同步）  
> 双仓库对接总览：[INTEGRATION.md](./INTEGRATION.md) · 兼容矩阵：[FIRMWARE_COMPAT.md](./FIRMWARE_COMPAT.md)

---

## 1. 架构与端口

| 服务 | 端口 | 硬件用途 |
|------|------|----------|
| **xiaozhi-server** | **8091** | OTA、设备激活轮询、管理类 HTTP |
| **xiaozhi-dialogue** | **8092** | WebSocket 实时语音对话、MCP |

硬件**不能**使用 `127.0.0.1`，须用局域网 IP。部署时设置 `HOST_IP` 或配置 `xiaozhi.server.domain`。

```
ESP32 ──HTTP──► :8091/api/device/ota          （拿激活码 / WebSocket 地址）
ESP32 ──WS────► :8092/ws/xiaozhi/v1/        （语音 + 控制 JSON）
管理后台 ──HTTP──► :8091/api/device           （管理员输入激活码绑定）
```

---

## 2. OTA 接口（设备 → server :8091）

### 2.1 检查版本 / 获取配置

| 项 | 值 |
|----|-----|
| **URL** | `http://<host>:8091/api/device/ota` |
| **方法** | `GET` 或 `POST` |
| **认证** | 无（`@SaIgnore`） |

**请求头（固件必带）**

| Header | 说明 | 示例 |
|--------|------|------|
| `Device-Id` | 设备 MAC，小写冒号分隔 | `aa:bb:cc:dd:ee:ff` |
| `Client-Id` | 设备 UUID（首次启动生成，存 NVS） | `550e8400-e29b-41d4-a716-446655440000` |
| `User-Agent` | `板型名/固件版本` | `esp32-s3-devkitc-1/2.2.6` |
| `Content-Type` | POST 时 | `application/json` |
| `Activation-Version` | 激活协议版本 | `1` |
| `Accept-Language` | 界面语言 | `zh-CN` |

**POST Body（可选，推荐）**

固件 `Board::GetSystemInfoJson()` 上报，服务端解析字段包括：

```json
{
  "version": 2,
  "mac_address": "aa:bb:cc:dd:ee:ff",
  "uuid": "...",
  "chip_model_name": "esp32s3",
  "application": { "version": "2.2.6", "name": "xiaozhi" },
  "board": { "type": "esp32-s3-devkitc-1", "ssid": "MyWiFi" }
}
```

服务端代码：`DeviceController.parseOtaRequest()`、`DeviceAppService.handleOta()`。

### 2.2 响应：未绑定设备

HTTP **200**，含 `activation`（6 位激活码）：

```json
{
  "firmware": {
    "version": "1.0.0",
    "url": "http://192.168.1.100:8091/api/device/ota"
  },
  "server_time": {
    "timestamp": 1710000000000,
    "timezone_offset": 480
  },
  "activation": {
    "code": "123456",
    "message": "123456",
    "challenge": "aa:bb:cc:dd:ee:ff"
  }
}
```

固件在屏幕/串口显示 `code`，管理员在后台 **设备管理** 输入该码完成绑定。

### 2.3 响应：已绑定设备

HTTP **200**，含 `websocket`（**无** `mqtt` 字段，Java 版仅 WebSocket）：

```json
{
  "firmware": { "enabled": false, "version": "1.0.0", "url": "http://..." },
  "server_time": { "timestamp": 1710000000000, "timezone_offset": 480 },
  "websocket": {
    "url": "ws://192.168.1.100:8092/ws/xiaozhi/v1/",
    "token": "",
    "version": 1
  }
}
```

- `websocket.url`：写入固件 NVS 命名空间 `websocket.url`
- `websocket.version`：`1` = 裸 Opus 二进制帧（与 Java dialogue 默认一致）

固件配置项（menuconfig）：`OTA_URL` = `http://<host>:8091/api/device/ota`（**http**，非 https）。

### 2.4 `firmware` 字段说明（非真实 OTA 升级包）

Java 响应中的 `firmware` 段为协议占位，**不提供可下载的新固件 bin**：

| 字段 | 当前行为 |
|------|----------|
| `firmware.enabled` | 固定 `false`，显式禁用自动升级 |
| `firmware.version` | 固定 `"1.0.0"` |
| `firmware.url` | 指回 OTA 检查地址（`ServerAddressProvider.getOtaAddress()`） |

固件 `ota.cc` 解析 `firmware.enabled`；服务端固定返回 `false`，即使版本更高或 `force=1` 也不会触发自动升级。固件更新请在本机 `scripts/build-firmware.ps1` 编译后烧录。

### 2.5 激活状态轮询

| 项 | 值 |
|----|-----|
| **URL** | `POST http://<host>:8091/api/device/ota/activate` |
| **Header** | `Device-Id: aa:bb:cc:dd:ee:ff` |

| 响应 | 含义 |
|------|------|
| **200** + body 纯文本 `success`（**非 JSON**） | 已在后台绑定，可重新 OTA 获取 `websocket` |
| **202** + 空 body | 尚未绑定，继续轮询 |

> 实现：`DeviceController.otaActivate()` 返回 `ResponseEntity.ok("success")` 或 `202`。

---

## 3. 管理端绑定（后台 → server :8091）

硬件不直接调用，由管理员完成：

| 项 | 值 |
|----|-----|
| **URL** | `POST /api/device` |
| **认证** | 登录 Token + 权限 `system:device:api:create` |
| **Body** | `{ "code": "123456" }` |

绑定成功后设备再次 OTA 即可拿到 WebSocket 地址。须已配置**默认 AI 角色**（含 LLM）。

---

## 4. WebSocket 对话（设备 → dialogue :8092）

### 4.1 连接

| 项 | 值 |
|----|-----|
| **URL** | OTA 下发的 `websocket.url`，如 `ws://<host>:8092/ws/xiaozhi/v1/` |
| **路径常量** | `ServerAddressProvider.WS_PATH` = `/ws/xiaozhi/v1/` |

**握手 Header（固件）**

| Header | 说明 |
|--------|------|
| `Device-Id` | MAC 地址（**必填**，否则服务端关闭连接） |
| `Client-Id` | UUID |
| `Protocol-Version` | 音频协议版本，默认 `1` |
| `Authorization` | 可选，`Bearer <token>`（OTA 的 `websocket.token` 非空时） |

也可通过 URL 查询参数传递：`?device-id=aa:bb:cc:dd:ee:ff`。

### 4.2 会话建立（文本 JSON）

**设备 → 服务端 `hello`**

```json
{
  "type": "hello",
  "version": 1,
  "transport": "websocket",
  "features": { "mcp": true },
  "audio_params": {
    "format": "opus",
    "sample_rate": 16000,
    "channels": 1,
    "frame_duration": 60
  }
}
```

固件实现：`WebsocketProtocol::GetHelloMessage()`。

**服务端 → 设备 `hello`**

```json
{
  "type": "hello",
  "transport": "websocket",
  "session_id": "<spring-session-id>",
  "audio_params": {
    "format": "opus",
    "sample_rate": 16000,
    "channels": 1,
    "frame_duration": 60
  }
}
```

字段名为 **snake_case**（`session_id`、`audio_params`）。固件保存 `session_id` 供后续消息使用。

服务端实现：`WebSocketHandler.handleHelloMessage()` → `HelloMessageResp`。

### 4.3 设备上行控制消息（文本）

| type | 说明 | 示例 |
|------|------|------|
| `listen` | 开始/停止听 | `{"session_id":"...","type":"listen","state":"start","mode":"auto"}` |
| `listen` | 唤醒词已检测 | `{"session_id":"...","type":"listen","state":"detect","text":"你好小智"}` |
| `listen` | 停止听 | `{"session_id":"...","type":"listen","state":"stop"}` |
| `abort` | 打断播放 | `{"session_id":"...","type":"abort"}` 或带 `"reason":"wake_word_detected"` |
| `mcp` | 设备 MCP 上报 | `{"session_id":"...","type":"mcp","payload":{...}}` |

`mode` 取值：`manual` | `auto` | `realtime`。固件实现：`protocol.cc`。

### 4.4 音频上行（二进制）

| protocol version | 格式 |
|------------------|------|
| **1**（默认） | **裸 Opus 帧**，无包头 |
| 2 | `BinaryProtocol2` 头 + Opus |
| 3 | `BinaryProtocol3` 头 + Opus |

Java 服务端 `MessageHandler.handleBinaryMessage()` 按**裸 Opus** 解码（与 `version: 1` 一致）。

采样率：上行 16 kHz，单声道，帧长 60 ms（与 `AudioParams.Opus` 一致）。

### 4.5 服务端下行消息（文本）

| type | 字段 | 说明 |
|------|------|------|
| `tts` | `state`: `start` / `sentence_start` / `stop` | TTS 开始、逐句文本、结束 |
| `tts` | `text` | 当前句文本（`sentence_start` 时） |
| `stt` | `text` | 识别出的用户话术 |
| `llm` | `emotion` | 表情/情绪（显示用） |
| `mcp` | `payload` | 服务端下发的 MCP JSON-RPC，设备本地执行 |
| `system` | `command` | 如 `reboot` |
| `alert` | `status`, `message`, `emotion` | 告警 UI |

固件处理：`Application::protocol_->OnIncomingJson()`。  
服务端发送：`MessageSender`（`sendTtsMessage`、`sendSttMessage`、`sendEmotion` 等）。

### 4.6 音频下行（二进制）

服务端发送 **裸 Opus 帧**（`MessageSender.sendBinaryMessage`）。固件在 `kDeviceStateSpeaking` 时解码播放。

---

## 5. 典型时序

```
上电 → Wi-Fi 连接
  → POST /api/device/ota（未绑定）
  → 显示 activation.code
  → 轮询 POST /api/device/ota/activate 直至 200
  → 再次 OTA → 获得 websocket.url
  → WS 连接 + hello 握手
  → 唤醒词 / 按键 → listen start → 上行 Opus
  → 下行 tts start + Opus + tts stop
  → 可选 mcp payload 控制本地 GPIO/灯
```

---

## 6. 对接常量（双方必须一致）

| 项 | 值 | 说明 |
|----|-----|------|
| WS 路径 | `/ws/xiaozhi/v1/` | `ServerAddressProvider.WS_PATH` |
| 二进制音频协议 | `websocket.version` = **1** | 裸 Opus，无 BinaryProtocol2/3 头 |
| 采样率 | **16000** Hz | 对接 Java 时**不是**官方文档示例中的 24000 |
| 声道 | 1 | 单声道 |
| 帧长 | 60 ms | `AudioParams.Opus.frameDuration` |
| 编码 | opus | hello 与二进制流一致 |

生产环境配置 `xiaozhi.server.domain` 后，OTA 为 **https**，WebSocket 为 **wss**；开发环境为 **http / ws**。固件 `configure-firmware.ps1` 仅生成 http OTA URL，生产须手动对齐域名。

---

## 7. Java 后端不支持 / 勿用项

| 能力 | 官方小智云 / 上游固件文档 | 本 Java 后端 + 当前固件分叉 |
|------|---------------------------|----------------------------|
| MQTT + UDP 对话 | 支持 | **不支持**（OTA 无 `mqtt` 字段） |
| IoT 协议 `type: iot` | 部分版本有 | Java 服务端仍有 `IotService`，**当前固件不处理 iot** |
| 设备控制 | IoT 或 MCP | **仅 MCP**（`type: mcp`） |
| 远程 OTA 升級 bin | 云端可下发 | **不支持**（见 §2.4） |
| 设备访问 `localhost` | — | **禁止**（须局域网 IP 或域名） |
| 仅启动 8091 | — | **无法语音**（8092 dialogue 必须运行） |

设备能力描述与工具调用：固件 `McpServer` ↔ 服务端 `DeviceMcpService`。勿依赖 `MessageSender.sendIotCommandMessage` 的 `type: iot` 控制当前分叉固件。

---

## 8. 固件配置速查（DevKitC-1 N16R8）

| 配置项 | 推荐值 |
|--------|--------|
| menuconfig 板型 | `Espressif ESP32-S3-DevKitC-1 N16R8` |
| `OTA_URL` | `http://<局域网IP>:8091/api/device/ota` |
| WebSocket | 由 OTA 动态下发，**勿**写死 8091 端口 |

生成配置：

```powershell
cd D:\workspace_java\xiaozhi-esp32
.\scripts\configure-firmware.ps1
.\scripts\build-firmware.ps1 -Flash -Port COM3
```

详见 `xiaozhi-esp32/docs/BUILD.md`。

---

## 9. 错误与排查

| 现象 | 原因 | 处理 |
|------|------|------|
| OTA 连接失败 | IP/防火墙 | 放行 8091，`HOST_IP` 设局域网地址 |
| 无 `websocket` 字段 | 设备未绑定 | 后台输入激活码 |
| WS 立即断开 | 缺 `Device-Id` | 检查握手 Header |
| 无语音回复 | 仅启动 8091 | 必须同时启动 **dialogue :8092** |
| 绑定失败 | 无默认角色 | 管理员先配置 LLM/默认角色 |
| 激活码无效 | 过期 | 重启设备重新 OTA 获取新码 |

---

## 10. 代码索引

| 能力 | Java | 固件 |
|------|------|------|
| OTA | `DeviceController`, `DeviceAppService` | `main/ota.cc` |
| 地址组装 | `ServerAddressProvider` | OTA 响应写 NVS |
| WebSocket | `WebSocketHandler`, `MessageHandler` | `protocols/websocket_protocol.cc` |
| 控制 JSON | `MessageSender` | `protocols/protocol.cc`, `application.cc` |
| 设备绑定 | `DeviceAppService.create()` | — |

相关流程图见 [BUSINESS_FLOW.md](./BUSINESS_FLOW.md) 第 4 节。联调步骤见 [INTEGRATION.md](./INTEGRATION.md) §6。
