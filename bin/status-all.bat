@echo off
setlocal EnableExtensions EnableDelayedExpansion
title Xiaozhi - Status

rem =============================================================================
rem 查看服务状态（端口监听 / 对应 java -jar / 前端 dev）
rem Usage: bin\status-all.bat
rem =============================================================================

call "%~dp0_common.bat" do_status_all
exit /b %ERRORLEVEL%