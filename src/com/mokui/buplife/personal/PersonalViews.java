package com.mokui.buplife.personal;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.function.Consumer;

final class PersonalViews {
    private PersonalViews() { }

    static LinearLayout column(Activity host) {
        LinearLayout result = new LinearLayout(host);
        result.setOrientation(LinearLayout.VERTICAL);
        int horizontal = dp(host, 20);
        int vertical = dp(host, 10);
        result.setPadding(horizontal, vertical, horizontal, vertical);
        return result;
    }

    static LinearLayout row(LinearLayout parent) {
        LinearLayout result = new LinearLayout(parent.getContext());
        result.setOrientation(LinearLayout.HORIZONTAL);
        parent.addView(result, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return result;
    }

    static TextView text(LinearLayout parent, String value, int size) {
        TextView view = new TextView(parent.getContext());
        view.setText(value);
        view.setTextSize(size);
        int padding = dp((Activity) parent.getContext(), 4);
        view.setPadding(0, padding, 0, padding);
        parent.addView(view);
        return view;
    }

    static Button button(LinearLayout parent, String label, Runnable action) {
        return button(parent, label, clicked -> action.run());
    }

    static Button button(LinearLayout parent, String label, Consumer<Button> action) {
        Button button = new Button(parent.getContext());
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(view -> action.accept(button));
        if (parent.getOrientation() == LinearLayout.HORIZONTAL) {
            parent.addView(button, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        } else {
            parent.addView(button, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return button;
    }

    static EditText field(LinearLayout parent, String label, String value, int inputType) {
        text(parent, label, 13);
        EditText field = new EditText(parent.getContext());
        field.setInputType(inputType);
        field.setSingleLine(true);
        field.setHint(label);
        field.setText(value);
        parent.addView(field, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return field;
    }

    static String value(EditText field) {
        return field.getText().toString().trim();
    }

    static String label(EditText field, String name) {
        String value = value(field);
        if (value.isEmpty() || value.length() > 80) {
            throw new IllegalArgumentException(name + "需为 1–80 个字符");
        }
        return value;
    }

    static void date(Activity host, LocalDate date, Consumer<LocalDate> receive) {
        new DatePickerDialog(host, (view, year, month, day) -> receive.accept(LocalDate.of(year, month + 1, day)),
                date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth()).show();
    }

    static void clock(Activity host, LocalTime time, Consumer<LocalTime> receive) {
        new TimePickerDialog(host, (view, hour, minute) -> receive.accept(LocalTime.of(hour, minute)),
                time.getHour(), time.getMinute(), true).show();
    }

    static void show(Activity host, String title, LinearLayout body) {
        new AlertDialog.Builder(host).setTitle(title).setView(scroll(host, body))
                .setNegativeButton("关闭", null).show();
    }

    static void edit(Activity host, String title, LinearLayout body, Runnable save) {
        AlertDialog dialog = new AlertDialog.Builder(host).setTitle(title).setView(scroll(host, body))
                .setNegativeButton("取消", null).setPositiveButton("保存", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                save.run();
                dialog.dismiss();
            } catch (IllegalArgumentException invalid) {
                message(host, invalid.getMessage());
            } catch (RuntimeException failure) {
                message(host, "本地数据保存失败，请重试");
            }
        }));
        dialog.show();
    }

    static void confirm(Activity host, String question, Runnable action) {
        new AlertDialog.Builder(host).setMessage(question).setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> {
                    try {
                        action.run();
                    } catch (RuntimeException failure) {
                        message(host, "删除失败，请重试");
                    }
                }).show();
    }

    static void message(Activity host, String value) {
        if (!host.isFinishing() && !host.isDestroyed()) {
            Toast.makeText(host, value, Toast.LENGTH_SHORT).show();
        }
    }

    static void requestNotificationPermission(Activity host) {
        if (Build.VERSION.SDK_INT >= 33
                && host.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            host.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0x5102);
        }
    }

    private static ScrollView scroll(Activity host, LinearLayout body) {
        ScrollView scroll = new ScrollView(host);
        scroll.addView(body);
        return scroll;
    }

    private static int dp(Activity host, int value) {
        return Math.round(value * host.getResources().getDisplayMetrics().density);
    }
}
