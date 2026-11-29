# 复制协议主文档到固件仓库（协议变更后执行）
param(
    [string]$FirmwareDir = ""
)

$ErrorActionPreference = "Stop"
$JavaRoot = Split-Path -Parent $PSScriptRoot
$Src = Join-Path $JavaRoot "docs\HARDWARE_API.md"

if (-not $FirmwareDir) {
    $FirmwareDir = Join-Path (Split-Path -Parent $JavaRoot) "xiaozhi-esp32"
}

$Dst = Join-Path $FirmwareDir "docs\HARDWARE_API.md"
if (-not (Test-Path $Src)) { throw "未找到: $Src" }
if (-not (Test-Path (Split-Path $Dst -Parent))) { throw "固件目录不存在: $FirmwareDir" }

Copy-Item $Src $Dst -Force

$header = @(
    "# 硬件端对接接口说明（ESP32 ↔ Java 服务端）",
    "",
    "> **职责划分**：编译烧录见本仓库 [BUILD.md](./BUILD.md)。协议字段以 Java 仓库 ``xiaozhi-esp32-server-java/docs/HARDWARE_API.md`` 为主文档，本文为同步副本。",
    ""
) -join "`n"

$content = Get-Content $Dst -Raw -Encoding UTF8
$content = $content -replace '(?s)^# 硬件端对接接口说明.*?\r?\n\r?\n---\r?\n', ($header + "---`n")
Set-Content $Dst $content -Encoding UTF8 -NoNewline

Write-Host "[sync] $Src -> $Dst" -ForegroundColor Green
