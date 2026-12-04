# AGENTS.md

## 代码导航

- `src/com/mokui/buplife/campus/` 负责移动教务、考试、空教室和个人课表。
- `src/com/mokui/buplife/homework/` 负责统一认证、教学云课程、附件和作业。
- `src/com/mokui/buplife/life/` 负责日程与学校账号侧栏，`src/com/mokui/buplife/personal/` 负责预算与运动。
- `stubs/` 保存原应用类的编译签名。运行时由原 APK 提供对应实现。
- `tools/IntegrateDex.java` 接入原 APK 的正常入口，`tools/repack_apk.py` 处理打包与清单版本。

## 构建与验证

```powershell
.\checks\run-offline.ps1
.\rebuild.ps1 -BaseApk 'C:\path\BUPTLife-1.1.0.apk' -Preview
```

Windows 构建使用 JDK 17+、Python 3 与 Android SDK。离线检查支持 `-JsonJar` 手动指定依赖。改动扫码布局时，使用 `-CheckQrViewport` 和 Node.js、Chrome 或 Edge 运行视口检查。调整原应用入口或接口桩时，用原始 v1.1.0 APK 跑一遍完整构建。

可以在 Android 模拟器上安装同一构建的预览 APK，核对账号侧栏、空课表入口和前台触发的课表刷新。

## 变更范围

- Java 扩展按 `--release 8` 编译。修改 `stubs/` 时核对原 APK 中的类型、字段和方法签名。
- 登录、读取和提交的离线自查使用模拟数据。提交需由用户确认，结果不明时保留回查流程。课表同步要保护现有本地数据。
- Git 中只提交当前实现、脚本、检查与说明。原始 APK、提取文件、生成的 APK、`build/`、`dist/`、签名材料和账号数据留在本地。记录验证结果时注明测试设备和教务数据来源。
