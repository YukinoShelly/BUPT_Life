package com.mokui.buplife.campus;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

public final class CampusCheck {
    public static void main(String[] args) throws Exception {
        auth();
        exams();
        classrooms();
        grades();
        weeks();
        timetableModes();
    }

    private static void auth() throws Exception {
        require(CampusClient.encodePassword("FakePassword2026!").equals(
                "ZkI5NVRPQm52cTYreHdiR3Q3b2hPUitXcXo5RXNnV0lnT083bWFTMmx0ST0="), "upstream password format");
        require(CampusClient.encodePassword("Slash/Quote\"🙂\n").equals(
                "OUdhSUMzL1RLak1KYUNYaUxqclk0eE4rd2YrMzhvMERMTzRuaWxLNld6bz0="), "special-character encoding");
        require(CampusClient.checked(200, "{\"code\":\"1\",\"data\":[]}", false).has("data"), "successful envelope");
        try {
            CampusClient.checked(500, "{\"code\":401}", false);
            throw new AssertionError("Expected business authorization failure");
        } catch (CampusClient.Failure expected) {
            require(expected.needsLogin, "business 401 requires login");
        }
        try {
            CampusClient.checked(200, "{\"code\":0,\"message\":\"登录状态已过期，请重新登录\"}", false);
            throw new AssertionError("Expected expired school session");
        } catch (CampusClient.Failure expected) {
            require(expected.needsLogin, "explicit session expiration requires login even over HTTP 200");
        }
        try {
            CampusClient.checked(200, "{\"code\":0,\"msg\":\"请输入验证码\",\"data\":{\"captchaData\":\"fake-challenge\",\"captchaImage\":\"aW1hZ2U=\"}}", true);
            throw new AssertionError("Expected manual captcha");
        } catch (CampusClient.Failure expected) {
            require(expected.captcha && expected.captchaData.equals("fake-challenge")
                    && expected.captchaImage.equals("aW1hZ2U="), "manual captcha required");
        }
        try {
            CampusClient.checked(503, "busy", false);
            throw new AssertionError("Expected service failure");
        } catch (CampusClient.Failure expected) {
            require(!expected.needsLogin && !expected.captcha, "temporary errors retain session");
        }
        try {
            CampusClient.checked(200, "{\"code\":0,\"msg\":\"课表暂未发布\"}", false);
            throw new AssertionError("Expected school query failure");
        } catch (CampusClient.Failure expected) {
            require(!expected.needsLogin, "non-authentication query failure retains session");
        }
        System.out.println("移动教务账号自查通过 · 编码、验证码、失效和临时故障");
    }

    private static void exams() throws JSONException {
        JSONObject calculus = new JSONObject().put("KCMC", "高数").put("kch", "M101")
                .put("kssj", "2026-12-18 8:30–10:30").put("ksdd", "教一 203").put("zwh", 12);
        JSONObject unknown = new JSONObject().put("courseName", "物理").put("examId", "9007199254740999");
        List<CampusExam> parsed = CampusData.exams(data(new JSONArray().put(unknown).put(calculus)));
        require(parsed.size() == 2 && parsed.get(0).title.equals("高数"), "dated exams sorted first");
        CampusExam first = parsed.get(0);
        require(first.date.equals(LocalDate.of(2026, 12, 18)) && first.start.equals(LocalTime.of(8, 30)), "exam date/time");
        require(first.end.equals(LocalTime.of(10, 30)) && first.location.equals("教一 203") && first.seat.equals("12"), "exam metadata");
        calculus.put("kssj", "2026-12-21 9:00–10:30").put("ksdd", "教二 203");
        require(first.key.equals(CampusData.exams(data(new JSONArray().put(calculus))).get(0).key), "reschedule preserves identity");
        List<CampusExam> reload = CampusData.exams(data(CampusData.examCache(parsed)));
        require(reload.get(0).start.equals(first.start) && reload.get(1).key.equals(unknown.optString("examId")), "cache roundtrip");
        require(CampusData.exams(data(new JSONArray())).isEmpty(), "authoritative empty list");
        try {
            CampusData.exams(data(new JSONObject().put("unexpected", "row")));
            throw new AssertionError("Malformed payload must not erase cached exams");
        } catch (JSONException expected) {
            require(true, "invalid shape rejected");
        }
        System.out.println("考试安排自查通过 · 字段、未定时间、变更、缓存回读、空表和异常响应");
    }

    private static void classrooms() throws JSONException {
        JSONArray rows = new JSONArray()
                .put(new JSONObject().put("NODENAME", "1–2 节").put("NODETIME", "08:00-09:35")
                        .put("CLASSROOMS", "楼A-201, 未来学习大楼-202-203，楼A-203 ,楼A-201"))
                .put(new JSONObject().put("nodeName", "3–4 节").put("nodeTime", "09:50-11:25")
                        .put("classrooms", new JSONArray(Arrays.asList("楼A-203", "楼B-201"))))
                .put(new JSONObject().put("NODENAME", "5–6 节").put("NODETIME", "14:00-15:35")
                        .put("CLASSROOMS", JSONObject.NULL));
        List<CampusData.Slot> slots = CampusData.slots(data(rows));
        require(slots.get(0).rooms.size() == 3 && slots.get(0).rooms.contains("未来学习大楼-202-203"), "room list parsing");
        require(slots.get(2).rooms.isEmpty(), "empty slot");
        List<CampusData.Slot> candidates = CampusData.overlapping(slots, LocalTime.of(9, 20), LocalTime.of(10, 0));
        require(candidates.size() == 2 && CampusData.sharedRooms(candidates).equals(Arrays.asList("楼A-203")), "slot intersection");
        require(CampusData.overlapping(slots, LocalTime.of(9, 35), LocalTime.of(9, 50)).isEmpty(), "slot boundary");
        System.out.println("空教室自查通过 · 教室名、去重、跨节次交集和课间边界");
    }

    private static void grades() throws JSONException {
        JSONObject summary = new JSONObject().put("semester", "2026-2027-1").put("termGPA", 3.53)
                .put("records", new JSONArray().put(new JSONObject().put("kcmc", "计算机网络")
                        .put("cj", "良好").put("xf", 3).put("jd", 3.5)));
        CampusData.Grades report = CampusData.grades(data(summary));
        require(report.term.equals("2026-2027-1") && report.gpa.equals("3.53"), "official aggregate");
        require(report.courses.size() == 1 && report.courses.get(0).grade.equals("良好"), "text grade preserved");
        require(CampusData.grades(data(new JSONArray())).courses.isEmpty(), "empty term");
        require(CampusData.terms(data(new JSONObject().put("xn", "2026-2027").put("xq", 1)), "2025-2026-2")
                .equals(Arrays.asList("2026-2027-1", "2025-2026-2")), "term selection");
        System.out.println("学期成绩自查通过 · 学期、原始成绩、官方绩点和空学期");
    }

    private static void weeks() throws Exception {
        Set<Integer> weeks = CampusData.weeks(data(new JSONArray().put(new JSONObject().put("week", "第０１教学周"))
                .put(new JSONObject().put("week", "3"))
                .put(new JSONObject().put("week", "18"))));
        require(weeks.contains(1), "accept formatted teaching week labels");
        JSONObject week = new JSONObject().put("week", 3).put("semester", "2026-2027-1")
                .put("date", new JSONArray().put(new JSONObject().put("mxrq", "2026-09-23"))
                        .put(new JSONObject().put("mxrq", "2026/9/26")));
        CampusData.TermAnchor anchor = CampusData.anchor(data(new JSONArray().put(week)), weeks, 3);
        require(anchor.monday.equals(LocalDate.of(2026, 9, 7)) && anchor.weekCount == 18, "calendar calculation");
        CampusData.TermAnchor afterHoliday = CampusData.firstAvailableAnchor(weeks,
                requested -> data(requested == 3 ? new JSONArray().put(week) : new JSONArray()));
        require(afterHoliday.monday.equals(anchor.monday), "calendar calculation skips empty holiday weeks");
        try {
            CampusData.anchor(data(new JSONArray().put(week)), weeks, 18);
            throw new AssertionError("Unexpected upstream week must not change local start date");
        } catch (JSONException expected) {
            require(true, "mismatched week rejected");
        }
        System.out.println("教学周自查通过 · 周一起点、假期空周、最大周次和错误周次拒绝");
    }

    private static JSONObject data(Object body) throws JSONException {
        return new JSONObject().put("code", 1).put("data", body);
    }

    private static void timetableModes() throws Exception {
        JSONObject other = new JSONObject().put("kbjcmsid", "mode-other").put("mrms", "0");
        JSONObject preferred = new JSONObject().put("kbjcmsid", "mode-default").put("mrms", 1);
        JSONArray modes = new JSONArray().put(other).put(preferred);
        require(CampusClient.readDefaultTimetableMode(data(modes)).equals("mode-default"), "school marks the default mode");
        require(CampusClient.readDefaultTimetableMode(data(new JSONArray().put(other))).isEmpty(), "no arbitrary mode is picked");
        require(CampusClient.readDefaultTimetableMode(data(new JSONArray())).isEmpty(), "school may offer no modes");
        try {
            CampusClient.readDefaultTimetableMode(data(modes.put(new JSONObject().put("kbjcmsid", "other-default").put("mrms", "1"))));
            throw new AssertionError("Expected an ambiguous default to fail");
        } catch (CampusClient.Failure expected) {
            require(!expected.needsLogin, "ambiguous mode does not expire the login");
        }
        System.out.println("课表时间模式自查通过 · 学校默认模式、空列表和冲突");
    }

    private static void require(boolean result, String label) {
        if (!result) {
            throw new AssertionError(label);
        }
    }
}
