# 小智 ESP32 管理平台 — 系统业务流程图

> 配套文档：[用户使用手册](./USER_MANUAL.md) · [AI 与 MCP 配置](./WINDOWS_AI_MCP配置.md) · [Windows 部署](./WINDOWS_DEPLOYMENT.md) · **[双仓库对接总览](./INTEGRATION.md)**

本文用流程图说明：**谁参与、数据存在哪、请求走哪条链路、业务如何串起来**。

---

## 1. 系统总览（参与者与职责）

```mermaid
flowchart TB
    subgraph Clients["客户端"]
        WEB["管理前端 Vue<br/>:8084"]
        ESP["ESP32 硬件"]
        BROWSER["浏览器用户"]
    end

    subgraph Backend["后端服务"]
        SERVER["xiaozhi-server<br/>:8091<br/>REST API / 管理 / Web文本聊天SSE"]
        DIALOGUE["xiaozhi-dialogue<br/>:8092<br/>WebSocket / 语音对话 / MCP"]
    end

    subgraph Infra["基础设施"]
        MYSQL[("MySQL<br/>用户/设备/角色/配置/消息")]
        REDIS[("Redis<br/>会话/广播/缓存")]
        LLM["外部 LLM / 智能体<br/>Ollama / OpenAI / Coze…"]
        STT_TTS["STT / TTS<br/>Vosk / Edge / 云端"]
    end

    BROWSER --> WEB
    WEB -->|"HTTP /api/*"| SERVER
    WEB -->|"WS 浮动聊天"| DIALOGUE
    WEB -->|"SSE /api/chat/*"| SERVER

    ESP -->|"OTA 激活"| SERVER
    ESP -->|"WS 语音对话"| DIALOGUE

    SERVER --> MYSQL
    SERVER --> REDIS
    DIALOGUE --> MYSQL
    DIALOGUE --> REDIS
    DIALOGUE --> LLM
    DIALOGUE --> STT_TTS
    SERVER --> LLM
```

| 组件 | 端口 | 核心职责 |
|------|------|----------|
| **web** | 8084 | 管理后台 UI；代理 API 到 8091 |
| **xiaozhi-server** | 8091 | 用户/权限/设备/角色/配置 CRUD；OTA；**Web 纯文本聊天（SSE）** |
| **xiaozhi-dialogue** | 8092 | **WebSocket 实时对话**；STT→LLM→TTS；MCP 工具；设备在线状态 |
| **MySQL** | 3306 | 全部业务持久化 |
| **Redis** | 6379 | 多实例会话协调、缓存 |

> **关键分工：** 管理类操作走 **8091**；带语音、工具、ESP32 实时对话走 **8092**。仅启动 8091 无法完成设备语音交互。

---

## 2. 管理员首次上线（配置 → 可用）

```mermaid
flowchart TD
    A([启动服务<br/>bin\start-all.bat]) --> B[admin 登录 :8084]
    B --> C[配置管理 → 模型配置<br/>写入 sys_config]
    C --> D{可选}
    D --> E[STT / TTS 配置]
    D --> F[智能体平台凭证]
    E --> G[角色配置 → 创建/编辑 AI 角色<br/>绑定 LLM/STT/TTS/提示词/MCP]
    F --> G
    G --> H[设为默认角色]
    H --> I{接入方式}
    I --> J[设备管理 → 输入设备码绑定 ESP32]
    I --> K[Web 聊天 / 浮动聊天测试]
    J --> L([设备语音对话可用])
    K --> M([Web 文本/语音聊天可用])
```

**数据落库关系：**

```
sys_config (LLM/STT/TTS)  →  sys_role (角色引用 configId)
                              ↓
                         sys_device (设备绑定 roleId)
```

---

## 3. 用户与权限业务流

```mermaid
flowchart TD
    subgraph Register["账号创建（无后台「新建用户」按钮）"]
        R1[用户访问 /register] --> R2[邮箱验证码]
        R2 --> R3[POST /api/user 注册]
        R3 --> R4[sys_user<br/>isAdmin=0 authRoleId=2]
        R4 --> R5[复制默认 AI 角色模板]
        R5 --> R6[创建虚拟设备 user_chat_用户ID]
    end

    subgraph Login["登录"]
        L1[POST /api/user/login] --> L2{isAdmin?}
        L2 -->|是| L3[跳转 /dashboard<br/>全部菜单]
        L2 -->|否| L4[跳转 /device]
        L4 --> L5{有 system:device?}
        L5 -->|否| L6[403 页]
        L5 -->|是| L7[设备管理]
    end

    subgraph RBAC["权限控制"]
        P1[权限角色页<br/>勾选菜单/API] --> P2[sys_auth_role_permission]
        P2 --> P3[登录返回 permissions 列表]
        P3 --> P4[前端：侧栏 + 路由守卫 + 按钮 v-permission]
    end

    Register --> Login
    RBAC -.-> Login
```

| 角色 | 默认权限 | 说明 |
|------|----------|------|
| **管理员** `admin` | 全部 | `isAdmin=1` 绕过权限树 |
| **普通用户** `user` | 配置/设置/聊天 | 可在「权限角色」页扩展 |

---

## 4. ESP32 设备接入全流程

```mermaid
sequenceDiagram
    participant ESP as ESP32 固件
    participant SRV as xiaozhi-server :8091
    participant WEB as 管理后台 :8084
    participant DLG as xiaozhi-dialogue :8092
    participant DB as MySQL

    Note over ESP,DB: 阶段 A — 未绑定：获取激活码
    ESP->>SRV: OTA 请求（上报 deviceId）
    SRV->>DB: 生成 6 位验证码 sys_verify_code
    SRV-->>ESP: activation.code（设备码）
    ESP-->>ESP: 屏幕/串口显示设备码

    Note over ESP,DB: 阶段 B — 管理员绑定
    WEB->>SRV: POST /api/device { code }
    SRV->>DB: 校验验证码 → 创建 sys_device
    SRV->>DB: 绑定默认/首个 sys_role
    SRV-->>WEB: 添加成功

    Note over ESP,DB: 阶段 C — 已绑定：获取 WS 地址
    ESP->>SRV: OTA 请求（已绑定设备）
    SRV-->>ESP: websocket.url → ws://host:8092/ws/xiaozhi/v1/

    Note over ESP,DB: 阶段 D — 实时对话
    ESP->>DLG: WebSocket 连接 device-id=...
    DLG->>DB: 查设备 → 查角色 → 加载 LLM/STT/TTS 配置
    DLG->>DLG: 建立 Persona 会话
    loop 语音交互
        ESP->>DLG: 音频流 / 文本
        DLG->>DLG: STT → LLM → TTS
        DLG-->>ESP: 音频回复
        DLG->>DB: 写入 sys_message 记忆
    end
```

**前置条件：** 管理员已配置 **默认 AI 角色**（含 LLM）；否则添加设备时报「请先配置默认角色」。

---

## 5. AI 对话两条链路（易混淆）

系统有 **两条独立的对话通路**，不要混用端口：

```mermaid
flowchart LR
    subgraph PathA["通路 A — Web 文本聊天页 /chat"]
        A1[浏览器] -->|POST /api/chat/open| A2[xiaozhi-server :8091]
        A2 -->|SSE /api/chat/stream| A1
        A2 --> A3[ChatModelFactory<br/>直接调 LLM]
        A2 --> A4[ChatMemory + sys_message]
        A3 --> A5[(LLM API)]
    end

    subgraph PathB["通路 B — 浮动聊天 & ESP32 语音"]
        B1[浏览器 / ESP32] -->|WebSocket| B2[xiaozhi-dialogue :8092]
        B2 --> B3[STT 语音识别]
        B3 --> B4[Persona.chat]
        B4 --> B5[LLM + MCP 工具]
        B5 --> B6[TTS 语音合成]
        B6 --> B1
        B4 --> B7[(sys_message 记忆)]
    end
```

| 对比项 | 通路 A `/chat` SSE | 通路 B WebSocket |
|--------|-------------------|------------------|
| 服务 | **8091** server | **8092** dialogue |
| 输入 | 纯文本 | 文本 + 语音流 |
| 输出 | 文本流（含 thinking） | 文本 + 音频 |
| STT/TTS | 无 | 有 |
| MCP 工具 | 无 | 有（角色配置） |
| 虚拟设备 | 无（用 web:userId 会话） | `user_chat_{userId}` 或真实 deviceId |

---

## 6. 单次语音对话处理（dialogue 内部）

```mermaid
flowchart TD
    START([WebSocket 收到消息]) --> TYPE{消息类型}
    TYPE -->|音频| VAD[VAD 语音活动检测]
    VAD --> STT[STT 转文字]
    TYPE -->|文本| TXT[直接使用文本]
    STT --> INTENT{意图检测}
    TXT --> INTENT
    INTENT -->|退出意图| BYE[播放告别 → 结束]
    INTENT -->|正常| LLM[Persona → LLM 推理]
    LLM --> TOOL{需要工具?}
    TOOL -->|是| MCP[MCP / 设备端工具调用]
    MCP --> LLM
    TOOL -->|否| TTS[TTS 合成语音]
    TTS --> PLAY[下发音频到客户端]
    LLM --> MEM[写入短期/摘要记忆]
    PLAY --> END([等待下一轮])
    MEM --> END
```

**角色（Persona）决定：** 用哪个 LLM/智能体、提示词、记忆策略、启用哪些 MCP 工具。

---

## 7. 配置数据如何驱动对话

```mermaid
flowchart TB
    ADMIN([管理员在后台配置]) --> CFG[sys_config<br/>LLM / STT / TTS / OSS]
    ADMIN --> AGENT[智能体平台凭证]
    ADMIN --> ROLE[sys_role 角色<br/>modelId sttId ttsId prompt MCP]
    ADMIN --> TPL[提示词模板 可选]

    CFG --> ROLE
    AGENT --> ROLE
    TPL --> ROLE

    ROLE --> DEV[sys_device.roleId]
    ROLE --> VDEV[虚拟设备 user_chat_*]

    DEV --> DLG[xiaozhi-dialogue 加载配置]
    VDEV --> DLG

    DLG --> CONV([产生对话与记忆 sys_message])
```

---

## 8. 记忆与对话记录

```mermaid
flowchart LR
    CONV[对话进行中] --> SHORT[短期记忆<br/>完整消息列表]
    CONV --> SUM[摘要记忆<br/>按设备/角色汇总]
    SHORT --> UI1[管理后台<br/>记忆管理 → 短期记忆]
    SUM --> UI2[管理后台<br/>记忆管理 → 记忆总结]
    SHORT --> UI3[Dashboard 最近消息预览]
    SHORT --> DEL[管理员/用户删除单条]
```

---

## 9. 多实例与 Redis（可选了解）

当部署多个 `xiaozhi-dialogue` 实例时：

```mermaid
flowchart LR
    ESP[ESP32] --> LB[负载/注册表]
    LB --> D1[dialogue 实例 1]
    LB --> D2[dialogue 实例 2]
    D1 --> REDIS[(Redis 广播)]
    D2 --> REDIS
    REDIS -->|设备换实例| CLEAN[清理旧会话]
```

设备注册表记录「设备当前在哪个 dialogue 实例」，换实例时通过 Redis 通知旧实例关闭幽灵会话。

---

## 10. 一图串起完整业务（端到端）

```mermaid
flowchart TB
    subgraph Phase1["① 平台准备"]
        P1A[部署 MySQL Redis] --> P1B[启动 server + dialogue + web]
        P1B --> P1C[admin 配置 LLM/STT/TTS]
        P1C --> P1D[创建 AI 角色并设默认]
    end

    subgraph Phase2["② 用户与权限"]
        P2A[用户注册/登录] --> P2B[RBAC 权限角色]
        P2B --> P2C[管理后台各模块操作]
    end

    subgraph Phase3["③ 设备接入"]
        P3A[ESP32 OTA 拿设备码] --> P3B[后台添加设备]
        P3B --> P3C[设备 WS 连 dialogue]
    end

    subgraph Phase4["④ 对话与记忆"]
        P4A[语音/文本输入] --> P4B[STT → LLM → TTS]
        P4B --> P4C[消息入库 + 记忆管理]
    end

    Phase1 --> Phase2
    Phase2 --> Phase3
    Phase3 --> Phase4
    Phase2 --> P4A
```

---

## 11. 快速对照表

| 你想做的事 | 走哪个服务 | 关键入口 |
|------------|------------|----------|
| 登录、管用户、管设备 | server :8091 | 管理后台 `/api/*` |
| 配 LLM、角色 | server :8091 | 配置管理、角色配置 |
| ESP32 语音聊天 | dialogue :8092 | WS `/ws/xiaozhi/v1/` |
| 网页浮动聊天（语音） | dialogue :8092 | 右下角聊天按钮 |
| 网页聊天页（纯文本） | server :8091 | `/chat` + SSE |
| 设备激活码 | server :8091 | OTA + `POST /api/device` |
| 查对话记录 | server :8091 | 记忆管理 / Dashboard |

---

## 修订记录

| 日期 | 说明 |
|------|------|
| 2026-06-29 | 初版：系统总览、管理员上线、用户权限、设备接入、双通路对话、dialogue 内部处理、配置驱动、记忆 |
