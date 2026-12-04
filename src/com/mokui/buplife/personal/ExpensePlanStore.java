package com.mokui.buplife.personal;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.mokui.buplife.agenda.Event;
import com.mokui.buplife.agenda.EventStore;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class ExpensePlanStore implements AutoCloseable {
    private static final String PLANS = "life_expense_plan";
    private static final String OCCURRENCES = "life_expense_occurrence";
    private static final int HORIZON_MONTHS = 12;

    static final class Plan {
        final long id;
        final String name;
        final long cents;
        final int day;
        final LocalTime time;
        final boolean alert;

        Plan(long id, String name, long cents, int day, LocalTime time, boolean alert) {
            this.id = id;
            this.name = name;
            this.cents = cents;
            this.day = day;
            this.time = time;
            this.alert = alert;
        }
    }

    private final EventStore agenda;
    private final SQLiteDatabase db;

    ExpensePlanStore(Context context) {
        agenda = new EventStore(context);
        try {
            db = agenda.getWritableDatabase();
            // Store plans and their linked original agenda rows in a single SQLite transaction.
            db.execSQL("CREATE TABLE IF NOT EXISTS " + PLANS
                    + " (_id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,"
                    + "cents INTEGER NOT NULL,day INTEGER NOT NULL,time TEXT NOT NULL,alert INTEGER NOT NULL)");
            db.execSQL("CREATE TABLE IF NOT EXISTS " + OCCURRENCES
                    + " (plan_id INTEGER NOT NULL,month TEXT NOT NULL,event_id INTEGER NOT NULL,"
                    + "PRIMARY KEY(plan_id,month))");
        } catch (RuntimeException failure) {
            agenda.close();
            throw failure;
        }
    }

    List<Plan> all() {
        List<Plan> result = new ArrayList<>();
        String[] columns = {"_id", "name", "cents", "day", "time", "alert"};
        try (Cursor cursor = db.query(PLANS, columns, null, null, null, null, "day,time,_id")) {
            while (cursor.moveToNext()) {
                result.add(new Plan(cursor.getLong(0), cursor.getString(1), cursor.getLong(2),
                        cursor.getInt(3), LocalTime.parse(cursor.getString(4)), cursor.getInt(5) != 0));
            }
        }
        return result;
    }

    void save(Plan plan, LocalDate now) {
        db.beginTransaction();
        try {
            ContentValues data = new ContentValues();
            data.put("name", plan.name);
            data.put("cents", plan.cents);
            data.put("day", plan.day);
            data.put("time", PersonalRules.time(plan.time));
            data.put("alert", plan.alert ? 1 : 0);
            long id = plan.id;
            if (id <= 0) {
                id = db.insertOrThrow(PLANS, null, data);
            } else if (db.update(PLANS, data, "_id=?", key(id)) != 1) {
                throw new IllegalStateException("Expense plan is missing");
            }
            populate(new Plan(id, plan.name, plan.cents, plan.day, plan.time, plan.alert), now, true);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void delete(long planId, LocalDate now) {
        db.beginTransaction();
        try {
            for (long eventId : links(planId).values()) {
                Event event = agenda.byId(eventId);
                if (event != null && !event.date.isBefore(now)) agenda.delete(event.id);
            }
            db.delete(OCCURRENCES, "plan_id=?", key(planId));
            db.delete(PLANS, "_id=?", key(planId));
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void refresh(LocalDate now) {
        db.beginTransaction();
        try {
            for (Plan plan : all()) populate(plan, now, false);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void populate(Plan plan, LocalDate now, boolean edit) {
        Map<String, Long> links = links(plan.id);
        YearMonth current = YearMonth.from(now);
        for (int i = 0; i < HORIZON_MONTHS; i++) {
            YearMonth month = current.plusMonths(i);
            LocalDate due = PersonalRules.occurrence(month, plan.day);
            String monthKey = month.toString();
            Long link = links.get(monthKey);
            Event previous = link != null && edit ? agenda.byId(link) : null;
            PersonalRules.RecurrenceChange change = PersonalRules.expenseChange(due, now, link != null,
                    previous == null ? null : previous.date, edit);
            if (change == PersonalRules.RecurrenceChange.KEEP) continue;
            if (change == PersonalRules.RecurrenceChange.REMOVE) {
                agenda.delete(previous.id);
                db.delete(OCCURRENCES, "plan_id=? AND month=?",
                        new String[]{Long.toString(plan.id), monthKey});
                continue;
            }
            Event event = previous == null ? new Event() : previous;
            event.date = due;
            event.title = "固定支出 · " + plan.name;
            event.start = PersonalRules.time(plan.time);
            event.end = "";
            event.note = "金额 ¥" + PersonalRules.amount(plan.cents) + " · 每月 " + plan.day + " 日";
            event.remindMinutes = plan.alert ? 10 : 0;

            long eventId = agenda.save(event);
            if (eventId <= 0) throw new IllegalStateException("Could not save the expense reminder");
            ContentValues data = new ContentValues();
            data.put("plan_id", plan.id);
            data.put("month", monthKey);
            data.put("event_id", eventId);
            if (db.replaceOrThrow(OCCURRENCES, null, data) <= 0) {
                throw new IllegalStateException("Could not link the expense reminder");
            }
        }
    }

    private Map<String, Long> links(long planId) {
        Map<String, Long> result = new HashMap<>();
        try (Cursor cursor = db.query(OCCURRENCES, new String[]{"month", "event_id"},
                "plan_id=?", key(planId), null, null, null)) {
            while (cursor.moveToNext()) result.put(cursor.getString(0), cursor.getLong(1));
        }
        return result;
    }

    private static String[] key(long id) {
        return new String[]{Long.toString(id)};
    }

    @Override public void close() {
        agenda.close();
    }
}
