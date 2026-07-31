# ESP32 固件编译与烧录

固件源码、编译脚本、板级配置与烧录说明已移至 **`xiaozhi-esp32`** 仓库，不在本 Java 服务端仓库维护。

| 文档 | 位置 |
|------|------|
| **对接总览** | 本仓库 [INTEGRATION.md](./INTEGRATION.md) · 固件 [JAVA对接指南.md](../xiaozhi-esp32/docs/JAVA对接指南.md) |
| 编译与烧录 | [gejigang2008/esp32-s3](https://github.com/gejigang2008/esp32-s3) `docs/BUILD.md` |
| 硬件对接协议 | 本仓库 [HARDWARE_API.md](./HARDWARE_API.md)（固件侧为同步副本） |
| 版本兼容 | [FIRMWARE_COMPAT.md](./FIRMWARE_COMPAT.md) |
| DevKitC-1 接线 | `xiaozhi-esp32/main/boards/esp32-s3-devkitc-1/README.md` |

```powershell
cd D:\workspace_java\xiaozhi-esp32
.\scripts\install-esp-idf-5.5.ps1          # 首次
.\scripts\configure-firmware.ps1
.\scripts\build-firmware.ps1 -Flash -Port COM3
```

启动 Java 后端后再烧录设备，详见 [WINDOWS_DEPLOYMENT.md §8](./WINDOWS_DEPLOYMENT.md)。
