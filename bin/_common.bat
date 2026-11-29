@echo off
setlocal EnableExtensions EnableDelayedExpansion

rem =============================================================================
rem Windows 公共脚本，供 start-all / stop-all / status-all / all.bat 调用
rem =============================================================================

set "BIN_DIR=%~dp0"
set "ROOT_DIR=%BIN_DIR%.."
for %%I in ("%ROOT_DIR%") do set "ROOT_DIR=%%~fI"
set "LOGS_DIR=%ROOT_DIR%\logs"
set "WEB_DIR=%ROOT_DIR%\web"
set "PS1=%BIN_DIR%_service.ps1"

set "SERVER_JAR_PATTERN=xiaozhi-server-[0-9].*\.jar"
set "DIALOGUE_JAR_PATTERN=xiaozhi-dialogue-.*-exec\.jar"
set "SERVER_HEALTH=http://localhost:8091/actuator/health"

if /i "%~1"=="do_start_all" goto :do_start_all
if /i "%~1"=="do_stop_all" goto :do_stop_all
if /i "%~1"=="do_status_all" goto :do_status_all
if /i "%~1"=="do_restart_all" goto :do_restart_all
if /i "%~1"=="do_build_all" goto :do_build_all

echo [xiaozhi] 错误：无效的 _common.bat 入口 "%~1"
exit /b 1

:do_start_all
call :init_console
shift
set "DO_BUILD=0"
if /i "%~1"=="build" set "DO_BUILD=1"
:start_all_body
call :ensure_dirs
call :resolve_java
if errorlevel 1 exit /b 1
call :resolve_node
if errorlevel 1 exit /b 1
if "%DO_BUILD%"=="1" call :run_build
call :resolve_jars
if errorlevel 1 exit /b 1

echo.
echo [xiaozhi] 正在启动全部服务...
echo [xiaozhi] 项目根目录  %ROOT_DIR%
echo.

call :start_java_service xiaozhi-server "%SERVER_JAR%" 8091 "%SERVER_JAR_PATTERN%"
if errorlevel 1 exit /b 1
call :wait_port 8091 120
if errorlevel 1 (
  echo [xiaozhi] 错误: xiaozhi-server 120 秒内未监听 8091，请查看 logs\xiaozhi-server.log
  exit /b 1
)
call :sync_pid_from_port xiaozhi-server 8091
call :wait_server_health 120
if errorlevel 1 (
  echo [xiaozhi] 警告: server 健康检查未通过，服务可能仍在初始化
)

call :start_java_service xiaozhi-dialogue "%DIALOGUE_JAR%" 8092 "%DIALOGUE_JAR_PATTERN%"
if errorlevel 1 exit /b 1
call :wait_port 8092 180
if errorlevel 1 (
  echo [xiaozhi] 警告: dialogue 180 秒内未监听 8092，请查看 logs\xiaozhi-dialogue.log
) else (
  call :sync_pid_from_port xiaozhi-dialogue 8092
)

call :start_web
if errorlevel 1 exit /b 1
call :wait_port 8084 60
if errorlevel 1 (
  echo [xiaozhi] 警告: 前端 60 秒内未监听 8084，请查看 logs\xiaozhi-web.log
) else (
  call :sync_pid_from_port xiaozhi-web 8084
)

echo.
call :print_summary_started
exit /b 0

:do_stop_all
call :init_console
call :ensure_dirs
echo.
echo [xiaozhi] 正在停止全部服务...
call :stop_web
call :stop_java_service xiaozhi-dialogue 8092 "%DIALOGUE_JAR_PATTERN%"
call :stop_java_service xiaozhi-server 8091 "%SERVER_JAR_PATTERN%"
echo.
echo [xiaozhi] 全部服务已停止
echo.
exit /b 0

:do_status_all
call :init_console
call :ensure_dirs
echo.
echo [xiaozhi] 服务状态  根目录 %ROOT_DIR%
echo.
call :print_status_line xiaozhi-server 8091 "%SERVER_JAR_PATTERN%" "%LOGS_DIR%\xiaozhi-server.pid" "%SERVER_HEALTH%"
call :print_status_line xiaozhi-dialogue 8092 "%DIALOGUE_JAR_PATTERN%" "%LOGS_DIR%\xiaozhi-dialogue.pid" ""
call :print_status_line xiaozhi-web 8084 "" "%LOGS_DIR%\xiaozhi-web.pid" ""
echo.
echo [xiaozhi] 提示  bin\start-all.bat [build]  启动  ^|  bin\stop-all.bat  停止
echo.
exit /b 0

:do_restart_all
call :init_console
shift
set "DO_BUILD=0"
if /i "%~1"=="build" set "DO_BUILD=1"
call :ensure_dirs
echo.
echo [xiaozhi] 正在重启全部服务...
call :do_stop_all_internal
timeout /t 2 /nobreak >nul
goto :start_all_body

:do_build_all
call :init_console
call :ensure_dirs
call :run_build
if errorlevel 1 exit /b 1
echo [xiaozhi] full rebuild finished
exit /b 0

:do_stop_all_internal
call :stop_web
call :stop_java_service xiaozhi-dialogue 8092 "%DIALOGUE_JAR_PATTERN%"
call :stop_java_service xiaozhi-server 8091 "%SERVER_JAR_PATTERN%"
exit /b 0

rem ---------------------------------------------------------------------------
:init_console
rem 控制台 UTF-8（便于在 UTF-8 终端显示中文）
chcp 65001 >nul 2>&1
exit /b 0

:ensure_dirs
if not exist "%LOGS_DIR%" mkdir "%LOGS_DIR%" >nul 2>&1
exit /b 0

:resolve_java
set "JAVA_EXE="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
if not defined JAVA_EXE for /f "delims=" %%J in ('where java 2^>nul') do (
  if not defined JAVA_EXE set "JAVA_EXE=%%J"
)
if not defined JAVA_EXE (
  echo [xiaozhi] 错误: 找不到 java.exe，请安装 JDK 21 并配置 JAVA_HOME 或 Path
  exit /b 1
)
exit /b 0

:resolve_node
set "NPM_CMD="
if defined NODE_HOME if exist "%NODE_HOME%\npm.cmd" set "NPM_CMD=%NODE_HOME%\npm.cmd"
if not defined NPM_CMD for /f "delims=" %%N in ('where npm 2^>nul') do (
  if not defined NPM_CMD set "NPM_CMD=%%N"
)
if not defined NPM_CMD (
  echo [xiaozhi] 错误: 找不到 npm，请安装 Node.js 20+ 并加入 Path
  exit /b 1
)
if not exist "%WEB_DIR%\package.json" (
  echo [xiaozhi] 错误: 找不到 web\package.json
  exit /b 1
)
exit /b 0

:run_build
set "MVN_CMD="
if defined MAVEN_HOME if exist "%MAVEN_HOME%\bin\mvn.cmd" set "MVN_CMD=%MAVEN_HOME%\bin\mvn.cmd"
if not defined MVN_CMD for /f "delims=" %%M in ('where mvn 2^>nul') do (
  if not defined MVN_CMD set "MVN_CMD=%%M"
)
if not defined MVN_CMD (
  echo [xiaozhi] 错误: 找不到 mvn，无法执行 mvn clean install -DskipTests
  exit /b 1
)
echo [xiaozhi] 正在编译全部模块...
pushd "%ROOT_DIR%"
call "%MVN_CMD%" clean install -DskipTests
set "BUILD_RC=!ERRORLEVEL!"
popd
if not "!BUILD_RC!"=="0" (
  echo [xiaozhi] 错误: Maven 编译失败
  exit /b 1
)
echo [xiaozhi] 编译完成
exit /b 0

:resolve_jars
set "SERVER_JAR="
set "DIALOGUE_JAR="
for %%F in ("%ROOT_DIR%\xiaozhi-server\target\xiaozhi-server-*.jar") do (
  set "CAND=%%~fF"
  echo !CAND! | findstr /i "original exec" >nul
  if errorlevel 1 if not defined SERVER_JAR set "SERVER_JAR=!CAND!"
)
for %%F in ("%ROOT_DIR%\xiaozhi-dialogue\target\xiaozhi-dialogue-*-exec.jar") do (
  if not defined DIALOGUE_JAR set "DIALOGUE_JAR=%%~fF"
)
if not defined SERVER_JAR (
  echo [xiaozhi] 错误: 未找到 xiaozhi-server jar，请先编译或 start-all.bat build
  exit /b 1
)
if not defined DIALOGUE_JAR (
  echo [xiaozhi] 错误: 未找到 xiaozhi-dialogue *-exec.jar，请先编译
  exit /b 1
)
exit /b 0

:clean_stale_pid
set "STALE_PID_FILE=%~1"
if not exist "%STALE_PID_FILE%" exit /b 0
set /p STALE_PID=<"%STALE_PID_FILE%"
if not defined STALE_PID exit /b 0
tasklist /FI "PID eq %STALE_PID%" 2>nul | find /I "%STALE_PID%" >nul
if errorlevel 1 del /f /q "%STALE_PID_FILE%" >nul 2>&1
exit /b 0

:is_service_running
set "CHK_PORT=%~1"
powershell -NoProfile -ExecutionPolicy Bypass -File "%PS1%" -Action is-port-listening -Port %CHK_PORT% >nul 2>&1
exit /b %ERRORLEVEL%

:sync_pid_from_port
set "SYNC_NAME=%~1"
set "SYNC_PORT=%~2"
set "SYNC_PID_FILE=%LOGS_DIR%\%SYNC_NAME%.pid"
for /f "delims=" %%P in ('powershell -NoProfile -ExecutionPolicy Bypass -File "%PS1%" -Action port-pids -Port %SYNC_PORT%') do (
  set "PORT_PID=%%P"
)
if not defined PORT_PID exit /b 0
for %%T in (!PORT_PID!) do (
  echo %%T>"%SYNC_PID_FILE%"
  exit /b 0
)
exit /b 0

:start_java_service
set "SVC_NAME=%~1"
set "SVC_JAR=%~2"
set "SVC_PORT=%~3"
set "SVC_JAR_PATTERN=%~4"
set "SVC_PID_FILE=%LOGS_DIR%\%SVC_NAME%.pid"

call :clean_stale_pid "%SVC_PID_FILE%"
call :is_service_running %SVC_PORT% "%SVC_JAR_PATTERN%"
if not errorlevel 1 (
  call :sync_pid_from_port %SVC_NAME% %SVC_PORT%
  echo [xiaozhi] %SVC_NAME% 已在运行，当前状态:
  if /i "%SVC_NAME%"=="xiaozhi-server" (
    call :print_status_line %SVC_NAME% %SVC_PORT% "%SVC_JAR_PATTERN%" "%SVC_PID_FILE%" "%SERVER_HEALTH%"
  ) else (
    call :print_status_line %SVC_NAME% %SVC_PORT% "%SVC_JAR_PATTERN%" "%SVC_PID_FILE%" ""
  )
  exit /b 0
)

if not defined JAVA_EXE call :resolve_java
echo [xiaozhi] 启动 %SVC_NAME%, port %SVC_PORT%...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "$ErrorActionPreference='Stop';" ^
  "$root='%ROOT_DIR%';" ^
  "$java='%JAVA_EXE%';" ^
  "$jar='%SVC_JAR%';" ^
  "$pidfile='%SVC_PID_FILE%';" ^
  "$lib=(Join-Path $root 'lib') -replace '\\','/';" ^
  "$cmd='cd /d \"'+$root+'\" && \"'+$java+'\" -Djava.library.path=lib -Donnxruntime.native.path=\"'+$lib+'\" -jar \"'+$jar+'\"';" ^
  "$p=Start-Process -FilePath 'cmd.exe' -ArgumentList @('/c',$cmd) -WorkingDirectory $root -WindowStyle Hidden -PassThru;" ^
  "$p.Id | Out-File -Encoding ascii -NoNewline $pidfile"
if errorlevel 1 (
  echo [xiaozhi] 错误: 启动 %SVC_NAME% 失败
  exit /b 1
)
set /p NEW_PID=<"%SVC_PID_FILE%"
echo [xiaozhi] %SVC_NAME% 已启动  launcher-pid=!NEW_PID!  等待端口 %SVC_PORT% ...
exit /b 0

:start_web
set "WEB_PID_FILE=%LOGS_DIR%\xiaozhi-web.pid"
set "WEB_LOG_FILE=%LOGS_DIR%\xiaozhi-web.log"

call :clean_stale_pid "%WEB_PID_FILE%"
powershell -NoProfile -ExecutionPolicy Bypass -File "%PS1%" -Action is-port-listening -Port 8084 >nul 2>&1
if not errorlevel 1 (
  call :sync_pid_from_port xiaozhi-web 8084
  echo [xiaozhi] xiaozhi-web 已在运行  port=8084
  exit /b 0
)

if not exist "%WEB_DIR%\node_modules" (
  echo [xiaozhi] 首次运行，执行 npm install ...
  pushd "%WEB_DIR%"
  call "%NPM_CMD%" install
  if errorlevel 1 (
    popd
    echo [xiaozhi] 错误: npm install 失败
    exit /b 1
  )
  popd
)

echo [xiaozhi] 启动前端, port 8084...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "$ErrorActionPreference='Stop';" ^
  "$web='%WEB_DIR%';" ^
  "$npm='%NPM_CMD%';" ^
  "$log='%WEB_LOG_FILE%';" ^
  "$pidfile='%WEB_PID_FILE%';" ^
  "$cmd='cd /d \"'+$web+'\" && \"'+$npm+'\" run dev >> \"'+$log+'\" 2>&1';" ^
  "$p=Start-Process -FilePath 'cmd.exe' -ArgumentList @('/c',$cmd) -WorkingDirectory $web -WindowStyle Minimized -PassThru;" ^
  "$p.Id | Out-File -Encoding ascii -NoNewline $pidfile"
if errorlevel 1 (
  echo [xiaozhi] 错误: 启动前端失败
  exit /b 1
)
echo [xiaozhi] 前端已启动  等待端口 8084 ...
exit /b 0

:stop_java_service
set "SVC_NAME=%~1"
set "SVC_PORT=%~2"
set "SVC_JAR_PATTERN=%~3"
set "SVC_PID_FILE=%LOGS_DIR%\%SVC_NAME%.pid"
powershell -NoProfile -ExecutionPolicy Bypass -File "%PS1%" -Action stop-service -Name %SVC_NAME% -Port %SVC_PORT% -JarPattern "%SVC_JAR_PATTERN%" -PidFile "%SVC_PID_FILE%"
exit /b 0

:stop_web
set "WEB_PID_FILE=%LOGS_DIR%\xiaozhi-web.pid"
powershell -NoProfile -ExecutionPolicy Bypass -File "%PS1%" -Action stop-service -Name xiaozhi-web -Port 8084 -JarPattern "" -PidFile "%WEB_PID_FILE%"
exit /b 0

:print_status_line
set "ST_NAME=%~1"
set "ST_PORT=%~2"
set "ST_JAR_PATTERN=%~3"
set "ST_PID_FILE=%~4"
set "ST_HEALTH=%~5"
for /f "usebackq delims=" %%L in (`powershell -NoProfile -ExecutionPolicy Bypass -File "%PS1%" -Action status -Name %ST_NAME% -Port %ST_PORT% -JarPattern "%ST_JAR_PATTERN%" -PidFile "%ST_PID_FILE%" -HealthUrl "%ST_HEALTH%" 2^>nul`) do (
  set "ST_LINE=%%L"
)
if not defined ST_LINE (
  echo   [?] %ST_NAME%  状态未知
  exit /b 0
)
for /f "tokens=2-7 delims=|" %%A in ("!ST_LINE!") do (
  set "ST_SVC=%%A"
  set "ST_PRT=%%B"
  set "ST_STATE=%%C"
  set "ST_PID=%%D"
  set "ST_SRC=%%E"
  set "ST_HEALTH=%%F"
)
if /i "!ST_STATE!"=="RUNNING" (
  set "ST_ICON=[正常]"
  set "ST_COLOR="
) else (
  set "ST_ICON=[异常]"
)
set "ST_EXTRA="
if not "!ST_HEALTH!"=="" if not "!ST_HEALTH!"=="UP" (
  if /i "!ST_STATE!"=="RUNNING" (
    set "ST_ICON=[异常]"
    set "ST_EXTRA=  health=!ST_HEALTH!"
  )
)
if /i "!ST_STATE!"=="RUNNING" (
  echo   !ST_ICON! !ST_SVC!  port=!ST_PRT!  pid=!ST_PID!  source=!ST_SRC!!ST_EXTRA!
) else if /i "!ST_SRC!"=="orphan-java" (
  echo   [残留] !ST_SVC!  orphan-java pid=!ST_PID!  ^(端口未监听^)
) else (
  echo   !ST_ICON! !ST_SVC!  port=!ST_PRT!
)
set "ST_LINE="
exit /b 0

:wait_server_health
set "WAIT_SEC=%~1"
if not defined WAIT_SEC set "WAIT_SEC=120"
echo [xiaozhi] 等待 xiaozhi-server 就绪, 超时 %WAIT_SEC% 秒...
powershell -NoProfile -ExecutionPolicy Bypass -File "%PS1%" -Action health -HealthUrl "%SERVER_HEALTH%" -TimeoutSec %WAIT_SEC%
exit /b %ERRORLEVEL%

:wait_port
set "WAIT_PORT=%~1"
set "WAIT_SEC=%~2"
if not defined WAIT_SEC set "WAIT_SEC=120"
echo [xiaozhi] 等待端口 %WAIT_PORT% 监听, 超时 %WAIT_SEC% 秒...
powershell -NoProfile -ExecutionPolicy Bypass -File "%PS1%" -Action wait-port -Port %WAIT_PORT% -TimeoutSec %WAIT_SEC%
exit /b %ERRORLEVEL%

:print_summary_started
echo [xiaozhi] ========================================
echo [xiaozhi] 全部服务已启动，当前状态:
call :print_status_line xiaozhi-server 8091 "%SERVER_JAR_PATTERN%" "%LOGS_DIR%\xiaozhi-server.pid" "%SERVER_HEALTH%"
call :print_status_line xiaozhi-dialogue 8092 "%DIALOGUE_JAR_PATTERN%" "%LOGS_DIR%\xiaozhi-dialogue.pid" ""
call :print_status_line xiaozhi-web 8084 "" "%LOGS_DIR%\xiaozhi-web.pid" ""
echo [xiaozhi] ----------------------------------------
echo [xiaozhi]   前端  http://localhost:8084
echo [xiaozhi]   API   http://localhost:8091
echo [xiaozhi]   WS    ws://localhost:8092/ws/xiaozhi/v1/
echo [xiaozhi]   账号  admin / 123456
echo [xiaozhi]   查看  bin\status-all.bat
echo [xiaozhi]   停止  bin\stop-all.bat
echo [xiaozhi] ========================================
echo.
exit /b 0
