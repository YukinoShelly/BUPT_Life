# BUPT 生活

北京邮电大学校园生活与教学云 Android 客户端，附带可选的 Cloudflare Workers 聚合网关与 MCP 工具包。

## 主要功能

- **今日概览**：显示下一节课、当前正在进行的教学云课堂、即将截止的作业、近期考试以及今日时间轴。
- **每周课表**：直连移动教务同步个人课表，按北邮 1–14 节作息表展示，每周课程独立显示，支持周网格/列表切换、自定义配色和 `.ics` 日历导出。
- **教学云与作业**：支持统一认证扫码或密码登录，同步未完成作业、测验、问卷与在修课程；支持全课作业巡检、附件预览（图片缩放、PDF 本地分页渲染、PPT/PPTX/DOC/DOCX 校内在线预览及本机应用打开）、附件下载保存到手机，以及作业文字与附件提交。
- **空教室查询**：支持西土城与沙河校区，提供「按时间段查」（多节次连续空闲交集）与「按教室查」（单间教室全天各时段空闲状态）两种方式，可直接加入今日自习日程。
- **校园生活工具**：学期成绩与加权 GPA 计算、日常记账（支持 UTF-8/GBK CSV 导入导出）、月度预算与固定支出、运动记录与周目标。
- **侧边栏账号管理**：通过左侧抽屉统一管理移动教务与教学云账号登录、同步状态、网关地址与主题设置。

## 目录结构

```text
BUPT_Life/
├── android/
│   ├── app/                  # Android 客户端（Kotlin + Jetpack Compose）
│   └── core/
│       ├── model/            # 数据模型与北邮 14 节作息表
│       ├── common/           # 通用结果类型、错误封装与域名校验
│       ├── campus/           # 移动教务（JWGL）与教学云（UCloud）客户端
│       ├── designsystem/     # 主题、配色与基础 UI 组件
│       └── importer/         # ICS 导出与账单 CSV 导入导出
├── packages/
│   ├── campus-core/          # 共享协议与工具方法（TypeScript）
│   ├── gateway/              # 可选 Cloudflare Workers + D1 网关
│   └── agent-mcp/            # MCP 工具定义
└── scripts/                  # 本地构建脚本
```

## 构建说明

### 环境要求

- JDK 17 或 21
- Android SDK（Platform 36 / Build Tools 36.0.0）
- Node.js 24+（仅在运行 `packages/` 时需要）

### 编译 APK

```powershell
# 初始化 Gradle Wrapper
.\scripts\setup-gradle.ps1

# 编译并打包 APK
.\scripts\build-android.ps1 -Tasks assembleApp
```

生成的 APK 位于 `android/app/build/outputs/apk/debug/app-debug.apk`。

## 隐私与安全

- 客户端直接与北邮移动教务（`jwglweixin.bupt.edu.cn`）和教学云（`auth.bupt.edu.cn` / `apiucloud.bupt.edu.cn`）通信，凭据使用 Android Keystore 加密存储于本机。
- 附件预览与下载限制在 `*.bupt.edu.cn` 校内域名范围内，单文件限制 100 MB。
- 作业提交前需经人工二次确认，网络超时时支持回查提交结果以避免重复提交。

## 致谢

部分接口协议参考了以下开源项目：

- [YouXam/ucloud](https://github.com/YouXam/ucloud)
- [Linear1024/dsh-bupt-ucloud](https://github.com/Linear1024/dsh-bupt-ucloud)
- [Yokumii/bupt-api-collected](https://github.com/Yokumii/bupt-api-collected)
- [Nemoyuzx/WTS-bupt-unOfficial-mcp](https://github.com/Nemoyuzx/WTS-bupt-unOfficial-mcp)
