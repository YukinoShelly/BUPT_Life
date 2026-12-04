package com.mokui.buplife.life;

import com.mokui.buplife.timetable.model.Course;
import com.mokui.buplife.timetable.model.Section;
import com.mokui.buplife.timetable.model.Timetable;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;

public final class LifeScheduleCheck {
    public static void main(String[] args) {
        checkToday();
        checkCalendar();
    }

    private static void checkToday() {
        LifeSchedule.Item first = entry("08:00", "09:00", "上课");
        LifeSchedule.Item second = entry("09:00", "10:30", "测验");
        LifeSchedule.Item nested = entry("09:30", "10:00", "个人事项");
        LifeSchedule.Item allDay = new LifeSchedule.Item(null, null, "全天事项", "", "");
        require(!LifeSchedule.overlap(first, second), "Touching times don't conflict");
        require(LifeSchedule.conflicts(Arrays.asList(first, second, nested, allDay)).size() == 1,
                "Nested slot conflicts once");
        List<LifeSchedule.Slot> free = LifeSchedule.freeSlots(Arrays.asList(nested, first, allDay, second),
                LocalTime.of(8, 0), LocalTime.of(12, 0), 30);
        require(free.size() == 1 && "10:30–12:00".equals(free.get(0).label()), "Busy time is merged");
        require(LifeSchedule.freeSlots(Arrays.asList(allDay), LocalTime.of(22, 5),
                LocalTime.of(22, 0), 30).isEmpty(), "After the search window");
        require(LifeSchedule.classes(null, LocalDate.of(2026, 9, 7)).isEmpty(), "Empty timetable");
        System.out.println("Today and free-slot checks passed");
    }

    private static void checkCalendar() {
        Timetable table = new Timetable();
        table.startDate = "2026-09-07";
        table.weekCount = 3;
        table.sections.add(section(1, "8:00", "08:45"));
        table.sections.add(section(2, "08:50", "09:35"));
        table.sections.add(section(4, "10:40", "11:25"));
        Course course = new Course();
        course.name = "课堂，甲,乙;配对\\测验\n实验室";
        course.room = "教学楼 教学楼 教学楼 教学楼 教学楼 教学楼 教学楼 教学楼 教学楼 教学楼 教学楼";
        course.teacher = "王老师";
        course.day = 1;
        course.weeks.addAll(Arrays.asList(1, 3));
        course.sections.addAll(Arrays.asList(4, 1, 2));
        table.courses.add(course);
        LocalDate weekTwo = LocalDate.of(2026, 9, 14);
        require(LifeSchedule.classes(table, weekTwo).isEmpty(), "Even week excluded");
        String text = LifeSchedule.calendar(table, Instant.parse("2026-12-04T00:00:00Z"));
        require(text.split("BEGIN:VEVENT", -1).length - 1 == 4, "Split periods on both odd weeks");
        require(text.contains("DTSTART:20260907T000000Z"), "Campus time saved in UTC");
        require(text.contains("DTEND:20260907T013500Z"), "Consecutive sections grouped");
        require(text.contains("\\,乙\\;配对\\\\测验\\n实验室"), "iCalendar escaping");
        require(text.contains("\r\n "), "Long line folded");
        for (String line : text.split("\r\n")) {
            require(line.getBytes(StandardCharsets.UTF_8).length <= 75, "UTF-8 line length");
        }
        System.out.println("Teaching timetable calendar export checks passed");
    }

    private static LifeSchedule.Item entry(String start, String end, String title) {
        return new LifeSchedule.Item(LocalTime.parse(start), LocalTime.parse(end), title, "", "");
    }

    private static Section section(int number, String start, String end) {
        Section section = new Section();
        section.num = number;
        section.start = start;
        section.end = end;
        return section;
    }

    private static void require(boolean condition, String explanation) {
        if (!condition) {
            throw new AssertionError(explanation);
        }
    }
}
