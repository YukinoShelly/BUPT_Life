package com.mokui.buplife.campus;

import com.mokui.buplife.timetable.model.Course;
import com.mokui.buplife.timetable.model.Section;
import com.mokui.buplife.timetable.model.Timetable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reconciles the current account's week responses into a single timetable. */
final class PersonalTimetable {
    private static final Pattern DATE = Pattern.compile("^(20\\d{2})[-/.年](\\d{1,2})[-/.月](\\d{1,2})(?!\\d)");
    private static final Pattern COMPACT_DATE = Pattern.compile("^(20\\d{2})(\\d{2})(\\d{2})(?!\\d)");
    private static final Pattern TIME = Pattern.compile("(\\d{1,2}):(\\d{2})(?::[0-5]\\d)?");
    private static final Pattern COMPACT_TIME = Pattern.compile("(\\d{2})(\\d{2})");
    private static final Pattern WEEK_NUMBER = Pattern.compile("第?0*([1-9]\\d?)(?:教学周|周)?");
    private static final Pattern WEEKS = Pattern.compile("第?(\\d{1,2})(?:周?[-–—−~至]第?(\\d{1,2}))?周?(?:\\(([单双])周?\\)|([单双])周?)?");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    private PersonalTimetable() {}

    interface WeekReader {
        JSONObject read(int week) throws Exception;
    }

    enum Stage {
        WEEK_LIST("学校未返回可识别的教学周列表"),
        WEEK_PAYLOAD("学校返回的课表结构无法识别"),
        WEEK_MISMATCH("学校返回的周次与查询周次不一致"),
        TERM_CHANGED("同步过程中学校返回了不同学期"),
        COURSE_LIST("学校未返回可识别的课程列表"),
        DATE_CONFLICT("学校返回的教学周日期互相冲突"),
        ANCHOR_MISSING("学校未返回可用于校准学期的日期"),
        NO_COURSES("学校未返回可导入的个人课程"),
        COURSE_ROW("课程记录缺少可识别的课程名称或结构"),
        COURSE_WEEK("课程记录的上课周次无法识别"),
        COURSE_TIME("课程记录缺少有效的上下课时间"),
        COURSE_DATE("课程记录缺少有效的日期或星期"),
        PARTIAL("部分课程记录无法导入");

        final String message;

        Stage(String message) {
            this.message = message;
        }
    }

    static final class ParseFailure extends JSONException {
        final Stage stage;
        final int week;

        ParseFailure(Stage stage, int week) {
            this(stage, week, stage.message);
        }

        ParseFailure(Stage stage, int week, String detail) {
            super((week > 0 ? "第 " + week + " 周 · " : "") + detail + "。");
            this.stage = stage;
            this.week = week;
        }
    }

    static final class Result {
        final Timetable table;
        final int skippedRows;
        final String detail;

        Result(Timetable table, Issues issues) {
            this.table = table;
            skippedRows = issues.count;
            detail = skippedRows == 0 ? "" : "跳过 " + skippedRows + " 条课程记录（首项："
                    + issues.firstLabel() + "）";
        }

        Timetable requireComplete() throws ParseFailure {
            if (skippedRows != 0) {
                throw new ParseFailure(Stage.PARTIAL, 0, detail);
            }
            return table;
        }
    }

    static Timetable fetch(String token) throws Exception {
        return fetchResult(token).requireComplete();
    }

    static Timetable assemble(Set<Integer> weeks, WeekReader reader) throws Exception {
        return assembleResult(weeks, reader).requireComplete();
    }

    static Result fetchResult(String token) throws Exception {
        Set<Integer> weeks;
        try {
            weeks = CampusData.weeks(CampusClient.weeks(token));
        } catch (JSONException invalid) {
            throw new ParseFailure(Stage.WEEK_LIST, 0);
        }
        String mode = timetableMode(token);
        return assembleResult(weeks, week -> CampusClient.timetable(token, week, mode));
    }

    private static String timetableMode(String token) throws CampusClient.Failure {
        try {
            return CampusClient.defaultTimetableMode(token);
        } catch (CampusClient.Failure unavailable) {
            if (unavailable.needsLogin) {
                throw unavailable;
            }
            return "";
        }
    }

    static Result assembleResult(Set<Integer> weeks, WeekReader reader) throws Exception {
        if (weeks.isEmpty() || Collections.min(weeks) < 1 || Collections.max(weeks) > 60) {
            throw new ParseFailure(Stage.WEEK_LIST, 0);
        }
        Assembly assembly = new Assembly(Collections.max(weeks));
        for (int requested : new TreeSet<>(weeks)) {
            assembly.read(reader.read(requested), requested);
        }
        return assembly.finish();
    }

    private static final class Assembly {
        final Timetable table = new Timetable();
        final Map<Meeting, TreeSet<Integer>> meetings = new LinkedHashMap<>();
        final List<PendingMeeting> pending = new ArrayList<>();
        final List<WeekPage> unverifiedWeeks = new ArrayList<>();
        final TermCalendar calendar = new TermCalendar();
        final Issues issues = new Issues();

        Assembly(int weekCount) {
            table.school = "北京邮电大学";
            table.sourceName = "移动教务";
            table.weekCount = weekCount;
        }

        void read(JSONObject response, int week) throws ParseFailure {
            JSONObject weekly = firstWeek(response, week);
            if (weekly == null) {
                return; // The service explicitly represents some holiday weeks as an empty array.
            }
            JSONArray courses = array(weekly, "courses", "courseList");
            boolean officialList = courses == null;
            if (officialList) {
                courses = array(weekly, "item");
            }
            if (courses == null) {
                throw new ParseFailure(Stage.COURSE_LIST, week);
            }
            WeekPage page = new WeekPage(weekly, courses, week, officialList);
            if (page.headerMatches()) {
                importWeek(page, true);
            } else {
                unverifiedWeeks.add(page);
            }
        }

        private void importWeek(WeekPage page, boolean inferMissingDates) throws ParseFailure {
            String term = CampusData.value(page.payload, "term", "semester", "semesterId", "xnxq", "xnxq01id");
            if (!table.term.isEmpty() && !term.isEmpty() && !table.term.equals(term)) {
                throw new ParseFailure(Stage.TERM_CHANGED, page.week);
            }
            mergeIdentity(table, page.payload, term);
            Map<String, LocalDate> dates = inferMissingDates ? calendar.readDates(page) : Collections.emptyMap();
            for (CourseRow course : page.courses) {
                collect(course, dates, page.week, inferMissingDates);
            }
        }

        private void collect(CourseRow course, Map<String, LocalDate> dates, int week, boolean inferMissingDates)
                throws ParseFailure {
            JSONObject row = course.row;
            if (row == null) {
                issues.add(Stage.COURSE_ROW, week);
                return;
            }
            String title = CampusData.value(row, "courseName", "kcmc");
            String weekday = dayKey(CampusData.value(row, "weekDay", "xqid", "weekday"));
            String dateLabel = CampusData.value(row, "mxrq", "date", "calendarDate");
            String startLabel = CampusData.value(row, "startTime", "kssj");
            String endLabel = CampusData.value(row, "endTIme", "endTime", "jssj");
            if (!title.isEmpty() && weekday.isEmpty() && placeholder(dateLabel)
                    && placeholder(startLabel) && placeholder(endLabel)) {
                return; // An undated and untimed item has no calendar slot to import.
            }
            try {
                if (!matchesWeek(row, week)) {
                    return;
                }
            } catch (ParseFailure malformedWeek) {
                issues.add(malformedWeek.stage, week);
                return;
            }
            if (title.isEmpty()) {
                issues.add(Stage.COURSE_ROW, week);
                return;
            }
            LocalTime start = clock(startLabel);
            LocalTime end = clock(endLabel);
            if (start == null || end == null || !end.isAfter(start)) {
                issues.add(Stage.COURSE_TIME, week);
                return;
            }
            LocalDate explicitDate = parseDate(dateLabel);
            if (explicitDate == null && !placeholder(dateLabel)) {
                issues.add(Stage.COURSE_DATE, week);
                return;
            }
            LocalDate date = explicitDate != null ? explicitDate : dates.get(weekday);
            if (date != null) {
                calendar.anchor(date, week);
                add(row, title, date.getDayOfWeek().getValue(), start, end, week);
            } else {
                String fallback = course.bucketDay == 0 ? weekday : "周" + course.bucketDay;
                if (inferMissingDates && !fallback.isEmpty()) {
                    pending.add(new PendingMeeting(row, title, fallback, start, end, week));
                } else {
                    issues.add(Stage.COURSE_DATE, week);
                }
            }
        }

        private void add(JSONObject row, String title, int day, LocalTime start, LocalTime end, int week) {
            Meeting meeting = new Meeting(CampusData.value(row, "jx0404id", "jx0408id"), title,
                    CampusData.value(row, "teacherName", "teacher"),
                    CampusData.value(row, "location", "classroomName", "jsmc"), day, start, end);
            meetings.computeIfAbsent(meeting, key -> new TreeSet<>()).add(week);
        }

        Result finish() throws ParseFailure {
            // Header labels may describe the current teaching week across several requests. Verify
            // those pages using request-tagged dates before considering any unlabeled dates.
            for (WeekPage page : unverifiedWeeks) {
                if (page.hasRequestedDateTag()) {
                    importWeek(page, true);
                }
            }
            for (WeekPage page : unverifiedWeeks) {
                if (!page.hasRequestedDateTag() && page.headerMissing()) {
                    importWeek(page, true);
                }
            }
            for (WeekPage page : unverifiedWeeks) {
                if (page.hasRequestedDateTag() || page.headerMissing()) {
                    continue;
                }
                LocalDate monday = calendar.mondayOf(page.week);
                if (page.hasKnownWeekDates(monday)) {
                    importWeek(page, true);
                } else if (page.hasDatedCourseIn(monday)) {
                    importWeek(page, false);
                } else {
                    throw new ParseFailure(Stage.WEEK_MISMATCH, page.week);
                }
            }
            if (calendar.firstMonday == null && !pending.isEmpty()) {
                throw new ParseFailure(Stage.ANCHOR_MISSING, pending.get(0).week);
            }
            for (PendingMeeting entry : pending) {
                int day = calendar.dayOfWeek(entry.weekday);
                if (day == 0) {
                    issues.add(Stage.COURSE_DATE, entry.week);
                } else {
                    add(entry.row, entry.title, day, entry.start, entry.end, entry.week);
                }
            }
            if (meetings.isEmpty()) {
                throw issues.first == null ? new ParseFailure(Stage.NO_COURSES, 0) : issues.first;
            }
            table.startDate = calendar.firstMonday.toString();
            populateGrid(table, meetings);
            return new Result(table, issues);
        }
    }

    private static JSONObject firstWeek(JSONObject response, int week) throws ParseFailure {
        Object data = response == null ? null : response.opt("data");
        if (data instanceof JSONObject) {
            return (JSONObject) data;
        }
        if (data instanceof JSONArray) {
            JSONArray items = (JSONArray) data;
            if (items.length() == 0) {
                return null;
            }
            JSONObject row = items.optJSONObject(0);
            if (row != null) {
                return row;
            }
        }
        throw new ParseFailure(Stage.WEEK_PAYLOAD, week);
    }

    private static JSONArray array(JSONObject object, String... keys) {
        for (String key : keys) {
            JSONArray array = object.optJSONArray(key);
            if (array != null) {
                return array;
            }
        }
        return null;
    }

    private static void mergeIdentity(Timetable target, JSONObject row, String term) {
        if (target.term.isEmpty()) target.term = term;
        if (target.student.isEmpty()) target.student = CampusData.value(row, "studentName", "xm");
        if (target.className.isEmpty()) target.className = CampusData.value(row, "className", "bjmc");
        if (target.major.isEmpty()) target.major = CampusData.value(row, "majorName", "zymc");
        if (target.college.isEmpty()) target.college = CampusData.value(row, "collegeName", "yxmc");
    }

    private static final class WeekPage {
        final JSONObject payload;
        final List<CourseRow> courses = new ArrayList<>();
        final int week;
        final String reportedWeek;
        final List<CalendarDay> dates = new ArrayList<>();
        final Set<LocalDate> foreignCalendarWeeks = new HashSet<>();

        WeekPage(JSONObject payload, JSONArray courseList, int week, boolean officialList) {
            this.payload = payload;
            this.week = week;
            reportedWeek = CampusData.value(payload, "week", "weekNumber", "zc");
            for (int i = 0; i < courseList.length(); i++) {
                JSONArray bucket = officialList ? courseList.optJSONArray(i) : null;
                if (bucket == null) {
                    if (!officialList || !courseList.isNull(i)) {
                        courses.add(new CourseRow(courseList.optJSONObject(i), 0));
                    }
                    continue;
                }
                // The student page stores Sunday at index zero, even when the display starts on Monday.
                int bucketDay = courseList.length() == 7 ? (i == 0 ? 7 : i) : 0;
                for (int j = 0; j < bucket.length(); j++) {
                    JSONArray slot = bucket.optJSONArray(j);
                    if (slot == null) {
                        if (!bucket.isNull(j)) {
                            courses.add(new CourseRow(bucket.optJSONObject(j), bucketDay));
                        }
                        continue;
                    }
                    // A period slot can contain several overlapping courses.
                    for (int k = 0; k < slot.length(); k++) {
                        if (!slot.isNull(k)) {
                            courses.add(new CourseRow(slot.optJSONObject(k), bucketDay));
                        }
                    }
                }
            }
            JSONArray rows = array(payload, "date", "dates", "days");
            if (rows != null) {
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i);
                    LocalDate date = parseDate(CampusData.value(row, "mxrq", "date", "calendarDate"));
                    if (date != null) {
                        CalendarDay day = new CalendarDay(row, date);
                        dates.add(day);
                        if (day.week > 0 && day.week != week) {
                            foreignCalendarWeeks.add(mondayOfDate(date));
                        }
                    }
                }
            }
        }

        boolean headerMatches() {
            return weekNumber(reportedWeek) == week;
        }

        boolean headerMissing() {
            return placeholder(reportedWeek);
        }

        boolean hasRequestedDateTag() {
            for (CalendarDay date : dates) {
                if (date.week == week) {
                    return true;
                }
            }
            return false;
        }

        boolean belongsToForeignCalendar(CalendarDay day) {
            return foreignCalendarWeeks.contains(mondayOfDate(day.date));
        }

        boolean hasKnownWeekDates(LocalDate monday) {
            if (monday == null) {
                return false;
            }
            boolean matches = false;
            for (CalendarDay date : dates) {
                boolean within = fallsWithinWeek(date.date, monday);
                if (date.untagged && !within) {
                    return false;
                }
                matches |= within && (date.untagged || date.allMarker);
            }
            return matches;
        }

        boolean hasDatedCourseIn(LocalDate monday) {
            if (monday == null) {
                return false;
            }
            for (CourseRow course : courses) {
                LocalDate date = parseDate(CampusData.value(course.row, "mxrq", "date", "calendarDate"));
                if (fallsWithinWeek(date, monday)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final class CourseRow {
        final JSONObject row;
        final int bucketDay;

        CourseRow(JSONObject row, int bucketDay) {
            this.row = row;
            this.bucketDay = bucketDay;
        }
    }

    private static final class CalendarDay {
        final String key;
        final LocalDate date;
        final int week;
        final boolean untagged;
        final boolean allMarker;

        CalendarDay(JSONObject row, LocalDate date) {
            this.date = date;
            key = dayKey(CampusData.value(row, "xqid", "weekDay", "weekday"));
            String label = normalized(CampusData.value(row, "zc", "week", "weekNumber"));
            week = weekNumber(label);
            untagged = placeholder(label);
            allMarker = label.equalsIgnoreCase("all");
        }
    }

    private static final class TermCalendar {
        final Map<String, Integer> observedDays = new HashMap<>();
        LocalDate firstMonday;
        boolean hasNumericWeekday;
        boolean isoWeekdayCodes = true;

        Map<String, LocalDate> readDates(WeekPage page) throws ParseFailure {
            Map<String, LocalDate> result = new HashMap<>();
            // A tagged date can distinguish the requested week from other calendar rows in the page.
            boolean hasRequestedDateTag = page.hasRequestedDateTag();
            boolean anchorFromUntagged = !hasRequestedDateTag && (page.headerMatches() || page.headerMissing());
            boolean acceptedDate = false;
            for (CalendarDay day : page.dates) {
                if (day.week == page.week || (anchorFromUntagged && day.untagged && !page.belongsToForeignCalendar(day))) {
                    anchor(day.date, page.week);
                    index(day, page.week, result);
                    acceptedDate = true;
                }
            }
            LocalDate monday = mondayOf(page.week);
            for (CalendarDay day : page.dates) {
                if ((day.allMarker || (!anchorFromUntagged && day.untagged)) && fallsWithinWeek(day.date, monday)
                        && (hasRequestedDateTag || !page.belongsToForeignCalendar(day))) {
                    index(day, page.week, result);
                    acceptedDate = true;
                }
            }
            if (!acceptedDate && !page.foreignCalendarWeeks.isEmpty()) {
                Stage failure = page.headerMissing() && monday == null ? Stage.ANCHOR_MISSING : Stage.WEEK_MISMATCH;
                throw new ParseFailure(failure, page.week);
            }
            return result;
        }

        private void index(CalendarDay day, int week, Map<String, LocalDate> result) throws ParseFailure {
            if (day.key.isEmpty()) {
                return;
            }
            LocalDate previous = result.put(day.key, day.date);
            if (previous != null && !previous.equals(day.date)) {
                throw new ParseFailure(Stage.DATE_CONFLICT, week);
            }
            int weekday = day.date.getDayOfWeek().getValue();
            observedDays.merge(day.key, weekday, (first, next) -> first.equals(next) ? first : 0);
            if (day.key.matches("\\d+")) {
                hasNumericWeekday = true;
                isoWeekdayCodes &= day.key.equals(Integer.toString(weekday));
            }
        }

        LocalDate mondayOf(int week) {
            return firstMonday == null ? null : firstMonday.plusWeeks(week - 1L);
        }

        void anchor(LocalDate day, int week) throws ParseFailure {
            LocalDate candidate = mondayOfDate(day).minusWeeks(week - 1L);
            if (firstMonday != null && !firstMonday.equals(candidate)) {
                throw new ParseFailure(Stage.DATE_CONFLICT, week);
            }
            firstMonday = candidate;
        }

        int dayOfWeek(String key) {
            Integer observed = observedDays.get(key);
            if (observed != null) {
                return observed;
            }
            if (key.matches("周[1-7]")) {
                return key.charAt(1) - '0';
            }
            return hasNumericWeekday && isoWeekdayCodes && key.matches("[1-7]") ? key.charAt(0) - '0' : 0;
        }
    }

    private static boolean fallsWithinWeek(LocalDate date, LocalDate monday) {
        return date != null && monday != null && !date.isBefore(monday) && date.isBefore(monday.plusWeeks(1));
    }

    private static LocalDate mondayOfDate(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static LocalDate parseDate(String label) {
        String value = normalized(label);
        Matcher m = DATE.matcher(value);
        if (!m.find()) {
            m = COMPACT_DATE.matcher(value);
            if (!m.find()) {
                return null;
            }
        }
        try {
            return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        } catch (DateTimeException ignored) {
            return null;
        }
    }

    private static String dayKey(String label) {
        String key = normalized(label).replaceFirst("^0+(?=\\d+$)", "");
        if (placeholder(key)) {
            return "";
        }
        if (key.matches("(?:周|星期|礼拜)[一二三四五六日天1-7]")) {
            char last = key.charAt(key.length() - 1);
            int weekday = "一二三四五六日天".indexOf(last);
            return "周" + (weekday < 0 ? last - '0' : Math.min(weekday + 1, 7));
        }
        return key;
    }

    private static boolean matchesWeek(JSONObject row, int week) throws ParseFailure {
        Set<Integer> selected = new TreeSet<>();
        JSONArray details = row.optJSONArray("classWeekDetails");
        String detailLabel = CampusData.value(row, "classWeekDetails");
        boolean hasDetails = false;
        if (details == null) {
            hasDetails = addWeeks(selected, detailLabel, false);
        } else {
            for (int i = 0; i < details.length(); i++) {
                hasDetails |= addWeeks(selected, details.optString(i, ""), false);
            }
        }
        if (hasDetails) {
            return selected.contains(week);
        }
        String summary = CampusData.value(row, "classWeek");
        if (addWeeks(selected, summary, true)) {
            return selected.contains(week);
        }
        if (!placeholder(summary) || !placeholder(detailLabel) || (details != null && details.length() > 0)) {
            throw new ParseFailure(Stage.COURSE_WEEK, week);
        }
        return true; // With no range from the school, use the requested week.
    }

    private static boolean addWeeks(Set<Integer> selected, String scheduled, boolean requireEveryRange) {
        String value = normalized(scheduled).replaceAll("\\s+", "")
                .replaceFirst("^\\[(.*)]$", "$1");
        boolean recognized = false;
        for (String range : value.split("[,，、;；]")) {
            if (range.equals("全周") || range.equals("全学期") || range.equals("单周") || range.equals("双周")) {
                int step = range.equals("单周") || range.equals("双周") ? 2 : 1;
                for (int week = range.equals("双周") ? 2 : 1; week <= 60; week += step) selected.add(week);
                recognized = true;
                continue;
            }
            Matcher item = WEEKS.matcher(range);
            if (!item.matches()) {
                if (requireEveryRange && !placeholder(range)) return false;
                continue;
            }
            int from = Integer.parseInt(item.group(1));
            int to = item.group(2) == null ? from : Integer.parseInt(item.group(2));
            if (from < 1 || from > to || to > 60) {
                if (requireEveryRange) return false;
                continue;
            }
            recognized = true;
            String parity = item.group(3) == null ? item.group(4) : item.group(3);
            for (int week = from; week <= to; week++) {
                if (parity == null || week % 2 == (parity.equals("单") ? 1 : 0)) selected.add(week);
            }
        }
        return recognized;
    }

    private static LocalTime clock(String label) {
        String value = normalized(label);
        Matcher item = TIME.matcher(value);
        if (!item.matches()) {
            item = COMPACT_TIME.matcher(value);
            if (!item.matches()) return null;
        }
        try {
            return LocalTime.of(Integer.parseInt(item.group(1)), Integer.parseInt(item.group(2)));
        } catch (DateTimeException ignored) {
            return null;
        }
    }

    private static String normalized(String label) {
        return Normalizer.normalize(label, Normalizer.Form.NFKC).trim();
    }

    private static boolean placeholder(String label) {
        return label.isEmpty() || label.equals("-") || label.equals("--") || label.equals("[]");
    }

    static int weekNumber(String label) {
        Matcher number = WEEK_NUMBER.matcher(normalized(label).replaceAll("\\s+", ""));
        return number.matches() ? Integer.parseInt(number.group(1)) : 0;
    }

    private static final class Issues {
        int count;
        ParseFailure first;

        void add(Stage stage, int week) {
            count++;
            if (first == null) {
                first = new ParseFailure(stage, week);
            }
        }

        String firstLabel() {
            return "第 " + first.week + " 周 · " + first.stage.message;
        }
    }

    private static final class PendingMeeting {
        final JSONObject row;
        final String title;
        final String weekday;
        final LocalTime start;
        final LocalTime end;
        final int week;

        PendingMeeting(JSONObject row, String title, String weekday, LocalTime start, LocalTime end, int week) {
            this.row = row;
            this.title = title;
            this.weekday = weekday;
            this.start = start;
            this.end = end;
            this.week = week;
        }
    }

    private static void populateGrid(Timetable target, Map<Meeting, TreeSet<Integer>> meetings) {
        TreeSet<LocalTime> times = new TreeSet<>();
        for (Meeting meeting : meetings.keySet()) {
            times.add(meeting.start);
            times.add(meeting.end);
        }
        List<LocalTime> boundaries = new ArrayList<>(times);
        Map<LocalTime, Integer> startRows = new HashMap<>();
        Map<LocalTime, Integer> endRows = new HashMap<>();
        // Number the occupied time bands used by the app's grid. The API supplies clock
        // times rather than individual school bell periods, so no bell schedule is assumed.
        for (int i = 0; i + 1 < boundaries.size(); i++) {
            LocalTime start = boundaries.get(i);
            LocalTime end = boundaries.get(i + 1);
            boolean occupied = false;
            for (Meeting meeting : meetings.keySet()) {
                if (!start.isBefore(meeting.start) && !end.isAfter(meeting.end)) {
                    occupied = true;
                    break;
                }
            }
            if (occupied) {
                Section row = new Section();
                row.num = target.sections.size() + 1;
                row.start = start.format(CLOCK);
                row.end = end.format(CLOCK);
                target.sections.add(row);
                startRows.put(start, row.num);
                endRows.put(end, row.num);
            }
        }
        for (Map.Entry<Meeting, TreeSet<Integer>> item : meetings.entrySet()) {
            Meeting meeting = item.getKey();
            Course course = new Course();
            course.day = meeting.day;
            course.name = meeting.title;
            course.teacher = meeting.teacher;
            course.room = meeting.room;
            course.startSection = startRows.get(meeting.start);
            course.endSection = endRows.get(meeting.end);
            course.weeks.addAll(item.getValue());
            for (int row = course.startSection; row <= course.endSection; row++) {
                course.sections.add(row);
            }
            target.courses.add(course);
        }
        target.courses.sort(Comparator.comparingInt((Course course) -> course.day)
                .thenComparingInt(course -> course.startSection).thenComparing(course -> course.name));
    }

    private static final class Meeting {
        final String id;
        final String title;
        final String teacher;
        final String room;
        final int day;
        final LocalTime start;
        final LocalTime end;

        Meeting(String id, String title, String teacher, String room, int day, LocalTime start, LocalTime end) {
            this.id = id;
            this.title = title;
            this.teacher = teacher;
            this.room = room;
            this.day = day;
            this.start = start;
            this.end = end;
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Meeting)) return false;
            Meeting meeting = (Meeting) other;
            return day == meeting.day && id.equals(meeting.id) && title.equals(meeting.title)
                    && teacher.equals(meeting.teacher) && room.equals(meeting.room)
                    && start.equals(meeting.start) && end.equals(meeting.end);
        }

        @Override public int hashCode() {
            return Objects.hash(id, title, teacher, room, day, start, end);
        }
    }
}
