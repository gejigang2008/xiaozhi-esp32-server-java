@echo off
setlocal EnableExtensions EnableDelayedExpansion
title Xiaozhi - Ensure MySQL and Redis

rem =============================================================================
rem Ensure MySQL (3306) and Redis (6379) are running.
rem Starts MySQL service / redis-server when they are down.
rem Usage: bin\ensure-infra.bat
rem =============================================================================

set "REDIS_DIR=D:\software\Redis-7.4.8"

echo [xiaozhi] Checking MySQL and Redis ...
echo.

rem ---------------------------------------------------------------------------
rem MySQL
rem ---------------------------------------------------------------------------
set "MYSQL_SERVICE="
for /f "tokens=2 delims=:" %%N in ('sc query type^= service state^= all 2^>nul ^| findstr /I /C:"SERVICE_NAME: MySQL"') do (
  if not defined MYSQL_SERVICE (
    set "SVC_RAW=%%N"
    for /f "tokens=*" %%V in ("!SVC_RAW!") do set "MYSQL_SERVICE=%%V"
  )
)

if not defined MYSQL_SERVICE (
  echo [xiaozhi] WARNING: MySQL service not found, trying to start mysqld directly ...
  goto :mysql_port_wait
)

sc query "%MYSQL_SERVICE%" | findstr /I "RUNNING" >nul
if errorlevel 1 (
  echo [xiaozhi] MySQL service !MYSQL_SERVICE! is not running, starting ...
  sc start "%MYSQL_SERVICE%" >nul
  if errorlevel 1 (
    echo [xiaozhi] ERROR: failed to start MySQL service !MYSQL_SERVICE!.
    exit /b 1
  )
) else (
  echo [xiaozhi] MySQL service !MYSQL_SERVICE! is running.
)

:mysql_port_wait
set /a MYSQL_WAIT=0
:mysql_port_loop
netstat -ano | findstr /R /C:":3306 .*LISTENING" >nul
if not errorlevel 1 (
  echo [xiaozhi] MySQL is listening on port 3306.
  goto :redis_check
)
set /a MYSQL_WAIT+=1
if !MYSQL_WAIT! geq 30 (
  echo [xiaozhi] ERROR: MySQL did not listen on port 3306 within 30 seconds.
  exit /b 1
)
timeout /t 1 /nobreak >nul
goto :mysql_port_loop

rem ---------------------------------------------------------------------------
rem Redis
rem ---------------------------------------------------------------------------
:redis_check
netstat -ano | findstr /R /C:":6379 .*LISTENING" >nul
if not errorlevel 1 (
  echo [xiaozhi] Redis is listening on port 6379.
  goto :done
)

if not exist "%REDIS_DIR%\redis-server.exe" (
  echo [xiaozhi] ERROR: redis-server.exe not found in %REDIS_DIR%
  echo [xiaozhi] Please set REDIS_DIR at the top of this script.
  exit /b 1
)

echo [xiaozhi] Redis is not running, starting redis-server ...
powershell.exe -NoProfile -WindowStyle Hidden -Command ^
  "Start-Process -FilePath '%REDIS_DIR%\redis-server.exe' -ArgumentList 'redis.conf' -WorkingDirectory '%REDIS_DIR%' -WindowStyle Hidden"

set /a REDIS_WAIT=0
:redis_port_loop
netstat -ano | findstr /R /C:":6379 .*LISTENING" >nul
if not errorlevel 1 (
  echo [xiaozhi] Redis is listening on port 6379.
  goto :done
)
set /a REDIS_WAIT+=1
if !REDIS_WAIT! geq 20 (
  echo [xiaozhi] ERROR: Redis did not listen on port 6379 within 20 seconds.
  exit /b 1
)
timeout /t 1 /nobreak >nul
goto :redis_port_loop

:done
echo.
echo [xiaozhi] MySQL and Redis are both ready.
exit /b 0
