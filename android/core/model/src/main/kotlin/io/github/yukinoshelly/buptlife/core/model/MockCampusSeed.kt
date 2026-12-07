package io.github.yukinoshelly.buptlife.core.model

import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

object MockCampusSeed {
    // Fixed deterministic reference clock so previews & demos always look vibrant and consistent.
    val referenceNow: LocalDateTime = LocalDateTime.of(2026, 12, 7, 10, 35)
    val today: LocalDate = referenceNow.toLocalDate() // 2026-12-07 (Monday)

    val term = Term(
        id = "2026-2027-1",
        name = "2026-2027 学年第一学期",
        startDate = LocalDate.of(2026, 9, 7),
        totalWeeks = 18,
        currentWeek = 14,
        suggestedStartDate = LocalDate.of(2026, 9, 7),
    )

    val sections: List<SectionTime> = listOf(
        SectionTime(1, LocalTime.of(8, 0), LocalTime.of(8, 45)),
        SectionTime(2, LocalTime.of(8, 50), LocalTime.of(9, 35)),
        SectionTime(3, LocalTime.of(9, 50), LocalTime.of(10, 35)),
        SectionTime(4, LocalTime.of(10, 40), LocalTime.of(11, 25)),
        SectionTime(5, LocalTime.of(11, 30), LocalTime.of(12, 15)),
        SectionTime(6, LocalTime.of(13, 30), LocalTime.of(14, 15)),
        SectionTime(7, LocalTime.of(14, 20), LocalTime.of(15, 5)),
        SectionTime(8, LocalTime.of(15, 20), LocalTime.of(16, 5)),
        SectionTime(9, LocalTime.of(16, 10), LocalTime.of(16, 55)),
        SectionTime(10, LocalTime.of(18, 30), LocalTime.of(19, 15)),
        SectionTime(11, LocalTime.of(19, 20), LocalTime.of(20, 5)),
        SectionTime(12, LocalTime.of(20, 10), LocalTime.of(20, 55)),
    )

    val courses: List<CourseWithMeetings> = listOf(
        CourseWithMeetings(
            Course("jx01", "计算机网络", "张教授", Source.JWGL),
            listOf(
                Meeting("m01", "jx01", DayOfWeek.MONDAY, 3, 4, LocalTime.of(9, 50), LocalTime.of(11, 25), (1..16).toSet(), "教3-201"),
                Meeting("m02", "jx01", DayOfWeek.WEDNESDAY, 1, 2, LocalTime.of(8, 0), LocalTime.of(9, 35), (1..16).toSet(), "教3-201"),
            ),
        ),
        CourseWithMeetings(
            Course("jx02", "智能软件工程", "李老师", Source.JWGL),
            listOf(
                Meeting("m03", "jx02", DayOfWeek.MONDAY, 7, 8, LocalTime.of(14, 20), LocalTime.of(16, 5), (1..16).toSet(), "教2-304"),
                Meeting("m04", "jx02", DayOfWeek.THURSDAY, 3, 4, LocalTime.of(9, 50), LocalTime.of(11, 25), (1..16).toSet(), "教2-304"),
            ),
        ),
        CourseWithMeetings(
            Course("jx03", "操作系统原理", "王教授", Source.JWGL),
            listOf(
                Meeting("m05", "jx03", DayOfWeek.TUESDAY, 1, 2, LocalTime.of(8, 0), LocalTime.of(9, 35), (1..16).toSet(), "教1-108"),
                Meeting("m06", "jx03", DayOfWeek.THURSDAY, 6, 7, LocalTime.of(13, 30), LocalTime.of(15, 5), (1..16).toSet(), "教1-108"),
            ),
        ),
        CourseWithMeetings(
            Course("jx04", "概率论与数理统计", "赵老师", Source.JWGL),
            listOf(
                Meeting("m07", "jx04", DayOfWeek.TUESDAY, 6, 7, LocalTime.of(13, 30), LocalTime.of(15, 5), (1..16).toSet(), "教4-102"),
                Meeting("m08", "jx04", DayOfWeek.FRIDAY, 1, 2, LocalTime.of(8, 0), LocalTime.of(9, 35), (1..16).toSet(), "教4-102"),
            ),
        ),
        CourseWithMeetings(
            Course("jx05", "编译原理实验（单周）", "陈老师", Source.JWGL),
            listOf(
                // Ghost course on week 14 (only active on odd weeks)
                Meeting("m09", "jx05", DayOfWeek.WEDNESDAY, 6, 7, LocalTime.of(13, 30), LocalTime.of(15, 5), (1..15 step 2).toSet(), "主楼-412"),
            ),
        ),
        CourseWithMeetings(
            Course("jx06", "机器学习导论", "孙老师", Source.JWGL),
            listOf(
                Meeting("m10", "jx06", DayOfWeek.WEDNESDAY, 3, 4, LocalTime.of(9, 50), LocalTime.of(11, 25), (1..16).toSet(), "教3-405"),
                // Deliberate overlap with AI SE workshop on Friday 3-4 to demonstrate overlap rendering
                Meeting("m11", "jx06", DayOfWeek.FRIDAY, 3, 4, LocalTime.of(9, 50), LocalTime.of(11, 25), (1..16).toSet(), "教3-405"),
            ),
        ),
        CourseWithMeetings(
            Course("local01", "ACM 算法竞赛研讨", "自选旁听", Source.LOCAL),
            listOf(
                Meeting("m12", "local01", DayOfWeek.FRIDAY, 3, 4, LocalTime.of(9, 50), LocalTime.of(11, 25), (1..16).toSet(), "科研楼-508"),
                Meeting("m13", "local01", DayOfWeek.SATURDAY, 3, 4, LocalTime.of(9, 50), LocalTime.of(11, 25), (1..16).toSet(), "科研楼-508"),
            ),
        ),
    )

    val goingSites: List<GoingSite> = listOf(
        GoingSite(
            siteId = "1902837465102938471",
            courseName = "计算机网络",
            teachers = "张教授",
            startTime = LocalTime.of(9, 50),
            endTime = LocalTime.of(11, 25),
        ),
    )

    val ucloudCourses: List<UcloudCourse> = listOf(
        UcloudCourse("1902837465102938471", "计算机网络", "张教授"),
        UcloudCourse("1902837465102938472", "智能软件工程", "李老师"),
        UcloudCourse("1902837465102938473", "操作系统原理", "王教授"),
        UcloudCourse("1902837465102938474", "概率论与数理统计", "赵老师"),
        UcloudCourse("1902837465102938475", "机器学习导论", "孙老师"),
    )

    val activities: List<Activity> = listOf(
        Activity(
            id = "1987654321098765401",
            siteId = "1902837465102938471",
            courseName = "计算机网络",
            teachers = "张教授",
            chapterName = "第四章 · 网络层",
            title = "实验报告三：Wireshark TCP 拥塞控制抓包分析",
            type = ActivityType.HOMEWORK,
            beginTime = referenceNow.minusDays(5),
            dueTime = LocalDateTime.of(today, LocalTime.of(23, 59)),
            status = SubmitStatus.NOT_SUBMITTED,
            lateAllowed = true,
            content = "请完成校园网环境下的 TCP 慢启动与拥塞避免抓包实验，提交 PDF 报告及 pcapng 原始数据压缩包。",
            totalNum = 64,
            submittedNum = 49,
            attachments = listOf(
                ActivityAttachment("res101", "实验三指导书.pdf", "pdf", "1.8 MB", "https://apiucloud.bupt.edu.cn/preview/res101"),
                ActivityAttachment("res102", "报告模板.docx", "docx", "240 KB", "https://apiucloud.bupt.edu.cn/preview/res102"),
            ),
            rawFields = mapOf(
                "assignmentId" to "1987654321098765401",
                "assignmentStatus" to "99",
                "assignmentType" to "0",
                "isOvertimeCommit" to "0",
                "noSubmitNum" to "15",
                "totalNum" to "64",
                "siteId" to "1902837465102938471",
            ),
        ),
        Activity(
            id = "1987654321098765402",
            siteId = "1902837465102938474",
            courseName = "概率论与数理统计",
            teachers = "赵老师",
            chapterName = "第六章 · 样本及抽样分布",
            title = "第 14 周线上随堂测验",
            type = ActivityType.QUIZ,
            beginTime = referenceNow.minusHours(4),
            dueTime = referenceNow.plusHours(11),
            status = SubmitStatus.NOT_SUBMITTED,
            lateAllowed = false,
            content = "共 10 道选择题，限时 30 分钟，请在教学云网页端作答。",
            totalNum = 92,
            submittedNum = 58,
            rawFields = mapOf("activityId" to "1987654321098765402", "type" to "4", "statusSelf" to "未提交"),
        ),
        Activity(
            id = "1987654321098765403",
            siteId = "1902837465102938473",
            courseName = "操作系统原理",
            teachers = "王教授",
            chapterName = "第五章 · 内存管理",
            title = "课后习题集四（支持补交）",
            type = ActivityType.HOMEWORK,
            beginTime = referenceNow.minusDays(10),
            dueTime = referenceNow.minusHours(16),
            status = SubmitStatus.NOT_SUBMITTED,
            lateAllowed = true,
            content = "完成页表置换算法 LRU/Clock 对比题，逾期 48 小时内允许补交。",
            totalNum = 60,
            submittedNum = 55,
            rawFields = mapOf("assignmentStatus" to "99", "isOvertimeCommit" to "0", "assignmentType" to "0"),
        ),
        Activity(
            id = "1987654321098765404",
            siteId = "1902837465102938472",
            courseName = "智能软件工程",
            teachers = "李老师",
            chapterName = "架构重构专题",
            title = "大作业阶段二：系统架构文档与前端原型（小组）",
            type = ActivityType.HOMEWORK,
            beginTime = referenceNow.minusDays(3),
            dueTime = referenceNow.plusDays(4).withHour(23).withMinute(59),
            status = SubmitStatus.NOT_SUBMITTED,
            lateAllowed = true,
            isGroupWork = true,
            content = "由组长统一在教学云网页端提交架构设计文档与演示视频。",
            totalNum = 16,
            submittedNum = 5,
            rawFields = mapOf("assignmentStatus" to "99", "assignmentType" to "1", "groupId" to "98701"),
        ),
        Activity(
            id = "1987654321098765405",
            siteId = "1902837465102938475",
            courseName = "机器学习导论",
            teachers = "孙老师",
            chapterName = "课程反馈",
            title = "期末项目选题意向问卷",
            type = ActivityType.SURVEY,
            beginTime = referenceNow.minusDays(1),
            dueTime = referenceNow.plusDays(5).withHour(20).withMinute(0),
            status = SubmitStatus.NOT_SUBMITTED,
            lateAllowed = false,
            content = "请选择期末实战选题方向（CV / NLP / 推荐系统 / 大模型微调）。",
            rawFields = mapOf("activityId" to "1987654321098765405", "type" to "2"),
        ),
        Activity(
            id = "1987654321098765406",
            siteId = "1902837465102938473",
            courseName = "操作系统原理",
            teachers = "王教授",
            chapterName = "第三章 · 进程同步",
            title = "信号量编程练习（已截止且不可补交）",
            type = ActivityType.HOMEWORK,
            beginTime = referenceNow.minusDays(20),
            dueTime = referenceNow.minusDays(6),
            status = SubmitStatus.NOT_SUBMITTED,
            lateAllowed = false,
            content = "生产者-消费者问题多线程实现。",
            totalNum = 60,
            submittedNum = 58,
            rawFields = mapOf("assignmentStatus" to "99", "isOvertimeCommit" to "1"),
        ),
        Activity(
            id = "1987654321098765407",
            siteId = "1902837465102938471",
            courseName = "计算机网络",
            teachers = "张教授",
            chapterName = "第三章 · 数据链路层",
            title = "实验报告二：ARP 与以太网帧解析",
            type = ActivityType.HOMEWORK,
            beginTime = referenceNow.minusDays(18),
            dueTime = referenceNow.minusDays(8),
            status = SubmitStatus.GRADED,
            lateAllowed = false,
            content = "分析局域网 ARP 请求与应答过程。",
            totalNum = 64,
            submittedNum = 64,
            submitTime = referenceNow.minusDays(9),
            score = "96",
            comment = "抓包截图清晰，状态机分析准确。",
            rawFields = mapOf("assignmentStatus" to "0", "assignmentScore" to "96"),
        ),
        Activity(
            id = "1987654321098765408",
            siteId = "1902837465102938472",
            courseName = "智能软件工程",
            teachers = "李老师",
            chapterName = "需求工程",
            title = "阶段一：竞品调研与需求规格说明书",
            type = ActivityType.HOMEWORK,
            beginTime = referenceNow.minusDays(25),
            dueTime = referenceNow.minusDays(14),
            status = SubmitStatus.SUBMITTED,
            lateAllowed = false,
            content = "提交 SRS v1.0 文档。",
            totalNum = 64,
            submittedNum = 63,
            submitTime = referenceNow.minusDays(15),
            rawFields = mapOf("assignmentStatus" to "0", "submitTime" to "2026-11-22 21:14:08"),
        ),
    )

    val exams: List<Exam> = listOf(
        Exam("ex01", "概率论与数理统计", today.plusDays(5), LocalTime.of(9, 0), LocalTime.of(11, 0), "教3-301", "24号", "期中/随堂考"),
        Exam("ex02", "计算机网络", today.plusDays(12), LocalTime.of(14, 0), LocalTime.of(16, 0), "教2-205", "11号", "期末闭卷"),
        Exam("ex03", "操作系统原理", today.plusDays(18), LocalTime.of(9, 0), LocalTime.of(11, 0), "教1-402", "07号", "期末闭卷"),
    )

    val grades: List<Grade> = listOf(
        Grade("g1", "2025-2026-2", "CS201", "数据结构与算法", BigDecimal("4.0"), "94", BigDecimal("94"), BigDecimal("3.92"), "专业必修"),
        Grade("g2", "2025-2026-2", "CS202", "计算机组成原理", BigDecimal("3.5"), "89", BigDecimal("89"), BigDecimal("3.71"), "专业必修"),
        Grade("g3", "2025-2026-2", "MA204", "离散数学", BigDecimal("3.0"), "92", BigDecimal("92"), BigDecimal("3.84"), "学科基础"),
        Grade("g4", "2025-2026-2", "EN202", "学术英语写作", BigDecimal("2.0"), "86", BigDecimal("86"), BigDecimal("3.55"), "通识必修"),
        Grade("g5", "2025-2026-2", "CS210", "Python 数据分析", BigDecimal("2.0"), "96", BigDecimal("96"), BigDecimal("3.98"), "专业选修"),
    )

    val classroomsByCampus: Map<CampusId, List<ClassroomSlot>> = mapOf(
        CampusId.XITUCHENG to listOf(
            ClassroomSlot("第1-2节", LocalTime.of(8, 0), LocalTime.of(9, 35), listOf("教2-104", "教3-102", "教3-305", "教4-201")),
            ClassroomSlot("第3-4节", LocalTime.of(9, 50), LocalTime.of(11, 25), listOf("教2-104", "教3-305", "教4-110")),
            ClassroomSlot("第5-6节", LocalTime.of(11, 30), LocalTime.of(14, 15), listOf("教2-104", "教3-102", "教3-305", "教4-110", "主楼-203")),
            ClassroomSlot("第7-8节", LocalTime.of(14, 20), LocalTime.of(16, 5), listOf("教3-102", "教3-305", "教4-201")),
            ClassroomSlot("第9-10节", LocalTime.of(16, 10), LocalTime.of(19, 15), listOf("教2-104", "教3-102", "教3-305", "教4-201", "主楼-203")),
        ),
        CampusId.SHAHE to listOf(
            ClassroomSlot("第1-2节", LocalTime.of(8, 0), LocalTime.of(9, 35), listOf("N-201", "N-305", "S-104")),
            ClassroomSlot("第3-4节", LocalTime.of(9, 50), LocalTime.of(11, 25), listOf("N-201", "S-104", "S-210")),
            ClassroomSlot("第5-6节", LocalTime.of(11, 30), LocalTime.of(14, 15), listOf("N-201", "N-305", "S-104", "S-210")),
            ClassroomSlot("第7-8节", LocalTime.of(14, 20), LocalTime.of(16, 5), listOf("N-305", "S-210")),
            ClassroomSlot("第9-10节", LocalTime.of(16, 10), LocalTime.of(19, 15), listOf("N-201", "N-305", "S-104", "S-210")),
        ),
    )

    val todos: List<TodoItem> = listOf(
        TodoItem("t1", "软件工程架构评审组会", "带笔记本演示 Compose 原型", TodoKind.EVENT, today, LocalTime.of(16, 30), LocalTime.of(17, 30), origin = TodoOrigin.USER),
        TodoItem("t2", "打印计网实验三封面", "图书馆二楼自助打印", TodoKind.TASK, today, dueTime = LocalDateTime.of(today, LocalTime.of(20, 0)), origin = TodoOrigin.USER),
        TodoItem("t3", "预约校医院体检", "", TodoKind.TASK, today.plusDays(2), dueTime = LocalDateTime.of(today.plusDays(2), LocalTime.of(18, 0)), origin = TodoOrigin.USER),
    )

    val ledgerEntries: List<LedgerEntry> = listOf(
        LedgerEntry(1, EntryType.EXPENSE, "餐饮", 1850, today, "学苑食堂二层午饭"),
        LedgerEntry(2, EntryType.EXPENSE, "饮品", 1400, today, "瑞幸美式"),
        LedgerEntry(3, EntryType.EXPENSE, "学习", 4500, today.minusDays(1), "专业课参考书打印"),
        LedgerEntry(4, EntryType.EXPENSE, "交通", 600, today.minusDays(2), "地铁往返沙河"),
        LedgerEntry(5, EntryType.INCOME, "奖学金", 150000, today.minusDays(3), "学业二等奖学金入账"),
        LedgerEntry(6, EntryType.EXPENSE, "日用", 3280, today.minusDays(4), "超市生活用品"),
    )

    val recurringExpenses: List<RecurringExpense> = listOf(
        RecurringExpense("r1", "校园网月费", 2000, 1, "网络", true),
        RecurringExpense("r2", "手机话费套餐", 3900, 31, "通讯", true),
        RecurringExpense("r3", "宿舍电费分摊", 5000, 15, "生活", true),
    )

    val sportRecords: List<SportRecord> = listOf(
        SportRecord("s1", "操场夜跑", today.minusDays(1), 35, 5200, "西土城田径场配速 6'40\""),
        SportRecord("s2", "羽毛球", today.minusDays(3), 60, null, "体育馆双打"),
        SportRecord("s3", "力量训练", today.minusDays(5), 40, null, "核心+上肢"),
    )

    val sportGoal = SportGoal(weeklyMinutes = 150, weeklySessions = 4)

    val accounts: List<AccountSummary> = listOf(
        AccountSummary(
            kind = CampusAccountKind.JWGL,
            status = AccountStatus.CONNECTED,
            studentIdMasked = "2099****01",
            realName = "测试同学",
            roleSummary = "本科生 · 计算机学院",
            lastSyncLabel = "今天 08:15 · 课表 7 门 · 考试 3 场",
        ),
        AccountSummary(
            kind = CampusAccountKind.UCLOUD,
            status = AccountStatus.CONNECTED,
            studentIdMasked = "2099****01",
            realName = "测试同学",
            roleSummary = "学生角色（JS005）· Token 有效",
            lastSyncLabel = "12 分钟前同步",
            quotaLabel = "今日配额剩余 4/6 · 18 分钟后可刷新",
        ),
    )

    val syncLogs: List<SyncLogEntry> = listOf(
        SyncLogEntry("l1", "教学云 · 未完成与实时上课", "10:23", true, "拉取 5 项待办、1 门正在上课（goingSite）"),
        SyncLogEntry("l2", "移动教务 · 课表同步", "08:15", true, "18 个教学周校验通过，共 7 门课程"),
        SyncLogEntry("l3", "移动教务 · 考试与成绩", "08:15", true, "考试 3 场（已关联日程），成绩 5 门"),
        SyncLogEntry("l4", "教学云 · 全课巡检 (works)", "昨天 21:40", true, "扫描 5 门课程：已交 2 份 / 未交 4 份"),
    )
}
