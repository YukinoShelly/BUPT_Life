package com.mokui.buplife.life;

import com.mokui.buplife.timetable.model.Course;
import com.mokui.buplife.timetable.model.Section;
import com.mokui.buplife.timetable.model.Timetable;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

final class LifeSchedule {
    static final ZoneId CAMPUS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter SHORT_TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'", Locale.ROOT)
            .withZone(ZoneOffset.UTC);

    private LifeSchedule() {
    }

    static class Slot {
        final LocalTime start;
        final LocalTime end;

        Slot(LocalTime start, LocalTime end) {
            this.start = start;
            this.end = end;
        }

        String label() {
            return time(start) + (end != null && end.isAfter(start) ? "–" + time(end) : "");
        }
    }

    static final class Item extends Slot {
        final String title;
        final String place;
        final String details;

        Item(LocalTime start, LocalTime end, String title, String place, String details) {
            super(start, end);
            this.title = clean(title);
            this.place = clean(place);
            this.details = clean(details);
        }
    }

    static LocalTime parseTime(String text) {
        if (text == null || !text.trim().matches("\\d{1,2}:\\d{2}(:\\d{2})?")) {
            return null;
        }
        String value = text.trim();
        if (value.charAt(1) == ':') {
            value = "0" + value;
        }
        try {
            return LocalTime.parse(value);
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }

    static String time(LocalTime value) {
        return value == null ? "" : value.format(SHORT_TIME);
    }

    static LocalDate firstDay(Timetable table) {
        if (table == null || table.startDate == null || table.startDate.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(table.startDate.trim());
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }

    static List<Item> classes(Timetable table, LocalDate date) {
        LocalDate start = firstDay(table);
        if (start == null || date.isBefore(start)) {
            return Collections.emptyList();
        }
        long week = ChronoUnit.DAYS.between(start, date) / 7 + 1;
        if (week > table.weekCount) {
            return Collections.emptyList();
        }
        List<Item> result = new ArrayList<>();
        for (Course course : table.courses) {
            if (course.day != date.getDayOfWeek().getValue() || !course.activeIn((int) week)) {
                continue;
            }
            List<Integer> sections = new ArrayList<>(new HashSet<>(course.sections));
            sections.removeIf(number -> number == null || number <= 0);
            Collections.sort(sections);
            if (sections.isEmpty()) {
                addClass(result, table, course, course.startSection, course.endSection);
                continue;
            }
            int low = sections.get(0);
            int high = low;
            for (int i = 1; i < sections.size(); i++) {
                int section = sections.get(i);
                if (section > high + 1) {
                    addClass(result, table, course, low, high);
                    low = section;
                }
                high = section;
            }
            addClass(result, table, course, low, high);
        }
        result.sort(Comparator.comparing(item -> item.start));
        return result;
    }

    private static void addClass(List<Item> items, Timetable table, Course course, int from, int to) {
        Section first = table.section(from);
        Section last = table.section(to);
        LocalTime start = first == null ? null : parseTime(first.start);
        LocalTime end = last == null ? null : parseTime(last.end);
        if (start != null && end != null && end.isAfter(start) && !clean(course.name).isEmpty()) {
            items.add(new Item(start, end, course.name, course.room, course.teacher));
        }
    }

    static boolean overlap(Slot first, Slot second) {
        return first.start != null && first.end != null && first.end.isAfter(first.start)
                && second.start != null && second.end != null && second.end.isAfter(second.start)
                && first.start.isBefore(second.end) && second.start.isBefore(first.end);
    }

    static List<String> conflicts(List<Item> items) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            for (int j = i + 1; j < items.size(); j++) {
                Item first = items.get(i);
                Item second = items.get(j);
                if (overlap(first, second)) {
                    result.add(first.title + " 与 " + second.title + "（" + time(
                            first.start.isAfter(second.start) ? first.start : second.start) + "）");
                }
            }
        }
        return result;
    }

    static List<Slot> freeSlots(List<Item> items, LocalTime from, LocalTime to, int minimumMinutes) {
        List<Item> sorted = new ArrayList<>(items);
        sorted.removeIf(item -> item.start == null || item.end == null || !item.end.isAfter(item.start));
        sorted.sort(Comparator.comparing(item -> item.start));
        List<Slot> free = new ArrayList<>();
        LocalTime cursor = from;
        for (Item item : sorted) {
            if (!cursor.isBefore(to) || !item.start.isBefore(to)) {
                break;
            }
            if (!item.end.isAfter(cursor)) {
                continue;
            }
            addGap(free, cursor, item.start, minimumMinutes);
            cursor = item.end;
        }
        addGap(free, cursor, to, minimumMinutes);
        return free;
    }

    private static void addGap(List<Slot> slots, LocalTime from, LocalTime to, int minimumMinutes) {
        if (to.isAfter(from) && Duration.between(from, to).toMinutes() >= minimumMinutes) {
            slots.add(new Slot(from, to));
        }
    }

    static String calendar(Timetable table, Instant now) {
        LocalDate start = firstDay(table);
        if (start == null || table.weekCount < 1 || table.weekCount > 60) {
            throw new IllegalArgumentException("请先在课表中设置有效的学期和开学日期。");
        }
        StringBuilder content = new StringBuilder("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"
                + "PRODID:-//BUPT Life//Timetable//ZH-CN\r\nCALSCALE:GREGORIAN\r\n");
        Set<String> seen = new HashSet<>();
        LocalDate nextTerm = start.plusWeeks(table.weekCount);
        for (LocalDate day = start; day.isBefore(nextTerm); day = day.plusDays(1)) {
            for (Item item : classes(table, day)) {
                String stable = day + "\n" + item.start + "\n" + item.end + "\n" + item.title
                        + "\n" + item.place + "\n" + item.details;
                if (seen.add(stable)) {
                    writeEvent(content, day, item, now, stable);
                }
            }
        }
        if (seen.isEmpty()) {
            throw new IllegalArgumentException("课表中没有带有效时间的课程可导出。");
        }
        return content.append("END:VCALENDAR\r\n").toString();
    }

    private static void writeEvent(StringBuilder content, LocalDate day, Item item, Instant now, String stable) {
        content.append("BEGIN:VEVENT\r\n");
        line(content, "UID:" + UUID.nameUUIDFromBytes(stable.getBytes(StandardCharsets.UTF_8)) + "@bupt-life.local");
        line(content, "DTSTAMP:" + UTC.format(now));
        line(content, "DTSTART:" + UTC.format(day.atTime(item.start).atZone(CAMPUS_ZONE).toInstant()));
        line(content, "DTEND:" + UTC.format(day.atTime(item.end).atZone(CAMPUS_ZONE).toInstant()));
        line(content, "SUMMARY:" + escape(item.title));
        if (!item.place.isEmpty()) {
            line(content, "LOCATION:" + escape(item.place));
        }
        if (!item.details.isEmpty()) {
            line(content, "DESCRIPTION:" + escape("教师 " + item.details));
        }
        content.append("END:VEVENT\r\n");
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
                .replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\\n");
    }

    private static void line(StringBuilder result, String value) {
        int bytes = 0;
        for (int i = 0; i < value.length();) {
            int codePoint = value.codePointAt(i);
            int width = codePoint <= 0x7f ? 1 : codePoint <= 0x7ff ? 2 : codePoint <= 0xffff ? 3 : 4;
            if (bytes + width > 75) {
                result.append("\r\n ");
                bytes = 1;
            }
            result.appendCodePoint(codePoint);
            bytes += width;
            i += Character.charCount(codePoint);
        }
        result.append("\r\n");
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
