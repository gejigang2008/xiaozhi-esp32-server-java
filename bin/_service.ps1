# Xiaozhi Windows service helper (called from _common.bat)
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('port-pids', 'jar-pids', 'stop-service', 'status', 'health', 'is-port-listening', 'wait-port', 'wait-health')]
    [string]$Action,

    [int]$Port = 0,
    [string]$JarPattern = '',
    [string]$Name = '',
    [string]$PidFile = '',
    [string]$HealthUrl = '',
    [int]$TimeoutSec = 120
)

try {
    [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
    $OutputEncoding = [Console]::OutputEncoding
} catch {}

function Get-PortListenerPids {
    param([int]$ListenPort)
    $pids = @()
    netstat -ano | Select-String ":$ListenPort\s+.*LISTENING" | ForEach-Object {
        if ($_ -match '\s(\d+)\s*$') {
            $pids += [int]$matches[1]
        }
    }
    $pids | Sort-Object -Unique
}

function Get-JavaJarPids {
    param([string]$Pattern)
    if ([string]::IsNullOrWhiteSpace($Pattern)) { return @() }
    $pids = @()
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue | ForEach-Object {
        $cmd = $_.CommandLine
        if ($null -ne $cmd -and $cmd -match $Pattern) {
            $pids += [int]$_.ProcessId
        }
    }
    $pids | Sort-Object -Unique
}

function Stop-ProcessTree {
    param([int]$ProcessId)
    if ($ProcessId -le 0) { return $false }
    try {
        & taskkill /PID $ProcessId /T /F 2>$null | Out-Null
        return $true
    } catch {
        try {
            Stop-Process -Id $ProcessId -Force -ErrorAction Stop
            return $true
        } catch {
            return $false
        }
    }
}

switch ($Action) {
    'port-pids' {
        (Get-PortListenerPids -ListenPort $Port) -join ' '
        exit 0
    }
    'jar-pids' {
        (Get-JavaJarPids -Pattern $JarPattern) -join ' '
        exit 0
    }
    'is-port-listening' {
        $pids = Get-PortListenerPids -ListenPort $Port
        if ($pids.Count -gt 0) { exit 0 } else { exit 1 }
    }
    'wait-port' {
        for ($i = 0; $i -lt $TimeoutSec; $i += 2) {
            if ((Get-PortListenerPids -ListenPort $Port).Count -gt 0) {
                Write-Host "[xiaozhi] port $Port is listening"
                exit 0
            }
            Start-Sleep -Seconds 2
        }
        exit 1
    }
    'health' {
        for ($i = 0; $i -lt $TimeoutSec; $i += 2) {
            try {
                $r = Invoke-WebRequest -Uri $HealthUrl -UseBasicParsing -TimeoutSec 3
                if ($r.StatusCode -eq 200) {
                    Write-Host '[xiaozhi] server health check passed'
                    exit 0
                }
            } catch {}
            Start-Sleep -Seconds 2
        }
        exit 1
    }
    'status' {
        $portPids = @(Get-PortListenerPids -ListenPort $Port)
        $jarPids = @(Get-JavaJarPids -Pattern $JarPattern)
        $allPids = @($portPids + $jarPids | Sort-Object -Unique)

        $pidFilePid = 0
        if ($PidFile -and (Test-Path $PidFile)) {
            $raw = (Get-Content $PidFile -Raw).Trim()
            if ($raw -match '^\d+$') { $pidFilePid = [int]$raw }
        }

        $running = $portPids.Count -gt 0
        $state = if ($running) { 'RUNNING' } else { 'STOPPED' }
        $mainPid = if ($portPids.Count -gt 0) { $portPids[0] } elseif ($jarPids.Count -gt 0) { $jarPids[0] } else { 0 }

        $source = 'none'
        if ($running) {
            $jarOnPort = $false
            foreach ($pp in $portPids) {
                $proc = Get-CimInstance Win32_Process -Filter "ProcessId=$pp" -ErrorAction SilentlyContinue
                if ($null -ne $proc -and $proc.CommandLine -match $JarPattern) { $jarOnPort = $true; break }
            }
            if ($jarOnPort) { $source = 'port+jar' } else { $source = 'port' }

            if ($pidFilePid -gt 0 -and ($portPids -contains $pidFilePid -or $allPids -contains $pidFilePid)) {
                $source = "$source,script-pid"
            } elseif ($pidFilePid -gt 0) {
                $source = "$source,stale-pid-file"
            }
        } elseif ($jarPids.Count -gt 0) {
            $source = 'orphan-java'
            $mainPid = $jarPids[0]
        }

        $health = ''
        if ($running -and $HealthUrl) {
            try {
                $r = Invoke-WebRequest -Uri $HealthUrl -UseBasicParsing -TimeoutSec 2
                if ($r.StatusCode -eq 200) { $health = 'UP' } else { $health = 'HTTP_' + $r.StatusCode }
            } catch {
                $health = 'DOWN'
            }
        }

        Write-Output ('STATUS|' + $Name + '|' + $Port + '|' + $state + '|' + $mainPid + '|' + $source + '|' + $health)
        if ($running) { exit 0 } else { exit 1 }
    }
    'stop-service' {
        $stopped = @()

        if ($PidFile -and (Test-Path $PidFile)) {
            $raw = (Get-Content $PidFile -Raw).Trim()
            if ($raw -match '^\d+$') {
                $pidVal = [int]$raw
                if (Stop-ProcessTree -ProcessId $pidVal) {
                    Write-Host "[xiaozhi] stopped $Name (script pid=$pidVal)"
                    $stopped += $pidVal
                }
            }
            Remove-Item $PidFile -Force -ErrorAction SilentlyContinue
        }

        foreach ($jp in (Get-JavaJarPids -Pattern $JarPattern)) {
            if ($stopped -contains $jp) { continue }
            if (Stop-ProcessTree -ProcessId $jp) {
                Write-Host "[xiaozhi] stopped $Name (java pid=$jp, jar match)"
                $stopped += $jp
            }
        }

        foreach ($pp in (Get-PortListenerPids -ListenPort $Port)) {
            if ($stopped -contains $pp) { continue }
            if (Stop-ProcessTree -ProcessId $pp) {
                Write-Host "[xiaozhi] stopped $Name (port $Port pid=$pp)"
                $stopped += $pp
            }
        }

        if ($stopped.Count -eq 0) {
            Write-Host "[xiaozhi] $Name is not running"
        }
        exit 0
    }
}

exit 1
