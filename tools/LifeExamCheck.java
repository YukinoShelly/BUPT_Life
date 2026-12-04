package com.mokui.buplife.life;

import com.mokui.buplife.agenda.Event;
import com.mokui.buplife.campus.CampusExam;

import java.lang.reflect.Constructor;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class LifeExamCheck {
    public static void main(String[] args) throws ReflectiveOperationException {
        LocalDate today = LocalDate.of(2026, 12, 4);
        CampusExam oldExam = exam("M01", today.plusDays(4), "教一");
        LifeExamUpdates first = LifeExamUpdates.plan(Collections.emptyMap(), Arrays.asList(oldExam, oldExam), today);
        require(first.updates.size() == 1 && first.removals.isEmpty(), "Duplicate campus rows");
        Event old = first.updates.get("M01");
        require(old.remindMinutes == 60 && old.place.contains("座位 18"), "Campus default reminder and seat");
        old.id = 17;
        old.remindMinutes = 30;
        old.note = "用户备注";

        Map<String, Event> prior = new LinkedHashMap<>();
        prior.put("M01", old);
        prior.put("old", dated(today.minusDays(2)));
        prior.put("cancelled", dated(today.plusDays(2)));
        prior.put("partial", dated(today.plusDays(3)));
        CampusExam changed = exam("M01", today.plusDays(6), "教二");
        CampusExam partial = exam("partial", null, "");
        LifeExamUpdates second = LifeExamUpdates.plan(prior, Arrays.asList(changed, partial), today);
        require(second.updates.size() == 1 && second.removals.equals(Collections.singletonList("cancelled")),
                "Keep history and records with incomplete new dates");
        Event update = second.updates.get("M01");
        require(update.id == 17 && update.date.equals(today.plusDays(6)) && update.place.startsWith("教二"),
                "Rescheduling updates the same event");
        require(update.remindMinutes == 30 && "用户备注".equals(update.note), "Preserve personal settings");
        require(LifeExamUpdates.plan(prior, Arrays.asList(changed, partial), today).updates.isEmpty(),
                "Repeating a sync has no new changes");
        System.out.println("Exam agenda idempotency, rescheduling and reminders checks passed");
    }

    private static CampusExam exam(String key, LocalDate date, String place) throws ReflectiveOperationException {
        Constructor<CampusExam> constructor = CampusExam.class.getDeclaredConstructor(String.class,
                String.class, LocalDate.class, LocalTime.class, LocalTime.class,
                String.class, String.class, String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(key, "高等数学", date, LocalTime.of(8, 0),
                LocalTime.of(10, 0), place, "18", "08:00–10:00");
    }

    private static Event dated(LocalDate day) {
        Event event = new Event();
        event.date = day;
        return event;
    }

    private static void require(boolean value, String message) {
        if (!value) {
            throw new AssertionError(message);
        }
    }
}
