@echo off
setlocal EnableExtensions EnableDelayedExpansion
title Xiaozhi - Start All

rem =============================================================================
rem 启动全部：server + dialogue + web
rem Usage: bin\start-all.bat [build]  |  bin\status-all.bat  |  bin\all.bat start|stop|status
rem =============================================================================

call "%~dp0_common.bat" do_start_all %*
exit /b %ERRORLEVEL%