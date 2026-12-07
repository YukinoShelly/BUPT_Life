@echo off
chcp 65001 >nul
echo ====================================================
echo   BUPT Life v2.0 - 编译前端 APK 并运行单元测试 (qa)
echo   缓存目录: D:\BUPT_Life_Cache\gradle
echo ====================================================
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0build-and-test.ps1" -Tasks qa
pause
