# Windows 部署指南

> **完整文档已拆分升级**，请优先阅读：
>
> - **[Windows 部署手册](./WINDOWS_DEPLOYMENT.md)** — 环境安装、数据库、模型下载、编译启动、ESP32 接入、故障排查
> - **[Windows 调试指南](./WINDOWS_DEBUG.md)** — Cursor/VS Code/IDEA 断点调试、日志、分场景调试
> - **[Windows 部署复盘](./WINDOWS_部署复盘.md)** — 真实踩坑记录、JDK/ONNX 冲突解法、速查表
> - **[AI 与 MCP 配置指南](./WINDOWS_AI_MCP配置.md)** — LLM/STT/TTS、智能体、MCP 工具的配置入口与排查

---

## 快速开始（摘要）

### 1. 依赖

JDK 21、Maven 3.8+、MySQL 8.0、Redis 7、Node.js 20+。详见 [部署手册 §2](./WINDOWS_DEPLOYMENT.md#2-环境要求)。

### 2. 数据库

```sql
CREATE DATABASE xiaozhi CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'xiaozhi'@'localhost' IDENTIFIED BY '123456';
GRANT ALL PRIVILEGES ON xiaozhi.* TO 'xiaozhi'@'localhost';
FLUSH PRIVILEGES;
```

或使用 Docker：`docker compose -f docker-compose-db.yml up -d`

### 3. 下载模型（Git Bash）

```bash
./scripts/download_models.sh        # 全部
./scripts/download_base.sh          # 仅基础依赖（第三方 STT/TTS 时）
```

### 4. 编译与启动

**Windows 一键脚本（推荐）**

```powershell
bin\start-all.bat          # 启动 server + dialogue + web
bin\start-all.bat build    # 先编译再启动
bin\stop-all.bat           # 停止全部（含手动 java -jar）
bin\status-all.bat         # 查看运行状态
bin\all.bat status         # 同上，或 all.bat start|stop|restart
```

> 脚本为 **UTF-8** 编码，启动时会执行 `chcp 65001`，在 CMD / PowerShell 下可正常显示中文。

**手动启动**

```powershell
mvn clean install -DskipTests

# 终端1
java -Djava.library.path=lib -jar xiaozhi-server\target\xiaozhi-server-5.0.0.jar

# 终端2
java -Djava.library.path=lib -jar xiaozhi-dialogue\target\xiaozhi-dialogue-5.0.0-exec.jar
```

或使用 IDE：按 F5 选择 **Full Stack (Server + Dialogue)**（见 `.vscode/launch.json`）。

### 5. 前端

```powershell
cd web && npm install && npm run dev
```

### 6. 访问

| 服务 | 地址 |
|------|------|
| 前端 | http://localhost:8084 |
| API | http://localhost:8091 |
| WebSocket | ws://localhost:8092/ws/xiaozhi/v1/ |

默认账号：`admin` / `123456`

**用户使用手册**：[USER_MANUAL.md](./USER_MANUAL.md)（含管理员/普通用户角色与各模块操作说明；2026-06-29 Playwright 全菜单验证通过）

**系统业务流程图**：[BUSINESS_FLOW.md](./BUSINESS_FLOW.md)（架构、设备接入、对话双通路、权限与配置流转）

```powershell
node scripts\verify-admin-login.mjs   # 登录冒烟
node scripts\verify-all-pages.mjs     # 管理员全菜单巡检

node scripts\ensure-test-user.mjs     # 创建普通用户测试账号
node scripts\verify-regular-user.mjs  # 普通用户访问控制巡检
```
