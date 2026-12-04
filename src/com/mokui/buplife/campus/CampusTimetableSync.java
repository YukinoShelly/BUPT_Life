package com.mokui.buplife.campus;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.mokui.buplife.life.LifeAgenda;
import com.mokui.buplife.life.LifeHub;
import com.mokui.buplife.timetable.data.Store;
import com.mokui.buplife.timetable.model.Timetable;
import com.mokui.buplife.timetable.reminder.ReminderScheduler;
import com.mokui.buplife.timetable.sync.SyncWorker;

import java.lang.ref.WeakReference;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** Connects the mobile教务 personal feed to the existing timetable store. */
public final class CampusTimetableSync {
    private static final String SOURCE = "北邮移动教务 · 个人课表";
    private static final String PREFS = "mobile_personal_timetable";
    private static final String OWNER = "owner";
    private static final String AUTOMATIC = "automatic";
    private static final String LAST_SUCCESS = "last_success";
    private static final String LAST_ATTEMPT = "last_attempt";
    private static final String ATTEMPT_OWNER = "attempt_owner";
    private static final String LAST_ERROR = "last_error";
    private static final String LAST_PARTIAL = "last_partial";
    private static final String ATTEMPT_FORMAT = "attempt_format";
    private static final int READ_FORMAT = 2;
    private static final String WEB_SYNC = "web_sync";
    private static final String STORE_PREFS = "timetable";
    private static final String STORE_DATA = "data";
    private static final long REFRESH_INTERVAL = 12 * 60 * 60_000L;
    private static final long RETRY_INTERVAL = 30 * 60_000L;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm")
            .withZone(ZoneId.of("Asia/Shanghai"));
    private static boolean running;
    private static WeakReference<Activity> foreground = new WeakReference<>(null);

    private CampusTimetableSync() {
    }

    public static String status(Context context) {
        if (running) {
            return "正在读取教务课表…";
        }
        SharedPreferences prefs = settings(context);
        String account = CampusSession.account(context);
        Timetable table = Store.load(context);
        boolean personal = isPersonal(table);
        long success = personal && sameAccount(prefs, account) ? prefs.getLong(LAST_SUCCESS, 0) : 0;
        String last = success > 0 ? "上次同步 " + TIME.format(Instant.ofEpochMilli(success)) : "尚未同步个人课表";
        if (personal && sameAccount(prefs, account) && !prefs.getString(LAST_PARTIAL, "").isEmpty()) {
            last = prefs.getString(LAST_PARTIAL, "");
        }
        String error = account.equals(prefs.getString(ATTEMPT_OWNER, "")) ? prefs.getString(LAST_ERROR, "") : "";
        if (!error.isEmpty()) {
            return last + "\n" + error;
        }
        if (!enabled(prefs)) {
            return last + " · 自动更新已关闭";
        }
        if (hasImportedCourses(table)) {
            return "当前使用本地课表 · 可同步切换至教务课表";
        }
        if (personal && !sameAccount(prefs, account)) {
            return "当前保留先前课表 · 新课表读取成功后更新";
        }
        return last + " · 自动更新已开启";
    }

    public static void open(Activity host, Runnable openWeb) {
        if (!visible(host)) {
            return;
        }
        boolean automatic = enabled(settings(host));
        String status = CampusFlow.accountStatus(host) + "\n" + status(host);
        String[] actions = {CampusSession.token(host).isEmpty() ? "登录并同步个人课表" : "现在同步个人课表",
                automatic ? "关闭自动更新" : "开启自动更新", "切换到原网页同步"};
        new AlertDialog.Builder(host).setTitle("个人教务课表").setMessage(status)
                .setNegativeButton("关闭", null).setNeutralButton("更多", (dialog, button) ->
                        new AlertDialog.Builder(host).setTitle("课表同步操作").setItems(actions, (ignored, which) -> {
                            if (which == 0) {
                                syncNow(host);
                            } else if (which == 1) {
                                settings(host).edit().remove(WEB_SYNC).putBoolean(AUTOMATIC, !automatic).apply();
                                if (!automatic) {
                                    resetAttempt(host);
                                    if (hasImportedCourses(Store.load(host))) {
                                        syncNow(host);
                                    } else {
                                        onForeground(host);
                                    }
                                }
                                toast(host, automatic ? "自动更新已关闭" : "自动更新已开启");
                            } else {
                                settings(host).edit().putBoolean(WEB_SYNC, true).apply();
                                openWeb.run();
                            }
                        }).setNegativeButton("关闭", null).show())
                .setPositiveButton(actions[0], (dialog, button) -> syncNow(host)).show();
    }

    public static void syncNow(Activity host) {
        if (!visible(host)) {
            return;
        }
        String token = CampusSession.token(host);
        if (token.isEmpty()) {
            CampusFlow.connectForTimetable(host, () -> syncNow(host));
            return;
        }
        start(host, token, true);
    }

    public static void onForeground(Activity host) {
        try {
            if (!visible(host)) {
                return;
            }
            foreground = new WeakReference<>(host);
            SharedPreferences prefs = settings(host);
            String account = CampusSession.account(host);
            if (account.isEmpty() || !enabled(prefs) || running) {
                return;
            }
            Timetable table = Store.load(host);
            long success = isPersonal(table) && sameAccount(prefs, account) ? prefs.getLong(LAST_SUCCESS, 0) : 0;
            boolean sameAttempt = account.equals(prefs.getString(ATTEMPT_OWNER, ""))
                    && prefs.getInt(ATTEMPT_FORMAT, 0) == READ_FORMAT;
            long attempt = sameAttempt ? prefs.getLong(LAST_ATTEMPT, 0) : 0;
            String token = CampusSession.token(host);
            if (shouldAutoRead(!token.isEmpty(), hasImportedCourses(table), System.currentTimeMillis(), success, attempt)) {
                start(host, token, false);
            }
        } catch (RuntimeException ignored) {
            // A cache error must not interrupt opening the app.
        }
    }

    static boolean shouldAutoRead(boolean hasSession, boolean hasImportedCourses, long now, long lastSuccess,
                                  long lastAttempt) {
        return hasSession && !hasImportedCourses && due(now, lastSuccess, lastAttempt);
    }

    static boolean canApply(int skippedRows, boolean hasLocalCourses) {
        return skippedRows == 0 || !hasLocalCourses;
    }

    static void resetAttempt(Context context) {
        settings(context).edit().remove(LAST_ATTEMPT).remove(ATTEMPT_OWNER).remove(LAST_ERROR).apply();
    }

    static boolean due(long now, long lastSuccess, long lastAttempt) {
        return elapsed(now, lastSuccess, REFRESH_INTERVAL) && elapsed(now, lastAttempt, RETRY_INTERVAL);
    }

    private static boolean elapsed(long now, long then, long gap) {
        return then <= 0 || then > now || now - then >= gap;
    }

    public static synchronized boolean avoidsLegacyAutoSync(Context context) {
        SharedPreferences prefs = settings(context);
        return running || (enabled(prefs) && isPersonal(Store.load(context)));
    }

    public static synchronized void applyLegacy(Context context, Timetable table) {
        if (!avoidsLegacyAutoSync(context)) {
            SyncWorker.applyLegacyUnchecked(context, table);
        }
    }

    private static synchronized boolean claim() {
        if (running) {
            return false;
        }
        running = true;
        return true;
    }

    private static synchronized void release() {
        running = false;
    }

    private static void start(Activity host, String token, boolean manual) {
        if (!visible(host) || !claim()) {
            if (manual) {
                toast(host, "已在同步个人课表");
            }
            return;
        }
        Context context = host.getApplicationContext();
        WeakReference<Activity> owner = new WeakReference<>(host);
        String account = CampusSession.account(context);
        String previous = savedTable(context);
        Handler main = new Handler(Looper.getMainLooper());
        settings(context).edit().putString(ATTEMPT_OWNER, account).putLong(LAST_ATTEMPT, System.currentTimeMillis())
                .putInt(ATTEMPT_FORMAT, READ_FORMAT).remove(LAST_ERROR).apply();
        AlertDialog progress = manual ? new AlertDialog.Builder(host).setTitle("正在读取个人课表")
                .setMessage("正在读取教务教学周和个人课程安排，请稍候。")
                .setNegativeButton("关闭提示", null).show() : null;
        new Thread(() -> {
            PersonalTimetable.Result loaded = null;
            Exception failure = null;
            try {
                loaded = PersonalTimetable.fetchResult(token);
            } catch (Exception error) {
                failure = error;
            }
            PersonalTimetable.Result result = loaded;
            Exception error = failure;
            main.post(() -> finish(owner.get(), context, token, account, previous, manual, progress, result, error));
        }, "personal-jwgl-timetable").start();
    }

    private static void finish(Activity host, Context context, String token, String account, String previous,
                               boolean manual, AlertDialog progress, PersonalTimetable.Result result, Exception failure) {
        try {
            if (visible(host) && progress != null && progress.isShowing()) {
                progress.dismiss();
            }
            if (failure != null) {
                onFailure(host, context, token, manual, failure);
                return;
            }
            if (!manual && !enabled(settings(context))) {
                return;
            }
            if (!save(context, token, account, previous, result, host, manual)) {
                return;
            }
            String notice = result.skippedRows == 0 ? "个人课表已同步" : partialStatus(result);
            try {
                ReminderScheduler.refresh(context);
            } catch (RuntimeException ignored) {
                notice += "，上课提醒暂未更新";
            }
            Activity active = foreground.get();
            if (!visible(active)) {
                active = host;
            }
            if (visible(active)) {
                LifeHub.refreshTimetable(active);
                LifeAgenda.refreshView(active);
                if (manual) {
                    toast(active, notice);
                }
            }
        } catch (RuntimeException error) {
            if (account.equals(CampusSession.account(context))) {
                recordError(context, account, "暂时无法更新课表，请稍后重试");
            }
            if (manual && visible(host)) {
                toast(host, "暂时无法完成课表更新，请稍后重试");
            }
        } finally {
            release();
            Activity active = foreground.get();
            if (visible(active) && !token.equals(CampusSession.token(context)) && CampusFlow.hasSession(context)) {
                onForeground(active);
            }
        }
    }

    private static boolean save(Context context, String token, String account, String previous,
                                PersonalTimetable.Result result, Activity host, boolean manual) {
        synchronized (CampusSession.class) {
            if (!token.equals(CampusSession.token(context)) || !account.equals(CampusSession.account(context))) {
                if (manual) toast(host, "移动教务账号已变化，请重新同步");
                return false;
            }
            if (!previous.equals(savedTable(context))) {
                showSyncIssue(context, host, account, manual, "同步期间本地课表已变更，请重新同步。");
                return false;
            }
            Timetable before = Store.load(context);
            if (!canApply(result.skippedRows, before != null && !before.courses.isEmpty())) {
                showSyncIssue(context, host, account, manual, "已保留当前课表。" + result.detail);
                return false;
            }
            SharedPreferences prefs = settings(context);
            Timetable table = result.table;
            table.sourceName = SOURCE;
            if (table.student == null || table.student.isEmpty()) {
                table.student = CampusSession.displayName(context);
            }
            Store.save(context, table);
            Timetable written = Store.load(context);
            if (!isPersonal(written) || !table.startDate.equals(written.startDate)
                    || table.weekCount != written.weekCount || table.courses.size() != written.courses.size()) {
                context.getSharedPreferences(STORE_PREFS, Context.MODE_PRIVATE).edit().putString(STORE_DATA, previous).apply();
                showSyncIssue(context, host, account, manual, "读取成功，但本机暂时无法保存课表。");
                return false;
            }
            SharedPreferences.Editor editor = prefs.edit().putString(OWNER, account).remove(WEB_SYNC).remove(LAST_ERROR);
            if (result.skippedRows == 0) {
                editor.remove(LAST_PARTIAL).putLong(LAST_SUCCESS, System.currentTimeMillis());
            } else {
                editor.remove(LAST_SUCCESS).putString(LAST_PARTIAL, partialStatus(result));
            }
            editor.apply();
            return true;
        }
    }

    private static String partialStatus(PersonalTimetable.Result result) {
        return "已同步可读取的课程。" + result.detail;
    }

    private static void showSyncIssue(Context context, Activity host, String account, boolean manual, String reason) {
        recordError(context, account, reason);
        if (manual && visible(host)) {
            new AlertDialog.Builder(host).setTitle("个人课表未更新").setMessage(reason)
                    .setPositiveButton("关闭", null).show();
        }
    }

    private static void onFailure(Activity host, Context context, String token, boolean manual, Exception failure) {
        CampusClient.Failure network = failure instanceof CampusClient.Failure
                ? (CampusClient.Failure) failure : null;
        if (!token.equals(CampusSession.token(context))) {
            return;
        }
        String account = CampusSession.account(context);
        if (network != null && network.needsLogin) {
            CampusSession.expire(context, token);
            recordError(context, account, "移动教务会话已失效，重新登录后可同步");
            if (manual && visible(host)) {
                new AlertDialog.Builder(host).setTitle("移动教务登录已失效")
                        .setMessage("本地课表已保留。登录后可重新同步个人课表。")
                        .setNegativeButton("关闭", null)
                        .setPositiveButton("重新登录", (dialog, button) ->
                                CampusFlow.connectForTimetable(host, () -> syncNow(host)))
                        .show();
            }
        } else {
            String reason = network != null || failure instanceof PersonalTimetable.ParseFailure
                    ? failure.getMessage() : "处理学校课表时遇到异常，请稍后重试。";
            recordError(context, account, "同步失败 · " + reason);
            if (manual && visible(host)) {
                Timetable local = Store.load(context);
                String message = local != null && !local.courses.isEmpty() ? reason + "\n本地课表已保留。" : reason;
                new AlertDialog.Builder(host).setTitle("个人课表同步失败").setMessage(message)
                        .setPositiveButton("关闭", null).show();
            }
        }
    }

    private static void recordError(Context context, String account, String error) {
        settings(context).edit().putString(ATTEMPT_OWNER, account).putString(LAST_ERROR, error).apply();
    }

    private static boolean isPersonal(Timetable table) {
        return table != null && SOURCE.equals(table.sourceName);
    }

    private static boolean hasImportedCourses(Timetable table) {
        return table != null && !isPersonal(table) && !table.courses.isEmpty();
    }

    private static boolean sameAccount(SharedPreferences prefs, String account) {
        return !account.isEmpty() && account.equals(prefs.getString(OWNER, ""));
    }

    private static boolean enabled(SharedPreferences prefs) {
        return !prefs.getBoolean(WEB_SYNC, false) && prefs.getBoolean(AUTOMATIC, true);
    }

    private static String savedTable(Context context) {
        return context.getSharedPreferences(STORE_PREFS, Context.MODE_PRIVATE).getString(STORE_DATA, "");
    }

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static boolean visible(Activity host) {
        return host != null && !host.isDestroyed() && !host.isFinishing();
    }

    private static void toast(Activity host, String text) {
        if (visible(host)) {
            Toast.makeText(host, text, Toast.LENGTH_SHORT).show();
        }
    }
}
