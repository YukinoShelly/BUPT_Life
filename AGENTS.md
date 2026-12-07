# AGENTS.md

本文件面向协作者与 AI 开发代理，说明 **BUPT Life v2.0** 仓库的模块边界、设计规范与安全红线。

## 代码导航

### 1. Android 原生工程（`android/`）
- `android/app/`：Jetpack Compose 4-Tab 主应用（`today` / `timetable` / `todo` / `life`）+ Google 风格账号侧边栏（`AccountNavigationDrawerSheet`），内置 Android Keystore 加密凭据库（`CredentialVault`）、本地持久化（`LocalAppStore`）与真实后端接入层（`RealCampusRepository`），沿用原版 v1.3.3 应用图标、14 节次课表网格与暖纸张/赤陶配色。
- `android/core/model/`：纯 JVM 领域模型（`CampusModels.kt`）、聚合日程构建（`AgendaBuilder.kt`）与北邮 14 节次表（`BuptBellSchedule`）。
- `android/core/designsystem/`：Material 3 主题（`BlTheme.kt`）、WCAG AA 12 色课表色板与通用组件（`BlComponents.kt`）。
- `android/core/common/`：封闭错误结果 `CampusResult`、敏感信息脱敏 `Redactor`、校内域名白名单与 SSRF 拦截 `DomainGuard`。
- `android/core/campus/`：
  - `jwgl/`：教务加密 `JwglPassword`（RFC 8259 转义 + AES-128-ECB + 双层 Base64）、`JwglClient`（4 MB 上限 + 软会话失效单次静默重登）、`TimetableAssembler`（双格式课表归并、日期周次互证、R8 保护、考试/成绩/空教室解析）。
  - `ucloud/`：严格 `CasTicket` 解析、`UcloudAuth`（三步 OAuth + 60s 偏移 + `Mutex` 单飞 + `sessionVersion` 栅栏）、`UcloudClient`（`goingSites`、`undoneList` 反向搜课与 ≤20 有界过期补查、`worksPatrol`、`homeworkDetail` 四路并行、白名单流式下载与 R7 `SubmissionCoordinator` 提交状态机）。
  - `sync/`：`SyncCoordinator`（分源单飞、UCloud 30m 冷却与北京自然日 6 次配额、JWGL 12h/30m 冷却、时钟回拨防护）。
- `android/core/importer/`：RFC 5545 `IcsExporter`（确定性 UUIDv3 + 75 字节码点安全折行）与 `LedgerCsv`（UTF-8 BOM / 严格 UTF-8 / GBK 自动嗅探）。

### 2. Edge Gateway 与 Agent（`packages/`）
- `packages/campus-core/`：TypeScript 共享协议与错误模型（`errors.ts`、`jwgl.ts`、`ucloud.ts`）。
- `packages/gateway/`：Cloudflare Worker 聚合网关（`app.ts`）、D1 表结构（`d1/schema.sql`）、静态 AES-256-GCM Token 存储（`storage.ts`）与 `wrangler.toml`。
- `packages/agent-mcp/tools.ts`：13 个校园 Agent 工具（8 个 `dsh-bupt-ucloud` 工具 + `ucloud_going_site` + 4 个 `jwgl_*` 工具）、5 分钟验证码接管与无损 `jsonSafe`。

### 3. 文档与脚本
- `docs/refactor/`：v2.0 完整重构架构、UI/UX、接口、核心算法与安全规范文档（00–05）。
- `scripts/`：`setup-gradle.ps1`、`build-android.ps1`、`preview-emulator.ps1`、`启动模拟器预览.bat`。
- `src/`、`stubs/`、`tools/`、`rebuild.ps1`：v1.3.3 历史字节码扩展基线，仅作历史参考。

## 构建指令

```powershell
# 编译全部 Android 核心模块并打包 APK（缓存默认在 D:\BUPT_Life_Cache\gradle）
.\scripts\build-android.ps1

# 启动本地模拟器预览
.\scripts\preview-emulator.ps1
```

- Android 编译目标固定为 `compileSdk = 36`、`buildToolsVersion = "36.0.0"`、`sourceCompatibility/targetCompatibility = 17`（兼容 JDK 21）。
- `packages/` 使用原生 ESM TypeScript，可直接由 Node 24+ 加载执行，不引入冗余重型依赖。

## 工程红线与约束

1. **视觉一致性**：保持原版 `BUPT 生活` v1.3.3 暖纸张（`#F6F2EB` / `#FFFDF8`）、深咖卡片（`#26231E`）、赤陶强调（`#D86645`）与鼠尾草绿（`#3F7F60`）风格及 v1.3.3 矢量应用图标。
2. **协议与写入安全（R1–R9）**：
   - 不捏造未验证的校园接口；下载与 `/proxy/*` 严格校内域名白名单 + 私网 SSRF 防护。
   - 作业提交（R7）必须经过用户二次确认；`Unknown` 态在服务端状态核实前禁止直接重发提交。
   - 课表同步（R8）不得用空结果或错位周次/学期数据覆盖已有本地课表。
   - 网关 D1 仅存加盐哈希与 AES-256-GCM 加密会话，严禁存储明文密码。
3. **仓库卫生**：
   - 仅提交项目源码、文档与构建配置；`local.properties`、APK、`build/`、`dist/`、密钥库、日志与账号凭据绝不入库。
   - 提交历史遵循 Conventional Commits 规范。
