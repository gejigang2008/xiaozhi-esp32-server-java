@echo off
setlocal EnableExtensions EnableDelayedExpansion
title Xiaozhi - Rebuild All

rem =============================================================================
rem Full clean rebuild for all Java modules (server + dialogue + web api)
rem Usage: bin\rebuild-all.bat
rem Note: does not start or stop any service
rem =============================================================================

call "%~dp0_common.bat" do_build_all
exit /b %ERRORLEVEL%
