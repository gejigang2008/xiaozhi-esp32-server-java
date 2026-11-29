# Windows 部署手册

本文档面向 **Windows 10/11** 环境，说明如何从零部署 **Xiaozhi ESP32 Server Java** 完整开发/测试环境。

> 调试与 IDE 断点说明见 [WINDOWS_DEBUG.md](./WINDOWS_DEBUG.md)

---

## 1. 项目概览

### 1.1 架构

项目采用 **多模块 Maven + 双进程** 架构，两个 Java 进程共享 MySQL 与 Redis：

| 进程 | 模块 | 默认端口 | 职责 |
|------|------|----------|------|
| xiaozhi-server | `xiaozhi-server` | **8091** | 管理后台 REST API、用户/设备/角色管理、Flyway 数据库迁移、OTA |
| xiaozhi-dialogue | `xiaozhi-dialogue` | **8092** | WebSocket/MQTT 实时对话、STT/TTS/LLM 管道、设备会话 |
| 前端 | `web/` | **8084** | Vue3 管理界面（Vite 开发服务器） |

```
┌─────────────┐     HTTP :8091      ┌──────────────────┐
│  web :8084  │ ──────────────────► │  xiaozhi-server  │
└─────────────┘                     └────────┬─────────┘
       │                                     │
       │ WS :8092                            │ MySQL + Redis
       ▼                                     ▼
┌──────────────────┐              ┌──────────────────┐
│ xiaozhi-dialogue │ ◄──────────► │  MySQL / Redis   │
└──────────────────┘              └──────────────────┘
       ▲
       │ WebSocket /ws/xiaozhi/v1/
       │
  ESP32 设备 / 浏览器 Web 聊天
```

### 1.2 Maven 模块

| 模块 | 说明 |
|------|------|
| `xiaozhi-common` | 公共模型、工具类、地址提供器 |
| `xiaozhi-service` | 业务服务层（用户、设备、角色、配置等） |
| `xiaozhi-ai` | LLM / STT / TTS / MCP 能力封装 |
| `xiaozhi-dialogue` | 对话层（WebSocket、音频管道） |
| `xiaozhi-server` | 启动器 + Controller，聚合所有模块 |

### 1.3 关键目录（项目根目录下）

| 路径 | 说明 | 是否在 Git 中 |
|------|------|---------------|
| `lib/` | sherpa-onnx、onnxruntime、Vosk 等 **原生 DLL** | 否，需脚本下载 |
| `models/` | VAD、Vosk STT、TTS 等模型文件 | 否，需脚本下载 |
| `logs/` | 运行时日志（自动创建） | 否 |
| `web/` | Vue3 前端 | 是 |

> **工作目录必须为项目根目录**，否则 `models/`、`lib/` 相对路径会失效。Maven 插件与 bin 脚本已配置 `-Djava.library.path=lib` 且 workingDirectory 指向根目录。

---

## 2. 环境要求

| 组件 | 版本要求 | 用途 |
|------|----------|------|
| Windows | 10 / 11 | 操作系统 |
| JDK | **21** | 编译与运行（`pom.xml` 指定） |
| Maven | 3.8+ | 构建 |
| MySQL | **8.0** | 主数据库 |
| Redis | **7.x** | 缓存、Session、Pub/Sub、设备注册 |
| Node.js | **20.19+** 或 **22.12+** | 前端开发 |
| Git Bash | 可选但推荐 | 运行 `bin/*.sh`、`scripts/*.sh` |

### 2.1 安装 JDK 21 与 Maven

**JDK 21**（任选其一）：

- [Oracle JDK 21](https://www.oracle.com/java/technologies/downloads/#java21)
- [Eclipse Temurin 21](https://adoptium.net/)

**Maven**：从 [Apache Maven](https://maven.apache.org/download.cgi) 下载解压。

**环境变量**（系统属性 → 高级 → 环境变量）：

| 变量 | 示例值 |
|------|--------|
| `JAVA_HOME` | `C:\Program Files\Eclipse Adoptium\jdk-21.0.x` |
| `MAVEN_HOME` | `D:\tools\apache-maven-3.9.9` |
| `Path` | 追加 `%JAVA_HOME%\bin` 和 `%MAVEN_HOME%\bin` |

**验证**（新开 PowerShell / CMD）：

```powershell
java -version    # 应显示 21.x
mvn -version     # 应显示 Apache Maven 3.x
```

若命令找不到，请重启终端或注销后重试。

### 2.2 安装 Node.js

从 [Node.js LTS](https://nodejs.org/) 安装，验证：

```powershell
node -v
npm -v
```

---

## 3. 数据库与 Redis

### 3.1 方式 A：本机安装（你已配置的情况）

确保 MySQL 与 Redis 服务已启动：

```powershell
# 检查 MySQL（若已加入 Path）
mysql --version

# 检查 Redis 端口
Test-NetConnection localhost -Port 6379
Test-NetConnection localhost -Port 3306
```

**创建数据库与用户**（若尚未创建）：

```sql
CREATE DATABASE IF NOT EXISTS xiaozhi CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'xiaozhi'@'localhost' IDENTIFIED BY '123456';
GRANT ALL PRIVILEGES ON xiaozhi.* TO 'xiaozhi'@'localhost';
FLUSH PRIVILEGES;
```

> **无需手动导入表结构**。`xiaozhi-server` 启动时 Flyway 会自动执行 `xiaozhi-server/src/main/resources/db/migration/` 下的迁移脚本。`xiaozhi-dialogue` 禁用了 Flyway，避免多实例重复迁移。

**默认连接配置**（`application-dev.yml`）：

```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/xiaozhi?...
    username: xiaozhi
    password: 123456
  data:
    redis:
      host: localhost
      port: 6379
      database: 0
```

若你的账号/密码不同，请修改：

- `xiaozhi-server/src/main/resources/application-dev.yml`
- `xiaozhi-dialogue/src/main/resources/application-dev.yml`

### 3.2 方式 B：Docker 仅跑数据库（推荐混合开发）

应用本机运行，MySQL + Redis 用容器：

```powershell
cd D:\workspace_java\xiaozhi-esp32-server-java
docker compose -f docker-compose-db.yml up -d
```

| 服务 | 端口 | 默认账号 |
|------|------|----------|
| MySQL | 3306 | 用户 `xiaozhi` / 密码 `123456`，库名 `xiaozhi` |
| Redis | 6379 | 无密码 |

查看状态：

```powershell
docker compose -f docker-compose-db.yml ps
```

---

## 4. 下载模型与原生库

`models/` 与 `lib/` 不在 Git 仓库中，**首次部署必须下载**。

### 4.1 使用 Git Bash（推荐）

在项目根目录打开 **Git Bash**：

```bash
# 下载全部（VAD + 原生库 + STT + TTS）
./scripts/download_models.sh

# 查看下载状态
./scripts/download_models.sh status
```

**若使用云端 STT/TTS**（不用本地 Vosk/sherpa-onnx），至少下载基础依赖：

```bash
./scripts/download_base.sh    # VAD 模型 + Windows DLL，必须
```

脚本会自动检测 **win-x64** 平台，下载到：

- `lib/` → `sherpa-onnx-jni.dll`、`onnxruntime.dll`、`vosk.dll` 等
- `models/silero_vad.onnx` → VAD 语音检测
- `models/vosk-model/` → 本地 STT（可选）
- `models/tts/` → 本地 TTS（可选）

### 4.2 手动下载 Vosk 模型（备选）

从 [Vosk 模型列表](https://alphacephei.com/vosk/models) 下载中文模型（如 `vosk-model-cn-0.22`），解压后重命名为：

```
models/vosk-model/
```

---

## 5. 编译项目

在项目根目录执行：

```powershell
cd D:\workspace_java\xiaozhi-esp32-server-java
mvn clean install -DskipTests
```

首次构建会从 Maven 中央仓库/阿里云镜像拉取依赖，耗时较长。

**仅编译单个模块及其依赖**：

```powershell
mvn clean install -DskipTests -pl xiaozhi-server -am
mvn clean install -DskipTests -pl xiaozhi-dialogue -am
```

---

## 6. 启动服务

### 6.1 方式一：IDE 启动（开发推荐）

见 [WINDOWS_DEBUG.md](./WINDOWS_DEBUG.md)。项目已提供 `.vscode/launch.json`，Cursor / VS Code 可直接 F5 调试。

### 6.2 方式二：PowerShell 手动启动 JAR

编译完成后，**开两个终端**，均在项目根目录：

**终端 1 — xiaozhi-server（8091）**：

```powershell
cd D:\workspace_java\xiaozhi-esp32-server-java
java -Djava.library.path=lib -jar xiaozhi-server\target\xiaozhi-server-5.0.0.jar
```

**终端 2 — xiaozhi-dialogue（8092）**：

```powershell
cd D:\workspace_java\xiaozhi-esp32-server-java
java -Djava.library.path=lib -jar xiaozhi-dialogue\target\xiaozhi-dialogue-5.0.0-exec.jar
```

> JAR 版本号以 `pom.xml` 中 `<version>` 为准，可用 `dir xiaozhi-server\target\*.jar` 确认实际文件名。

**启动成功标志**：

- server 日志输出 `OTA服务地址: http://<IP>:8091/api/device/ota`
- dialogue 日志输出 `WebSocket服务地址: ws://<IP>:8092/ws/xiaozhi/v1/`

### 6.3 方式三：Git Bash 脚本

```bash
bin/all.sh start      # 编译并启动 server + dialogue
bin/all.sh status     # 查看状态
bin/all.sh stop       # 停止
bin/server.sh start   # 仅启动 server
bin/dialogue.sh start # 仅启动 dialogue
```

### 6.4 启动前端

```powershell
cd D:\workspace_java\xiaozhi-esp32-server-java\web
npm install
npm run dev
```

前端开发服务器默认 `http://localhost:8084`，API 通过 Vite 代理转发到 `8091`。

**Web 聊天 WebSocket 配置**（`web/.env.development` 或复制 `web/.env.local.example` 为 `.env.local`）：

```env
VITE_WS_URL=ws://127.0.0.1:8092/ws/xiaozhi/v1/
VITE_BACKEND_URL=http://localhost:8091
```

> 注意：设备 WebSocket 在 **8092（dialogue）**，不是 8091。若 Web 聊天连不上，请检查此项。

---

## 7. 访问与默认账号

| 服务 | 地址 |
|------|------|
| 前端管理界面 | http://localhost:8084 |
| 后台 API | http://localhost:8091 |
| Swagger 文档 | http://localhost:8091/swagger-ui.html |
| WebSocket（设备/对话） | ws://\<本机IP\>:8092/ws/xiaozhi/v1/ |
| OTA 地址 | http://\<本机IP\>:8091/api/device/ota |

**默认管理员**：`admin` / `123456`

> **部署后 AI / MCP 不能直接用**：Fresh install 不会预填 LLM API Key。请阅读 **[AI 与 MCP 配置指南](./WINDOWS_AI_MCP配置.md)**，在管理后台配置模型、绑定角色，并确认 WebSocket 指向 **8092**。

---

## 8. ESP32 设备接入

设备不能使用 `localhost`，需使用 **局域网 IP**。

### 8.1 设置 HOST_IP 环境变量（推荐）

在启动 Java 进程前设置：

```powershell
$env:HOST_IP = "192.168.1.100"   # 替换为你的局域网 IP
java -Djava.library.path=lib -jar xiaozhi-server\target\xiaozhi-server-5.0.0.jar
```

支持的环境变量名：`HOST_IP`、`DOCKER_HOST_IP`、`HOST_ADDR`、`LOCAL_IP`、`XIAOZHI_HOST_IP`。

未设置时，程序会通过网卡/外网 API 自动探测 IP（`CmsUtils.getServerIp()`）。

### 8.2 查看本机 IP

```powershell
ipconfig
# 查找「以太网适配器」或「WLAN」下的 IPv4 地址
```

### 8.3 防火墙

允许入站端口（管理员 PowerShell）：

```powershell
New-NetFirewallRule -DisplayName "Xiaozhi Server" -Direction Inbound -LocalPort 8091,8092,8084 -Protocol TCP -Action Allow
```

---

## 9. 生产 / 自定义配置

### 9.1 切换 Profile

默认 `spring.profiles.active=dev`。生产环境：

```powershell
java -Djava.library.path=lib -jar xiaozhi-server-5.0.0.jar --spring.profiles.active=prod
```

生产配置：`application-prod.yml`（含域名 `xiaozhi.server.domain` 等）。

### 9.2 常用配置项

| 配置项 | 文件 | 说明 |
|--------|------|------|
| `server.port` | `application.yml` | HTTP 端口 |
| `spring.datasource.*` | `application-dev.yml` | 数据库 |
| `spring.data.redis.*` | `application.yml` | Redis |
| `xiaozhi.runtime.native-lib-dir` | `application.yml` | 原生库目录，默认 `lib` |
| `xiaozhi.runtime.vosk-model-dir` | `application.yml` | Vosk 模型目录 |
| `xiaozhi.server.domain` | `application-prod.yml` | 生产域名（HTTPS/WSS） |

### 9.3 Docker 全量部署

见 [DOCKER.md](./DOCKER.md)：

```powershell
docker compose up -d
```

---

## 10. 常见问题

| 现象 | 原因与处理 |
|------|------------|
| `'java' 不是内部或外部命令` | JDK 未安装或未加入 Path，检查 `JAVA_HOME` |
| `'mvn' 不是内部或外部命令` | Maven 未加入 Path |
| MySQL 连接失败 | 确认 MySQL 服务运行；检查用户名密码与 `application-dev.yml` 一致 |
| Redis 连接失败 | 确认 Redis 运行在 6379；或检查防火墙 |
| `UnsatisfiedLinkError` / 找不到 DLL | 未下载 `lib/` 原生库，执行 `./scripts/download_base.sh` |
| VAD/STT 初始化失败 | 未下载 `models/`，执行 `./scripts/download_models.sh` 或至少 `download_base.sh` |
| 端口被占用 | `netstat -ano \| findstr :8091` 查 PID，`taskkill /PID <pid> /F` 结束进程 |
| Flyway 迁移失败 | 检查数据库权限；必要时备份后清空库重新迁移 |
| Web 聊天 WebSocket 失败 | 确认 `VITE_WS_URL` 指向 **8092**；dialogue 进程已启动 |
| ESP32 连不上 | 使用局域网 IP 而非 localhost；检查防火墙 8092 端口 |
| Maven 构建慢/失败 | 项目已配置阿里云镜像；检查网络代理 |
| bin 脚本无法运行 | 需 Git Bash 或 WSL，Windows 原生 CMD 不支持 `.sh` |

### 10.1 查看日志

| 来源 | 路径 |
|------|------|
| server 文件日志 | `logs/xiaozhi-server.log` |
| dialogue 文件日志 | `logs/xiaozhi-dialogue.log` |
| bin 脚本启动 | `logs/xiaozhi-server.log`、`logs/xiaozhi-dialogue.log` |

### 10.2 重置数据库

```sql
DROP DATABASE xiaozhi;
CREATE DATABASE xiaozhi CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
-- 重新授权用户后重启 xiaozhi-server，Flyway 会重新建表
```

---

## 11. 部署检查清单

- [ ] JDK 21、`java -version` 正常
- [ ] Maven 3.x、`mvn -version` 正常
- [ ] MySQL 8.0 运行，库 `xiaozhi` 已创建
- [ ] Redis 7 运行，6379 可连接
- [ ] `application-dev.yml` 数据库/Redis 配置正确
- [ ] `./scripts/download_base.sh` 或 `download_models.sh` 已执行
- [ ] `mvn clean install -DskipTests` 编译成功
- [ ] xiaozhi-server :8091 启动，OTA 地址已打印
- [ ] xiaozhi-dialogue :8092 启动，WebSocket 地址已打印
- [ ] 前端 `npm run dev`，http://localhost:8084 可访问
- [ ] admin / 123456 可登录
- [ ] （可选）ESP32 使用局域网 IP + 防火墙已放行

---

## 12. 相关文档

- [WINDOWS_部署复盘.md](./WINDOWS_部署复盘.md) — **真实踩坑记录、JDK/ONNX 冲突解法、速查表**
- [WINDOWS_DEBUG.md](./WINDOWS_DEBUG.md) — IDE 调试、断点、日志级别
- [DOCKER.md](./DOCKER.md) — Docker 全量部署
- [CENTOS_DEVELOPMENT.md](./CENTOS_DEVELOPMENT.md) — Linux 生产部署参考
- [INTEGRATION.md](./INTEGRATION.md) — 双仓库对接总览与联调清单
- [FIRMWARE-BUILD.md](./FIRMWARE-BUILD.md) — 指向 `xiaozhi-esp32` 固件编译文档
- 固件仓库 [docs/BUILD.md](../xiaozhi-esp32/docs/BUILD.md) — ESP32 编译与烧录（主文档）
