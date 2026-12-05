# 固件兼容矩阵

记录 **xiaozhi-esp32-server-java** 与 **xiaozhi-esp32（Java 对接分叉）** 的 tested 组合。协议细节见 [HARDWARE_API.md](./HARDWARE_API.md)。

---

## 当前推荐组合

| 服务端 | 固件 | ESP-IDF | 板型 | 说明 |
|--------|------|---------|------|------|
| `xiaozhi-esp32-server-java` **v5.x**（main） | `xiaozhi-esp32` **Java 分叉**（本地） | **v5.5.2** | `esp32-s3-devkitc-1`（DevKitC-1 N16R8） | 当前开发与联调基线 |

> 固件分叉相对上游 [78/xiaozhi-esp32](https://github.com/78/xiaozhi-esp32) 的改动见固件仓库 `docs/JAVA对接指南.md`。

---

## 协议基线（双方必须一致）

| 项 | 约定值 |
|----|--------|
| OTA | `http://<host>:8091/api/device/ota` |
| WebSocket | `ws://<host>:8092/ws/xiaozhi/v1/` |
| 音频二进制协议 | `websocket.version` = **1**（裸 Opus） |
| 采样率 | **16000** Hz，单声道，帧长 **60** ms |
| 设备控制 | **MCP**（`type: mcp`），非 IoT |
| 传输 | 仅 **WebSocket**，无 MQTT OTA 字段 |

---

## 变更记录

| 日期 | 服务端 | 固件/协议 | 变更摘要 |
|------|--------|-----------|----------|
| 2026-06 | v5.x | Java 分叉 | 初始矩阵：WebSocket 优先、OTA `websocket.version:1`、DevKitC-1 板型 |

---

## 升级与同步建议

1. **只升 Java**：一般向后兼容；若改了 OTA/WS 字段，须同步固件并更新本表。
2. **只升固件**：确认仍走 WebSocket 优先逻辑（`application.cc`）；上游 merge 后对照 `JAVA对接指南.md`。
3. **上游 xiaozhi-esp32 大版本**：重点检查 `ota.cc`、`websocket_protocol.cc`、`protocol.cc`、分区表（v1/v2）。

---

## 未纳入矩阵（需自行验证）

- 官方云端固件（未改 `InitializeProtocol`）+ 本 Java 后端
- MQTT+UDP 模式 + 本 Java 后端（**不支持**）
- 未在 `JAVA对接指南.md` 中列出的其他板型
