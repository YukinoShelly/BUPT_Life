package com.mokui.buplife.homework;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.text.InputFilter;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/** Course catalog, assignment history and reviewed submission on the UI thread. */
public final class CourseCenter {
    private static final int REQUEST_ATTACHMENT = 0x6201;
    private static final int REQUEST_DOWNLOAD = 0x6203;
    private static final int MAX_ATTACHMENTS = 5;
    private static final long MAX_DOWNLOAD = 100L * 1024 * 1024;
    private static final String PORTAL = "https://ucloud.bupt.edu.cn/";
    private static CourseCenter current;
    private static boolean submissionRunning;

    private final Activity host;
    private UcloudSessionClient.Session session;
    private AlertDialog dialog;
    private AlertDialog progress;
    private Thread worker;
    private boolean sending;
    private Draft draft;
    private UcloudSessionClient.Assignment downloadAssignment;
    private CourseData.Resource downloadResource;
    private Runnable reopenAfterDownloadLogin;

    private CourseCenter(Activity host) {
        this.host = host;
        session = UcloudSessionClient.session(host);
    }

    public static void open(Activity host, String courseName) {
        CourseCenter center = start(host, () -> open(host, courseName));
        if (center != null) {
            center.loadCourses(courseName);
        }
    }

    public static void openAssignment(Activity host, String title, String assignmentId) {
        CourseCenter center = start(host, () -> openAssignment(host, title, assignmentId));
        if (center != null) {
            center.loadAssignment(title, assignmentId, null);
        }
    }

    private static CourseCenter start(Activity host, Runnable afterLogin) {
        if (host.isFinishing() || host.isDestroyed()) {
            return null;
        }
        if (submissionRunning) {
            Toast.makeText(host, "正在提交，请等待教学云返回结果", Toast.LENGTH_SHORT).show();
            return null;
        }
        if (!UcloudSessionClient.hasSession(host)) {
            promptLogin(host, "通过北邮统一认证登录，登录状态会保存在本机。", afterLogin);
            return null;
        }
        if (current != null) {
            current.close();
        }
        current = new CourseCenter(host);
        return current;
    }

    private static void promptLogin(Activity host, String message, Runnable afterLogin) {
        new AlertDialog.Builder(host).setTitle("登录教学云")
                .setMessage(message)
                .setNegativeButton("取消", null)
                .setPositiveButton("去登录", (ignored, which) -> UcloudAccess.reauthenticate(host, afterLogin))
                .show();
    }

    public static void destroy(Activity host) {
        if (current != null && current.host == host) {
            current.close();
        }
    }

    private void loadCourses(String requestedName) {
        run("读取本学期课程", false, version -> UcloudSessionClient.courses(host.getApplicationContext(), version),
                courses -> {
                    List<CourseData.Course> matches = new ArrayList<>();
                    if (requestedName != null && !requestedName.trim().isEmpty()) {
                        String key = CourseData.titleKey(requestedName);
                        for (CourseData.Course course : courses) {
                            if (key.equals(CourseData.titleKey(course.name))) {
                                matches.add(course);
                            }
                        }
                    }
                    if (matches.size() == 1) {
                        loadWorks(matches.get(0), courses);
                    } else {
                        showCatalog(matches.isEmpty() ? courses : matches,
                                matches.size() > 1 ? "请选择教学云课程" : "本学期课程");
                    }
                }, () -> loadCourses(requestedName));
    }

    private void showCatalog(List<CourseData.Course> courses, String title) {
        if (courses.isEmpty()) {
            showMessage(title, "教学云没有返回当前课程。");
            return;
        }
        String[] labels = new String[courses.size()];
        for (int i = 0; i < labels.length; i++) {
            CourseData.Course course = courses.get(i);
            labels[i] = course.name + optional(" · ", course.teachers);
        }
        replace(new AlertDialog.Builder(host).setTitle(title)
                .setItems(labels, (ignored, i) -> loadWorks(courses.get(i), courses))
                .setNegativeButton("关闭", null).create());
    }

    private void loadWorks(CourseData.Course course, List<CourseData.Course> catalog) {
        run("读取课程作业", false,
                version -> UcloudSessionClient.courseWorks(host.getApplicationContext(), version, course.id),
                works -> showWorks(course, catalog, works, CourseData.UNKNOWN), () -> loadWorks(course, catalog));
    }

    private void showWorks(CourseData.Course course, List<CourseData.Course> catalog,
                           List<CourseData.Work> works, int filter) {
        List<CourseData.Work> visible = new ArrayList<>();
        int submitted = 0;
        int pending = 0;
        for (CourseData.Work item : works) {
            if (item.status == CourseData.SUBMITTED) {
                submitted++;
            } else if (item.status == CourseData.NOT_SUBMITTED) {
                pending++;
            }
            if (filter == CourseData.UNKNOWN || item.status == filter) {
                visible.add(item);
            }
        }
        visible.sort((left, right) -> {
            String a = left.due.isEmpty() ? "\uffff" : left.due;
            String b = right.due.isEmpty() ? "\uffff" : right.due;
            return a.compareTo(b);
        });
        String subtitle = "已提交 " + submitted + " · 未提交 " + pending;
        int unknown = works.size() - submitted - pending;
        if (unknown > 0) {
            subtitle += " · 待确认 " + unknown;
        }
        if (!course.teachers.isEmpty()) {
            subtitle = course.teachers + "\n" + subtitle;
        }
        String[] labels = new String[visible.size() + 1];
        labels[0] = subtitle;
        for (int i = 0; i < visible.size(); i++) {
            CourseData.Work item = visible.get(i);
            labels[i + 1] = item.statusLabel() + " · " + item.title + optional("\n", item.chapter)
                    + optional("\n截止 ", item.due) + optional("\n提交 ", item.submittedAt);
        }
        replace(new AlertDialog.Builder(host).setTitle(course.name)
                .setItems(labels, (ignored, i) -> {
                    if (i == 0) {
                        showWorks(course, catalog, works, filter);
                    } else {
                        CourseData.Work selected = visible.get(i - 1);
                        loadAssignment(selected.title, selected.id, () -> loadWorks(course, catalog));
                    }
                })
                .setNeutralButton("筛选", (ignored, which) -> selectFilter(course, catalog, works))
                .setNegativeButton("课程列表", (ignored, which) -> showCatalog(catalog, "本学期课程"))
                .setPositiveButton("刷新", (ignored, which) -> loadWorks(course, catalog)).create());
    }

    private void selectFilter(CourseData.Course course, List<CourseData.Course> catalog, List<CourseData.Work> works) {
        int[] filters = {CourseData.UNKNOWN, CourseData.NOT_SUBMITTED, CourseData.SUBMITTED};
        String[] labels = {"全部", "未提交", "已提交"};
        replace(new AlertDialog.Builder(host).setTitle("按提交状态筛选")
                .setItems(labels, (ignored, i) -> showWorks(course, catalog, works, filters[i]))
                .setNegativeButton("返回", (ignored, which) -> showWorks(course, catalog, works, CourseData.UNKNOWN))
                .create());
    }

    private void loadAssignment(String title, String id, Runnable back) {
        run("读取教学云作业详情", false, version -> UcloudSessionClient.assignment(host.getApplicationContext(), version, id),
                assignment -> showAssignment(title, assignment, back), () -> loadAssignment(title, id, back));
    }

    private void showAssignment(String title, UcloudSessionClient.Assignment assignment, Runnable back) {
        String heading = assignment.title.isEmpty() ? title : assignment.title;
        AlertDialog.Builder builder = new AlertDialog.Builder(host)
                .setTitle(heading == null || heading.isEmpty() ? "教学云作业" : heading)
                .setMessage(assignment.text)
                .setNegativeButton(back == null ? "关闭" : "返回课程", (ignored, which) -> {
                    if (back != null) {
                        back.run();
                    }
                });
        if (!assignment.attachments.isEmpty()) {
            builder.setNeutralButton("附件", (ignored, which) -> showAttachments(heading, assignment, back));
        }
        if (assignment.canSubmit) {
            builder.setPositiveButton("填写提交", (ignored, which) ->
                    editSubmission(new Draft(heading, assignment, back)));
        }
        replace(builder.create());
    }

    private void showAttachments(String title, UcloudSessionClient.Assignment assignment, Runnable back) {
        String[] names = new String[assignment.attachments.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = assignment.attachments.get(i).name;
        }
        replace(new AlertDialog.Builder(host).setTitle("题目附件")
                .setItems(names, (ignored, i) -> {
                    CourseData.Resource selected = assignment.attachments.get(i);
                    showAttachments(title, assignment, back);
                    Runnable reopen = () -> loadAssignment(title, assignment.id, back);
                    new AlertDialog.Builder(host).setTitle(selected.name)
                            .setItems(new String[]{"预览", "下载原文件"}, (choice, action) -> {
                                if (action == 0) {
                                    run("读取附件预览地址", false, version -> UcloudSessionClient.attachmentPreview(
                                            host.getApplicationContext(), assignment, selected), this::openLink, reopen);
                                } else {
                                    chooseDownloadLocation(assignment, selected, reopen);
                                }
                            }).setNegativeButton("取消", null).show();
                })
                .setNegativeButton("返回作业", (ignored, which) -> showAssignment(title, assignment, back))
                .setPositiveButton("打开教学云", (ignored, which) -> openLink(URI.create(PORTAL))).create());
    }

    private void openLink(URI link) {
        Intent browser = new Intent(Intent.ACTION_VIEW, Uri.parse(link.toString()));
        browser.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            host.startActivity(browser);
        } catch (android.content.ActivityNotFoundException absent) {
            showMessage("无法打开链接", "请安装可打开 HTTPS 链接的浏览器。");
        }
    }

    private void chooseDownloadLocation(UcloudSessionClient.Assignment assignment, CourseData.Resource resource,
                                        Runnable reopen) {
        Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream")
                .putExtra(Intent.EXTRA_TITLE, resource.name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_"));
        downloadAssignment = assignment;
        downloadResource = resource;
        reopenAfterDownloadLogin = reopen;
        try {
            host.startActivityForResult(picker, REQUEST_DOWNLOAD);
        } catch (android.content.ActivityNotFoundException unavailable) {
            downloadAssignment = null;
            downloadResource = null;
            reopenAfterDownloadLogin = null;
            showMessage("无法保存附件", "系统文件选择器不可用。");
        }
    }

    private void saveDownload(int result, Intent data) {
        UcloudSessionClient.Assignment assignment = downloadAssignment;
        CourseData.Resource resource = downloadResource;
        Runnable reopen = reopenAfterDownloadLogin;
        downloadAssignment = null;
        downloadResource = null;
        reopenAfterDownloadLogin = null;
        Uri destination = data == null ? null : data.getData();
        if (result != Activity.RESULT_OK || destination == null || assignment == null || resource == null
                || !ContentResolver.SCHEME_CONTENT.equals(destination.getScheme())) {
            return;
        }
        run("下载附件", false, version -> {
            URI link = UcloudSessionClient.attachmentDownload(host.getApplicationContext(), assignment, resource);
            File temp = File.createTempFile("bupt-download-", ".tmp", host.getCacheDir());
            try {
                AttachmentTransfer.download(link, temp, MAX_DOWNLOAD);
                UcloudSessionClient.checkActive(version);
                try (InputStream input = new FileInputStream(temp);
                     OutputStream output = host.getContentResolver().openOutputStream(destination, "wt")) {
                    if (output == null) {
                        throw new IOException("Document output unavailable");
                    }
                    AttachmentTransfer.copy(input, output, MAX_DOWNLOAD);
                }
            } catch (IOException failure) {
                throw new LocalFileFailure("无法保存原文件。请检查网络、保存位置或从教学云网页打开附件。");
            } finally {
                temp.delete();
            }
            return resource.name;
        }, file -> Toast.makeText(host, "已保存 " + file, Toast.LENGTH_LONG).show(), reopen);
    }

    private void editSubmission(Draft value) {
        draft = value;
        LinearLayout form = new LinearLayout(host);
        form.setOrientation(LinearLayout.VERTICAL);
        int inset = dp(20);
        form.setPadding(inset, 0, inset, 0);
        EditText content = new EditText(host);
        content.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20000)});
        content.setHint("输入作业内容");
        content.setMinLines(3);
        content.setMaxLines(8);
        content.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        content.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        content.setText(value.content);
        form.addView(content);
        LinearLayout files = new LinearLayout(host);
        files.setOrientation(LinearLayout.VERTICAL);
        form.addView(files);
        Button pick = new Button(host);
        pick.setText("选择本机附件");
        form.addView(pick);
        value.files = files;
        value.pick = pick;
        paintAttachments(value);
        pick.setOnClickListener(ignored -> pickAttachment(value));
        AlertDialog editor = new AlertDialog.Builder(host)
                .setTitle("填写作业")
                .setView(form)
                .setNegativeButton("返回详情", (ignored, which) -> {
                    draft = null;
                    showAssignment(value.title, value.assignment, value.back);
                })
                .setPositiveButton("预览提交", null).create();
        replace(editor);
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(ignored -> {
            value.content = content.getText().toString().trim();
            if (value.content.isEmpty() && value.attachments.isEmpty()) {
                content.setError("请填写内容或选择附件");
                return;
            }
            reviewSubmission(value);
        });
    }

    private void paintAttachments(Draft value) {
        if (value.files == null || value.pick == null) {
            return;
        }
        value.files.removeAllViews();
        for (LocalAttachment item : value.attachments) {
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            TextView name = new TextView(host);
            name.setText(item.name + (item.id.isEmpty() ? "" : "（已上传）"));
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            Button remove = new Button(host);
            remove.setText("移除");
            remove.setOnClickListener(ignored -> {
                value.attachments.remove(item);
                paintAttachments(value);
            });
            row.addView(remove);
            value.files.addView(row);
        }
        value.pick.setEnabled(value.attachments.size() < MAX_ATTACHMENTS && !value.pickerPending);
    }

    private void pickAttachment(Draft value) {
        if (value.pickerPending || value.attachments.size() >= MAX_ATTACHMENTS) {
            return;
        }
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        picker.setType("*/*");
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        value.pickerPending = true;
        paintAttachments(value);
        try {
            host.startActivityForResult(picker, REQUEST_ATTACHMENT);
        } catch (android.content.ActivityNotFoundException absent) {
            value.pickerPending = false;
            paintAttachments(value);
            showMessage("无法打开文件选择器", "系统文件选择器不可用。");
        }
    }

    public static void onActivityResult(Activity host, int request, int result, Intent data) {
        if (current == null || current.host != host) {
            return;
        }
        if (request == REQUEST_ATTACHMENT && current.draft != null) {
            current.attachSelected(result, data);
        } else if (request == REQUEST_DOWNLOAD) {
            current.saveDownload(result, data);
        }
    }

    private void attachSelected(int result, Intent data) {
        Draft value = draft;
        if (!value.pickerPending) {
            return;
        }
        value.pickerPending = false;
        paintAttachments(value);
        Uri uri = data == null ? null : data.getData();
        if (result != Activity.RESULT_OK || uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())
                || value.attachments.size() >= MAX_ATTACHMENTS) {
            return;
        }
        for (LocalAttachment item : value.attachments) {
            if (uri.equals(item.uri)) {
                return;
            }
        }
        run("读取所选文件", false, version -> describeFile(uri), selected -> {
            if (draft == value) {
                value.attachments.add(selected);
                paintAttachments(value);
            }
        });
    }

    private LocalAttachment describeFile(Uri uri) throws IOException {
        ContentResolver resolver = host.getContentResolver();
        String name = "作业附件";
        long size = -1;
        String[] columns = {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        try (Cursor cursor = resolver.query(uri, columns, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                    name = cursor.getString(nameIndex);
                }
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    size = cursor.getLong(sizeIndex);
                }
            }
        }
        if (size == 0 || size > UcloudSessionClient.MAX_ATTACHMENT_BYTES) {
            throw new LocalFileFailure("文件为空或超过 100 MB 上限。");
        }
        return new LocalAttachment(uri, name == null ? "作业附件" : name, resolver.getType(uri));
    }

    private void reviewSubmission(Draft value) {
        StringBuilder summary = new StringBuilder("作业：").append(value.title).append("\n");
        summary.append("提交账号：").append(value.assignment.accountName.isEmpty()
                ? "当前教学云账号" : value.assignment.accountName).append('\n');
        if (!value.content.isEmpty()) {
            summary.append("\n提交内容\n").append(value.content).append('\n');
        }
        if (!value.attachments.isEmpty()) {
            summary.append("\n附件\n");
            for (LocalAttachment item : value.attachments) {
                summary.append("• ").append(item.name).append('\n');
            }
        }
        replace(new AlertDialog.Builder(host).setTitle("确认提交到教学云")
                .setMessage(summary)
                .setNegativeButton("继续编辑", (ignored, which) -> editSubmission(value))
                .setPositiveButton("确认提交", (ignored, which) -> send(value)).create());
    }

    private void send(Draft value) {
        run("上传并提交作业", true, version -> {
            UcloudSessionClient.checkSubmission(host.getApplicationContext(), value.assignment);
            List<String> uploaded = new ArrayList<>();
            for (LocalAttachment item : value.attachments) {
                if (item.id.isEmpty()) {
                    File staged = stageFile(item);
                    try {
                        item.id = UcloudSessionClient.upload(host.getApplicationContext(), value.assignment,
                                staged, item.name, item.mime);
                    } finally {
                        // Only this private cache file was created by the submission job.
                        staged.delete();
                    }
                }
                uploaded.add(item.id);
            }
            return UcloudSessionClient.submit(host.getApplicationContext(), value.assignment, value.content, uploaded);
        }, result -> showSubmissionResult(value, result), () -> reopenDraft(value));
    }

    private void reopenDraft(Draft value) {
        if (draft != value) {
            return;
        }
        String id = value.assignment.id;
        run("重新核对教学云作业", false, version -> UcloudSessionClient.assignment(host.getApplicationContext(), version, id), latest -> {
            if (!value.assignment.accountId.equals(latest.accountId)) {
                discardPreviousAccount();
                return;
            }
            if (latest.canSubmit) {
                value.assignment = latest;
                editSubmission(value);
            } else {
                draft = null;
                showAssignment(value.title, latest, value.back);
            }
        }, () -> reopenDraft(value));
    }

    private void discardPreviousAccount() {
        draft = null;
        close();
        Toast.makeText(host, "教学云账号已更改，请重新选择课程和作业", Toast.LENGTH_LONG).show();
        open(host, null);
    }

    private File stageFile(LocalAttachment item) throws IOException {
        File file = File.createTempFile("bupt-upload-", ".tmp", host.getCacheDir());
        boolean completed = false;
        try {
            try (InputStream input = host.getContentResolver().openInputStream(item.uri);
                 FileOutputStream output = new FileOutputStream(file)) {
                if (input == null) {
                    throw new LocalFileFailure("无法读取所选文件。");
                }
                byte[] buffer = new byte[8192];
                long total = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new IOException("已取消文件读取。");
                    }
                    total += count;
                    if (total > UcloudSessionClient.MAX_ATTACHMENT_BYTES) {
                        throw new LocalFileFailure("文件超过 100 MB 上限。");
                    }
                    output.write(buffer, 0, count);
                }
                if (total == 0) {
                    throw new LocalFileFailure("所选文件为空。");
                }
            }
            completed = true;
            return file;
        } finally {
            if (!completed) {
                file.delete();
            }
        }
    }

    private void showSubmissionResult(Draft value, UcloudSessionClient.SubmissionResult result) {
        if (result == UcloudSessionClient.SubmissionResult.UNCONFIRMED) {
            AlertDialog pending = new AlertDialog.Builder(host).setTitle("提交结果待核对")
                    .setMessage("暂时无法确认是否提交成功。草稿仍在当前作业窗口。请先核对教学云的提交状态。")
                    .setNegativeButton("关闭", (ignored, which) -> draft = null)
                    .setPositiveButton("核对提交状态", null).create();
            pending.setOnCancelListener(ignored -> draft = null);
            pending.setOnShowListener(ignored -> pending.getButton(AlertDialog.BUTTON_POSITIVE)
                    .setOnClickListener(view -> reopenDraft(value)));
            replace(pending);
            return;
        }
        draft = null;
        String message = result == UcloudSessionClient.SubmissionResult.VERIFIED
                ? "教学云状态已更新为「已提交」。"
                : "教学云已接收提交请求，状态尚未确认。请刷新详情或到教学云网页核对。";
        replace(new AlertDialog.Builder(host).setTitle("提交结果").setMessage(message)
                .setNegativeButton("关闭", null)
                .setPositiveButton("刷新详情", (ignored, which) ->
                        loadAssignment(value.title, value.assignment.id, value.back)).create());
    }

    private <T> void run(String title, boolean mutation, Task<T> task, Result<T> result) {
        run(title, mutation, task, result, null);
    }

    private <T> void run(String title, boolean mutation, Task<T> task, Result<T> result, Runnable afterLogin) {
        if (!visible() || worker != null) {
            return;
        }
        long version = session.version;
        sending = mutation;
        if (mutation) {
            submissionRunning = true;
        }
        AlertDialog wait = new AlertDialog.Builder(host)
                .setTitle(title).setMessage("请稍候…").setCancelable(!mutation).create();
        wait.setOnCancelListener(ignored -> {
            Thread previous = worker;
            worker = null;
            progress = null;
            if (previous != null) {
                previous.interrupt();
            }
        });
        progress = wait;
        worker = new Thread(() -> {
            Thread caller = Thread.currentThread();
            try {
                UcloudSessionClient.checkActive(version);
                T data = task.run(version);
                host.runOnUiThread(() -> {
                    if (finish(caller, mutation, version)) {
                        result.show(data);
                    }
                });
            } catch (Exception failure) {
                String reason = failure instanceof UcloudSessionClient.Failure || failure instanceof LocalFileFailure
                        ? failure.getMessage() : "无法完成操作，请稍后重试。";
                boolean needsLogin = failure instanceof UcloudSessionClient.Failure
                        && ((UcloudSessionClient.Failure) failure).needsLogin;
                host.runOnUiThread(() -> {
                    if (finish(caller, mutation, version)) {
                        if (mutation && draft != null) {
                            editSubmission(draft);
                        }
                        if (needsLogin) {
                            promptLogin(host, reason, () -> continueAfterLogin(afterLogin));
                        } else {
                            showMessage(title + "失败", reason);
                        }
                    }
                });
            }
        }, mutation ? "ucloud-submit" : "ucloud-course-read");
        wait.show();
        worker.start();
    }

    private void continueAfterLogin(Runnable afterLogin) {
        if (!visible()) {
            return;
        }
        UcloudSessionClient.Session updated = UcloudSessionClient.session(host);
        if (session.accountId.isEmpty() || !session.accountId.equals(updated.accountId)) {
            discardPreviousAccount();
        } else {
            session = updated;
            if (afterLogin != null) {
                afterLogin.run();
            }
        }
    }

    private boolean finish(Thread caller, boolean mutation, long version) {
        if (mutation) {
            submissionRunning = false;
        }
        if (worker != caller || !visible()) {
            return false;
        }
        worker = null;
        sending = false;
        if (progress != null) {
            progress.dismiss();
            progress = null;
        }
        if (version != UcloudSessionClient.currentVersion()) {
            close();
            Toast.makeText(host, "教学云登录状态已更改，请重新打开课程或作业", Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    private boolean visible() {
        return current == this && !host.isFinishing() && !host.isDestroyed();
    }

    private void close() {
        current = null;
        if (worker != null && !sending) {
            worker.interrupt();
        }
        if (progress != null) {
            progress.dismiss();
        }
        if (dialog != null) {
            dialog.dismiss();
        }
    }

    private void replace(AlertDialog next) {
        if (visible()) {
            if (dialog != null) {
                dialog.dismiss();
            }
            dialog = next;
            next.show();
        }
    }

    private void showMessage(String title, String content) {
        if (visible()) {
            new AlertDialog.Builder(host).setTitle(title).setMessage(content)
                    .setPositiveButton("知道了", null).show();
        }
    }

    private int dp(int value) {
        return Math.round(value * host.getResources().getDisplayMetrics().density);
    }

    private static String optional(String prefix, String value) {
        return value.isEmpty() ? "" : prefix + value;
    }

    private static final class Draft {
        final String title;
        UcloudSessionClient.Assignment assignment;
        final Runnable back;
        final List<LocalAttachment> attachments = new ArrayList<>();
        String content = "";
        LinearLayout files;
        Button pick;
        boolean pickerPending;

        Draft(String title, UcloudSessionClient.Assignment assignment, Runnable back) {
            this.title = title;
            this.assignment = assignment;
            this.back = back;
        }
    }

    private static final class LocalAttachment {
        final Uri uri;
        final String name;
        final String mime;
        String id = "";

        LocalAttachment(Uri uri, String name, String mime) {
            this.uri = uri;
            this.name = name;
            this.mime = mime;
        }
    }

    private interface Task<T> {
        T run(long version) throws Exception;
    }

    private static final class LocalFileFailure extends IOException {
        LocalFileFailure(String message) {
            super(message);
        }
    }

    private interface Result<T> {
        void show(T result);
    }
}
