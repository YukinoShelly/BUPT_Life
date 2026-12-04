package com.mokui.buplife.life;

import com.mokui.buplife.agenda.Event;
import com.mokui.buplife.campus.CampusExam;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class LifeExamUpdates {
    final Map<String, Event> updates = new LinkedHashMap<>();
    final List<String> removals = new ArrayList<>();

    static LifeExamUpdates plan(Map<String, Event> previous, List<CampusExam> snapshot, LocalDate today) {
        LifeExamUpdates result = new LifeExamUpdates();
        Set<String> present = new HashSet<>();
        for (CampusExam exam : snapshot) {
            if (exam.key == null || exam.key.isEmpty() || !present.add(exam.key) || exam.date == null) {
                continue;
            }
            Event event = previous.get(exam.key);
            String start = LifeSchedule.time(exam.start);
            String end = LifeSchedule.time(exam.end);
            String title = "考试 · " + exam.title;
            String place = exam.location == null ? "" : exam.location;
            if (exam.seat != null && !exam.seat.isEmpty()) {
                place = place.isEmpty() ? "座位 " + exam.seat : place + " · 座位 " + exam.seat;
            }
            if (event == null) {
                event = new Event();
                event.note = "来自移动教务";
                event.remindMinutes = exam.start == null ? 0 : 60;
            } else if (Objects.equals(event.title, title) && Objects.equals(event.date, exam.date)
                    && Objects.equals(event.start, start) && Objects.equals(event.end, end)
                    && Objects.equals(event.place, place)) {
                continue;
            }
            event.title = title;
            event.date = exam.date;
            event.start = start;
            event.end = end;
            event.place = place;
            result.updates.put(exam.key, event);
        }
        for (Map.Entry<String, Event> entry : previous.entrySet()) {
            Event item = entry.getValue();
            if (!present.contains(entry.getKey()) && (item == null || !item.date.isBefore(today))) {
                result.removals.add(entry.getKey());
            }
        }
        return result;
    }
}
