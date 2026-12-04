package com.mokui.buplife.campus;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class CampusData {
    private static final Pattern DATE = Pattern.compile("(20\\d{2})[-/.年](\\d{1,2})[-/.月](\\d{1,2})");
    private static final Pattern COMPACT_DATE = Pattern.compile("(?<!\\d)(20\\d{2})(\\d{2})(\\d{2})(?!\\d)");
    private static final Pattern TIME = Pattern.compile("(?<!\\d)([0-2]?\\d)[:：]([0-5]\\d)");
    private static final Pattern TERM = Pattern.compile("20\\d{2}-20\\d{2}-[1-3]");
    private static final String UNEXPECTED = "学校返回的数据格式无法识别，请稍后重试。";

    static final class Slot {
        final String name;
        final String time;
        final LocalTime start;
        final LocalTime end;
        final Set<String> rooms;

        Slot(String name, String time, Set<String> rooms) {
            this.name = name;
            this.time = time;
            List<LocalTime> times = times(time);
            this.start = firstTime(times);
            this.end = times.size() > 1 ? times.get(1) : null;
            this.rooms = rooms;
        }
    }

    static final class Grade {
        final String title;
        final String grade;
        final String credits;
        final String gpa;

        Grade(String title, String grade, String credits, String gpa) {
            this.title = title;
            this.grade = grade;
            this.credits = credits;
            this.gpa = gpa;
        }
    }

    static final class Grades {
        final List<Grade> courses;
        final String gpa;
        final String term;

        Grades(List<Grade> courses, String gpa, String term) {
            this.courses = courses;
            this.gpa = gpa;
            this.term = term;
        }
    }

    static final class TermAnchor {
        final LocalDate monday;
        final int weekCount;
        final String term;

        TermAnchor(LocalDate monday, int weekCount, String term) {
            this.monday = monday;
            this.weekCount = weekCount;
            this.term = term;
        }
    }

    private CampusData() {
    }

    static List<CampusExam> exams(JSONObject response) throws JSONException {
        JSONArray rows = rows(response, "exams", "examList", "examinationList", "arrangementList");
        Map<String, CampusExam> unique = new LinkedHashMap<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            String title = value(row, "courseName", "examName", "examTitle", "kcmc", "ksmc");
            if (title.isEmpty()) {
                throw new JSONException(UNEXPECTED);
            }
            String label = value(row, "examTime", "examinationTime", "kssj", "time", "timeRange");
            String rawDate = value(row, "examDate", "ksrq", "date", "examDay");
            String rawStart = value(row, "startTime", "examBeginTime", "examStartTime", "kssjk", "kssjks");
            String rawEnd = value(row, "endTime", "examEndTime", "jssj", "kssjjs");
            LocalDate date = firstDate(rawDate, label, rawStart);
            List<LocalTime> labelTimes = times(label);
            LocalTime start = firstTime(times(rawStart));
            LocalTime end = firstTime(times(rawEnd));
            if (start == null) {
                start = firstTime(labelTimes);
            }
            if (end == null && labelTimes.size() > 1) {
                end = labelTimes.get(1);
            }
            if (end != null && (start == null || !end.isAfter(start))) {
                end = null;
            }
            if (label.isEmpty() && date == null) {
                label = rawDate;
            }
            String location = value(row, "examPlace", "examLocation", "examRoom", "classroomName", "ksdd", "jsmc", "location");
            String seat = value(row, "seatNumber", "seatNo", "seat", "zwh", "kszwh");
            String key = value(row, "examId", "arrangementId", "examArrangeId", "ksapId", "ksapid");
            if (key.isEmpty()) {
                key = title + "\n" + value(row, "semester", "term", "xnxq") + "\n"
                        + value(row, "courseCode", "kch") + "\n"
                        + value(row, "examType", "kslx") + "\n"
                        + value(row, "examAttempt", "attempt", "teachingClassId", "jx0404id");
                if (unique.containsKey(key)) {
                    key += "\n" + (date == null ? label : date.toString()) + "\n" + (start == null ? "" : start);
                }
            }
            CampusExam exam = new CampusExam(key, title, date, start, end, location, seat, label);
            unique.put(key, exam);
        }
        List<CampusExam> result = new ArrayList<>(unique.values());
        result.sort(Comparator.comparing((CampusExam exam) -> exam.date, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(exam -> exam.start, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(exam -> exam.title));
        return result;
    }

    static JSONArray examCache(List<CampusExam> exams) throws JSONException {
        JSONArray records = new JSONArray();
        for (CampusExam exam : exams) {
            records.put(new JSONObject().put("examId", exam.key).put("courseName", exam.title)
                    .put("examDate", exam.date == null ? "" : exam.date.toString())
                    .put("startTime", exam.start == null ? "" : exam.start.toString())
                    .put("endTime", exam.end == null ? "" : exam.end.toString())
                    .put("examTime", exam.timeLabel).put("examPlace", exam.location).put("seatNo", exam.seat));
        }
        return records;
    }

    static List<Slot> slots(JSONObject response) throws JSONException {
        JSONArray rows = rows(response, "slots", "classroomList");
        List<Slot> result = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            String title = value(row, "NODENAME", "nodeName");
            String time = value(row, "NODETIME", "nodeTime");
            Object raw = find(row, "CLASSROOMS", "classrooms");
            if ((title.isEmpty() && time.isEmpty())
                    || (raw != null && !(raw instanceof JSONArray || raw instanceof String))) {
                throw new JSONException(UNEXPECTED);
            }
            Set<String> rooms = new LinkedHashSet<>();
            if (raw instanceof JSONArray) {
                JSONArray items = (JSONArray) raw;
                for (int j = 0; j < items.length(); j++) {
                    addRoom(rooms, scalar(items.opt(j)));
                }
            } else if (raw instanceof String) {
                for (String room : ((String) raw).split("[,，]")) {
                    addRoom(rooms, room);
                }
            }
            result.add(new Slot(title, time, rooms));
        }
        return result;
    }

    static List<Slot> overlapping(List<Slot> slots, LocalTime from, LocalTime to) {
        List<Slot> result = new ArrayList<>();
        if (from == null || to == null || !to.isAfter(from)) {
            return result;
        }
        for (Slot slot : slots) {
            if (slot.start != null && slot.end != null && slot.start.isBefore(to) && slot.end.isAfter(from)) {
                result.add(slot);
            }
        }
        return result;
    }

    static List<String> sharedRooms(List<Slot> slots) {
        if (slots.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> result = new LinkedHashSet<>(slots.get(0).rooms);
        for (int i = 1; i < slots.size(); i++) {
            result.retainAll(slots.get(i).rooms);
        }
        return new ArrayList<>(result);
    }

    static Grades grades(JSONObject response) throws JSONException {
        Object data = response.opt("data");
        JSONObject summary = data instanceof JSONObject ? (JSONObject) data : response;
        String gpa = value(summary, "termGPA", "semesterGPA", "averageGPA", "GPA", "jd");
        if (gpa.isEmpty() && (data instanceof Number || data instanceof String)) {
            String scalar = scalar(data);
            if (scalar.matches("\\d+(\\.\\d+)?")) {
                gpa = scalar;
            }
        }
        String term = value(summary, "term", "semester", "xnxq", "xnxq01id");
        List<Grade> grades = new ArrayList<>();
        if (data instanceof JSONArray || find(summary, "records", "list", "rows", "grades", "scoreList", "courseList", "courses") != null) {
            JSONArray rows = rows(response, "grades", "scoreList", "courseList", "courses");
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                String title = value(row, "courseName", "kcmc", "name");
                if (title.isEmpty() && rows.length() == 1) {
                    gpa = value(row, "termGPA", "semesterGPA", "averageGPA", "GPA", "jd");
                    term = value(row, "term", "semester", "xnxq", "xnxq01id");
                    if (!gpa.isEmpty()) {
                        break;
                    }
                }
                if (title.isEmpty()) {
                    throw new JSONException(UNEXPECTED);
                }
                grades.add(new Grade(title, value(row, "score", "grade", "finalScore", "cj", "zcj"),
                        value(row, "credit", "credits", "xf"), value(row, "GPA", "gradePoint", "jd")));
            }
        } else if (gpa.isEmpty()) {
            throw new JSONException(UNEXPECTED);
        }
        return new Grades(grades, gpa, term);
    }

    static List<String> terms(JSONObject response, String localTerm) {
        Set<String> result = new LinkedHashSet<>();
        addTerms(result, scalar(response.opt("data")));
        Object raw = response.opt("data");
        if (raw instanceof JSONObject) {
            JSONObject row = (JSONObject) raw;
            addTermRow(result, row);
            addTermsFromArray(result, find(row, "terms", "semesters", "list", "records"));
        } else {
            addTermsFromArray(result, raw);
        }
        addTerms(result, localTerm);
        return new ArrayList<>(result);
    }

    static Set<Integer> weeks(JSONObject response) throws JSONException {
        JSONArray rows = rows(response, "weeks", "teachingWeeks", "teachingWeek");
        Set<Integer> weeks = new TreeSet<>();
        for (int i = 0; i < rows.length(); i++) {
            Object item = rows.opt(i);
            String week = item instanceof JSONObject ? value((JSONObject) item, "week", "weekNumber", "zc") : scalar(item);
            int number = PersonalTimetable.weekNumber(week);
            if (number > 0 && number <= 60) {
                weeks.add(number);
            }
        }
        if (weeks.isEmpty()) {
            throw new JSONException(UNEXPECTED);
        }
        return weeks;
    }

    static TermAnchor firstAvailableAnchor(Set<Integer> weeks, PersonalTimetable.WeekReader reader) throws Exception {
        for (int week : new java.util.TreeSet<>(weeks)) {
            JSONObject response = reader.read(week);
            Object raw = response.opt("data");
            JSONObject row = raw instanceof JSONArray ? ((JSONArray) raw).optJSONObject(0)
                    : raw instanceof JSONObject ? (JSONObject) raw : null;
            Object dates = find(row, "date", "dates", "days");
            if (dates instanceof JSONArray && ((JSONArray) dates).length() > 0) {
                return anchor(response, weeks, week);
            }
        }
        throw new JSONException("教务未返回可用于校准的日期。");
    }

    static TermAnchor anchor(JSONObject response, Set<Integer> weeks, int requested) throws JSONException {
        Object raw = response.opt("data");
        JSONObject week = raw instanceof JSONArray ? ((JSONArray) raw).optJSONObject(0)
                : raw instanceof JSONObject ? (JSONObject) raw : null;
        Object dates = find(week, "date", "dates", "days");
        if (!(dates instanceof JSONArray)) {
            throw new JSONException("教务未返回教学周的具体日期。");
        }
        String reported = value(week, "week", "weekNumber", "zc");
        if (reported.matches("\\d+") && !Integer.toString(requested).equals(reported.replaceFirst("^0+", ""))) {
            throw new JSONException("教务返回的课表周次和查询周次不一致。");
        }
        LocalDate monday = null;
        JSONArray items = (JSONArray) dates;
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            LocalDate day = firstDate(value(item, "mxrq", "date", "calendarDate"));
            if (day == null) {
                continue;
            }
            LocalDate candidate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            if (monday != null && !monday.equals(candidate)) {
                throw new JSONException("同一教学周返回了跨周日期，请在课表设置中核对。");
            }
            monday = candidate;
        }
        if (monday == null || !weeks.contains(requested)) {
            throw new JSONException("教务未返回可用于校准的日期。");
        }
        return new TermAnchor(monday.minusWeeks(requested - 1L), Collections.max(weeks),
                value(week, "term", "semester", "xnxq", "xnxq01id"));
    }

    private static void addRoom(Set<String> result, String room) {
        String trimmed = room.trim();
        if (!trimmed.isEmpty()) {
            result.add(trimmed);
        }
    }

    private static void addTermsFromArray(Set<String> result, Object value) {
        if (value instanceof JSONArray) {
            JSONArray rows = (JSONArray) value;
            for (int i = 0; i < rows.length(); i++) {
                Object row = rows.opt(i);
                if (row instanceof JSONObject) {
                    addTermRow(result, (JSONObject) row);
                } else {
                    addTerms(result, scalar(row));
                }
            }
        }
    }

    private static void addTermRow(Set<String> result, JSONObject row) {
        addTerms(result, value(row, "currentTerm", "semester", "term", "xnxq", "xnxq01id", "value"));
        addTerms(result, value(row, "schoolYear", "academicYear", "xn") + "-"
                + value(row, "semesterNumber", "semester", "xq"));
    }

    static void addTerms(Set<String> terms, String label) {
        if (label == null) {
            return;
        }
        Matcher matcher = TERM.matcher(label);
        while (matcher.find()) {
            terms.add(matcher.group());
        }
    }

    private static JSONArray rows(JSONObject response, String... keys) throws JSONException {
        Object data = response.opt("data");
        if (data instanceof JSONArray) {
            return (JSONArray) data;
        }
        if (data instanceof JSONObject) {
            JSONObject container = (JSONObject) data;
            Object generic = find(container, "records", "list", "rows", "items", "data");
            Object feature = generic instanceof JSONArray ? generic : find(container, keys);
            if (feature instanceof JSONArray) {
                return (JSONArray) feature;
            }
            if (container.optInt("total", -1) == 0) {
                return new JSONArray();
            }
        }
        throw new JSONException(UNEXPECTED);
    }

    private static LocalDate firstDate(String... labels) {
        for (String label : labels) {
            Matcher match = DATE.matcher(label);
            if (!match.find()) {
                match = COMPACT_DATE.matcher(label);
                if (!match.find()) {
                    continue;
                }
            }
            try {
                return LocalDate.of(Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)),
                        Integer.parseInt(match.group(3)));
            } catch (java.time.DateTimeException ignored) {
                // Try the next documented field.
            }
        }
        return null;
    }

    private static List<LocalTime> times(String label) {
        List<LocalTime> result = new ArrayList<>();
        Matcher matcher = TIME.matcher(label);
        while (matcher.find() && result.size() < 2) {
            try {
                result.add(LocalTime.of(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2))));
            } catch (java.time.DateTimeException ignored) {
                // Keep the raw label available to the caller.
            }
        }
        return result;
    }

    private static LocalTime firstTime(List<LocalTime> times) {
        return times.isEmpty() ? null : times.get(0);
    }

    static String value(JSONObject row, String... labels) {
        if (row == null) {
            return "";
        }
        for (String label : labels) {
            String content = scalar(find(row, label));
            if (!content.isEmpty()) {
                return content;
            }
        }
        return "";
    }

    private static Object find(JSONObject row, String... fields) {
        if (row == null) {
            return null;
        }
        for (String field : fields) {
            if (row.has(field)) {
                Object found = row.opt(field);
                if (found != null && found != JSONObject.NULL) {
                    return found;
                }
            }
            for (Iterator<String> keys = row.keys(); keys.hasNext();) {
                String name = keys.next();
                if (field.equalsIgnoreCase(name)) {
                    Object found = row.opt(name);
                    if (found != null && found != JSONObject.NULL) {
                        return found;
                    }
                }
            }
        }
        return null;
    }

    private static String scalar(Object value) {
        return value instanceof String || value instanceof Number ? value.toString().trim() : "";
    }
}
