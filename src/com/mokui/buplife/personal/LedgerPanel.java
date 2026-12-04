package com.mokui.buplife.personal;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;

import com.mokui.buplife.agenda.EventReminderScheduler;
import com.mokui.buplife.ledger.data.EntryType;
import com.mokui.buplife.ledger.data.LedgerDb;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;

final class LedgerPanel {
    private static final int DECIMAL = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
    private final Activity host;
    private final SharedPreferences preferences;
    private final LinearLayout body;
    private YearMonth month = YearMonth.now();

    LedgerPanel(Activity host) {
        this.host = host;
        body = PersonalViews.column(host);
        preferences = host.getSharedPreferences("life_ledger_goals", Context.MODE_PRIVATE);
    }

    void show() {
        draw();
        PersonalViews.show(host, "预算与固定支出", body);
    }

    private void draw() {
        body.removeAllViews();
        PersonalViews.text(body, month + " 月度预算", 19);
        LinearLayout months = PersonalViews.row(body);
        PersonalViews.button(months, "上月", () -> selectMonth(month.minusMonths(1)));
        PersonalViews.button(months, "本月", () -> selectMonth(YearMonth.now()));
        PersonalViews.button(months, "下月", () -> selectMonth(month.plusMonths(1)));

        LocalDate today = LocalDate.now();
        long budget = preferences.getLong("budget_" + month, 0);
        try (LedgerDb ledger = new LedgerDb(host)) {
            long daily = ledger.totalBetween(today, today.plusDays(1), EntryType.EXPENSE);
            long actual = ledger.totalBetween(month.atDay(1), month.plusMonths(1).atDay(1), EntryType.EXPENSE);
            PersonalViews.text(body, "今日实际支出 ¥" + PersonalRules.amount(daily), 16);
            PersonalViews.text(body, "本月已记支出 ¥" + PersonalRules.amount(actual)
                    + " · 日均 ¥" + PersonalRules.amount(PersonalRules.averageDaily(actual, month, today)), 14);
            if (budget > 0) {
                long remainder = budget - actual;
                String status = remainder < 0 ? "超出 ¥" + PersonalRules.amount(-remainder)
                        : "剩余 ¥" + PersonalRules.amount(remainder);
                PersonalViews.text(body, "预算 ¥" + PersonalRules.amount(budget) + " · " + status, 16);
                ProgressBar bar = new ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
                bar.setMax(100);
                bar.setProgress((int) Math.max(0, Math.min(100, actual * 100.0 / budget)));
                bar.setContentDescription(status);
                body.addView(bar);
            } else {
                PersonalViews.text(body, "本月尚未设置预算", 14);
            }
        } catch (RuntimeException unavailable) {
            PersonalViews.text(body, "账本数据暂时无法读取", 14);
        }
        PersonalViews.button(body, budget > 0 ? "修改本月预算" : "设置本月预算", () -> editBudget(budget));
        showPlans();
    }

    private void selectMonth(YearMonth value) {
        month = value;
        draw();
    }

    private void editBudget(long budget) {
        String key = "budget_" + month;
        LinearLayout form = PersonalViews.column(host);
        EditText amount = PersonalViews.field(form, "月预算（元，0 清除）",
                budget == 0 ? "" : PersonalRules.amount(budget), DECIMAL);
        PersonalViews.edit(host, "设置 " + month + " 预算", form, () -> {
            long cents = PersonalRules.cents(PersonalViews.value(amount), true);
            SharedPreferences.Editor edit = preferences.edit();
            if (cents == 0) {
                edit.remove(key);
            } else {
                edit.putLong(key, cents);
            }
            edit.apply();
            draw();
        });
    }

    private void showPlans() {
        PersonalViews.text(body, "固定支出提醒", 19);
        try (ExpensePlanStore store = new ExpensePlanStore(host)) {
            List<ExpensePlanStore.Plan> plans = store.all();
            if (plans.isEmpty()) PersonalViews.text(body, "暂无固定支出提醒", 14);
            for (ExpensePlanStore.Plan plan : plans) {
                String schedule = "每月 " + plan.day + " 日 " + PersonalRules.time(plan.time);
                PersonalViews.button(body, plan.name + "  ¥" + PersonalRules.amount(plan.cents)
                        + "\n" + schedule, () -> choosePlanAction(plan));
            }
        } catch (RuntimeException unavailable) {
            PersonalViews.text(body, "固定支出计划暂时无法读取", 14);
        }
        PersonalViews.button(body, "添加固定支出提醒", () -> editPlan(null));
    }

    private void choosePlanAction(ExpensePlanStore.Plan plan) {
        new android.app.AlertDialog.Builder(host).setTitle(plan.name)
                .setItems(new String[]{"编辑计划", "删除计划"}, (dialog, pick) -> {
                    if (pick == 0) editPlan(plan);
                    else PersonalViews.confirm(host, "删除「" + plan.name + "」及其后续日程提醒？", () -> {
                        try (ExpensePlanStore store = new ExpensePlanStore(host)) {
                            store.delete(plan.id, LocalDate.now());
                        }
                        EventReminderScheduler.refresh(host);
                        draw();
                    });
                }).show();
    }

    private void editPlan(ExpensePlanStore.Plan existing) {
        LinearLayout form = PersonalViews.column(host);
        EditText name = PersonalViews.field(form, "支出名称", existing == null ? "" : existing.name,
                InputType.TYPE_CLASS_TEXT);
        EditText amount = PersonalViews.field(form, "预计金额（元）", existing == null ? ""
                : PersonalRules.amount(existing.cents), DECIMAL);
        EditText day = PersonalViews.field(form, "每月日期（短月按月末）", existing == null ? "1"
                : Integer.toString(existing.day), InputType.TYPE_CLASS_NUMBER);
        LocalTime[] time = {existing == null ? LocalTime.of(9, 0) : existing.time};
        PersonalViews.button(form, "付款时间 · " + PersonalRules.time(time[0]),
                clicked -> PersonalViews.clock(host, time[0], picked -> {
                    time[0] = picked;
                    clicked.setText("付款时间 · " + PersonalRules.time(picked));
                }));
        CheckBox alert = new CheckBox(host);
        alert.setText("提前 10 分钟通知");
        alert.setChecked(existing == null || existing.alert);
        form.addView(alert);
        PersonalViews.text(form, "保存到日程，付款后可在账本手动记账。", 13);
        PersonalViews.edit(host, existing == null ? "新增固定支出" : "编辑固定支出", form, () -> {
            ExpensePlanStore.Plan plan = new ExpensePlanStore.Plan(existing == null ? 0 : existing.id,
                    PersonalViews.label(name, "支出名称"), PersonalRules.cents(PersonalViews.value(amount), false),
                    PersonalRules.wholeNumber(PersonalViews.value(day), 1, 31, "日期"), time[0], alert.isChecked());
            try (ExpensePlanStore store = new ExpensePlanStore(host)) {
                store.save(plan, LocalDate.now());
            }
            EventReminderScheduler.refresh(host);
            if (plan.alert) PersonalViews.requestNotificationPermission(host);
            draw();
        });
    }
}
