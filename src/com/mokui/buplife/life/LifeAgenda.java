package com.mokui.buplife.life;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.mokui.buplife.AppActivity;
import com.mokui.buplife.agenda.Event;
import com.mokui.buplife.agenda.EventReminderScheduler;
import com.mokui.buplife.agenda.EventStore;
import com.mokui.buplife.campus.CampusExam;
import com.mokui.buplife.campus.CampusFlow;
import com.mokui.buplife.core.Tab;
import com.mokui.buplife.homework.Homework;
import com.mokui.buplife.homework.HomeworkStore;
import com.mokui.buplife.timetable.data.Store;
import com.mokui.buplife.timetable.model.Timetable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class LifeAgenda {
    private static final String EXAM_LINK = "life_exam_events";

    private LifeAgenda() {
    }

    public static void refreshView(Activity host) {
        if (host instanceof AppActivity) {
            Tab agenda = ((AppActivity) host).tab("agenda");
            if (agenda != null && agenda.view() != null) {
                agenda.onShow();
            }
        }
    }

    public static void refreshExams(Context context) {
        importExams(context, CampusFlow.cachedExams(context));
    }

    public static void importExams(Context context, List<CampusExam> exams) {
        LocalDate today = LocalDate.now(LifeSchedule.CAMPUS_ZONE);
        try (EventStore store = new EventStore(context)) {
            SQLiteDatabase db = store.getWritableDatabase();
            db.beginTransaction();
            try {
                db.execSQL("CREATE TABLE IF NOT EXISTS " + EXAM_LINK
                        + " (exam_key TEXT PRIMARY KEY, event_id INTEGER NOT NULL UNIQUE)");
                Map<String, Long> existing = examLinks(db);
                Map<String, Event> current = new HashMap<>();
                for (Map.Entry<String, Long> link : existing.entrySet()) {
                    current.put(link.getKey(), store.byId(link.getValue()));
                }
                LifeExamUpdates plan = LifeExamUpdates.plan(current, exams, today);
                for (Map.Entry<String, Event> update : plan.updates.entrySet()) {
                    long saved = save(store, update.getValue());
                    ContentValues link = new ContentValues();
                    link.put("exam_key", update.getKey());
                    link.put("event_id", saved);
                    if (db.insertWithOnConflict(EXAM_LINK, null, link, SQLiteDatabase.CONFLICT_REPLACE) < 0) {
                        throw new IllegalStateException("无法关联考试日程");
                    }
                }
                for (String key : plan.removals) {
                    Event event = current.get(key);
                    if (event != null) {
                        store.delete(event.id);
                    }
                    db.delete(EXAM_LINK, "exam_key=?", new String[]{key});
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        }
        EventReminderScheduler.refresh(context);
    }

    private static Map<String, Long> examLinks(SQLiteDatabase db) {
        Map<String, Long> result = new HashMap<>();
        try (Cursor rows = db.query(EXAM_LINK, new String[]{"exam_key", "event_id"},
                null, null, null, null, null)) {
            while (rows.moveToNext()) {
                result.put(rows.getString(0), rows.getLong(1));
            }
        }
        return result;
    }

    public static long addPersonalBlock(Context context, String title, LocalDate date,
                                        LocalTime start, LocalTime end, String place, int reminderMinutes) {
        Event event = new Event();
        event.title = title;
        event.date = date;
        event.start = LifeSchedule.time(start);
        event.end = LifeSchedule.time(end);
        event.place = place;
        event.remindMinutes = reminderMinutes;
        try (EventStore store = new EventStore(context)) {
            event.id = save(store, event);
        }
        EventReminderScheduler.refresh(context);
        return event.id;
    }

    private static long save(EventStore store, Event event) {
        long id = store.save(event);
        if (id <= 0) {
            throw new IllegalStateException("无法写入日程");
        }
        return id;
    }

    static void openToday(Activity host) {
        LocalDateTime now = LocalDateTime.now(LifeSchedule.CAMPUS_ZONE);
        LocalDate today = now.toLocalDate();
        Timetable table = Store.load(host);
        List<LifeSchedule.Item> entries = todayItems(host, table, today);
        List<LifeSchedule.Slot> free = todayFree(entries, now.toLocalTime());

        StringBuilder info = new StringBuilder(today.toString());
        appendNextClass(info, table, now);
        appendExam(info, CampusFlow.cachedExams(host), now);
        appendDeadlines(info, host, today);
        info.append("\n\n今日安排");
        for (LifeSchedule.Item item : entries) {
            info.append('\n').append(item.label().isEmpty() ? "全天" : item.label())
                    .append(' ').append(item.title);
            if (!item.place.isEmpty()) {
                info.append(" · ").append(item.place);
            }
        }
        if (entries.isEmpty()) {
            info.append("\n今天没有课程或个人日程");
        }
        List<String> conflicts = LifeSchedule.conflicts(entries);
        if (!conflicts.isEmpty()) {
            info.append("\n\n时间冲突\n").append(String.join("\n", conflicts));
        }
        info.append("\n\n今日剩余空档（30 分钟起）");
        if (free.isEmpty()) {
            info.append("\n没有符合条件的空档");
        }
        for (LifeSchedule.Slot slot : free) {
            info.append('\n').append(slot.label());
        }

        AlertDialog.Builder dialog = new AlertDialog.Builder(host).setTitle("今天").setMessage(info)
                .setPositiveButton("关闭", null);
        if (!free.isEmpty()) {
            dialog.setNeutralButton("空档找教室", (ignored, which) -> chooseSlot(host, free));
        }
        dialog.show();
    }

    static void findClassroom(Activity host) {
        LocalDateTime now = LocalDateTime.now(LifeSchedule.CAMPUS_ZONE);
        chooseSlot(host, todayFree(todayItems(host, Store.load(host), now.toLocalDate()), now.toLocalTime()));
    }

    private static void chooseSlot(Activity host, List<LifeSchedule.Slot> free) {
        if (free.isEmpty()) {
            CampusFlow.openClassrooms(host, null, null);
            return;
        }
        String[] options = new String[free.size() + 1];
        for (int i = 0; i < free.size(); i++) {
            options[i] = free.get(i).label();
        }
        options[free.size()] = "查看今日全部时段";
        new AlertDialog.Builder(host).setTitle("按空档找教室")
                .setItems(options, (dialog, which) -> {
                    LifeSchedule.Slot slot = which < free.size() ? free.get(which) : null;
                    CampusFlow.openClassrooms(host, slot == null ? null : slot.start, slot == null ? null : slot.end);
                }).setNegativeButton("取消", null).show();
    }

    private static List<LifeSchedule.Item> todayItems(Context context, Timetable table, LocalDate today) {
        List<LifeSchedule.Item> entries = new ArrayList<>(LifeSchedule.classes(table, today));
        try (EventStore store = new EventStore(context)) {
            for (Event event : store.between(today, today)) {
                LocalTime start = LifeSchedule.parseTime(event.start);
                LocalTime end = LifeSchedule.parseTime(event.end);
                if (end == null && start != null && !event.title.startsWith("固定支出 · ")
                        && !event.title.startsWith("考试 · ")) {
                    end = start.getHour() < 23 ? start.plusHours(1) : LocalTime.MAX;
                }
                entries.add(new LifeSchedule.Item(start, end, event.title, event.place, event.note));
            }
        }
        entries.sort(Comparator.comparing(item -> item.start, Comparator.nullsFirst(Comparator.naturalOrder())));
        return entries;
    }

    private static List<LifeSchedule.Slot> todayFree(List<LifeSchedule.Item> entries, LocalTime now) {
        LocalTime from = now.isAfter(LocalTime.of(8, 0)) ? now : LocalTime.of(8, 0);
        return LifeSchedule.freeSlots(entries, from, LocalTime.of(22, 0), 30);
    }

    private static void appendNextClass(StringBuilder info, Timetable table, LocalDateTime now) {
        for (int offset = 0; offset < 14; offset++) {
            LocalDate day = now.toLocalDate().plusDays(offset);
            for (LifeSchedule.Item item : LifeSchedule.classes(table, day)) {
                if (offset > 0 || !item.start.isBefore(now.toLocalTime())) {
                    info.append("\n下一节课  ").append(item.title).append(' ');
                    if (offset > 0) {
                        info.append(day).append(' ');
                    }
                    info.append(item.label());
                    if (!item.place.isEmpty()) {
                        info.append(" · ").append(item.place);
                    }
                    return;
                }
            }
        }
        info.append("\n未来两周暂无待上的课程");
    }

    private static void appendExam(StringBuilder info, List<CampusExam> exams, LocalDateTime now) {
        CampusExam next = null;
        LocalDateTime first = null;
        for (CampusExam exam : exams) {
            if (exam.date == null) {
                continue;
            }
            LocalDateTime time = exam.date.atTime(exam.start == null ? LocalTime.MAX : exam.start);
            if (!time.isBefore(now) && (first == null || time.isBefore(first))) {
                first = time;
                next = exam;
            }
        }
        if (next != null) {
            info.append("\n最近考试  ").append(next.title).append(' ').append(next.date)
                    .append(' ').append(LifeSchedule.time(next.start));
        }
    }

    private static void appendDeadlines(StringBuilder info, Context context, LocalDate today) {
        List<Homework> due = new ArrayList<>();
        try (HomeworkStore store = new HomeworkStore(context)) {
            for (Homework homework : store.all()) {
                if (homework.status == Homework.TODO && today.equals(homework.due)) {
                    due.add(homework);
                }
            }
        }
        info.append("\n\n今日截止（未完成 ").append(due.size()).append(" 项）");
        due.sort(Comparator.comparing(item -> LifeSchedule.parseTime(item.dueTime),
                Comparator.nullsLast(Comparator.naturalOrder())));
        for (Homework homework : due) {
            info.append('\n').append(homework.dueTime == null ? "" : homework.dueTime + " ")
                    .append(homework.title);
        }
    }
}
