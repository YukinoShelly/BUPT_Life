package com.mokui.buplife.homework;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDateTime;
import java.util.List;

public final class CourseDataCheck {
    public static void main(String[] args) {
        catalog();
        history();
        attachments();
        submissionEligibility();
        System.out.println("Passed course catalog, assignment history, attachment URLs, and submission eligibility");
    }

    private static void catalog() {
        List<CourseData.Course> list = CourseData.courses(new JSONArray("["
                + "{\"id\":\"9823456789123456789\",\"siteName\":\"算法\",\"teachers\":[{\"name\":\"张老师\"},\"李老师\",\"李老师\"]},"
                + "{\"siteId\":\"B\",\"courseName\":\"通信\",\"teacherName\":\"王老师\"},null,{}]"));
        check(list.size() == 2, "non-course records filtered");
        check("9823456789123456789".equals(list.get(0).id), "course id preserved");
        check("张老师、李老师".equals(list.get(0).teachers), "deduplicated teachers");
        check("王老师".equals(list.get(1).teachers), "teacher alias");
        check(CourseData.titleKey(" ＡＢＣ　算法 ").equals(CourseData.titleKey("abc算法")), "course name match normalization");
    }

    private static void history() {
        List<CourseData.Work> works = CourseData.works(new JSONArray("["
                + "{\"id\":\"A\",\"assignmentTitle\":\"已提交\",\"assignmentStatus\":0,"
                + "\"assignmentEndTime\":\"2026-12-05T16:00:00Z\",\"submitTime\":\"2026-12-05T14:00:00Z\"},"
                + "{\"assignmentId\":\"B\",\"title\":\"未提交\",\"studentAssignmentStatus\":\"99\","
                + "\"submitTime\":\"2026-12-05T14:00:00Z\"},"
                + "{\"id\":\"C\",\"title\":\"状态未知\",\"submitTime\":\"2026-12-05T14:00:00Z\"}]"));
        check(works.get(0).status == CourseData.SUBMITTED, "explicit status zero");
        check("2026-12-06 00:00".equals(works.get(0).due), "deadline in Beijing time");
        check("2026-12-05 22:00".equals(works.get(0).submittedAt), "submission time in Beijing time");
        check(works.get(1).status == CourseData.NOT_SUBMITTED && works.get(1).submittedAt.isEmpty(),
                "placeholder timestamp does not override pending status");
        check(works.get(2).status == CourseData.UNKNOWN, "missing status never implies submission");
    }

    private static void attachments() {
        List<CourseData.Resource> list = CourseData.attachments(new JSONObject("{\"assignmentResource\":["
                + "{\"resourceId\":\"A\",\"resourceName\":\"题目.pdf\"},{\"resourceId\":\"B\"},"
                + "{\"resourceId\":\"A\",\"resourceName\":\"重复\"},{\"resourceName\":\"无访问编号\"}]}"));
        check(list.size() == 2 && "题目.pdf".equals(list.get(0).name) && "附件 2".equals(list.get(1).name),
                "normalized accessible attachment list");
        check(CourseData.schoolAttachmentUri("https://ucloud.bupt.edu.cn:443/path?key=demo") != null,
                "official HTTPS preview accepted");
        for (String url : new String[]{"http://ucloud.bupt.edu.cn/", "https://ucloud.bupt.edu.cn.bad.example/",
                "https://ucloud.bupt.edu.cn@bad.example/", "https://ucloud.bupt.edu.cn:9443/", "file:///file"}) {
            check(CourseData.schoolAttachmentUri(url) == null, "rejected untrusted link " + url);
        }
    }

    private static void submissionEligibility() {
        LocalDateTime now = LocalDateTime.parse("2026-12-04T12:00");
        JSONObject work = new JSONObject().put("assignmentStatus", 99).put("assignmentType", 0)
                .put("assignmentBeginTime", "2026-12-04T08:00")
                .put("assignmentEndTime", "2026-12-04T18:00").put("isOvertimeCommit", 1);
        check(CourseData.canSubmit(work, now), "open individual assignment");
        check(!CourseData.canSubmit(work, now.minusDays(1)), "not yet open");
        check(!CourseData.canSubmit(work, now.plusDays(1)), "deadline enforced");
        check(CourseData.canSubmit(work.put("isOvertimeCommit", 0), now.plusDays(1)), "explicit late submission");
        check(!CourseData.canSubmit(work.put("teamId", "group"), now), "group assignment excluded");
        check(!CourseData.canSubmit(work.put("teamId", 0).put("assignmentStatus", 0), now), "already submitted blocked");
        check(!CourseData.canSubmit(work.put("assignmentStatus", JSONObject.NULL), now), "unknown status blocked");
    }

    private static void check(boolean ok, String caseName) {
        if (!ok) {
            throw new AssertionError(caseName);
        }
    }
}
