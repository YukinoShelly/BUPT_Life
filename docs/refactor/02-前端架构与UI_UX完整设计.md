# 02 前端架构与 UI/UX 完整设计

> 本文定义 **BUPT Life v2.0 Android 客户端（Jetpack Compose + Material 3）** 以及 **Web 控制台 / DSH 插件设置端（React + TypeScript）** 的信息架构、设计系统、组件库、页面线框与交互规范。
> **强约束**：Android 功能模块（`:app`）禁止出现 `Color(0x...)` 字面量、`sp`/`dp` 魔法数或硬编码中文字符串，必须全部引用 `:core:designsystem` 令牌与 `strings.xml`。

---

## 1. 设计原则与核心体验升级

1. **今天优先（Today-First）**：打开 App 首屏即回答「正在上什么课（`goingSite`）」「下一节在哪」「24 小时内哪些作业要截止（🔴）」「课间空档哪间教室空着」。
2. **状态诚实与数据安全（Honest & Non-Destructive）**：所有校园来源数据均标注「上次同步时间」；同步失败或断网时**永不清空页面**，仅在顶部展示可重试的 `BlStaleBanner`；限流冷却精确显示倒计时。
3. **告别嵌套弹窗（Zero Nested Dialogs）**：彻底废除 v1.3.3 的 `AlertDialog` 嵌套流；复杂编辑用全屏页或 `ModalBottomSheet`，对话框仅用于单步确认（如危险清空）；删除本地项采用 5 秒可撤销 Snackbar。
4. **可达性与全屏适配**：触控热区 ≥ 48dp；支持 320dp 窄屏、折叠屏与 ≥ 840dp 平板双栏；支持 200% 系统字体缩放不截断关键信息；任何状态绝不单靠颜色传达（例如 24h 紧急同时配合红色 + 图标 + 文字「还剩 5 小时」）。

---

## 2. 信息架构与导航拓扑

### 2.1 一级导航与页面层级图

```mermaid
flowchart TD
    Root["BUPT Life v2 App"] --> Today["Tab 1: 今天"]
    Root --> Table["Tab 2: 课表"]
    Root --> Todo["Tab 3: 待办"]
    Root --> Life["Tab 4: 生活"]
    Root --> Me["Tab 5: 我的"]

    Today --> CourseDetail["课程详情（底抽屉）"]
    Today --> FreeRoom["空教室查询"]
    Today --> ActivityDetail["作业/测验/问卷详情"]
    Today --> SyncCenter["同步中心"]

    Table --> CourseDetail
    Table --> CourseEdit["新建/编辑本地课程"]
    Table --> TermSetting["学期与节次设置"]
    Table --> ImportTable["课表多格式导入"]

    Todo --> ActivityDetail
    ActivityDetail --> RawInspector["原始字段排错视图 (raw/fields)"]
    ActivityDetail --> SubmitEdit["作业提交编辑（本地+URL附件）"]
    SubmitEdit --> SubmitConfirm["强制确认页（姓名/学号/清单）"]
    SubmitConfirm --> SubmitResult["上传/提交进度与回查页"]
    Todo --> WorksPatrol["全课已交/未交巡检 (works)"]
    Todo --> UcloudCourses["我的课程（作业/测验/问卷）"]
    UcloudCourses --> CourseActivities["单课活动列表"]
    Todo --> EventEdit["新建/编辑本地日程待办"]
    Todo --> Exams["考试安排与倒计时"]

    Life --> Ledger["日常账本"]
    Ledger --> EntrySheet["记一笔（底抽屉）"]
    Ledger --> LedgerStats["多维收支统计"]
    Ledger --> Budget["预算与固定支出"]
    Ledger --> CsvTransfer["CSV 导入/导出"]
    Life --> Sport["运动与训练计划"]
    Life --> Grades["成绩查询与 GPA 计算器"]
    Life --> FreeRoom
    Life --> Tools["校园工具与校车"]

    Me --> Accounts["校园账号中心"]
    Accounts --> JwglLogin["移动教务登录"]
    Accounts --> CasLogin["教学云三模登录<br/>扫码 / 密码+验证码 / OCR"]
    Me --> GatewayConfig["高级：连接模式<br/>直连 / 自建网关"]
    Me --> SyncCenter
    Me --> NotifySetting["通知与闹钟权限"]
    Me --> Appearance["外观与课表显示"]
    Me --> Backup["全量备份与 v1 迁移"]
    Me --> About["关于与开源许可"]
```

### 2.2 导航与响应式适配规则

| 窗口宽度（`WindowSizeClass`） | 主导航形态 | 内容区布局 |
| --- | --- | --- |
| `< 600dp`（常规与 320dp 窄屏手机） | 底部 `NavigationBar`（5 Tab，各自保留返回栈与滚动位置） | 单栏纵向流；320dp 下课表节次列缩至 32dp、7 日等分 |
| `600dp ~ 839dp`（折叠屏展开 / 小平板） | 左侧紧凑 `NavigationRail` | 待办/作业详情、账本/统计支持 List-Detail 双栏 |
| `≥ 840dp`（大屏平板 / 桌面窗口） | 左侧展开式 `NavigationRail`（带文案） | 今天页双列卡片瀑布流；课表网格展宽展示完整教室与教师 |

- **全局深链（Deep Links）**：
  - `buptlife://today`
  - `buptlife://table?date=yyyy-MM-dd`
  - `buptlife://todo/activity/{activityId}`
  - `buptlife://todo/works`
  - `buptlife://life/classrooms?campus=01&start=14:00&end=16:00`
  - `buptlife://life/grades`
  - `buptlife://me/accounts`

---

## 3. Material 3 设计系统规范（`:core:designsystem`）

### 3.1 颜色令牌（延续原版 BUPT 生活暖纸手账体系）

完整保留原版 `BUPT 生活 v1.x` 与同系列 `daily-ledger` 的暖米纸 + 象牙纸卡 + 深炭黑主卡 + 陶土红 + 苔藓绿配色与原版猫耳娘插画图标资产；默认不启用 Android 12 动态取色以保持品牌辨识度，「外观」中可选开启。

| 语义角色 | 浅色模式（原版） | 深色模式 | 核心用途 |
| --- | --- | --- | --- |
| `primary` | `#D86645` | `#F2997B` | 原版陶土橘红主色：主按钮、选中态、强调进度 |
| `onPrimary` | `#FFFFFF` | `#4A190A` | 主按钮文字与图标 |
| `primaryContainer` | `#F7E2D9` | `#6E2E1A` | 原版浅杏容器：选中胶囊、轻提示 |
| `onPrimaryContainer` | `#4A190A` | `#FDE4DB` | 浅杏容器文字 |
| `secondary` | `#3F7F60` | `#7BC49E` | 原版苔藓森绿：收入、已提交、运动进度环 |
| `tertiary` | `#8C6239` | `#DAB48A` | 暖焦糖棕辅助强调 |
| `error` | `#C0392B` | `#F2948A` | 原版朱砂红：错误、超支、逾期 |
| `heroCard`（扩展） | `#26231E` | `#2E2922` | 原版标志性深炭黑主卡（下一节课、本月收支总览、个人名片） |
| `warning`（扩展） | `#B94E31` | `#F2A46B` | 原版深陶土：24h 内截止、预算 >80%、陈旧数据条 |
| `success`（扩展） | `#3F7F60` | `#7BC49E` | 已提交、同步成功、正在上课实时脉冲点 |
| `surface` / `background` | `#F6F2EB` | `#171512` | 原版暖米纸底色 |
| `surfaceContainer` | `#FFFDF8` | `#26231E` | 原版象牙宣纸卡片（配 `1dp` `#EAE3D8` 细边框） |
| `surfaceContainerHigh` | `#EFE8DC` | `#312D26` | 原版浅亚麻辅助容器、底部抽屉 |
| `outline` / `outlineVariant` | `#8B8479` / `#EAE3D8` | `#8B8479` / `#3B352D` | 原版暖灰文字、分割线、卡片细边框 |

### 3.2 12 色课程调色板（暖手账低饱和风 · 强制 WCAG AA 对比度 ≥ 4.5:1）

分配算法：`index = Math.floorMod(courseName.trim().hashCode(), 12)`，保证同名课程全学期同色，且用户可在课程详情覆盖 `colorIndex`。

| # | 浅色容器 / 文字 | 深色容器 / 文字 | # | 浅色容器 / 文字 | 深色容器 / 文字 |
| --- | --- | --- | --- | --- | --- |
| 0 | `#F7E2D9` / `#5A2110` | `#522A1E` / `#FCE2D8` | 6 | `#F8E7D2` / `#57300D` | `#4F3119` / `#FCE4CC` |
| 1 | `#E3F0E8` / `#15422B` | `#1E402E` / `#D7F0E1` | 7 | `#E6EFE0` / `#244016` | `#2B3F1E` / `#E1F0D6` |
| 2 | `#F3E9D2` / `#4D380E` | `#483A1B` / `#F7EAC8` | 8 | `#E6E9F0` / `#232C3D` | `#2B313D` / `#E0E5F0` |
| 3 | `#F9E2E6` / `#5D1D29` | `#52232D` / `#FCDDE3` | 9 | `#F3E2DA` / `#4F2717` | `#4A2C21` / `#F5DFD6` |
| 4 | `#E1EEF2` / `#163D49` | `#1E3C47` / `#D6EEF5` | 10 | `#E2EFEF` / `#134040` | `#1B3F3F` / `#D2F0F0` |
| 5 | `#E9E6F3` / `#2F2552` | `#342B4F` / `#E7E0FA` | 11 | `#F2E4EF` / `#4F1D45` | `#4A2542` / `#F5DCF0` |

### 3.3 字体、间距、圆角与动效令牌

- **字体**：复用系统 Noto Sans CJK / 思源黑体；金额、倒计时、时间段、GPA 统一启用 `fontFeatureSettings = "tnum"`（等宽数字防跳动）。
  - `displaySmall` 36/44sp（倒计时数字）、`headlineSmall` 24/32sp（页头大标题）、`titleLarge` 22/28sp（顶栏）、`titleMedium` 16/24sp w600（卡片/列表主标题）、`bodyLarge` 16/24sp（正文）、`bodyMedium` 14/20sp（次要信息）、`labelMedium` 12/16sp（Chip）、`labelSmall` 11/16sp（课表卡最小字号红线）。
- **间距阶梯（`BlSpacing`）**：`xxs=2dp`、`xs=4dp`、`s=8dp`、`m=12dp`、`l=16dp`（页边距与卡内边距）、`xl=24dp`、`xxl=32dp`。
- **圆角（`BlShapes`）**：`small=8dp`（课表卡/Chip）、`medium=12dp`（列表卡）、`large=16dp`（主卡/底抽屉）、`full=50%`（FAB/状态点）。
- **动效**：Tab 切换淡入淡出 150ms；详情页水平共享轴 250ms；列表项 `animateItem()`；监听 `ANIMATOR_DURATION_SCALE == 0` 自动关闭非必要动画。

---

## 4. 统一组件库与五态页面容器

### 4.1 统一状态容器（`BlStateContainer`）

所有异步数据页面统一消费 `UiState<T>`：

```kotlin
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>                          // 骨架屏 BlLoading（300ms 防闪烁延迟）
    data class Content<T>(val data: T, val stale: StaleInfo? = null) : UiState<T> // 正常渲染 + 可选顶部 BlStaleBanner
    data class Empty(val reason: EmptyReason) : UiState<Nothing>    // BlEmpty（单色矢量插图 + 说明 + 主次按钮）
    data class Error(val message: UiText, val canRetry: Boolean) : UiState<Nothing> // 无缓存时的整页 BlError
    data class LoginRequired(val account: CampusAccount) : UiState<Nothing> // BlLoginRequired（跳转登录页后自动返回）
}
```

### 4.2 核心业务组件目录

| 组件名 | 职责与视觉特征 |
| --- | --- |
| `GoingNowBanner` | 展示来自 `/blade-chat/web/chat/myCourse` 的**实时正在上课**状态（绿点脉冲 + 课程名 + 起止时间 + 一键进课程活动） |
| `NextClassCard` | 4 态自适应主卡：即将上课（倒计时）/ 上课中（实时进度条 + 距下课分钟数）/ 今日已结束（预告明日第一节）/ 无课表引导 |
| `TimelineItem` | 左侧等宽时间 + 语义色竖线节点（课=蓝、考=红、日程=青、DDL=橙、空档=虚线可点击直达空教室） |
| `DeadlineItem` | 类型图标（作业/测验/问卷/考试/待办）+ 标题 + 课程教师 + 右侧相对时间（24h 内 warning/error 徽标 + 文字）+ 来源角标 |
| `WorksPatrolCard` | 全课已交/未交巡检统计头（扫描 M 门课 · 已交 X / 未交 Y · 失败课程警告条） |
| `TimetableGrid` | 自定义 `Layout` 双向联动网格：固定星期日期表头 + 固定节次列 + 今日列高亮 + 当前时间红线 + 重叠课等分并排 + 幽灵卡 |
| `RawFieldInspector` | 作业详情排错抽屉：按字母排序展示平台全部原始键值，支持关键词子串过滤与脱敏一键复制（移植 `dsh-bupt-ucloud` `raw/fields`） |
| `AccountCard` | 校园账号卡：连接状态 Chip（已连接/已过期/未登录）、脱敏学号、姓名与角色、上次同步时间、「测试登录」「立即同步」「退出」 |
| `MoneyText` / `BudgetProgress` | 分转元等宽显示；进度条 >80% 自动切换 `warning`、>100% 切换 `error` |
| `RingProgress` | 运动每周目标圆环进度（Canvas 自定义绘制，支持无障碍百分比朗读） |
| `AttachmentRow` | 按扩展名映射图标 + 中间省略文件名 + 体积 + 「预览（缓存 FileProvider）」「保存（SAF）」按钮 |

---

## 5. 核心页面高保真线框与交互规格

### 5.1 「今天」页（F-20 + U-01 `goingSite`）

```text
┌────────────────────────────────────────┐
│ 12月7日 周一                ⟳ ✓        │  BlTopBar（副标题：第 14 周 · 同步状态入口）
│ 第 14 周                               │
├────────────────────────────────────────┤
│ [● 正在上课] 计算机网络 · 10:10–11:45 › │  GoingNowBanner（仅 goingSite 返回进行中课程时展示）
│                                        │
│ ┌────────────────────────────────────┐ │
│ │ 下一节 · 还有 25 分钟               │ │  NextClassCard（primaryContainer）
│ │ 软件工程导论                        │ │
│ │ 14:00–15:35 · 教3-201 · 王老师      │ │
│ └────────────────────────────────────┘ │
│                                        │
│ 🔴 24 小时内截止 (2)          查看全部 ›│  Urgent Section（沿用 dsh-bupt-ucloud 24h 分诊）
│ ▣ 实验报告三 · 计算机网络     还剩 5 小时│
│ ? 第12周测验 · 概率论        还剩 19 小时│
│                                        │
│ 今日时间线                              │
│ 08:00 ● 高等数学 · 教1-101             │
│ 10:10 ● 计算机网络 · 教3-201 [进行中]  │
│ 11:45 ┆ 空档 2h15m · 找附近空教室 ›    │  点击直接带入时段跳转空教室页
│ 14:00 ● 软件工程导论 · 教3-201         │
│ 16:00 ⚠ 冲突：组会 与 实验课（16:00）   │  冲突高亮告警行
│ 23:59 ◆ 实验报告三 截止                │
│                                        │
│ [记一笔] [新待办] [空教室] [导出.ics]   │  快捷操作行
├────────────────────────────────────────┤
│ 今天    课表    待办    生活    我的    │
└────────────────────────────────────────┘
```

### 5.2 「课表」页（J-01 ~ J-03）

- **顶部栏**：「第 14 周 ▾」（点击弹周次选择网格，标注本周）+ 右侧「今（一键回本周）」「周/日视图切换」「⋮（导入文件、新建本地课、学期与节次设置、导出 `.ics`、生成网关订阅链接）」。
- **校准提示条**：当教务 `/teachingWeek` 推导的开学日期与本地不同时，在网格顶部显示非阻断提示条：「教务显示第 1 周始于 2026-09-07，是否更新本地开学日期？[暂不] [确认更新]」（绝不静默改写）。
- **节次时间铁律**：优先从教务响应 `startTime/endTIme` 或导入文件提取节次时间；均缺失时仅显示节次号并提供手动编辑入口，**禁止内置猜测作息表**。
- **重叠与交互**：同槽多课水平等分并排；点击任意卡片打开底部抽屉（展示课程信息、周次范围、来源标签、上课提醒开关、颜色选择器、跳转「教学云对应课程」按钮；教务课仅支持「隐藏」不可物理删除）。

### 5.3 「待办与教学云」页（U-02 ~ U-08、J-04、L-02）

```text
┌────────────────────────────────────────┐
│ 待办              [巡检] [我的课程]     │  右上直达「全课已交/未交巡检」与「我的课程」
│ [全部] [作业] [考试] [我的]             │  SegmentedButton
│ 教学云 · 12 分钟前同步 · 今日剩余 4/6  ⟳│  SyncStatusBar（显示冷却与自然日配额）
├────────────────────────────────────────┤
│ 🔴 24 小时内截止 (2)                   │
│ ▣ 实验报告三 · 计算机网络    今天 23:59 │
│                                        │
│ ⚠ 已逾期（可补交）(1)                  │  仅 isOvertimeCommit=0 进入待办
│ ▣ 习题集四 · 信号与系统    已逾期 1 天  │
│                                        │
│ 本周 (3) / 以后 (4)                    │
│ ? 第12周测验 · 概率论       周日 22:00 │
│ 📊 教学反馈问卷 · 软件工程   周日 23:59 │
│                                        │
│ ▸ 已过期且不可补交 (2)                  │  默认折叠，不计入待办红点（dsh 规则）
│ ▸ 已完成 (14)                          │  默认折叠
│                                   (+)  │  FAB 新建本地待办/日程
└────────────────────────────────────────┘
```

#### 5.3.1 「全课已交/未交巡检（`works`）」与「作业详情 & 排错」
- **全课巡检页**：顶部显示「已扫描 11 门课：已提交 28 份 / 未提交 4 份」（若有单门课请求失败则顶部黄条提示失败课程名与重试）；提供分段筛选（全部 / 已提交 / 未提交）与课程名实时搜索框；已提交按 `submitTime` 降序，未提交按 `endTime` 升序。
- **作业详情页**：
  - 顶区：课程名（支持反查补全）+ 章节 + 活动类型 + 状态 Chip（`未提交` / `已提交` / `已批改`）+ **班级进度**（如「全班已交 42/48」）。
  - 时间与策略区：开始时间、截止时间（北京时间）、补交政策（`可以补交` / `不可补交`）、评分与教师评语。
  - 附件区：题目附件列表 + 预览/保存；右上方更多菜单提供「查看原始平台字段（`raw/fields`）」排错面板。
  - 底部主操作：满足提交资格时显示「去提交作业」；否则置灰并明示原因（如「小组作业请在网页端提交」「已截止且教师禁止补交」「当前账号与该详情所属账号不一致」）。

#### 5.3.2 作业安全提交流程（4 步不可跳过）
1. **编辑与草稿页**：输入正文 + 添加附件（支持 **选择本机文件（SAF）** 与 **粘贴远程文件 URL 流式转传** 两种方式，单个 ≤ 100 MB）；草稿按 `accountId` 实时自动落库，已成功上传的 `resourceId` 标记绿色「已上传，重试不重复传」。
2. **强制确认页（不可跳过）**：醒目展示 **提交账号：姓名（`2099****01`）**、作业标题与所属课程、正文预览、附件清单与大小、红色警示「提交后是否允许覆盖取决于教师设置」。
3. **执行进度页**：逐个上传附件（展示字节进度与取消按钮）→ 发起 `/ykt-site/work/submit`。
4. **结果与回查页**：
   - 成功 → 显示「提交成功」并自动刷新详情与待办，清除草稿；
   - 网络超时/中断 → 进入 **`Unknown` 状态（严禁展示「重新提交」按钮！）**，仅展示「回查提交状态」按钮，并发调用 `/work/submit-view` 与 `/work/detail`（可选同步核对 `works` 列表）确认最终落地状态。

### 5.4 「生活」与「我的」页

- **生活页**：顶部本月支出与预算进度卡 +「记一笔」按钮；下方四分组卡片网格：
  - **账本**：收支明细（按日 Sticky Header + Paging）、统计图表（Compose Canvas 分类环形图 + 日/月/年柱状趋势图）、预算与固定支出、CSV 导入导出。
  - **运动**：本周运动进度环 + 运动记录 + 训练计划（一键写入日程）。
  - **学业**：成绩单与**交互式 GPA 计算器**（支持勾选/排除单科模拟 GPA、切换标准 4.0 与北邮加权算法）、空教室查询（西土城/沙河切换 + 连续空闲合并时段 + 一键加自习日程）。
  - **校园**：校园工具外链（可配置 JSON，只放官方已核实入口）、校车时刻表骨架（严守 R2 不编造数据，默认空表支持手动录入与「下一班」计算）。
- **我的与三模登录页**：
  - **教学云登录页提供 3 种模式切换**：
    1. **扫码登录（默认，推荐）**：WebView 加载桌面版 CAS，顶栏提供「完整页 / 适配宽度」切换、「重新加载」与同机截图扫码引导，严禁注入读取表单 JS。
    2. **账号密码 + 视觉验证码**：原生表单输入学号密码，若风控触发验证码则即时展示验证码图片 + 输入框（5 分钟会话倒计时 + 换一张）。
    3. **高级选项 · 自动 OCR 识别**：默认关闭；用户显式开启并填入自有 Byrdocs OCR Token（加密存入 Vault，界面只写不回显），失败时无缝降级回模式 2。
  - **高级网络设置页**：切换「直连官方（默认）」或「自建聚合网关（填写 HTTPS 网关地址 + 连通性检测）」。

---

## 6. Web 控制台与 DSH 插件设置端设计（React + TypeScript）

为满足 `dsh-bupt-ucloud` 插件宿主与 `bupt-gateway` 自托管用户的交互需求，提供轻量共享 React 组件包：

1. **安全凭据配置卡片（只写不回显）**：
   - 字段：学号（明文可编辑，绑定配置档 `ucloud.username`）、统一认证密码（`password` 输入框，已配置时仅显示 `已配置` 状态徽标，**永不从后端回显原值**）、Byrdocs OCR Token（同上只写不读）。
   - 操作：**保存并测试登录**（调用 `POST /dsh-bupt-ucloud/verify` 或 `POST /api/v2/ucloud/verify`），展示姓名、userId、角色列表、Token 有效期，或精确展示机器错误码对应的中文修复建议。
   - **验证码交互接力弹窗**：当测试登录返回 `captcha-required` 时，直接内嵌渲染验证码 Base64 图与输入框，回填 `captchaId + captcha` 完成 5 分钟会话接力。
2. **网关 WebCal 订阅与工具面板（`web-console`）**：
   - 生成带只读签名的 `.ics` 订阅地址（对接 Apple Calendar / Outlook / Google Calendar）；
   - 一键测试 JWGL 空教室、成绩、课表与 UCloud `goingSite` / `undoneList` / `works` 响应状态与 D1 缓存命中率。
