# BUPT 生活 (BUPT Life v2.0)

面向北京邮电大学学生的校园生活与教学云一体化应用与聚合后端。v2.0 在保留原 **BUPT 生活** 全部日常能力（课表、今日日程、考试与成绩、空教室、账本、预算、运动）和温暖纸张视觉风格的基础上，全面重构为独立原生 **Jetpack Compose Android 客户端** + **Edge Gateway（Cloudflare Worker / D1）** + **13-Tool Agent（MCP）**，并整合了 `YouXam/ucloud`、`Linear1024/dsh-bupt-ucloud` 与 `Yokumii/bupt-api-collected` 的核心能力。

## 核心功能

| 模块 | 能力说明 |
| --- | --- |
| **今日（Today）** | 汇总下一节课、正在进行的教学云课程（`goingSite`）、24 小时紧急作业分诊、考试倒计时、日程冲突检测与课间空档。 |
| **课表（Timetable）** | 移动教务默认课表模式同步（兼容 `courses[]` 与周日优先 `item[0..6]` + `classTime` 双格式）、日期周次互证、R8 已有数据保护、周视图 / 列表视图及 RFC 5545 `.ics` 导出。 |
| **待办与教学云（Todo / UCloud）** | 未完成作业/测验/问卷同步、反向搜课、有界过期详情补查、全课程作业巡检（`worksPatrol`）、作业四路详情聚合、安全流式附件下载、以及带二次确认与 `Unknown` 态回查保护的作业提交流程（R7）。 |
| **校园生活（Life）** | 教务考试与学期成绩/GPA 查询、西土城/沙河空教室归一化查询与自习加日程、日常账本（支持 UTF-8 / GBK CSV 导入）、月度预算与固定支出、运动训练记录与周目标。 |
| **校园账号侧边栏（Google 风格抽屉）** | 任意页面点击左上角菜单或左边缘滑出，集中管理移动教务与教学云账号（支持内联登录/扫码认证/退出/同步）、同步中心、边缘网关与外观偏好设置。 |
| **Edge Gateway & Agent（`packages/`）** | 统一聚合教务与教学云接口（Cookie `sid` + Basic Auth 双认证、D1 AES-256-GCM 静态加密且零明文密码落库、`/api/timetable/ics`、白名单 `/proxy/*`），并提供 13 个校园 Agent 工具与 5 分钟验证码接管机制。 |

## 仓库目录结构

```text
BUPT_Life/
├── android/                        # v2.0 独立多模块 Android 工程（Kotlin + Jetpack Compose）
│   ├── app/                        # 4-Tab Compose 客户端 + Google 风格账号侧边栏（v1.3.3 图标与 14 节课表、Keystore 凭据与本地持久化）
│   ├── core/model/                 # 纯 JVM 领域模型、AgendaBuilder、GPA 规则与北邮 14 节次表
│   ├── core/designsystem/          # Material 3 暖纸张主题、12 色课表色板与通用组件
│   ├── core/common/                # 统一错误模型 CampusResult、敏感凭据脱敏与域名/SSRF 守卫
│   ├── core/campus/                # 教务（JWGL）与教学云（UCloud）原生协议栈、同步与提交状态机
│   └── core/importer/              # RFC 5545 ICS 导出器与 UTF-8/GBK 账单 CSV 导入器
├── packages/                       # TypeScript Edge Gateway 与 13-Tool Agent
│   ├── campus-core/                # 共享 JWGL / UCloud 协议与错误模型
│   ├── gateway/                    # Cloudflare Worker 路由、D1 Schema 与 AES-256-GCM 存储
│   └── agent-mcp/                  # 13 个校园 Agent 工具定义与执行器
├── docs/refactor/                  # v2.0 完整重构设计文档（架构、前端、后端、算法、安全）
├── scripts/                        # Windows 本地 Gradle 初始化、编译与模拟器预览脚本
├── src/ · stubs/ · tools/          # v1.3.3 历史扩展基线（留作对照）
├── README.md                       # 项目说明
└── AGENTS.md                       # 仓库架构与协作开发指南
```

## 完整设计文档

详见 [`docs/refactor/`](docs/refactor/)：

1. [00-架构总览与功能整合矩阵.md](docs/refactor/00-架构总览与功能整合矩阵.md)
2. [01-技术栈选型与工程框架设计.md](docs/refactor/01-技术栈选型与工程框架设计.md)
3. [02-前端架构与UI_UX完整设计.md](docs/refactor/02-前端架构与UI_UX完整设计.md)
4. [03-后端服务架构与全量接口规格.md](docs/refactor/03-后端服务架构与全量接口规格.md)
5. [04-核心后端与客户端算法详设.md](docs/refactor/04-核心后端与客户端算法详设.md)
6. [05-安全隐私架构、测试体系与重构实施路线图.md](docs/refactor/05-安全隐私架构、测试体系与重构实施路线图.md)

## 快速构建与预览

### 环境要求
- Windows PowerShell、JDK 17 或 21、Android SDK（Platform 36 / Build Tools 36.0.0）
- Node.js 24+（原生运行 `packages/` 下的 TypeScript 模块）

### Android 编译与模拟器预览

```powershell
# 1. 初始化 Gradle Wrapper（默认缓存至 D:\BUPT_Life_Cache\gradle）
.\scripts\setup-gradle.ps1

# 2. 编译所有核心模块并打包可安装的 BUPT 生活 APK
.\scripts\build-android.ps1

# 3. 启动本地模拟器安装并预览界面
.\scripts\preview-emulator.ps1
```

## 安全与隐私原则

- 校园账号与会话仅保存在用户端受保护存储或网关静态 AES-256-GCM 密文中，**零明文密码落库**。
- 所有网络出口受校内域名白名单与私网/环回 SSRF 守卫约束，日志默认脱敏 Bearer / Ticket / Cookie / Password。
- 作业提交强制二次确认，网络超时进入 `Unknown` 状态时禁止盲目二次提交，须先回查服务端状态（R7）。
- 课表同步具备日期周次互证与空响应保护，不破坏已有本地课表数据（R8）。

## 参考项目

- [YouXam/ucloud](https://github.com/YouXam/ucloud) — BUPT 教学云 API 网关、反向搜课、D1 缓存与流式上传
- [Linear1024/dsh-bupt-ucloud](https://github.com/Linear1024/dsh-bupt-ucloud) — 教学云 AI Agent 工具集、24h 分诊、全课程巡检与验证码接管
- [Yokumii/bupt-api-collected](https://github.com/Yokumii/bupt-api-collected) — 教务与教学云聚合网关、`goingSite`、`ics` 导出与空教室归一化
- [Nemoyuzx/WTS-bupt-unOfficial-mcp](https://github.com/Nemoyuzx/WTS-bupt-unOfficial-mcp) — 移动教务课表字段参考
