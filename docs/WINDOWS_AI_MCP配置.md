# AI 与 MCP 配置指南（Windows / 通用）

> 部署完成后，**数据库不会预置 LLM 密钥**；MCP 也需在管理后台和 YAML 中分别配置。  
> 配套文档：[WINDOWS_DEPLOYMENT.md](./WINDOWS_DEPLOYMENT.md) · [WINDOWS_部署复盘.md](./WINDOWS_部署复盘.md)

---

## 1. 配置总览

| 能力 | 配置入口 | 存储位置 | 生效进程 |
|------|----------|----------|----------|
| **LLM 大模型** | 管理后台 → 配置管理 → 模型配置 | MySQL `sys_config`（`configType=llm`） | **dialogue :8092** |
| **STT 语音识别** | 配置管理 → STT 配置 | `sys_config`（`configType=stt`） | dialogue |
| **TTS 语音合成** | 配置管理 → TTS 配置 | `sys_config`（`configType=tts`） | dialogue |
| **智能体（Coze/Dify）** | 配置管理 → 智能体管理 | `sys_config` + 智能体表 | dialogue |
| **角色绑定** | 角色管理 → 编辑角色 | `sys_role` 等 | dialogue |
| **MCP 内置工具** | 角色管理 → MCP 工具 | `sys_mcp_tool_exclude` | dialogue |
| **外部 MCP Server** | YAML 文件 | `application.yml` / `application-dev.yml` | **dialogue :8092** |
| **设备端 MCP** | ESP32 固件 + 对话连接 | 设备 WebSocket | dialogue |

**访问地址**：http://localhost:8084（默认账号 `admin` / `123456`）

---

## 2. 首次启用 AI 的最小步骤

Fresh install 后 Flyway 只会插入 **OSS 本地存储** 默认配置，**不会**自动填入 LLM API Key。按下面顺序操作：

### 步骤 1：配置 LLM（必做）

1. 登录管理后台 → **配置管理** → **模型配置**（路由 `/config/model`）
2. 点击 **新增**，选择提供商，例如：
   - **Ollama**（本地）：`apiUrl` = `http://localhost:11434/v1`（需先 `ollama serve` 并拉取模型）
   - **OpenAI 兼容**：填 `apiKey` + `apiUrl`
   - **DeepSeek / 智谱 / 通义** 等：按表单提示填写
3. **模型类型** 选 `chat`（对话模型）
4. 勾选 **设为默认** → 保存

对应数据库表字段见 `sys_config`：`provider`、`configName`（模型名）、`apiKey`、`apiUrl`、`modelType=chat`。

### 步骤 2：配置 STT / TTS（可选，有本地兜底）

| 组件 | 不配置时的行为 | 推荐配置 |
|------|----------------|----------|
| **STT** | 角色 `sttId=-1` 时使用本地 **Vosk**（需 `models/vosk-model`） | 配置管理 → STT，或保持默认 Vosk |
| **TTS** | 未指定 TTS 配置时使用 **Edge TTS**（免费、需联网） | 配置管理 → TTS → **Sherpa-ONNX（本地）** 或云端 API |

### 步骤 3：绑定到角色（必做）

1. **角色管理** → 编辑默认角色（或新建）
2. **模型类型**：选 `LLM 模型` 或 `智能体`
3. **选择模型**：选步骤 1 中创建的 LLM
4. **语音识别 / TTS**：按需选择；STT 可留默认（Vosk）
5. 保存

### 步骤 4：确认 dialogue 已启动

AI 对话、工具调用均在 **xiaozhi-dialogue :8092** 执行，仅启动 server :8091 无法对话。

```powershell
# 健康检查
curl http://localhost:8091/actuator/health
# dialogue 日志应含：WebSocket服务地址: ws://...:8092/ws/xiaozhi/v1/
```

### 步骤 5：Web 聊天 / 设备接入

- **Web 聊天**（`/chat`）：WebSocket 必须指向 **8092**，不是 8091  
  检查 `web/.env.development`：

  ```env
  VITE_WS_URL=ws://127.0.0.1:8092/ws/xiaozhi/v1
  ```

- **ESP32 设备**：OTA / WebSocket 使用局域网 IP + 8092（见 [WINDOWS_DEPLOYMENT.md §8](./WINDOWS_DEPLOYMENT.md#8-esp32-设备接入)）

---

## 3. 管理后台配置入口（详细）

### 3.1 配置管理菜单

| 菜单 | 路由 | 权限 | 说明 |
|------|------|------|------|
| 模型配置 | `/config/model` | `system:config` | LLM、Embedding 等 |
| 智能体管理 | `/config/agent` | `system:config:agent` | Coze / Dify / 讯飞星辰 |
| STT 配置 | `/config/stt` | `system:config` | 腾讯云、阿里云、FunASR 等 |
| TTS 配置 | `/config/tts` | `system:config` | 含 Sherpa-ONNX 本地 |
| OSS 配置 | `/config/oss` | `system:config` | 头像/文件存储 |

前端字段定义：`web/src/config/providerConfig.ts`  
LLM 模型名列表：`web/src/config/llm_factories.json`

### 3.2 智能体平台（Coze / Dify / 星辰）

路径：**配置管理 → 智能体管理**

1. 顶部切换平台（Coze / Dify / 星辰）
2. 点击 **平台配置**，填写各平台密钥：
   - **Coze**：App Id、Space Id、公钥、私钥
   - **Dify**：API URL（如 `https://api.dify.ai/v1`）、API Key
   - **星辰**：API URL、Auth Code、Flow Id
3. 保存后 **同步/添加智能体**，再在 **角色管理** 中将模型类型改为「智能体」并选择对应 Agent

### 3.3 角色与 MCP 工具

路径：**角色管理 → 编辑角色 → MCP 工具**

- 列表来自系统内置 Function（播放音乐、切换角色、退出会话等）
- 勾选即对该角色 **启用**；未勾选写入 `sys_mcp_tool_exclude` 排除
- 需要权限：`system:role:mcp-tools`

**全局禁用**某工具：通过 API `PATCH /api/mcpTool/global/tools`（权限 `system:config:mcpServer:api:update`），目前管理界面主要在角色级配置。

---

## 4. MCP 配置（三类）

本项目的 MCP 分为三层，不要混淆：

```
┌─────────────────────────────────────────────────────────┐
│  ① 内置系统工具（PlayMusic、ChangeRole…）              │
│     → 角色管理里勾选，无需 YAML                         │
├─────────────────────────────────────────────────────────┤
│  ② 设备端 MCP（ESP32 上报工具）                         │
│     → 设备连 ws://<IP>:8092/ws/xiaozhi/v1/ 后自动协商   │
│     → MCP 接入地址：ws://<IP>:8092/ws/mcp/              │
├─────────────────────────────────────────────────────────┤
│  ③ 外部 MCP Server（Spring AI Client）                  │
│     → 在 dialogue 的 application*.yml 里配置 stdio/SSE  │
│     → 修改后重启 xiaozhi-dialogue                      │
└─────────────────────────────────────────────────────────┘
```

### 4.1 内置系统工具（最常见）

无需 YAML。在 **角色管理 → MCP 工具** 中勾选即可。  
后端实现：`xiaozhi-dialogue` 下 `*Function.java` + `ToolsGlobalRegistry`。

### 4.2 设备端 MCP

- 设备 WebSocket：`ws://<局域网IP>:8092/ws/xiaozhi/v1/`
- 设备 MCP 端点：`ws://<局域网IP>:8092/ws/mcp/`（由 `ServerAddressProvider` 生成）
- 设备需固件支持 MCP 协议；连接成功后工具会自动注册到会话
- 设备能力列表持久化字段：`sys_device.mcpList`（迁移 `V7__add_device_mcp_list.sql`）

### 4.3 外部 MCP Server（YAML）

**重要**：对话与工具调用跑在 **xiaozhi-dialogue**，外部 MCP 连接应写在 **dialogue 模块** 的配置中：

- `xiaozhi-dialogue/src/main/resources/application.yml`
- 或 `xiaozhi-dialogue/src/main/resources/application-dev.yml`

当前仓库 **仅** 在 `xiaozhi-server/.../application.yml` 里写了客户端名称，**未配置任何外部 Server 连接**，因此第三方 MCP 工具默认不会出现。

#### 示例 A：STDIO（本地子进程，如 npx MCP）

在 `xiaozhi-dialogue/src/main/resources/application-dev.yml` 追加：

```yaml
spring:
  ai:
    mcp:
      client:
        enabled: true
        name: XiaoZhi-MCP-Client
        version: 1.0.0
        request-timeout: 60s
        stdio:
          connections:
            filesystem:
              # Windows 下 npx 是批处理，建议用 cmd.exe 包装
              command: cmd.exe
              args:
                - /c
                - npx
                - -y
                - "@modelcontextprotocol/server-filesystem"
                - D:\workspace_java\xiaozhi-esp32-server-java
```

#### 示例 B：SSE / Streamable HTTP（远程 MCP）

```yaml
spring:
  ai:
    mcp:
      client:
        enabled: true
        sse:
          connections:
            my-remote-mcp:
              url: http://localhost:8080
        streamable-http:
          connections:
            another-mcp:
              url: http://localhost:3000
              endpoint: /mcp
```

#### 示例 C：Claude Desktop 格式 JSON

```yaml
spring:
  ai:
    mcp:
      client:
        stdio:
          servers-configuration: classpath:mcp-servers.json
```

`mcp-servers.json` 放在 `xiaozhi-dialogue/src/main/resources/`。

配置完成后 **重新编译并重启 dialogue**：

```powershell
mvn -pl xiaozhi-dialogue -am package -DskipTests
java -Djava.library.path=lib -jar xiaozhi-dialogue\target\xiaozhi-dialogue-5.0.0-exec.jar
```

参考：[Spring AI MCP Client 文档](https://docs.spring.io/spring-ai/reference/api/mcp/mcp-client-boot-starter-docs.html)

---

## 5. 配置文件与数据库对照

### 5.1 YAML（进程级）

| 文件 | 进程 | 相关配置 |
|------|------|----------|
| `xiaozhi-server/.../application.yml` | server :8091 | Redis、Flyway、`spring.ai.mcp.client` 基础项 |
| `xiaozhi-server/.../application-dev.yml` | server | MySQL 账号密码 |
| `xiaozhi-dialogue/.../application.yml` | dialogue :8092 | 端口 8092、VAD 模型路径 |
| `xiaozhi-dialogue/.../application-dev.yml` | dialogue | MySQL；**建议在此加 MCP 外部连接** |
| `web/.env.development` | 前端 :8084 | `VITE_WS_URL` → **8092** |

### 5.2 数据库表

| 表 | 用途 |
|----|------|
| `sys_config` | LLM / STT / TTS / OSS / Agent 平台配置 |
| `sys_role` | 角色绑定的 modelId、sttId、ttsId、温度等 |
| `sys_mcp_tool_exclude` | 全局/角色级 MCP 工具禁用列表 |
| `sys_device` | 设备 `mcpList`（设备上报的工具名） |

直接查库示例：

```sql
-- 查看 LLM 配置
SELECT configId, provider, configName, modelType, isDefault, state
FROM sys_config WHERE configType = 'llm';

-- 查看角色绑定的模型
SELECT roleId, roleName, modelType, modelId, sttId, ttsId FROM sys_role;
```

---

## 6. 常见问题：为什么 AI / MCP 不可用？

| 现象 | 可能原因 | 处理 |
|------|----------|------|
| Web 聊天无回复 / 连接失败 | `VITE_WS_URL` 指向 8091 | 改为 `ws://127.0.0.1:8092/ws/xiaozhi/v1` 并重启前端 |
| 提示未配置模型 | `sys_config` 无 LLM 或未设默认 | 模型配置里新增并设为默认 |
| 角色无声音 / 无识别 | 未绑 TTS/STT 或本地模型缺失 | 配 TTS/STT 或下载 Vosk/TTS 模型 |
| LLM 报 401 / 连接超时 | API Key 错误或网络 | 检查密钥、代理、Ollama 是否启动 |
| 只有 server 在跑 | dialogue 未启动 | 启动 :8092 进程 |
| MCP 工具列表为空 | 未打开角色编辑或未加载 | 角色管理 → 编辑 → 等待 MCP 工具加载 |
| 外部 MCP 工具不出现 | YAML 未配 connections 或配在 server 而非 dialogue | 按 §4.3 改 dialogue 配置并重启 |
| 设备 MCP 不工作 | 设备未连 8092 或固件不支持 | 查 dialogue 日志、确认 OTA 地址 |
| Vosk 初始化失败 | 缺 `models/vosk-model` | 运行 `download_stt.sh` 或配云端 STT |
| 本地 TTS 失败 | 缺 `models/tts` | 运行 `download_tts.sh` 或配 Edge/云端 TTS |

### 6.1 推荐日志级别（排查 AI）

在 `application-dev.yml` 临时增加：

```yaml
logging:
  level:
    com.xiaozhi.ai: DEBUG
    com.xiaozhi.dialogue.llm: DEBUG
    com.xiaozhi.ai.mcp: DEBUG
```

---

## 7. 快速验证清单

- [ ] MySQL / Redis 正常，server :8091 `actuator/health` = UP
- [ ] dialogue :8092 已启动，日志有 WebSocket 地址
- [ ] 模型配置中至少 1 条 LLM（`chat`）且 **设为默认**
- [ ] 默认角色已绑定该 LLM
- [ ] 前端 `VITE_WS_URL` 指向 **8092**
- [ ] （可选）MCP：角色里已勾选需要的内置工具
- [ ] （可选）外部 MCP：dialogue 的 YAML 已配 `stdio`/`sse` 并重启

---

## 8. 相关代码索引

| 模块 | 路径 | 说明 |
|------|------|------|
| 前端路由 | `web/src/router/index.ts` | `/config/*` 配置页 |
| 提供商表单 | `web/src/config/providerConfig.ts` | 各平台必填字段 |
| 角色 MCP UI | `web/src/views/RoleView.vue` | MCP 工具多选 |
| LLM 工厂 | `xiaozhi-ai/.../llm/factory/` | 各厂商 ChatModel |
| MCP API | `xiaozhi-server/.../McpToolController.java` | 工具启用/禁用 |
| 工具注册 | `xiaozhi-ai/.../ToolRegistrationService.java` | 会话工具编排 |
| 设备 MCP | `xiaozhi-dialogue/.../DeviceMcpService.java` | 设备工具协议 |

---

*文档版本：2026-06-27 · xiaozhi-parent 5.0.0*
