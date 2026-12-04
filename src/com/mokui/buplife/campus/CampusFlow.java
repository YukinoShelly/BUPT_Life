package com.mokui.buplife.campus;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.InputType;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;

import com.mokui.buplife.life.LifeAgenda;
import com.mokui.buplife.life.LifeHub;
import com.mokui.buplife.timetable.data.Store;
import com.mokui.buplife.timetable.model.Timetable;
import com.mokui.buplife.timetable.reminder.ReminderScheduler;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public final class CampusFlow {
    private static final ZoneId CAMPUS_TIME = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm");
    private static final String[] CAMPUSES = {"西土城校区", "沙河校区"};
    private static final String[] CAMPUS_IDS = {"01", "04"};

    private CampusFlow() {
    }

    public static void open(Activity host) {
        if (!visible(host)) {
            return;
        }
        String[] actions = {"考试安排", "今日空教室", "学期成绩", "校准教学周", "移动教务账号", "个人教务课表"};
        new AlertDialog.Builder(host).setTitle("校园教务").setItems(actions, (dialog, which) -> {
            switch (which) {
                case 0: openExams(host); break;
                case 1: openClassrooms(host, null, null); break;
                case 2: openGrades(host); break;
                case 3: openTeachingWeeks(host); break;
                case 4: openAccount(host); break;
                case 5: LifeHub.openTimetableSync(host); break;
                default: break;
            }
        }).setNegativeButton("关闭", null).show();
    }

    public static boolean hasSession(Context context) {
        return !CampusSession.token(context).isEmpty();
    }

    public static String accountStatus(Context context) {
        String account = CampusSession.account(context);
        String name = CampusSession.displayName(context);
        if (account.isEmpty()) {
            return hasSession(context) ? "已连接移动教务" : "未登录";
        }
        String identity = name.isEmpty() ? account : name + " · " + account;
        return (hasSession(context) ? "已连接 · " : "会话已失效 · ") + identity;
    }

    public static List<CampusExam> cachedExams(Context context) {
        return CampusSession.cachedExams(context);
    }

    public static void openAccount(Activity host) {
        if (!visible(host)) {
            return;
        }
        boolean loggedIn = hasSession(host);
        String name = CampusSession.displayName(host);
        AlertDialog.Builder account = new AlertDialog.Builder(host).setTitle("移动教务账号")
                .setMessage(loggedIn ? (name.isEmpty() ? "已连接移动教务。" : "已登录 · " + name)
                        : "登录后可同步个人课表，并查询考试、空教室、成绩和教学周。")
                .setNegativeButton("关闭", null)
                .setPositiveButton(loggedIn ? "重新登录" : "登录",
                        (dialog, which) -> requestLogin(host, false, () -> toast(host, "移动教务已连接")));
        if (!CampusSession.account(host).isEmpty()) {
            account.setNeutralButton("退出登录", (dialog, which) -> {
                CampusSession.signOut(host);
                toast(host, "已退出移动教务");
            });
        }
        account.show();
    }

    public static void openExams(Activity host) {
        if (!visible(host)) {
            return;
        }
        List<CampusExam> exams = cachedExams(host);
        long updated = CampusSession.examsUpdated(host);
        if (updated == 0) {
            syncExams(host);
            return;
        }
        StringBuilder schedule = new StringBuilder("上次同步 ")
                .append(Instant.ofEpochMilli(updated).atZone(CAMPUS_TIME).format(DATE_TIME)).append('\n');
        if (exams.isEmpty()) {
            schedule.append("\n本次未查到考试安排。");
        }
        for (CampusExam exam : exams) {
            schedule.append("\n").append(exam.title).append('\n');
            if (exam.date != null || exam.start != null) {
                if (exam.date != null) {
                    schedule.append(exam.date).append(' ');
                }
                if (exam.start != null) {
                    schedule.append(exam.start);
                }
                if (exam.end != null) {
                    schedule.append("–").append(exam.end);
                }
                schedule.append('\n');
            } else if (!exam.timeLabel.isEmpty()) {
                schedule.append(exam.timeLabel).append('\n');
            } else {
                schedule.append("时间待定\n");
            }
            appendField(schedule, "地点", exam.location);
            appendField(schedule, "座位", exam.seat);
        }
        new AlertDialog.Builder(host).setTitle("考试安排").setMessage(schedule.toString().trim())
                .setNegativeButton("关闭", null).setPositiveButton("同步", (dialog, which) -> syncExams(host))
                .show();
    }

    private static void syncExams(Activity host) {
        withToken(host, "正在同步考试", CampusFlow::syncExams,
                token -> CampusData.exams(CampusClient.exams(token)), (token, exams) -> {
                    try {
                        if (!CampusSession.saveExams(host, token, exams)) {
                            message(host, "考试同步未保存", "账号状态已更改，或设备暂时无法保存考试数据。");
                            return;
                        }
                    } catch (JSONException failure) {
                        message(host, "考试同步未保存", "教务返回的数据无法保存。");
                        return;
                    }
                    try {
                        LifeAgenda.importExams(host, exams);
                        LifeAgenda.refreshView(host);
                        openExams(host);
                    } catch (RuntimeException failure) {
                        new AlertDialog.Builder(host).setTitle("考试已同步")
                                .setMessage("考试列表已保存。日程或提醒更新失败，可以稍后重新同步。")
                                .setPositiveButton("查看考试", (dialog, which) -> openExams(host)).show();
                    }
                });
    }

    public static void openClassrooms(Activity host, LocalTime from, LocalTime to) {
        if (!visible(host)) {
            return;
        }
        new AlertDialog.Builder(host).setTitle("查看今日空教室")
                .setItems(CAMPUSES, (dialog, which) -> lookupClassrooms(host, which, from, to))
                .setNegativeButton("关闭", null).show();
    }

    private static void lookupClassrooms(Activity host, int campus, LocalTime from, LocalTime to) {
        LocalDate day = LocalDate.now(CAMPUS_TIME);
        withToken(host, "正在查询空教室", owner -> lookupClassrooms(owner, campus, from, to),
                token -> CampusData.slots(CampusClient.classrooms(token, CAMPUS_IDS[campus])), (token, slots) -> {
                    if (!day.equals(LocalDate.now(CAMPUS_TIME))) {
                        message(host, "日期已变更", "请重新查询今天的空教室。");
                        return;
                    }
                    classroomSlots(host, campus, day, slots, from, to);
                });
    }

    private static void classroomSlots(Activity host, int campus, LocalDate day, List<CampusData.Slot> slots,
                                       LocalTime from, LocalTime to) {
        if (slots.isEmpty()) {
            message(host, "今日空教室", CAMPUSES[campus] + "暂无可显示的分时段结果。");
            return;
        }
        List<CampusData.Slot> overlaps = CampusData.overlapping(slots, from, to);
        String title = CAMPUSES[campus] + " · " + day;
        List<String> labels = new ArrayList<>();
        if (!overlaps.isEmpty()) {
            labels.add("空档 " + from + "–" + to + " · 查看共同空闲教室");
        }
        for (CampusData.Slot slot : slots) {
            labels.add((slot.name + " " + slot.time).trim() + " · " + slot.rooms.size() + " 间");
        }
        new AlertDialog.Builder(host).setTitle(title).setItems(labels.toArray(new String[0]), (dialog, which) -> {
            if (which == 0 && !overlaps.isEmpty()) {
                classroomRooms(host, "对应节次均空闲的教室", day, CampusData.sharedRooms(overlaps), from, to);
            } else {
                CampusData.Slot slot = slots.get(which - (overlaps.isEmpty() ? 0 : 1));
                classroomRooms(host, (slot.name + " " + slot.time).trim(), day, new ArrayList<>(slot.rooms), slot.start, slot.end);
            }
        }).setNegativeButton("关闭", null).show();
    }

    private static void classroomRooms(Activity host, String title, LocalDate day, List<String> rooms,
                                       LocalTime from, LocalTime to) {
        if (rooms.isEmpty()) {
            message(host, title, "该时段暂无可显示的空教室。");
            return;
        }
        new AlertDialog.Builder(host).setTitle(title).setItems(rooms.toArray(new String[0]), (dialog, which) -> {
            String room = rooms.get(which);
            AlertDialog.Builder detail = new AlertDialog.Builder(host).setTitle(room)
                    .setMessage("教务课表空闲结果 · " + day + (from == null || to == null ? "" : " " + from + "–" + to))
                    .setNegativeButton("关闭", null);
            if (day.equals(LocalDate.now(CAMPUS_TIME)) && from != null && to != null && to.isAfter(from)) {
                detail.setPositiveButton("加入自习日程", (choice, index) -> {
                    try {
                        long id = LifeAgenda.addPersonalBlock(host, "自习", day, from, to, room, 10);
                        if (id > 0) {
                            LifeAgenda.refreshView(host);
                            toast(host, "已加入日程");
                        } else {
                            message(host, "自习日程未保存", "请稍后重试。");
                        }
                    } catch (RuntimeException error) {
                        message(host, "自习日程未保存", "请稍后重试。");
                    }
                });
            }
            detail.show();
        }).setNegativeButton("关闭", null).show();
    }

    public static void openGrades(Activity host) {
        withToken(host, "正在读取学期", CampusFlow::openGrades,
                token -> CampusClient.schoolTerm(token), (token, response) -> {
                    Timetable current = Store.load(host);
                    List<String> terms = CampusData.terms(response, current == null ? "" : current.term);
                    List<String> labels = new ArrayList<>();
                    labels.add("教务默认学期");
                    labels.addAll(terms);
                    labels.add("输入其他学期");
                    new AlertDialog.Builder(host).setTitle("学期成绩").setItems(labels.toArray(new String[0]), (dialog, which) -> {
                        if (which == 0) {
                            showGrades(host, "");
                        } else if (which <= terms.size()) {
                            showGrades(host, terms.get(which - 1));
                        } else {
                            otherTerm(host);
                        }
                    }).setNegativeButton("关闭", null).show();
                });
    }

    private static void otherTerm(Activity host) {
        EditText input = new EditText(host);
        input.setSingleLine();
        input.setHint("例如 2026-2027-1");
        AlertDialog builder = new AlertDialog.Builder(host).setTitle("输入学期").setView(input)
                .setNegativeButton("取消", null).setPositiveButton("查询", null).create();
        builder.show();
        builder.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String term = input.getText().toString().trim();
            if (!term.matches("20\\d{2}-20\\d{2}-[1-3]")) {
                input.setError("格式为 2026-2027-1");
                return;
            }
            builder.dismiss();
            showGrades(host, term);
        });
    }

    private static void showGrades(Activity host, String term) {
        withToken(host, "正在查询成绩", owner -> showGrades(owner, term),
                token -> CampusData.grades(CampusClient.grades(token, term)), (token, grades) -> {
                    Set<String> requested = new LinkedHashSet<>();
                    CampusData.addTerms(requested, grades.term);
                    if (!term.isEmpty() && !requested.isEmpty() && !requested.contains(term)) {
                        message(host, "学期成绩", "教务返回的学期与查询学期不一致。");
                        return;
                    }
                    StringBuilder details = new StringBuilder();
                    appendField(details, "教务返回学期", grades.term);
                    appendField(details, "学期绩点", grades.gpa);
                    for (CampusData.Grade course : grades.courses) {
                        details.append('\n').append(course.title).append('\n');
                        appendField(details, "成绩", course.grade);
                        appendField(details, "学分", course.credits);
                        appendField(details, "绩点", course.gpa);
                    }
                    message(host, "学期成绩" + (term.isEmpty() ? "" : " · " + term),
                            details.length() == 0 ? "教务暂无可显示的成绩。" : details.toString().trim());
                });
    }

    public static void openTeachingWeeks(Activity host) {
        if (!visible(host)) {
            return;
        }
        Timetable stored = Store.load(host);
        if (stored == null || stored.courses.isEmpty()) {
            message(host, "校准教学周", "请先在课表页同步或导入本学期课表。");
            return;
        }
        withToken(host, "正在读取教务周次", CampusFlow::openTeachingWeeks, token -> {
            Set<Integer> weeks = CampusData.weeks(CampusClient.weeks(token));
            return CampusData.firstAvailableAnchor(weeks, week -> CampusClient.timetable(token, week));
        }, (token, anchor) -> confirmAnchor(host, token, stored, anchor));
    }

    private static void confirmAnchor(Activity host, String token, Timetable whenOpened, CampusData.TermAnchor anchor) {
        Set<String> upstream = new LinkedHashSet<>();
        Set<String> local = new LinkedHashSet<>();
        CampusData.addTerms(upstream, anchor.term);
        CampusData.addTerms(local, whenOpened.term);
        if (!upstream.isEmpty() && !local.isEmpty() && !upstream.equals(local)) {
            message(host, "校准教学周", "当前课表与教务返回的学期不一致，请先切换到本学期课表。");
            return;
        }
        String confirmation = "当前周一起点 " + whenOpened.startDate + "，共 " + whenOpened.weekCount + " 周。\n"
                + "教务周一起点 " + anchor.monday + "，共 " + anchor.weekCount + " 周。"
                + (upstream.isEmpty() ? "\n请核对这个日期属于当前课表学期。" : "");
        new AlertDialog.Builder(host).setTitle("应用教务教学周").setMessage(confirmation)
                .setNegativeButton("取消", null).setPositiveButton("应用", (dialog, which) -> {
                    if (!token.equals(CampusSession.token(host))) {
                        message(host, "移动教务账号已变化", "请重新查询教学周。");
                        return;
                    }
                    Timetable current = Store.load(host);
                    if (current == null || current.courses.isEmpty() || !java.util.Objects.equals(current.term, whenOpened.term)
                            || !java.util.Objects.equals(current.startDate, whenOpened.startDate)
                            || !java.util.Objects.equals(current.sourceName, whenOpened.sourceName)
                            || current.weekCount != whenOpened.weekCount) {
                        message(host, "课表已变更", "请重新打开校准教学周。");
                        return;
                    }
                    current.startDate = anchor.monday.toString();
                    current.weekCount = anchor.weekCount;
                    Store.save(host, current);
                    ReminderScheduler.refresh(host);
                    LifeHub.refreshTimetable(host);
                    LifeAgenda.refreshView(host);
                    toast(host, "已应用教务教学周");
                }).show();
    }

    private static void requestLogin(Activity host, boolean captcha, Runnable onLogin) {
        requestLogin(host, captcha, "", "", onLogin);
    }

    static void connectForTimetable(Activity host, Runnable onLogin) {
        requestLogin(host, false, onLogin);
    }

    private static void requestLogin(Activity host, boolean captcha, String suppliedChallenge,
                                     String suppliedImage, Runnable onLogin) {
        if (!visible(host)) {
            return;
        }
        LinearLayout form = new LinearLayout(host);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (20 * host.getResources().getDisplayMetrics().density);
        form.setPadding(padding, 0, padding, 0);
        EditText id = input(host, "学号", InputType.TYPE_CLASS_TEXT);
        EditText password = input(host, "教务密码", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText captchaData = input(host, "学校验证码凭据", InputType.TYPE_CLASS_TEXT);
        EditText captchaText = input(host, "验证码文字", InputType.TYPE_CLASS_TEXT);
        form.addView(id);
        form.addView(password);
        if (captcha) {
            if (suppliedChallenge.isEmpty()) {
                form.addView(captchaData);
            }
            Bitmap bitmap = captchaBitmap(suppliedImage);
            if (bitmap != null) {
                ImageView image = new ImageView(host);
                image.setImageBitmap(bitmap);
                image.setAdjustViewBounds(true);
                image.setMaxHeight(padding * 5);
                image.setContentDescription("学校验证码图片");
                form.addView(image);
            }
            form.addView(captchaText);
        }
        ScrollView scroll = new ScrollView(host);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(host).setTitle("登录北邮移动教务")
                .setMessage(captcha ? "按学校验证页面提供的信息填写。" : "使用自己的教务账号连接学校服务。")
                .setView(scroll).setNegativeButton("取消", null).setPositiveButton("登录", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(ignored -> {
            String account = id.getText().toString().trim();
            String secret = password.getText().toString();
            String challenge = suppliedChallenge.isEmpty() ? captchaData.getText().toString().trim() : suppliedChallenge;
            String answer = captchaText.getText().toString().trim();
            if (account.isEmpty()) {
                id.setError("请输入学号");
                return;
            }
            if (secret.isEmpty()) {
                password.setError("请输入教务密码");
                return;
            }
            if (captcha && (challenge.isEmpty() || answer.isEmpty())) {
                captchaText.setError("请填写学校验证码和对应凭据");
                return;
            }
            password.setText("");
            dialog.dismiss();
            run(host, "正在连接移动教务", () -> CampusClient.login(account, secret, challenge, answer), response -> {
                JSONObject data = response.optJSONObject("data");
                String token = CampusData.value(data, "token");
                if (token.isEmpty()) {
                    message(host, "移动教务登录", "学校没有返回可使用的会话。");
                    return;
                }
                try {
                    CampusSession.save(host, account, CampusData.value(data, "name", "studentName"), token);
                } catch (GeneralSecurityException | IOException | IllegalStateException error) {
                    message(host, "移动教务登录", "设备暂时无法安全保存学校会话。");
                    return;
                }
                CampusTimetableSync.resetAttempt(host);
                onLogin.run();
                CampusTimetableSync.onForeground(host);
            }, failure -> {
                if (failure instanceof CampusClient.Failure && ((CampusClient.Failure) failure).captcha) {
                    CampusClient.Failure challengeResult = (CampusClient.Failure) failure;
                    requestLogin(host, true, challengeResult.captchaData, challengeResult.captchaImage, onLogin);
                } else {
                    message(host, "移动教务登录", readable(failure));
                }
            });
        });
    }

    private static Bitmap captchaBitmap(String source) {
        if (source.isEmpty() || source.length() > 350_000) {
            return null;
        }
        String encoded = source;
        if (source.startsWith("data:image/")) {
            int marker = source.indexOf(";base64,");
            if (marker < 0) {
                return null;
            }
            encoded = source.substring(marker + 8);
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(encoded);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outWidth > 1024 || bounds.outHeight <= 0 || bounds.outHeight > 1024) {
                return null;
            }
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (IllegalArgumentException error) {
            return null;
        }
    }

    private static EditText input(Activity host, String hint, int type) {
        EditText field = new EditText(host);
        field.setSingleLine();
        field.setInputType(type);
        field.setHint(hint);
        field.setSaveEnabled(false);
        return field;
    }

    private interface Route {
        void open(Activity owner);
    }

    private interface TokenTask<T> {
        T run(String token) throws Exception;
    }

    private interface TokenResult<T> {
        void show(String token, T result);
    }

    private interface Job<T> {
        T run() throws Exception;
    }

    private interface Result<T> {
        void show(T value);
    }

    private static <T> void withToken(Activity host, String title, Route retry, TokenTask<T> task,
                                      TokenResult<T> completed) {
        if (!visible(host)) {
            return;
        }
        String token = CampusSession.token(host);
        if (token.isEmpty()) {
            requestLogin(host, false, () -> retry.open(host));
            return;
        }
        run(host, title, () -> task.run(token), result -> {
            if (token.equals(CampusSession.token(host))) {
                completed.show(token, result);
            } else {
                toast(host, "移动教务账号已变更，请重新查询");
            }
        }, failure -> {
            if (!token.equals(CampusSession.token(host))) {
                return;
            }
            if (failure instanceof CampusClient.Failure && ((CampusClient.Failure) failure).needsLogin) {
                CampusSession.expire(host, token);
                new AlertDialog.Builder(host).setTitle("移动教务会话已失效")
                        .setNegativeButton("取消", null).setPositiveButton("重新登录",
                                (dialog, which) -> requestLogin(host, false, () -> retry.open(host))).show();
            } else {
                message(host, "移动教务查询", readable(failure));
            }
        });
    }

    private static <T> void run(Activity host, String title, Job<T> job, Result<T> done, Result<Exception> failed) {
        if (!visible(host)) {
            return;
        }
        AlertDialog wait = new AlertDialog.Builder(host).setTitle(title).setMessage("请稍候…")
                .setNegativeButton("取消", null).create();
        AtomicBoolean cancelled = new AtomicBoolean();
        Thread worker = new Thread(() -> {
            try {
                T result = job.run();
                host.runOnUiThread(() -> finish(host, wait, cancelled, () -> done.show(result)));
            } catch (Exception error) {
                host.runOnUiThread(() -> finish(host, wait, cancelled, () -> failed.show(error)));
            }
        }, "mobile-jwgl");
        wait.setOnDismissListener(dialog -> {
            if (cancelled.compareAndSet(false, true)) {
                worker.interrupt();
            }
        });
        wait.show();
        worker.start();
    }

    private static void finish(Activity host, AlertDialog wait, AtomicBoolean cancelled, Runnable show) {
        if (visible(host) && cancelled.compareAndSet(false, true)) {
            wait.dismiss();
            show.run();
        }
    }

    private static void appendField(StringBuilder target, String label, String value) {
        if (!value.isEmpty()) {
            target.append(label).append(' ').append(value).append('\n');
        }
    }

    private static String readable(Exception failure) {
        if (failure instanceof CampusClient.Failure) {
            return failure.getMessage();
        }
        return "学校返回的数据无法用于本次查询。";
    }

    private static boolean visible(Activity host) {
        return host != null && !host.isFinishing() && !host.isDestroyed();
    }

    private static void message(Activity host, String title, String content) {
        if (visible(host)) {
            new AlertDialog.Builder(host).setTitle(title).setMessage(content)
                    .setPositiveButton("关闭", null).show();
        }
    }

    private static void toast(Activity host, String content) {
        Toast.makeText(host, content, Toast.LENGTH_SHORT).show();
    }
}
