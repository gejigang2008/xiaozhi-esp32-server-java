# Windows 调试指南

本文档说明在 **Windows + Cursor / VS Code / IntelliJ IDEA** 下如何调试 **Xiaozhi ESP32 Server Java** 双进程后端与前端。

> 环境安装、数据库、模型下载见 [WINDOWS_DEPLOYMENT.md](./WINDOWS_DEPLOYMENT.md)

---

## 1. 调试前准备

### 1.1 确认依赖服务

| 服务 | 端口 | 检查命令 |
|------|------|----------|
| MySQL | 3306 | `Test-NetConnection localhost -Port 3306` |
| Redis | 6379 | `Test-NetConnection localhost -Port 6379` |

### 1.2 确认模型与原生库

dialogue 进程依赖 `lib/` 与 `models/`，调试前在 Git Bash 执行：

```bash
./scripts/download_models.sh status
```

至少保证 **VAD + 原生 DLL** 已就绪（`download_base.sh`）。

### 1.3 首次编译

```powershell
cd D:\workspace_java\xiaozhi-esp32-server-java
mvn clean install -DskipTests
```

---

## 2. 关键调试参数

两个 Java 进程必须使用以下配置，否则原生库和模型路径会错误：

| 参数 | 值 | 说明 |
|------|-----|------|
| **Working Directory** | 项目根目录 `xiaozhi-esp32-server-java/` | 使 `models/`、`lib/` 相对路径生效 |
| **VM Options** | `-Djava.library.path=lib` | 加载 sherpa-onnx、Vosk、onnxruntime DLL |
| **Active Profile** | `dev`（默认） | 使用 `application-dev.yml` 数据库配置 |
| **Main Class (server)** | `com.xiaozhi.XiaozhiApplication` | 模块 `xiaozhi-server` |
| **Main Class (dialogue)** | `com.xiaozhi.DialogueApplication` | 模块 `xiaozhi-dialogue` |

### 2.1 可选环境变量

```powershell
$env:HOST_IP = "192.168.1.100"   # 固定 OTA/WebSocket 广播 IP，便于 ESP32 调试
```

---

## 3. Cursor / VS Code 调试

项目已提供 `.vscode/launch.json`，打开项目后：

1. 按 `F5` 或「运行和调试」面板
2. 选择配置：
   - **Xiaozhi Server (8091)** — 管理后台
   - **Xiaozhi Dialogue (8092)** — 对话/WebSocket
   - **Full Stack (Server + Dialogue)** — 复合启动（同时调试两个进程）

### 3.1 推荐扩展

| 扩展 | 用途 |
|------|------|
| Extension Pack for Java | Maven、断点、热替换 |
| Vue - Official | 前端 `.vue` 支持 |
| Vue DevTools | 浏览器 Vue 组件调试 |

### 3.1 手动 launch.json 说明

```json
{
  "type": "java",
  "name": "Xiaozhi Server (8091)",
  "request": "launch",
  "mainClass": "com.xiaozhi.XiaozhiApplication",
  "projectName": "xiaozhi-server",
  "cwd": "${workspaceFolder}",
  "vmArgs": "-Djava.library.path=${workspaceFolder}/lib",
  "env": {
    "HOST_IP": "127.0.0.1"
  }
}
```

dialogue 配置类似，`mainClass` 改为 `com.xiaozhi.DialogueApplication`，`projectName` 为 `xiaozhi-dialogue`。

### 3.2 复合调试技巧

- **先启动 server，再启动 dialogue**：server 负责 Flyway 建表，dialogue 依赖已有表结构。
- 两个进程各开一个调试会话，断点互不影响。
- 修改代码后：Java 扩展支持 Hot Code Replace（仅方法体变更）；结构变更需重启。

---

## 4. IntelliJ IDEA 调试

### 4.1 导入项目

1. File → Open → 选择项目根目录 `pom.xml`（以 Maven 项目打开）
2. 等待 Maven 索引与依赖下载完成
3. Project SDK 设为 **JDK 21**

### 4.2 创建 Run Configuration — Server

| 字段 | 值 |
|------|-----|
| Type | Application |
| Name | Xiaozhi Server |
| Module | `xiaozhi-server` |
| Main class | `com.xiaozhi.XiaozhiApplication` |
| Working directory | `$PROJECT_DIR$` |
| VM options | `-Djava.library.path=$PROJECT_DIR$/lib` |
| Active profiles | `dev` |
| Environment variables | `HOST_IP=192.168.x.x`（可选） |

### 4.3 创建 Run Configuration — Dialogue

| 字段 | 值 |
|------|-----|
| Module | `xiaozhi-dialogue` |
| Main class | `com.xiaozhi.DialogueApplication` |
| 其余同 Server | |

### 4.4 复合配置（Compound）

Run → Edit Configurations → + → **Compound**：

- 添加 `Xiaozhi Server` + `Xiaozhi Dialogue`
- 一键 Debug 同时启动（建议 server 排在前面）

### 4.5 Maven 调试

对 `xiaozhi-server` 模块：

```
mvn spring-boot:run -pl xiaozhi-server -am
```

IDEA 中可用 Maven 面板右键 → Debug。

---

## 5. 前端调试

### 5.1 启动

```powershell
cd web
npm install
npm run dev
```

浏览器访问 http://localhost:8084 ，按 `F12` 打开开发者工具。

### 5.2 环境变量

复制 `web/.env.local.example` 为 `web/.env.local`：

```env
VITE_API_BASE_URL=/api
VITE_WS_URL=ws://127.0.0.1:8092/ws/xiaozhi/v1/
VITE_BACKEND_URL=http://localhost:8091
VITE_APP_TITLE=Connect Ai - 本地调试
```

| 变量 | 说明 |
|------|------|
| `VITE_API_BASE_URL` | REST 走 Vite 代理 `/api` → 8091 |
| `VITE_WS_URL` | Web 聊天 WebSocket，必须指向 **8092** |
| `VITE_BACKEND_URL` | 静态资源/上传文件回显地址 |

### 5.3 Vite 代理

`web/vite.config.ts` 将 `/api` 代理到 `http://localhost:8091`，修改后端端口时需同步调整 `VITE_BACKEND_URL` 或 `API_URL` 环境变量。

### 5.4 Vue DevTools

项目已集成 `vite-plugin-vue-devtools`，开发模式下浏览器可 inspect 组件状态、Pinia store。

---

## 6. 日志调试

### 6.1 日志文件位置

| 进程 | 控制台 | 文件 |
|------|--------|------|
| server | IDE 终端 | `logs/xiaozhi-server.log` |
| dialogue | IDE 终端 | `logs/xiaozhi-dialogue.log` |

### 6.2 调整日志级别

**临时（启动参数）**：

```
--logging.level.com.xiaozhi=DEBUG
--logging.level.com.xiaozhi.dialogue=TRACE
```

**持久（logback-spring.xml）**：

- server：`xiaozhi-server/src/main/resources/logback-spring.xml`
- dialogue：`xiaozhi-dialogue/src/main/resources/logback-spring.xml`

`dev` profile 下 `com.xiaozhi` 默认为 `DEBUG`，Spring AI 相关为 `TRACE`。

### 6.3 常用 Logger

| Logger | 用途 |
|--------|------|
| `com.xiaozhi.communication` | WebSocket 连接、消息 |
| `com.xiaozhi.dialogue` | 对话管道、VAD、STT/TTS |
| `com.xiaozhi.ai` | LLM 调用、MCP |
| `org.springframework.web` | HTTP 请求 |
| `com.baomidou.mybatisplus` | SQL（需额外设为 DEBUG） |

---

## 7. 远程调试（Attach）

若服务以 JAR 方式运行，可附加调试器：

**启动时加 JDWP**：

```powershell
java -agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=*:5005 `
  -Djava.library.path=lib `
  -jar xiaozhi-server\target\xiaozhi-server-5.0.0.jar
```

**VS Code Attach 配置**：

```json
{
  "type": "java",
  "name": "Attach to Server :5005",
  "request": "attach",
  "hostName": "localhost",
  "port": 5005
}
```

dialogue 使用不同端口（如 5006）避免冲突。

---

## 8. 分场景调试指南

### 8.1 REST API / 管理后台

| 入口 | 类 |
|------|-----|
| 用户登录 | `com.xiaozhi.server.web.auth.*` |
| 设备管理 | `com.xiaozhi.device.*` |
| 角色/模型配置 | `com.xiaozhi.role.*`、`com.xiaozhi.config.*` |
| 文件上传 | `com.xiaozhi.file.FileUploadController` |

**Swagger**：http://localhost:8091/swagger-ui.html

只需启动 **xiaozhi-server**，无需 dialogue。

### 8.2 WebSocket / 设备对话

| 入口 | 类 |
|------|-----|
| WS 注册 | `com.xiaozhi.communication.server.websocket.WebSocketConfig` |
| 消息处理 | `com.xiaozhi.communication.server.websocket.WebSocketHandler` |
| 对话管道 | `com.xiaozhi.dialogue.*` |
| 地址组装 | `com.xiaozhi.communication.ServerAddressProvider` |

需同时启动 **server + dialogue**。WebSocket 路径：`/ws/xiaozhi/v1/`（端口 **8092**）。

启动后日志应出现：

```
WebSocket服务地址: ws://<IP>:8092/ws/xiaozhi/v1/
```

### 8.3 Flyway 数据库迁移

- 仅在 **xiaozhi-server** 启动时执行
- 脚本目录：`xiaozhi-server/src/main/resources/db/migration/`
- 调试迁移问题：在 `V1__init.sql` 等文件设断点无效，查看启动日志中 `Flyway` 输出

```powershell
# 查看已执行版本
mysql -u xiaozhi -p123456 xiaozhi -e "SELECT * FROM flyway_schema_history;"
```

### 8.4 Redis / 缓存 / 设备注册

| 组件 | 说明 |
|------|------|
| Spring Cache | `spring.cache.type=redis` |
| Sa-Token | JWT + Redis 存储 Session |
| Redisson | 分布式锁，配置见 `redisson-config.yml` |
| Pub/Sub | dialogue 多实例协作 |

可用 **Redis Insight** 或 `redis-cli` 查看 key：

```powershell
redis-cli
KEYS *
```

### 8.5 LLM / MCP / 工具调用

断点建议：

- `com.xiaozhi.ai.llm.*` — 模型工厂与调用
- `com.xiaozhi.dialogue.llm.tool.*` — Function Call
- `com.xiaozhi.ai.mcp.*` — MCP 客户端

dev 环境 logback 已对 `com.xiaozhi.dialogue.llm.tool` 开启 TRACE。

### 8.6 本地 STT/TTS

依赖 `lib/` DLL 与 `models/`：

- VAD：`models/silero_vad.onnx`
- Vosk STT：`models/vosk-model/`
- sherpa-onnx TTS：`models/tts/`

若调试云端 STT/TTS，在管理后台配置第三方 API，可跳过本地模型，但仍需 VAD + 基础 DLL。

---

## 9. 单元测试调试

```powershell
# 运行 server 模块测试
mvn test -pl xiaozhi-server

# 单个测试类
mvn test -pl xiaozhi-server -Dtest=UserControllerTest
```

IDE 中在测试类/方法旁点击 Debug 图标。测试同样需要：

```
-Djava.library.path=${workspaceFolder}/lib
```

（`xiaozhi-server/pom.xml` 的 surefire 插件已配置。）

---

## 10. 常见调试问题

| 问题 | 处理 |
|------|------|
| 断点不生效 / 源码对不上 | Maven → Reload；Rebuild Project |
| `UnsatisfiedLinkError` | 检查 Working Directory 为项目根；`-Djava.library.path=lib` |
| dialogue 启动报找不到表 | 先启动 server 完成 Flyway 迁移 |
| WebSocket 8092 连接拒绝 | 确认 dialogue 进程已启动；端口未被占用 |
| 前端 API 404 | 确认 server :8091 运行；Vite 代理配置正确 |
| Web 聊天 WS 失败 | `VITE_WS_URL` 改为 8092 端口 |
| OTA 地址是 127.0.0.1 | 设置 `HOST_IP` 为局域网 IP 供 ESP32 使用 |
| MyBatis SQL 看不到 | 添加 `--logging.level.com.xiaozhi.*.dal=DEBUG` 或 mapper DEBUG |
| 热替换失败 | 修改了方法签名/类结构，需重启进程 |
| 多模块找不到类 | 先 `mvn install`，确保依赖模块已安装到本地仓库 |

---

## 11. 推荐调试工作流

```
1. 启动 MySQL + Redis
2. Debug「Xiaozhi Server」→ 等待 Flyway 完成 + OTA 地址打印
3. Debug「Xiaozhi Dialogue」→ 等待 WebSocket 地址打印
4. npm run dev 启动前端
5. 浏览器登录 admin/123456
6. 按需在前/后端设断点联调
```

**仅改管理后台 API**：只启 server 即可。

**设备/WebSocket/语音对话**：server + dialogue 都必须运行。

---

## 12. 相关文档

- [WINDOWS_DEPLOYMENT.md](./WINDOWS_DEPLOYMENT.md) — 完整部署流程
- [DOCKER.md](./DOCKER.md) — 容器化部署
- [README.md](../README.md) — 项目总览
