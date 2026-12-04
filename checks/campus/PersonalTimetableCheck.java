package com.mokui.buplife.campus;

import com.mokui.buplife.timetable.model.Course;
import com.mokui.buplife.timetable.model.Timetable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class PersonalTimetableCheck {
    private PersonalTimetableCheck() {}

    public static void main(String[] args) throws Exception {
        fullSchedulePreservesTimesAndWeekGaps();
        weekDetailsAndExplicitDatesMatchSchoolRows();
        calendarCanReconstructEarlierWeekWithoutMatchingDates();
        adjacentWeekDatesDoNotChangeTheAnchor();
        staleHeaderUsesRequestedCalendarRows();
        staleHeaderUsesIndependentlyAnchoredDate();
        absentHeadersRetainOrdinaryNumberedWeekDates();
        unsupportedWeekMismatchRemainsFatal();
        exactHeaderDoesNotRelabelForeignCalendar();
        verifiedCourseDatesDoNotRelabelUndatedRows();
        staleHeaderDoesNotAdmitAnotherTerm();
        officialItemListPreservesCourses();
        officialGroupedItemsUseSundayFirst();
        officialOverlapSlotsKeepEveryCourse();
        malformedCourseRowsDoNotDropValidMeetings();
        failuresDoNotReturnAPartialSchedule();
        System.out.println("Personal timetable fixtures passed (week metadata, calendar evidence, holidays, partial rows, invalid pages)");
    }

    private static void fullSchedulePreservesTimesAndWeekGaps() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(4, 1, 3, 2));
        List<Integer> lookedUp = new ArrayList<>();
        Timetable table = PersonalTimetable.assemble(weeks, week -> {
            lookedUp.add(week);
            switch (week) {
                case 1:
                    return week(1, "2026-9-7", "20260910", lesson("network", "计算机网络", "主楼 101", "1-4"),
                            lesson("network", "计算机网络", "主楼 101", "1-4"),
                            lesson("odd", "软件工程", "主楼 102", "1-4(单周)"),
                            lesson("even", "双周示例", "主楼 103", "1-4（双周）"));
                case 2:
                    return new JSONObject().put("data", new JSONArray());
                case 3:
                    return week(3, "2026/9/21", "2026-09-24", lesson("network", "计算机网络", "主楼 101", "1,3,4"),
                            lesson("odd", "软件工程", "主楼 102", "1-4(单周)"));
                case 4:
                    return week(4, "2026年9月28日", "2026-10-01", lesson("network", "计算机网络", "主楼 202", "1-4"),
                            lesson("even", "双周示例", "主楼 103", "1-4（双周）"));
                default:
                    throw new AssertionError("Unexpected week");
            }
        });
        require(lookedUp.equals(Arrays.asList(1, 2, 3, 4)), "Retrieve every listed week in order");
        require(table.startDate.equals("2026-09-07") && table.weekCount == 4, "Dates anchor the start of term");
        require(table.term.equals("2026-2027-1") && table.student.equals("测试学生"), "School term and name");
        require(table.courses.size() == 4, "Repeated meetings merged and room change retains a separate schedule");

        Course original = courseAt(table, "主楼 101");
        require(original.weeks.equals(Arrays.asList(1, 3)) && original.day == 1, "Holiday week stays empty");
        require(original.teacher.equals("任课教师") && original.name.equals("计算机网络"), "Course metadata");
        require(table.section(original.startSection).start.equals("08:00")
                && table.section(original.endSection).end.equals("09:35"), "Exact overlapping clock range");
        require(courseAt(table, "主楼 202").weeks.equals(Arrays.asList(4)), "Moves retain the new classroom");
        Course odd = courseAt(table, "主楼 102");
        require(odd.weeks.equals(Arrays.asList(1, 3)) && odd.day == 4, "Actual date determines weekday");
        require(table.section(odd.startSection).start.equals("08:50"), "Start boundary is split correctly");
        require(courseAt(table, "主楼 103").weeks.equals(Arrays.asList(4)), "Even week rules respected");
    }

    private static void weekDetailsAndExplicitDatesMatchSchoolRows() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1, 2));
        Timetable table = PersonalTimetable.assemble(weeks, week -> {
            JSONObject odd = lesson("network", "软件工程", "教一 201", "第１－２周（单）")
                    .put("classWeekDetails", "--");
            JSONObject explicit = lesson("physics", "物理", "教一 202", "1-2")
                    .put("classWeekDetails", new JSONArray().put("占位").put(2))
                    .put("weekDay", 5).put("mxrq", "2026-09-17");
            JSONObject mixed = lesson("maths", "高数", "教一 203", "1-2")
                    .put("classWeekDetails", "1,占位,0");
            JSONObject unscheduled = new JSONObject().put("courseName", "待安排");
            if (week == 1) {
                return week(1, "2026-09-07", "2026-09-10", odd, explicit, mixed, unscheduled);
            }
            return new JSONObject().put("data", new JSONObject().put("week", "02")
                    .put("courses", new JSONArray().put(odd).put(explicit).put(mixed).put(unscheduled)));
        });
        require(table.startDate.equals("2026-09-07") && table.courses.size() == 3, "Unscheduled row discarded");
        require(courseAt(table, "教一 201").weeks.equals(Arrays.asList(1)), "Placeholder details fall back to parity range");
        Course explicit = courseAt(table, "教一 202");
        require(explicit.weeks.equals(Arrays.asList(2)) && explicit.day == 4, "Valid array details and direct date take priority");
        require(courseAt(table, "教一 203").weeks.equals(Arrays.asList(1)), "Ignore non-week values in details");
    }

    private static void calendarCanReconstructEarlierWeekWithoutMatchingDates() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1, 2));
        PersonalTimetable.Result parsed = PersonalTimetable.assembleResult(weeks, week -> {
            if (week == 1) {
                JSONObject numeric = lesson("numeric", "信号与系统", "教一 301", "1-2").put("weekDay", "０５")
                        .put("startTime", "０８：３０").put("endTIme", "１００５");
                JSONObject literal = lesson("literal", "大学英语", "教一 302", "1-2")
                        .put("weekDay", "星期三");
                return new JSONObject().put("data", new JSONObject().put("week", "第 1 周")
                        .put("courses", new JSONArray().put(numeric).put(literal)));
            }
            return week(2, "2026-09-14", "2026-09-17",
                    lesson("main", "实验课", "教一 303", "1-2"));
        });
        Timetable table = parsed.requireComplete();
        require(parsed.skippedRows == 0 && table.startDate.equals("2026-09-07"), "Later week validates term anchor");
        Course numeric = courseAt(table, "教一 301");
        require(numeric.day == 4 && numeric.weeks.equals(Arrays.asList(1)), "Reuse confirmed non-ISO weekday code");
        require(table.section(numeric.startSection).start.equals("08:30")
                && table.section(numeric.endSection).end.equals("10:05"), "Normalized time fields");
        require(courseAt(table, "教一 302").day == 3, "Recognize a named weekday without a date row");
    }

    private static void adjacentWeekDatesDoNotChangeTheAnchor() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1));
        JSONObject course = lesson("alias", "线性代数", "主楼 402", "1-4")
                .put("classWeekDetails", "第1,2,3,4,5,7,8,9周");
        course.remove("jx0404id");
        course.put("jx0408id", "lesson-1");
        JSONObject sameTitleIndependent = new JSONObject(course.toString()).put("jx0408id", "lesson-2");
        JSONArray dates = new JSONArray()
                .put(new JSONObject().put("zc", 2).put("xqid", 1).put("mxrq", "2026-09-14"))
                .put(new JSONObject().put("zc", "第 1 周").put("xqid", 1).put("mxrq", "2026-09-07"));
        JSONObject weekly = new JSONObject().put("semesterId", "2026-2027-1").put("date", dates)
                .put("courses", new JSONArray().put(course).put(sameTitleIndependent));
        Timetable table = PersonalTimetable.assemble(weeks, week -> new JSONObject().put("data", weekly));
        require(table.startDate.equals("2026-09-07") && table.term.equals("2026-2027-1"),
                "Only dates belonging to the requested week may anchor the term");
        require(table.courses.size() == 2, "Preserve separate teaching classes with the documented ID alias");

        dates.remove(1);
        expectParseFailure(PersonalTimetable.Stage.ANCHOR_MISSING, 1,
                () -> PersonalTimetable.assembleResult(weeks, week -> new JSONObject().put("data", weekly)));
    }

    private static void malformedCourseRowsDoNotDropValidMeetings() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1));
        JSONObject page = week(1, "2026-09-07", "2026-09-10", lesson("net", "计算机网络", "主楼 101", "1"),
                lesson("maths", "高数", "主楼 102", "1").put("weekDay", "99"),
                lesson("physics", "物理", "主楼 103", "PRIVATE_VALUE"),
                lesson("english", "英语", "主楼 104", "1").put("startTime", "24:00"));
        page.getJSONArray("data").getJSONObject(0).getJSONArray("courses").put("PRIVATE_VALUE");
        PersonalTimetable.Result result = PersonalTimetable.assembleResult(weeks, week -> page);
        require(result.table.courses.size() == 1 && result.skippedRows == 4, "Keep good rows and report every rejected row");
        require(result.detail.contains("第 1 周") && !result.detail.contains("PRIVATE_VALUE"),
                "Recovery diagnostics disclose only the stage, week, and count");
        expectParseFailure(PersonalTimetable.Stage.PARTIAL, 0, () -> PersonalTimetable.assemble(weeks, week -> page));
    }

    private static void staleHeaderUsesRequestedCalendarRows() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1));
        JSONObject weekly = new JSONObject().put("week", "第 3 周").put("semesterId", "2026-2027-1")
                .put("date", new JSONArray()
                        .put(new JSONObject().put("zc", "1").put("xqid", "1").put("mxrq", "2026-09-07"))
                        .put(new JSONObject().put("zc", "1").put("xqid", "5").put("mxrq", "2026-09-10"))
                        .put(new JSONObject().put("zc", "all").put("xqid", "7").put("mxrq", "2026-09-13"))
                        .put(new JSONObject().put("zc", "all").put("xqid", "7").put("mxrq", "2026-09-27"))
                        .put(new JSONObject().put("xqid", "1").put("mxrq", "2026-09-21"))
                        .put(new JSONObject().put("zc", "3").put("xqid", "1").put("mxrq", "2026-09-21")))
                .put("courses", new JSONArray()
                        .put(lesson("mon", "数据库", "主楼 801", "1-3"))
                        .put(lesson("sun", "实验课", "主楼 802", "1-3").put("weekDay", "7")));
        Timetable table = PersonalTimetable.assemble(weeks, week -> new JSONObject().put("data", weekly));
        require(table.startDate.equals("2026-09-07"), "Requested date labels outrank a stale current-week header");
        require(courseAt(table, "主楼 802").day == 7, "The same-week all marker can retain Sunday");
    }

    private static void staleHeaderUsesIndependentlyAnchoredDate() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1, 2));
        Timetable table = PersonalTimetable.assemble(weeks, requested -> {
            if (requested == 2) {
                return week(2, "2026-09-14", "2026-09-17", lesson("main", "大学物理", "主楼 812", "2"));
            }
            JSONObject response = week(18, "2026-09-07", "2026-09-10",
                    lesson("prior", "实验课", "主楼 811", "1-2"));
            response.getJSONArray("data").getJSONObject(0).put("week", "当前教学周");
            return response;
        });
        require(table.startDate.equals("2026-09-07") && courseAt(table, "主楼 811").weeks.equals(Arrays.asList(1)),
                "An independently anchored week can verify earlier untagged dates");
    }

    private static void unsupportedWeekMismatchRemainsFatal() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1, 2));
        expectParseFailure(PersonalTimetable.Stage.WEEK_MISMATCH, 1,
                () -> PersonalTimetable.assembleResult(weeks, requested -> week(2, "2026-09-14", "2026-09-17",
                        lesson("other", "大学物理", "主楼 821", "1-2"))));
        Set<Integer> firstOnly = new LinkedHashSet<>(Arrays.asList(1));
        expectParseFailure(PersonalTimetable.Stage.WEEK_MISMATCH, 1,
                () -> PersonalTimetable.assembleResult(firstOnly, requested -> week(3, "2026-09-07", "2026-09-10",
                        lesson("unverified", "大学物理", "主楼 822", "1-3"))));
    }

    private static void absentHeadersRetainOrdinaryNumberedWeekDates() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1, 2));
        Timetable table = PersonalTimetable.assemble(weeks, requested -> {
            String monday = requested == 1 ? "2026-09-07" : "2026-09-14";
            String thursday = requested == 1 ? "2026-09-10" : "2026-09-17";
            JSONObject response = week(requested, monday, thursday,
                    lesson("main", "高等数学", "主楼 827", "1-2"));
            JSONObject page = response.getJSONArray("data").getJSONObject(0);
            if (requested == 1) {
                page.remove("week");
            } else {
                page.put("week", "--");
            }
            return response;
        });
        require(table.startDate.equals("2026-09-07")
                && courseAt(table, "主楼 827").weeks.equals(Arrays.asList(1, 2)),
                "Numbered requests with missing headers and untagged dates remain compatible");
    }

    private static void exactHeaderDoesNotRelabelForeignCalendar() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1, 2));
        expectParseFailure(PersonalTimetable.Stage.WEEK_MISMATCH, 2, () -> PersonalTimetable.assembleResult(weeks, requested -> {
            JSONObject response = week(requested, "2026-09-07", "2026-09-10",
                    lesson("main", "大学物理", "主楼 828", "1-2"));
            if (requested == 2) {
                response.getJSONArray("data").getJSONObject(0).put("date", new JSONArray()
                        .put(new JSONObject().put("zc", 1).put("xqid", 1).put("mxrq", "2026-09-07"))
                        .put(new JSONObject().put("zc", "all").put("xqid", 5).put("mxrq", "2026-09-10"))
                        .put(new JSONObject().put("xqid", 1).put("mxrq", "2026-09-07")));
            }
            return response;
        }));
    }

    private static void verifiedCourseDatesDoNotRelabelUndatedRows() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1, 2));
        PersonalTimetable.Result result = PersonalTimetable.assembleResult(weeks, requested -> {
            if (requested == 1) {
                return week(1, "2026-09-07", "2026-09-10", lesson("main", "大学物理", "主楼 831", "1"));
            }
            return week(1, "2026-09-07", "2026-09-10",
                    lesson("verified", "实验课", "主楼 832", "1-2").put("mxrq", "2026-09-16"),
                    lesson("ambiguous", "信号与系统", "主楼 833", "1-2"));
        });
        require(result.skippedRows == 1 && result.table.courses.size() == 2,
                "Without matching page dates, quarantine undated courses on the ambiguous page");
        require(courseAt(result.table, "主楼 832").weeks.equals(Arrays.asList(2)),
                "An independently verified individual course retains its exact week");
    }

    private static void staleHeaderDoesNotAdmitAnotherTerm() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1, 2));
        expectParseFailure(PersonalTimetable.Stage.TERM_CHANGED, 2, () -> PersonalTimetable.assembleResult(weeks, requested -> {
            JSONObject response = week(1, "2026-09-07", "2026-09-10",
                    lesson("main", "大学物理", "主楼 841", "1-2"));
            if (requested == 2) {
                JSONObject page = response.getJSONArray("data").getJSONObject(0).put("term", "2025-2026-1");
                page.put("date", new JSONArray().put(new JSONObject().put("zc", 2).put("xqid", 1)
                        .put("mxrq", "2026-09-14")));
            }
            return response;
        }));
    }

    private static void officialItemListPreservesCourses() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1));
        JSONObject response = week(1, "2026-09-07", "2026-09-10",
                lesson("main", "电路原理", "主楼 851", "1"));
        JSONObject page = response.getJSONArray("data").getJSONObject(0);
        page.put("item", page.remove("courses"));
        Timetable table = PersonalTimetable.assemble(weeks, requested -> response);
        Course course = courseAt(table, "主楼 851");
        require(course.day == 1 && course.weeks.equals(Arrays.asList(1)),
                "Course list from the official student page is accepted");
        page.put("item", "PRIVATE_VALUE");
        expectParseFailure(PersonalTimetable.Stage.COURSE_LIST, 1,
                () -> PersonalTimetable.assembleResult(weeks, requested -> response));
    }

    private static void officialGroupedItemsUseSundayFirst() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1));
        JSONObject monday = lesson("mon", "电路原理", "主楼 852", "1");
        JSONObject sunday = lesson("sun", "数字电路", "主楼 853", "1");
        monday.remove("weekDay");
        sunday.remove("weekDay");
        JSONArray grouped = new JSONArray().put(new JSONArray().put(sunday)).put(new JSONArray().put(monday));
        for (int i = 2; i < 7; i++) grouped.put(new JSONArray());
        JSONObject response = week(1, "2026-09-07", "2026-09-10");
        JSONObject page = response.getJSONArray("data").getJSONObject(0);
        page.remove("courses");
        page.put("item", grouped);
        Timetable table = PersonalTimetable.assemble(weeks, requested -> response);
        require(courseAt(table, "主楼 852").day == 1 && courseAt(table, "主楼 853").day == 7,
                "Student item groups stay Sunday through Saturday when calendar starts on Monday");
    }

    private static void officialOverlapSlotsKeepEveryCourse() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1));
        JSONObject sunday = lesson("sun", "数字电路", "主楼 854", "1").put("classTime", "70102");
        JSONObject monday = lesson("mon", "物理实验", "主楼 855", "1").put("classTime", "10102");
        JSONObject overlap = lesson("overlap", "电路实验", "主楼 856", "1").put("classTime", "10203")
                .put("startTime", "08:50").put("endTIme", "10:45");
        sunday.remove("weekDay");
        monday.remove("weekDay");
        overlap.remove("weekDay");

        JSONArray sundaySlots = new JSONArray().put(new JSONArray().put(sunday));
        JSONArray mondaySlots = new JSONArray().put(new JSONArray())
                .put(new JSONArray().put(monday).put(JSONObject.NULL).put(overlap)).put(JSONObject.NULL);
        JSONArray grouped = new JSONArray().put(sundaySlots).put(mondaySlots).put(JSONObject.NULL);
        for (int i = 3; i < 7; i++) grouped.put(new JSONArray());
        JSONObject response = week(1, "2026-09-07", "2026-09-10");
        JSONObject page = response.getJSONArray("data").getJSONObject(0);
        page.remove("courses");
        page.put("item", grouped);

        PersonalTimetable.Result parsed = PersonalTimetable.assembleResult(weeks, requested -> response);
        Timetable table = parsed.requireComplete();
        Course first = courseAt(table, "主楼 855");
        Course second = courseAt(table, "主楼 856");
        require(table.courses.size() == 3 && first.day == 1 && second.day == 1
                && courseAt(table, "主楼 854").day == 7, "Keep all overlapping courses on the correct weekday");
        require(first.endSection >= second.startSection && table.section(second.startSection).start.equals("08:50")
                && table.section(second.endSection).end.equals("10:45"), "Preserve actual overlap and clock bounds");

        JSONObject unrelated = lesson("bad", "数据不符合约定", "主楼 857", "1");
        mondaySlots.put(new JSONArray().put(new JSONArray().put(unrelated)));
        PersonalTimetable.Result malformed = PersonalTimetable.assembleResult(weeks, requested -> response);
        require(malformed.table.courses.size() == 3 && malformed.skippedRows == 1,
                "Unexpected deeper arrays are reported as malformed instead of being recursively imported");
    }

    private static void failuresDoNotReturnAPartialSchedule() throws Exception {
        Set<Integer> weeks = new LinkedHashSet<>(Arrays.asList(1, 2));
        expectFailure(CampusClient.Failure.class, () -> PersonalTimetable.assemble(weeks, week -> {
            if (week == 2) throw new CampusClient.Failure("会话失效", true, false);
            return week(1, "2026-09-07", "2026-09-10", lesson("net", "计算机网络", "主楼 101", "1-2"));
        }));
        expectParseFailure(PersonalTimetable.Stage.DATE_CONFLICT, 2, () -> PersonalTimetable.assemble(weeks, week -> week(week,
                week == 1 ? "2026-09-07" : "2026-09-21", week == 1 ? "2026-09-10" : "2026-09-24",
                lesson("net", "计算机网络", "主楼 101", "1-2"))));
        expectParseFailure(PersonalTimetable.Stage.COURSE_LIST, 1, () -> PersonalTimetable.assemble(weeks, week -> new JSONObject()
                .put("data", new JSONArray().put(new JSONObject().put("week", week)))));
        expectParseFailure(PersonalTimetable.Stage.NO_COURSES, 0, () -> PersonalTimetable.assemble(weeks, week -> new JSONObject()
                .put("data", new JSONArray())));
        expectParseFailure(PersonalTimetable.Stage.WEEK_PAYLOAD, 2, () -> PersonalTimetable.assembleResult(weeks, week -> {
            if (week == 2) return new JSONObject().put("data", "PRIVATE_VALUE");
            return week(1, "2026-09-07", "2026-09-10", lesson("net", "计算机网络", "主楼 101", "1-2"));
        }));
        Set<Integer> firstWeek = new LinkedHashSet<>(Arrays.asList(1));
        expectParseFailure(PersonalTimetable.Stage.COURSE_WEEK, 1,
                () -> PersonalTimetable.assembleResult(firstWeek, week -> week(1, "2026-09-07", "2026-09-10",
                        lesson("maths", "高数", "主楼 102", "无法确定"))));
        expectParseFailure(PersonalTimetable.Stage.DATE_CONFLICT, 1,
                () -> PersonalTimetable.assembleResult(firstWeek, week -> week(1, "2026-09-07", "2026-09-10",
                        lesson("maths", "高数", "主楼 102", "1").put("mxrq", "2026-09-21"))));
    }

    private static JSONObject week(int week, String monday, String thursday, JSONObject... lessons) throws JSONException {
        JSONArray dates = new JSONArray().put(new JSONObject().put("xqid", "01").put("mxrq", monday))
                .put(new JSONObject().put("xqid", 5).put("mxrq", thursday));
        return new JSONObject().put("data", new JSONArray().put(new JSONObject().put("week", week)
                .put("term", "2026-2027-1").put("studentName", "测试学生").put("date", dates)
                .put("courses", new JSONArray(Arrays.asList(lessons)))));
    }

    private static JSONObject lesson(String id, String title, String room, String weeks) throws JSONException {
        JSONObject lesson = new JSONObject().put("jx0404id", id).put("courseName", title).put("location", room)
                .put("teacherName", "任课教师").put("classWeek", weeks);
        if (id.equals("odd")) {
            return lesson.put("weekDay", 5).put("startTime", "8:50").put("endTIme", "09:35");
        }
        return lesson.put("weekDay", 1).put("startTime", "08:00").put("endTIme", "09:35");
    }

    private static Course courseAt(Timetable table, String room) {
        for (Course course : table.courses) {
            if (room.equals(course.room)) return course;
        }
        throw new AssertionError("Expected fixture classroom " + room);
    }

    private static void expectFailure(Class<? extends Exception> expected, Test test) throws Exception {
        try {
            test.run();
        } catch (Exception error) {
            if (expected.isInstance(error)) return;
            throw error;
        }
        throw new AssertionError("Invalid semester was accepted");
    }

    private static void expectParseFailure(PersonalTimetable.Stage stage, int week, Test test) throws Exception {
        try {
            test.run();
        } catch (PersonalTimetable.ParseFailure error) {
            require(error.stage == stage && error.week == week, "Unexpected diagnostic stage " + error.stage);
            require(!error.getMessage().contains("PRIVATE_VALUE"), "Sanitize parser errors");
            return;
        }
        throw new AssertionError("Expected parser stage " + stage);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private interface Test { void run() throws Exception; }
}
