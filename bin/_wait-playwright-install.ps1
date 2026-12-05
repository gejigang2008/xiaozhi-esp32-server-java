# Wait for Playwright Chromium install, then verify services + UI login.
# Log: logs/playwright-install-watch.log
$ErrorActionPreference = 'Continue'
$Root = Split-Path $PSScriptRoot -Parent
$LogDir = Join-Path $Root 'logs'
$LogFile = Join-Path $LogDir 'playwright-install-watch.log'
if (-not (Test-Path $LogDir)) { New-Item -ItemType Directory -Path $LogDir -Force | Out-Null }

function Write-Log([string]$Msg) {
    $line = "[$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')] $Msg"
    Add-Content -Path $LogFile -Value $line -Encoding UTF8
    Write-Output $line
}

function Test-PlaywrightChromiumReady {
    $base = Join-Path $env:LOCALAPPDATA 'ms-playwright'
    if (-not (Test-Path $base)) { return $false }
    $chrome = Get-ChildItem -Path $base -Directory -Filter 'chromium-*' -ErrorAction SilentlyContinue |
        ForEach-Object {
            @(
                (Join-Path $_.FullName 'chrome-win\chrome.exe'),
                (Join-Path $_.FullName 'chrome-win64\chrome.exe')
            )
        } |
        ForEach-Object { $_ } |
        Where-Object { Test-Path $_ } |
        Select-Object -First 1
    if ($chrome) { return $true }
    # MCP 使用系统 Chrome 时无需 Playwright 自带 Chromium
    $sysChrome = @(
        'C:\Program Files\Google\Chrome\Application\chrome.exe',
        "$env:LOCALAPPDATA\Google\Chrome\Application\chrome.exe"
    ) | Where-Object { Test-Path $_ } | Select-Object -First 1
    return [bool]$sysChrome
}

function Test-PlaywrightCliReady {
    try {
        $v = & playwright --version 2>$null
        return [bool]$v
    } catch { return $false }
}

Write-Log '=== Playwright install watcher started ==='
Write-Log "Root: $Root"

$maxRounds = 48   # 48 * 30min = 24h
$round = 0

while ($round -lt $maxRounds) {
    $round++
    if (Test-PlaywrightChromiumReady) {
        Write-Log "Chromium ready (round ${round})."
        break
    }
    Write-Log "Round ${round}: Chromium not ready yet, sleeping 30 minutes..."
    Start-Sleep -Seconds 1800
}

if (-not (Test-PlaywrightChromiumReady)) {
    Write-Log 'ERROR: Timeout after 24h waiting for Chromium.'
    exit 1
}

Write-Log "Playwright CLI: $(if (Test-PlaywrightCliReady) { playwright --version } else { 'missing' })"

# --- Service health ---
Write-Log 'Checking xiaozhi services...'
try {
    $health = Invoke-RestMethod -Uri 'http://localhost:8091/actuator/health' -TimeoutSec 10
    Write-Log "server health: $($health.status)"
} catch {
    Write-Log "server health FAIL: $($_.Exception.Message)"
    Write-Log 'Attempting start-all.bat...'
    & (Join-Path $Root 'bin\start-all.bat') 2>&1 | ForEach-Object { Write-Log $_ }
    Start-Sleep -Seconds 30
}

# --- Playwright login smoke test ---
$scriptPath = Join-Path $Root 'scripts\verify-admin-login.mjs'
if (-not (Test-Path $scriptPath)) {
    Write-Log "WARN: $scriptPath not found, skip UI test."
    exit 0
}

Write-Log 'Running Playwright admin login smoke test...'
Push-Location $Root
try {
    $out = & node $scriptPath 2>&1
    $out | ForEach-Object { Write-Log $_ }
    if ($LASTEXITCODE -eq 0) {
        Write-Log 'SUCCESS: Admin login UI smoke test passed.'
    } else {
        Write-Log "FAIL: UI smoke test exit code $LASTEXITCODE"
    }
} catch {
    Write-Log "FAIL: UI smoke test exception: $($_.Exception.Message)"
} finally {
    Pop-Location
}

Write-Log '=== Watcher finished ==='
exit 0
