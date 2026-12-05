# Xiaozhi ESP32 Server Java — Windows 部署复盘

> 本文档记录 **2026-06-27** 在 Windows 10/11 上从零部署本项目的完整过程、踩坑与最终解法。  
> 配套文档：[WINDOWS_DEPLOYMENT.md](./WINDOWS_DEPLOYMENT.md) · [WINDOWS_DEBUG.md](./WINDOWS_DEBUG.md)

---

## 1. 目标与环境

### 1.1 要跑起来的东西

| 组件 | 端口 | 说明 |
|------|------|------|
| MySQL 8.0 | 3306 | 主数据库 |
| Redis 7 | 6379 | 缓存 / Session / Pub-Sub |
| xiaozhi-server | **8091** | 管理后台 API、Flyway 迁移 |
| xiaozhi-dialogue | **8092** | WebSocket 对话、VAD/STT/TTS |
| web (Vite) | **8084** | Vue3 管理界面 |

### 1.2 本机实际路径（复盘时）

| 项目 | 路径 |
|------|------|
| 项目根目录 | `D:\workspace_java\xiaozhi-esp32-server-java` |
| JDK 21 | `D:\software\jdk-21.0.2` |
| Maven | `D:\software\apache-maven-3.8.6` |
| MySQL | `D:\software\mysql-8.0.46-winx64` |
| Node.js | `D:\nvm4w\nodejs` |

### 1.3 数据库默认账号

```yaml
# application-dev.yml
spring.datasource.url: jdbc:mysql://localhost:3306/xiaozhi?...
spring.datasource.username: xiaozhi
spring.datasource.password: 123456
spring.data.redis.host: localhost
spring.data.redis.port: 6379
```

---

## 2. 正确部署顺序（推荐）

```
① 安装 JDK 21 / Maven / MySQL / Redis / Node.js
② 创建数据库与用户 xiaozhi / 123456
③ 下载 models/ 与 lib/ 原生库（Git Bash）
④ mvn clean install -DskipTests
⑤ 处理 JDK 与 ONNX 运行库冲突（见 §5.3，关键！）
⑥ 启动 xiaozhi-server（8091）→ 等待 Flyway 完成
⑦ 启动 xiaozhi-dialogue（8092）
⑧ 启动 web 前端（8084）
```

> **原则**：server 必须先于 dialogue 启动（Flyway 只在 server 执行）。

---

## 3. 编译与启动命令（PowerShell）

### 3.1 编译

```powershell
cd D:\workspace_java\xiaozhi-esp32-server-java
D:\software\apache-maven-3.8.6\bin\mvn.cmd clean install -DskipTests
```

### 3.2 启动 server（8091）

```powershell
cd D:\workspace_java\xiaozhi-esp32-server-java
D:\software\jdk-21.0.2\bin\java.exe `
  -Djava.library.path=lib `
  -Donnxruntime.native.path=D:\workspace_java\xiaozhi-esp32-server-java\lib `
  -jar xiaozhi-server\target\xiaozhi-server-5.0.0.jar
```

### 3.3 启动 dialogue（8092）

```powershell
cd D:\workspace_java\xiaozhi-esp32-server-java
D:\software\jdk-21.0.2\bin\java.exe `
  -Djava.library.path=lib `
  -Donnxruntime.native.path=D:\workspace_java\xiaozhi-esp32-server-java\lib `
  -jar xiaozhi-dialogue\target\xiaozhi-dialogue-5.0.0-exec.jar
```

### 3.4 启动前端（8084）

```powershell
cd D:\workspace_java\xiaozhi-esp32-server-java\web
npm install   # 首次
npm run dev
```

### 3.5 访问地址

| 服务 | 地址 |
|------|------|
| 前端 | http://localhost:8084 |
| 后台 API | http://localhost:8091 |
| Swagger | http://localhost:8091/swagger-ui.html |
| WebSocket | ws://\<本机IP\>:8092/ws/xiaozhi/v1/ |
| 默认账号 | admin / 123456 |

---

## 4. 问题复盘（按出现顺序）

### 问题 1：`java` / `mvn` 命令找不到

**现象**

```
'java' 不是内部或外部命令
'mvn' 不是内部或外部命令
```

**原因**：JDK / Maven 未加入系统 `Path`，或终端未重启。

**解决**

1. 设置 `JAVA_HOME` → `D:\software\jdk-21.0.2`
2. 设置 `MAVEN_HOME` → `D:\software\apache-maven-3.8.6`
3. `Path` 追加 `%JAVA_HOME%\bin` 和 `%MAVEN_HOME%\bin`
4. **新开** PowerShell 验证：`java -version`、`mvn -version`

---

### 问题 2：Flyway 迁移失败 — `CREATE USER` 权限不足

**现象**（`logs/xiaozhi-server.log`）

```
Migration of schema `xiaozhi` to version "1 - init" failed
Access denied; you need (at least one of) the CREATE USER privilege(s)
Location: db/migration/V1__init.sql Line: 7
```

**原因**：`V1__init.sql` 开头包含 `CREATE USER`、`GRANT` 等语句，需要 MySQL **root** 权限；应用使用的 `xiaozhi` 用户只有库权限。

**解决**

1. **推荐（已改代码）**：从 `V1__init.sql` 中移除建用户语句，数据库用户由部署脚本预先创建（见 [WINDOWS_DEPLOYMENT.md §3](./WINDOWS_DEPLOYMENT.md)）。
2. 若 Flyway 已半失败，清空迁移记录后重试：

```powershell
# 使用 MySQL 客户端（路径按本机调整）
D:\software\mysql-8.0.46-winx64\bin\mysql.exe --defaults-extra-file=你的.cnf -e "DROP TABLE IF EXISTS xiaozhi.flyway_schema_history;"
```

3. 重新编译并启动 server，Flyway 会重新执行 V1～V10。

**验证**

```powershell
# server 日志应出现
Successfully applied 10 migrations to schema `xiaozhi`
Started XiaozhiApplication
OTA服务地址: http://192.168.x.x:8091/api/device/ota
```

---

### 问题 3：dialogue 比 server 先启动 — 表不存在

**现象**

```
Table 'xiaozhi.sys_config' doesn't exist
```

**原因**：dialogue 与 server 同时启动，dialogue 在 Flyway 建表完成前就查库。

**解决**：**先等 server 完全启动**（约 10～45 秒，视机器而定），再启动 dialogue。

---

### 问题 4：`lib/`、`models/` 缺失

**现象**

```
Vosk model directory not found: ...\models\vosk-model
UnsatisfiedLinkError / 找不到 DLL
```

**原因**：Git 仓库不包含模型和原生库，需脚本下载。

**解决**（Git Bash）

```bash
cd /d/workspace_java/xiaozhi-esp32-server-java
./scripts/download_base.sh      # 至少：VAD + Windows DLL
./scripts/download_models.sh    # 完整：含 STT/TTS
./scripts/download_models.sh status
```

**Windows 下 DLL 位置注意**

脚本解压后 DLL 可能在子目录：

```
lib/sherpa-onnx-v1.12.23-win-x64-jni/lib/*.dll
```

需复制到 `lib/` 根目录，或确保启动参数 `-Djava.library.path=lib` 且目录结构正确：

```
lib/
  onnxruntime.dll              ← Maven 1.23.2 版本（约 14MB）
  onnxruntime4j_jni.dll
  sherpa-onnx-jni.dll
  onnxruntime_providers_shared.dll
models/
  silero_vad.onnx
```

---

### 问题 5：dialogue 启动失败 — 误以为是 VC++ 未安装 ⭐ 重点

**现象**（`logs/xiaozhi-dialogue.log`）

```
ONNX Runtime native libraries加载失败，请安装Visual C++ Redistributable
onnxruntime.dll: 动态链接库(DLL)初始化例程失败
```

**容易误判**：日志提示安装 VC++，且链接正是  
https://aka.ms/vs/17/release/vc_redist.x64.exe

**实际排查结果**

| 检查项 | 结果 |
|--------|------|
| VC++ Redistributable 注册表 | ✅ 已安装 v14.44.35211.00 |
| `C:\Windows\System32\msvcp140.dll` | ✅ 存在，版本 14.44 |
| `C:\Windows\System32\vcruntime140.dll` | ✅ 存在 |

**真正根因：JDK 自带旧版 VC++ 运行库与 ONNX 1.23.2 冲突**

```
D:\software\jdk-21.0.2\bin\msvcp140.dll     → 14.31.31103.0（旧）
C:\Windows\System32\msvcp140.dll              → 14.44.35211.0（新）
```

Java 进程加载 `onnxruntime.dll` 时，会优先使用 **JDK\bin** 目录下的旧版 `msvcp140.dll`，导致 DLL 初始化失败。  
这是 [ONNX Runtime 官方已知问题](https://github.com/microsoft/onnxruntime/issues/24287)（1.21+ 在 Windows + 部分 JDK 上常见），**与是否安装 vc_redist 无关**。

**解决方案 A（本次采用，立即生效）**

将 JDK 目录下 3 个文件重命名为 `.bak`（不删除，可恢复）：

```powershell
$jdkBin = "D:\software\jdk-21.0.2\bin"
Rename-Item "$jdkBin\msvcp140.dll"      "$jdkBin\msvcp140.dll.bak"
Rename-Item "$jdkBin\vcruntime140.dll"  "$jdkBin\vcruntime140.dll.bak"
Rename-Item "$jdkBin\vcruntime140_1.dll" "$jdkBin\vcruntime140_1.dll.bak"
```

**验证 ONNX 能否加载**

```powershell
# 修复后应能正常输出 OrtEnvironment，而非 UnsatisfiedLinkError
# （可用临时 Java 测试类调用 ai.onnxruntime.OrtEnvironment.getEnvironment()）
```

**解决方案 B（长期推荐）**

- 升级到 **较新的 JDK 21 发行版**（如最新 Eclipse Temurin 21），其 bundled VC++ DLL 通常更新
- 或使用 **Microsoft Build of OpenJDK**

**解决方案 C（备选）**

- 降级 `onnxruntime` 至 1.20.0（需改 `pom.xml` 并重新编译，未在本次采用）

**修复后 dialogue 成功标志**

```
Silero VAD模型初始化成功
WebSocket服务地址: ws://192.168.x.x:8092/ws/xiaozhi/v1/
Started DialogueApplication
```

---

### 问题 6：前端 WebSocket 地址配置

**说明**：设备 / Web 聊天的 WebSocket 在 **8092（dialogue）**，不是 8091。

检查 `web/.env.development` 或 `web/.env.local`：

```env
VITE_WS_URL=ws://127.0.0.1:8092/ws/xiaozhi/v1/
VITE_BACKEND_URL=http://localhost:8091
```

---

## 5. 快速诊断手册

### 5.1 端口检查

```powershell
netstat -ano | findstr ":3306 :6379 :8084 :8091 :8092"
```

期望：五个端口均有 `LISTENING`（MySQL/Redis/前端/server/dialogue）。

### 5.2 依赖服务

```powershell
Test-NetConnection localhost -Port 3306
Test-NetConnection localhost -Port 6379
```

### 5.3 JDK 与 ONNX 冲突检查 ⭐

```powershell
# 若存在且版本较旧（如 14.31），即为冲突源
Get-Item "D:\software\jdk-21.0.2\bin\msvcp140.dll" -ErrorAction SilentlyContinue |
  Select-Object FullName, @{N='Version';E={$_.VersionInfo.FileVersion}}

Get-Item "C:\Windows\System32\msvcp140.dll" |
  Select-Object FullName, @{N='Version';E={$_.VersionInfo.FileVersion}}
```

若 JDK 内版本 **低于** System32，且 dialogue 报 `onnxruntime.dll 初始化失败` → 按 §4 问题 5 处理。

### 5.4 VC++ 安装检查

```powershell
Get-ItemProperty "HKLM:\SOFTWARE\Microsoft\VisualStudio\14.0\VC\Runtimes\x64" |
  Select-Object Installed, Version
```

`Installed = 1` 且 Version ≥ 14.40 通常足够；**但仍需排除 JDK 冲突**。

### 5.5 日志位置

| 进程 | 日志文件 |
|------|----------|
| server | `logs/xiaozhi-server.log` |
| dialogue | `logs/xiaozhi-dialogue.log` |
| server 错误 | `logs/xiaozhi-server-error.log` |
| dialogue 错误 | `logs/xiaozhi-dialogue-error.log` |

### 5.6 API 健康检查

```powershell
Invoke-WebRequest http://localhost:8091/actuator/health -UseBasicParsing
# 期望: {"status":"UP"}
```

---

## 6. 常见错误 → 对策速查

| 错误关键词 | 最可能原因 | 对策 |
|------------|------------|------|
| `CREATE USER privilege` | Flyway V1 需 root | 预建用户 + 改 V1 脚本 / 重置 flyway 表 |
| `sys_xxx doesn't exist` | dialogue 先于 server 启动 | 先启 server，等 Flyway 完成 |
| `Vosk model directory not found` | 未下载 STT 模型 | `download_stt.sh` 或后台配云端 STT |
| `onnxruntime.dll 初始化失败` | **JDK 旧 msvcp140 冲突** | 重命名 JDK\bin 下 3 个 DLL 为 .bak |
| `请安装 Visual C++ Redistributable` | 同上（误导性提示） | 不要只看文案，按 §5.3 查 JDK |
| `UnsatisfiedLinkError` sherpa/vosk | lib/ 未下载或路径错 | `download_base.sh`，确认 `-Djava.library.path=lib` |
| 8084 能开、8092 连不上 | dialogue 未运行 | 查 dialogue 日志，按上文修 ONNX |
| ESP32 连不上 localhost | 设备不能用 127.0.0.1 | 设 `HOST_IP=局域网IP`，防火墙放行 8092 |

---

## 7. 最终成功状态（复盘结论）

```
✅ MySQL 3306 / Redis 6379
✅ 前端 8084
✅ xiaozhi-server 8091 — Flyway v10，OTA 地址已打印
✅ xiaozhi-dialogue 8092 — VAD 初始化成功，WebSocket 已监听
✅ JDK\bin 下 msvcp140 等已重命名为 .bak
```

**关键经验**：Windows 上 dialogue 起不来时，**不要只盯着 VC++ 安装**；优先对比 **JDK\bin 与 System32 的 msvcp140.dll 版本**。

---

## 8. 恢复 / 回滚

### 8.1 恢复 JDK 自带 DLL（若需还原）

```powershell
$jdkBin = "D:\software\jdk-21.0.2\bin"
Rename-Item "$jdkBin\msvcp140.dll.bak"      "$jdkBin\msvcp140.dll"      -ErrorAction SilentlyContinue
Rename-Item "$jdkBin\vcruntime140.dll.bak"  "$jdkBin\vcruntime140.dll"  -ErrorAction SilentlyContinue
Rename-Item "$jdkBin\vcruntime140_1.dll.bak" "$jdkBin\vcruntime140_1.dll" -ErrorAction SilentlyContinue
```

> 恢复后 ONNX 1.23.2 可能再次无法加载，需升级 JDK 或保持 .bak 状态。

### 8.2 重置数据库（慎用）

```sql
DROP DATABASE xiaozhi;
CREATE DATABASE xiaozhi CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
-- 重新授权 xiaozhi 用户后，重启 server
```

---

## 9. 相关文档与链接

| 资源 | 说明 |
|------|------|
| [WINDOWS_DEPLOYMENT.md](./WINDOWS_DEPLOYMENT.md) | 完整部署手册 |
| [WINDOWS_DEBUG.md](./WINDOWS_DEBUG.md) | IDE 调试指南 |
| [WINDOWS_DEVELOPMENT.md](./WINDOWS_DEVELOPMENT.md) | 快速摘要 |
| [WINDOWS_AI_MCP配置.md](./WINDOWS_AI_MCP配置.md) | AI / MCP 配置入口与不可用排查 |
| [ONNX #24287](https://github.com/microsoft/onnxruntime/issues/24287) | JDK 与 ONNX VC++ 冲突 |
| [VC++ Redistributable](https://aka.ms/vs/17/release/vc_redist.x64.exe) | 仍需安装，但不能单独解决 JDK 冲突 |

---

## 10. 复盘时间线（摘要）

| 阶段 | 动作 | 结果 |
|------|------|------|
| 1 | 配置 MySQL / Redis | ✅ |
| 2 | mvn 编译 | ✅ |
| 3 | 启动 server | ❌ Flyway CREATE USER 失败 |
| 4 | 修改 V1 迁移 + 重置 flyway 表 + 重编译 | ✅ server 8091 |
| 5 | 启动 dialogue | ❌ 误判为 VC++ 缺失 |
| 6 | 下载 lib/models、装 VC++、重启 | ❌ 仍失败 |
| 7 | 对比 JDK\bin 与 System32 的 msvcp140 版本 | 🎯 定位根因 |
| 8 | JDK\bin 三 DLL 改 .bak + 重启 dialogue | ✅ 8092 全部就绪 |

---

*文档版本：2026-06-27 · 基于 xiaozhi-parent 5.0.0 / ONNX Runtime 1.23.2 / JDK 21.0.2*
