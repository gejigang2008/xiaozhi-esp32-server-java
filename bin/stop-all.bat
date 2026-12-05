@echo off
setlocal EnableExtensions EnableDelayedExpansion
title Xiaozhi - Stop All

rem =============================================================================
rem 停止全部：web + dialogue + server
rem Usage: bin\stop-all.bat
rem =============================================================================

call "%~dp0_common.bat" do_stop_all
exit /b %ERRORLEVEL%