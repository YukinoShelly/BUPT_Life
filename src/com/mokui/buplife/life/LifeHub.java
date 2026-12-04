package com.mokui.buplife.life;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import com.mokui.buplife.AppActivity;
import com.mokui.buplife.campus.CampusFlow;
import com.mokui.buplife.campus.CampusTimetableSync;
import com.mokui.buplife.core.Tab;
import com.mokui.buplife.homework.CourseCenter;
import com.mokui.buplife.personal.PersonalCenter;
import com.mokui.buplife.timetable.TimetableTab;
import com.mokui.buplife.timetable.data.Store;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

public final class LifeHub {
    private static final int EXPORT_CALENDAR = 0x6202;
    private static final int AGENDA_TAB_INDEX = 2;
    private static final int EMPTY_TIMETABLE = 0x7f04000a;
    private static final int IMPORT_TIMETABLE = 0x7f040002;

    private LifeHub() {
    }

    public static void installAccountEntry(Activity host, LinearLayout root) {
        float density = host.getResources().getDisplayMetrics().density;
        int touchSize = Math.round(48 * density);
        int iconInset = Math.round(13 * density);
        LinearLayout bar = new LinearLayout(host);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xfff6f2eb);
        ImageButton menu = new ImageButton(host, null, android.R.attr.borderlessButtonStyle);
        menu.setImageDrawable(new MenuIcon());
        menu.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        menu.setPadding(iconInset, iconInset, iconInset, iconInset);
        menu.setContentDescription("打开学校账号侧边栏");
        menu.setOnClickListener(view -> SchoolAccountsPage.open(host));
        bar.addView(menu, new LinearLayout.LayoutParams(touchSize, touchSize));

        TextView brand = new TextView(host);
        brand.setText("BUPT生活");
        brand.setTextColor(0xff201e1a);
        brand.setTextSize(16);
        bar.addView(brand, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(bar, 1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, touchSize));
    }

    private static final class MenuIcon extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        MenuIcon() {
            paint.setColor(0xff201e1a);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            float width = bounds.width();
            float center = bounds.exactCenterY();
            float start = bounds.left + width * 0.12f;
            float end = bounds.right - width * 0.12f;
            float spacing = bounds.height() * 0.23f;
            paint.setStrokeWidth(width * 0.10f);
            canvas.drawLine(start, center - spacing, end, center - spacing, paint);
            canvas.drawLine(start, center, end, center, paint);
            canvas.drawLine(start, center + spacing, end, center + spacing, paint);
        }

        @Override public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override public void setColorFilter(ColorFilter filter) {
            paint.setColorFilter(filter);
            invalidateSelf();
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    public static int startingTab(Activity host, int requested) {
        Intent intent = host.getIntent();
        if (requested < 0 && (intent == null || Intent.ACTION_MAIN.equals(intent.getAction()))) {
            return AGENDA_TAB_INDEX;
        }
        return requested;
    }

    public static View agendaHeader(Activity host, View original) {
        LinearLayout header = wrap(host, original);
        LinearLayout actions = actions(host, header);
        addButton(host, actions, "今天", () -> LifeAgenda.openToday(host));
        addButton(host, actions, "空档找教室", () -> LifeAgenda.findClassroom(host));
        addButton(host, actions, "校园生活", () -> openLife(host));
        return header;
    }

    public static View ledgerHeader(Activity host, View original) {
        LinearLayout header = wrap(host, original);
        addButton(host, actions(host, header), "预算与固定支出", () -> PersonalCenter.openLedger(host));
        return header;
    }

    public static View homeworkHeader(Activity host, View original) {
        LinearLayout header = wrap(host, original);
        LinearLayout links = actions(host, header);
        addButton(host, links, "我的课程", () -> CourseCenter.open(host, null));
        return header;
    }

    public static void timetableMenu(Activity host, PopupMenu menu) {
        menu.getMenu().add("我的课程").setOnMenuItemClickListener(item -> {
            CourseCenter.open(host, null);
            return true;
        });
        menu.getMenu().add("校准教学周").setOnMenuItemClickListener(item -> {
            CampusFlow.openTeachingWeeks(host);
            return true;
        });
        menu.getMenu().add("导出课表到日历").setOnMenuItemClickListener(item -> {
            startExport(host);
            return true;
        });
    }

    public static void courseDetail(Activity host, AlertDialog.Builder dialog, String courseTitle) {
        dialog.setNeutralButton("教学云课程", (ignored, which) -> CourseCenter.open(host, courseTitle));
    }

    public static void refreshTimetable(Activity host) {
        Tab timetable = host instanceof AppActivity ? ((AppActivity) host).tab("timetable") : null;
        if (timetable instanceof TimetableTab && timetable.view() != null) {
            ((TimetableTab) timetable).reloadFromLife();
        }
    }

    public static void openTimetableSync(Activity host) {
        Tab timetable = host instanceof AppActivity ? ((AppActivity) host).tab("timetable") : null;
        if (timetable instanceof TimetableTab) {
            CampusTimetableSync.open(host, ((TimetableTab) timetable)::openLegacySync);
        }
    }

    public static View timetableView(Activity host, View original) {
        LinearLayout empty = original.findViewById(EMPTY_TIMETABLE);
        TextView importFile = original.findViewById(IMPORT_TIMETABLE);
        int index = empty.indexOfChild(importFile);
        TextView instructions = (TextView) empty.getChildAt(index - 1);
        instructions.setText("登录移动教务，直接读取本学期个人课表。");

        TextView sync = new TextView(host);
        sync.setText("从教务同步课表");
        sync.setTextColor(importFile.getTextColors());
        sync.setTextSize(14);
        sync.setGravity(Gravity.CENTER);
        sync.setMinHeight(Math.round(48 * host.getResources().getDisplayMetrics().density));
        sync.setPadding(importFile.getPaddingLeft(), importFile.getPaddingTop(),
                importFile.getPaddingRight(), importFile.getPaddingBottom());
        Drawable primary = importFile.getBackground();
        sync.setOnClickListener(view -> CampusTimetableSync.syncNow(host));
        sync.setFocusable(true);
        empty.addView(sync, index, new LinearLayout.LayoutParams((LinearLayout.LayoutParams) importFile.getLayoutParams()));

        android.util.TypedValue selectable = new android.util.TypedValue();
        host.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selectable, true);
        importFile.setBackgroundResource(selectable.resourceId);
        sync.setBackground(primary);
        importFile.setText("从文件导入");
        importFile.setTextColor(0xff685a4e);
        LinearLayout.LayoutParams secondary = (LinearLayout.LayoutParams) importFile.getLayoutParams();
        secondary.topMargin = 0;
        importFile.setLayoutParams(secondary);
        return original;
    }

    public static void refreshLocalPlans(Context context) {
        try {
            PersonalCenter.refreshPlans(context);
        } catch (RuntimeException error) {
            android.util.Log.w("BuptLife", "Could not refresh recurring plans: " + error.getClass().getSimpleName());
        }
    }

    private static void openLife(Activity host) {
        String[] labels = {"教务查询", "教学云课程", "预算与固定支出", "运动与训练"};
        Runnable[] actions = {() -> CampusFlow.open(host), () -> CourseCenter.open(host, null),
                () -> PersonalCenter.openLedger(host), () -> PersonalCenter.openSport(host)};
        new AlertDialog.Builder(host).setTitle("校园生活")
                .setItems(labels, (dialog, which) -> actions[which].run())
                .setNegativeButton("关闭", null).show();
    }

    private static LinearLayout wrap(Activity host, View original) {
        LinearLayout layout = new LinearLayout(host);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(original, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return layout;
    }

    private static LinearLayout actions(Activity host, LinearLayout layout) {
        LinearLayout row = new LinearLayout(host);
        int inset = Math.round(16 * host.getResources().getDisplayMetrics().density);
        row.setPadding(inset, 0, inset, 0);
        layout.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private static void addButton(Activity host, LinearLayout actions, String label, Runnable click) {
        Button action = new Button(host, null, android.R.attr.borderlessButtonStyle);
        action.setAllCaps(false);
        action.setTextSize(13);
        action.setText(label);
        action.setOnClickListener(view -> click.run());
        actions.addView(action, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    }

    private static void startExport(Activity host) {
        if (LifeSchedule.firstDay(Store.load(host)) == null) {
            toast(host, "请先导入课表并设置开学日期");
            return;
        }
        Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/calendar").putExtra(Intent.EXTRA_TITLE, "BUPT课表.ics");
        try {
            host.startActivityForResult(picker, EXPORT_CALENDAR);
        } catch (android.content.ActivityNotFoundException unavailable) {
            toast(host, "设备没有可用的文件保存器");
        }
    }

    public static void activityResult(Activity host, int request, int result, Intent data) {
        CourseCenter.onActivityResult(host, request, result, data);
        if (request != EXPORT_CALENDAR || result != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Context app = host.getApplicationContext();
        Uri destination = data.getData();
        new Thread(() -> {
            String resultMessage;
            try {
                String content = LifeSchedule.calendar(Store.load(app), Instant.now());
                try (OutputStream output = app.getContentResolver().openOutputStream(destination, "wt")) {
                    if (output == null) {
                        throw new IOException("No document output stream");
                    }
                    output.write(content.getBytes(StandardCharsets.UTF_8));
                }
                resultMessage = "课表已导出，可在系统日历中导入";
            } catch (IllegalArgumentException e) {
                resultMessage = e.getMessage();
            } catch (IOException | SecurityException e) {
                resultMessage = "无法保存课表文件，请重新选择位置";
            }
            String message = resultMessage;
            host.runOnUiThread(() -> toast(host, message));
        }, "timetable-export").start();
    }

    private static void toast(Activity host, String text) {
        if (!host.isFinishing() && !host.isDestroyed()) {
            Toast.makeText(host, text, Toast.LENGTH_LONG).show();
        }
    }
}
