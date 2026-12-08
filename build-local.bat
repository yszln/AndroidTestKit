@echo off
setlocal

pushd "%~dp0" || exit /b 1
call .\kotlin.bat build
if not errorlevel 1 call .\kotlin.bat test
if not errorlevel 1 powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\packaging\windows.ps1
set "build_exit_code=%ERRORLEVEL%"
popd
exit /b %build_exit_code%
