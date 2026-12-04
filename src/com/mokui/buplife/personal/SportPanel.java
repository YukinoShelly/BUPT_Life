package com.mokui.buplife.personal;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;

import com.mokui.buplife.agenda.Event;
import com.mokui.buplife.agenda.EventReminderScheduler;
import com.mokui.buplife.agenda.EventStore;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

final class SportPanel {
    private final Activity host;
    private final LinearLayout body;
    private final SharedPreferences preferences;
    private LocalDate week = PersonalRules.weekStart(LocalDate.now());

    SportPanel(Activity host) {
        this.host = host;
        body = PersonalViews.column(host);
        preferences = host.getSharedPreferences("life_sport_goals", Context.MODE_PRIVATE);
    }

    void show() {
        draw();
        PersonalViews.show(host, "运动", body);
    }

    private void draw() {
        body.removeAllViews();
        LocalDate thisWeek = PersonalRules.weekStart(LocalDate.now());
        PersonalViews.text(body, week + " 至 " + week.plusDays(6), 18);
        LinearLayout dates = PersonalViews.row(body);
        PersonalViews.button(dates, "上周", () -> selectWeek(week.minusWeeks(1)));
        PersonalViews.button(dates, "本周", () -> selectWeek(thisWeek));
        PersonalViews.button(dates, "下周", () -> selectWeek(week.plusWeeks(1)))
                .setEnabled(week.isBefore(thisWeek));

        int goal = preferences.getInt("weekly_minutes", 0);
        try (SportStore store = new SportStore(host)) {
            List<SportStore.Record> records = store.week(week);
            long minutes = 0;
            for (SportStore.Record record : records) minutes += record.minutes;
            if (goal > 0) {
                String summary = "已运动 " + minutes + " / " + goal + " 分钟";
                PersonalViews.text(body, summary, 16);
                ProgressBar bar = new ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
                bar.setMax(goal);
                bar.setProgress((int) Math.min(minutes, goal));
                bar.setContentDescription(summary);
                body.addView(bar);
            } else {
                PersonalViews.text(body, "运动 " + minutes + " 分钟 · " + records.size() + " 次", 16);
            }
            PersonalViews.button(body, goal > 0 ? "调整每周目标" : "设置每周目标", () -> editGoal(goal));
            LinearLayout actions = PersonalViews.row(body);
            PersonalViews.button(actions, "记录运动", () -> editRecord(null));
            PersonalViews.button(actions, "安排训练", this::plan);
            PersonalViews.text(body, "运动记录", 18);
            if (records.isEmpty()) PersonalViews.text(body, "本周暂无运动记录", 14);
            for (SportStore.Record record : records) {
                String label = record.date + "  " + record.kind + " · " + record.minutes + " 分钟";
                if (!record.note.isEmpty()) label += "\n" + record.note;
                PersonalViews.button(body, label, () -> chooseAction(record));
            }
        } catch (RuntimeException unavailable) {
            PersonalViews.text(body, "运动记录暂时无法读取", 14);
            PersonalViews.button(body, "重试", this::draw);
        }
    }

    private void selectWeek(LocalDate date) {
        week = date;
        draw();
    }

    private void editGoal(int goal) {
        LinearLayout form = PersonalViews.column(host);
        EditText input = PersonalViews.field(form, "每周分钟数（0 清除）", goal == 0 ? ""
                : Integer.toString(goal), InputType.TYPE_CLASS_NUMBER);
        PersonalViews.edit(host, "每周运动目标", form, () -> {
            int value = PersonalRules.wholeNumber(PersonalViews.value(input), 0, 10080, "分钟数");
            preferences.edit().putInt("weekly_minutes", value).apply();
            draw();
        });
    }

    private void chooseAction(SportStore.Record record) {
        new AlertDialog.Builder(host).setTitle(record.kind)
                .setItems(new String[]{"编辑记录", "删除记录"}, (dialog, pick) -> {
                    if (pick == 0) editRecord(record);
                    else PersonalViews.confirm(host, "删除这条运动记录？", () -> {
                        try (SportStore store = new SportStore(host)) {
                            store.delete(record.id);
                        }
                        draw();
                    });
                }).show();
    }

    private void editRecord(SportStore.Record existing) {
        LinearLayout form = PersonalViews.column(host);
        EditText kind = PersonalViews.field(form, "运动项目", existing == null ? "" : existing.kind,
                InputType.TYPE_CLASS_TEXT);
        EditText duration = PersonalViews.field(form, "时长（分钟）", existing == null ? ""
                : Integer.toString(existing.minutes), InputType.TYPE_CLASS_NUMBER);
        EditText note = PersonalViews.field(form, "备注", existing == null ? "" : existing.note,
                InputType.TYPE_CLASS_TEXT);
        LocalDate today = LocalDate.now();
        LocalDate[] date = {existing != null ? existing.date
                : week.equals(PersonalRules.weekStart(today)) ? today : week};
        dateField(form, date);
        PersonalViews.edit(host, existing == null ? "记录运动" : "编辑运动记录", form, () -> {
            if (date[0].isAfter(LocalDate.now())) {
                throw new IllegalArgumentException("已完成记录请选择今天或更早的日期");
            }
            SportStore.Record record = new SportStore.Record(existing == null ? 0 : existing.id,
                    date[0], PersonalViews.label(kind, "运动项目"),
                    PersonalRules.wholeNumber(PersonalViews.value(duration), 1, 1440, "时长"),
                    PersonalViews.value(note));
            try (SportStore store = new SportStore(host)) {
                store.save(record);
            }
            selectWeek(PersonalRules.weekStart(record.date));
        });
    }

    private void plan() {
        LinearLayout form = PersonalViews.column(host);
        EditText kind = PersonalViews.field(form, "运动项目", "", InputType.TYPE_CLASS_TEXT);
        EditText duration = PersonalViews.field(form, "时长（分钟）", "45", InputType.TYPE_CLASS_NUMBER);
        EditText place = PersonalViews.field(form, "地点", "", InputType.TYPE_CLASS_TEXT);
        LocalDate[] date = {LocalDate.now().plusDays(1)};
        LocalTime[] time = {LocalTime.of(18, 0)};
        dateField(form, date);
        PersonalViews.button(form, "开始时间 · " + PersonalRules.time(time[0]),
                clicked -> PersonalViews.clock(host, time[0], picked -> {
                    time[0] = picked;
                    clicked.setText("开始时间 · " + PersonalRules.time(picked));
                }));
        CheckBox alert = new CheckBox(host);
        alert.setText("提前 10 分钟通知");
        alert.setChecked(true);
        form.addView(alert);
        PersonalViews.edit(host, "安排训练到日程", form, () -> {
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime start = LocalDateTime.of(date[0], time[0]);
            if (!start.isAfter(now)) throw new IllegalArgumentException("请选择未来的训练时间");
            if (alert.isChecked() && !start.isAfter(now.plusMinutes(10))) {
                throw new IllegalArgumentException("提前通知需要选择 10 分钟以后的训练时间");
            }
            int minutes = PersonalRules.wholeNumber(PersonalViews.value(duration), 1, 1439, "时长");
            LocalTime end = PersonalRules.workoutEnd(time[0], minutes);
            Event event = new Event();
            event.title = "训练 · " + PersonalViews.label(kind, "运动项目");
            event.date = date[0];
            event.start = PersonalRules.time(time[0]);
            event.end = PersonalRules.time(end);
            event.place = PersonalViews.value(place);
            event.remindMinutes = alert.isChecked() ? 10 : 0;
            try (EventStore store = new EventStore(host)) {
                if (store.save(event) <= 0) throw new IllegalStateException("Could not save the workout event");
            }
            EventReminderScheduler.refresh(host);
            if (alert.isChecked()) PersonalViews.requestNotificationPermission(host);
            PersonalViews.message(host, "训练已加入日程");
        });
    }

    private void dateField(LinearLayout form, LocalDate[] date) {
        PersonalViews.button(form, "日期 · " + date[0],
                clicked -> PersonalViews.date(host, date[0], picked -> {
                    date[0] = picked;
                    clicked.setText("日期 · " + picked);
                }));
    }
}
