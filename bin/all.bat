@echo off
setlocal EnableExtensions EnableDelayedExpansion
title Xiaozhi - All

rem =============================================================================
rem 一键管理全部服务（对齐 Linux bin/all.sh）
rem Usage:
rem   bin\all.bat start [build]
rem   bin\all.bat stop
rem   bin\all.bat status
rem   bin\all.bat restart [build]
rem =============================================================================

set "ACTION=%~1"
if "%ACTION%"=="" goto :usage

if /i "%ACTION%"=="start" (
  call "%~dp0_common.bat" do_start_all %2
  exit /b %ERRORLEVEL%
)
if /i "%ACTION%"=="stop" (
  call "%~dp0_common.bat" do_stop_all
  exit /b %ERRORLEVEL%
)
if /i "%ACTION%"=="status" (
  call "%~dp0_common.bat" do_status_all
  exit /b %ERRORLEVEL%
)
if /i "%ACTION%"=="restart" (
  call "%~dp0_common.bat" do_restart_all %2
  exit /b %ERRORLEVEL%
)

:usage
echo.
echo 用法: bin\all.bat ^<start^|stop^|status^|restart^> [build]
echo.
echo   start [build]   启动全部服务，可选 build 先编译
echo   stop            停止全部（含手动 java -jar 进程）
echo   status          查看服务状态
echo   restart [build] 重启全部
echo.
exit /b 1