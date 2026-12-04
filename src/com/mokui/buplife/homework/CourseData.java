package com.mokui.buplife.homework;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.net.URISyntaxException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Field mapping shared by the catalog, course history, and assignment detail. */
final class CourseData {
    static final int SUBMITTED = 0;
    static final int NOT_SUBMITTED = 99;
    static final int UNKNOWN = -1;
    private static final ZoneId CAMPUS = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT);

    private CourseData() {
    }

    static final class Course {
        final String id;
        final String name;
        final String teachers;

        Course(String id, String name, String teachers) {
            this.id = id;
            this.name = name;
            this.teachers = teachers;
        }
    }

    static final class Work {
        final String id;
        final String title;
        final String chapter;
        final String due;
        final String submittedAt;
        final int status;

        Work(JSONObject value) {
            id = text(value, "id", "assignmentId", "activityId");
            title = text(value, "assignmentTitle", "title", "activityName");
            chapter = text(value, "chapterName");
            due = dateLabel(text(value, "assignmentEndTime", "endTime"));
            status = submissionStatus(value);
            submittedAt = status == SUBMITTED ? dateLabel(text(value, "submitTime", "commitTime")) : "";
        }

        String statusLabel() {
            if (status == SUBMITTED) {
                return "已提交";
            }
            return status == NOT_SUBMITTED ? "未提交" : "状态待确认";
        }
    }

    static final class Resource {
        final String id;
        final String name;

        Resource(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    static List<Course> courses(JSONArray records) {
        List<Course> result = new ArrayList<>();
        for (int i = 0; i < records.length(); i++) {
            JSONObject item = records.optJSONObject(i);
            String id = text(item, "id", "siteId");
            String name = text(item, "siteName", "courseName", "name");
            if (!id.isEmpty() && !name.isEmpty()) {
                result.add(new Course(id, name, teachers(item)));
            }
        }
        return result;
    }

    private static String teachers(JSONObject item) {
        JSONArray teachers = item.optJSONArray("teachers");
        Set<String> values = new LinkedHashSet<>();
        for (int i = 0; teachers != null && i < teachers.length(); i++) {
            Object teacher = teachers.opt(i);
            String name = teacher instanceof String ? ((String) teacher).trim()
                    : text(teachers.optJSONObject(i), "name", "teacherName");
            if (!name.isEmpty()) {
                values.add(name);
            }
        }
        return values.isEmpty() ? text(item, "teacherNames", "teacherName") : String.join("、", values);
    }

    static List<Work> works(JSONArray records) {
        List<Work> result = new ArrayList<>();
        for (int i = 0; i < records.length(); i++) {
            JSONObject item = records.optJSONObject(i);
            if (item != null) {
                Work work = new Work(item);
                if (!work.id.isEmpty() && !work.title.isEmpty()) {
                    result.add(work);
                }
            }
        }
        return result;
    }

    static List<Resource> attachments(JSONObject detail) {
        List<Resource> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        JSONArray records = detail.optJSONArray("assignmentResource");
        for (int i = 0; records != null && i < records.length(); i++) {
            JSONObject item = records.optJSONObject(i);
            String id = text(item, "resourceId", "id", "storageId");
            String name = text(item, "resourceName", "fileName", "name", "originalName");
            if (!id.isEmpty() && seen.add(id)) {
                result.add(new Resource(id, name.isEmpty() ? "附件 " + (i + 1) : name));
            }
        }
        return result;
    }

    static int submissionStatus(JSONObject data) {
        String status = text(data, "assignmentStatus", "studentAssignmentStatus");
        if ("0".equals(status)) {
            return SUBMITTED;
        }
        return "99".equals(status) ? NOT_SUBMITTED : UNKNOWN;
    }

    static boolean canSubmit(JSONObject detail, LocalDateTime now) {
        if (submissionStatus(detail) != NOT_SUBMITTED || !"0".equals(text(detail, "assignmentType"))
                || hasGroup(detail, "groupId") || hasGroup(detail, "teamId")) {
            return false;
        }
        String opening = text(detail, "assignmentBeginTime", "beginTime", "startTime");
        LocalDateTime start = campusDate(opening);
        if ((!opening.isEmpty() && start == null) || (start != null && now.isBefore(start))) {
            return false;
        }
        LocalDateTime end = campusDate(text(detail, "assignmentEndTime", "endTime"));
        boolean lateAllowed = "0".equals(text(detail, "isOvertimeCommit"));
        return lateAllowed || (end != null && now.isBefore(end));
    }

    private static boolean hasGroup(JSONObject data, String key) {
        String value = text(data, key);
        return !value.isEmpty() && !"0".equals(value);
    }

    static String titleKey(String name) {
        if (name == null) {
            return "";
        }
        return Normalizer.normalize(name, Normalizer.Form.NFKC).replaceAll("\\s+", "")
                .toLowerCase(Locale.ROOT);
    }

    static URI schoolAttachmentUri(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            URI uri = new URI(raw);
            String host = uri.getHost();
            if (host == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)) {
                return null;
            }
            String domain = host.toLowerCase(Locale.ROOT);
            return domain.equals("bupt.edu.cn") || domain.endsWith(".bupt.edu.cn") ? uri : null;
        } catch (URISyntaxException invalid) {
            return null;
        }
    }

    static URI originalAttachmentUri(JSONObject metadata) {
        URI download = schoolAttachmentUri(text(metadata, "downloadUrl"));
        return download != null ? download : schoolAttachmentUri(text(metadata, "url"));
    }

    private static String dateLabel(String value) {
        LocalDateTime parsed = campusDate(value);
        return parsed != null && value.length() > 10 ? parsed.format(DISPLAY) : value;
    }

    static LocalDateTime campusNow() {
        return LocalDateTime.now(CAMPUS);
    }

    private static LocalDateTime campusDate(String raw) {
        if (raw.isEmpty()) {
            return null;
        }
        try {
            if (raw.length() == 10) {
                return LocalDate.parse(raw).atStartOfDay();
            }
            String iso = raw.replace(' ', 'T').replaceFirst("([+-]\\d{2})(\\d{2})$", "$1:$2");
            try {
                return OffsetDateTime.parse(iso).atZoneSameInstant(CAMPUS).toLocalDateTime();
            } catch (DateTimeParseException noOffset) {
                return LocalDateTime.parse(iso);
            }
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }

    static String text(JSONObject object, String... fields) {
        for (String field : fields) {
            if (object != null && !object.isNull(field)) {
                String value = object.optString(field, "").trim();
                if (!value.isEmpty() && !"null".equalsIgnoreCase(value)) {
                    return value;
                }
            }
        }
        return "";
    }
}
