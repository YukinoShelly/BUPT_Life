@echo off
chcp 65001 >nul
echo ====================================================
echo   BUPT Life v2.0 - 启动电脑端 Android 模拟器预览界面
echo ====================================================
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0preview-emulator.ps1" -SkipBuild
pause
