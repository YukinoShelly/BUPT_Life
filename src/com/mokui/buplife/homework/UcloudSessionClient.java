package com.mokui.buplife.homework;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.Html;
import android.util.JsonReader;
import android.util.JsonToken;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLException;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Teaching Cloud session exchange and course operations for the recovered homework module. */
final class UcloudSessionClient {
    private static final String API = "https://apiucloud.bupt.edu.cn";
    private static final String PORTAL = "https://ucloud.bupt.edu.cn/";
    private static final String TOKEN = "/ykt-basics/oauth/token";
    private static final String AUTHORIZATION = "Basic cG9ydGFsOnBvcnRhbF9zZWNyZXQ=";
    private static final String STUDENT_IDENTITY = "JS005:1528800428957896705";
    private static final ZoneId CAMPUS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT);
    private static final long EXPIRES_SKEW_MS = 60_000L;
    private static final int MAX_RESPONSE_BYTES = 8 * 1024 * 1024;
    static final long MAX_ATTACHMENT_BYTES = 100L * 1024 * 1024;
    private static final int PAGE_SIZE = 100;
    private static final int MAX_PAGES = 20;
    private static final Object SESSION_LOCK = new Object();
    private static final Object REFRESH_LOCK = new Object();
    private static long sessionVersion;

    private UcloudSessionClient() {
    }

    static final class Failure extends Exception {
        final boolean needsLogin;

        private Failure(String message, boolean needsLogin) {
            super(message);
            this.needsLogin = needsLogin;
        }
    }

    static final class Detail {
        final String text;

        private Detail(String text) {
            this.text = text;
        }
    }

    static final class Assignment {
        final long version;
        final String id;
        final String accountId;
        final String accountName;
        final String title;
        final String text;
        final int status;
        final boolean canSubmit;
        final List<CourseData.Resource> attachments;

        Assignment(long version, String id, JSONObject detail, HomeworkAccount.Token account) {
            this.version = version;
            this.id = id;
            accountId = clean(account.userId);
            accountName = firstNonempty(account.realName, account.userName);
            title = CourseData.text(detail, "assignmentTitle", "title");
            text = detailText(detail);
            status = CourseData.submissionStatus(detail);
            canSubmit = !accountId.isEmpty() && CourseData.canSubmit(detail, CourseData.campusNow());
            attachments = CourseData.attachments(detail);
        }
    }

    enum SubmissionResult {
        VERIFIED, ACCEPTED, UNCONFIRMED
    }

    static void signIn(Context context, String ticket) throws Failure {
        if (ticket == null || !ticket.startsWith("ST-") || ticket.length() > 4096
                || !ticket.matches("ST-[A-Za-z0-9._~-]+")) {
            throw new Failure("统一认证未返回可用的登录凭据，请重新登录。", true);
        }
        long version;
        synchronized (SESSION_LOCK) {
            version = ++sessionVersion;
        }
        String form = "ticket=" + encode(ticket) + "&grant_type=third";
        Response response = request(TOKEN, "", false, "application/x-www-form-urlencoded", form);
        JSONObject initial = tokenResponse(response, "教学云登录", true);
        HomeworkAccount.Token bootstrap = parseToken(initial, new HomeworkAccount.Token());
        if (bootstrap.refresh.isEmpty()) {
            throw new Failure("教学云未返回完整的登录会话，请重试。", false);
        }
        bootstrap.roleId = studentRole(bootstrap.refresh);
        HomeworkAccount.Token scoped = exchangeRefresh(bootstrap);
        if (scoped.userId.isEmpty()) {
            throw new Failure("教学云未返回用户编号，请重试。", false);
        }

        synchronized (SESSION_LOCK) {
            checkActive(version);
            saveSession(context, scoped);
            ++sessionVersion;
        }
    }

    static List<Homework> sync(Context context, Runnable beforeListRequest) throws Failure {
        return fetchHomework(context, currentVersion(), beforeListRequest);
    }

    static Detail detail(Context context, long version, String assignmentId) throws Failure {
        return new Detail(detailText(assignmentData(context, version, assignmentId)));
    }

    static List<CourseData.Course> courses(Context context, long version) throws Failure {
        Map<String, CourseData.Course> result = new LinkedHashMap<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            JSONObject data = read(context, version,
                    "/ykt-site/site/list/student/current?size=" + PAGE_SIZE + "&current=" + page
                            + "&siteRoleCode=2&userId=", true, "读取教学云课程");
            JSONArray records = pageRecords(data, "课程列表");
            for (CourseData.Course item : CourseData.courses(records)) {
                result.put(item.id, item);
            }
            if (lastPage(data, page, records.length())) {
                return new ArrayList<>(result.values());
            }
        }
        throw new Failure("课程列表超出本次可读取页数。", false);
    }

    static List<CourseData.Work> courseWorks(Context context, long version, String courseId) throws Failure {
        Map<String, CourseData.Work> result = new LinkedHashMap<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            JSONObject form = jsonObject("siteId", courseId, "current", page, "size", PAGE_SIZE);
            JSONObject data = requireData(readResponse(context, version, "/ykt-site/work/student/list",
                    false, form.toString(), "读取课程作业"), "读取课程作业");
            JSONArray records = pageRecords(data, "课程作业列表");
            for (CourseData.Work item : CourseData.works(records)) {
                result.put(item.id, item);
            }
            if (lastPage(data, page, records.length())) {
                return new ArrayList<>(result.values());
            }
        }
        throw new Failure("课程作业超出本次可读取页数。", false);
    }

    private static JSONArray pageRecords(JSONObject data, String label) throws Failure {
        JSONArray records = data.optJSONArray("records");
        if (records == null) {
            if (data.optInt("total", -1) == 0) {
                return new JSONArray();
            }
            throw new Failure("教学云返回的" + label + "格式有变化。", false);
        }
        return records;
    }

    private static boolean lastPage(JSONObject data, int page, int records) {
        int pages = data.optInt("pages", 0);
        int total = data.optInt("total", -1);
        if (pages > 0) {
            return page >= pages;
        }
        return total >= 0 ? (long) page * PAGE_SIZE >= total : records < PAGE_SIZE;
    }

    static Assignment assignment(Context context, long version, String assignmentId) throws Failure {
        JSONObject data = assignmentData(context, version, assignmentId);
        if (CourseData.submissionStatus(data) == CourseData.SUBMITTED) {
            try {
                JSONObject submission = read(context, version,
                        "/ykt-site/work/submit-view?assignmentId=" + encode(assignmentId),
                        false, "读取提交记录");
                mergeBlankField(data, submission, "submitTime");
                mergeBlankField(data, submission, "assignmentComment");
                mergeBlankField(data, submission, "assignmentScore");
            } catch (Failure unavailable) {
                // Assignment detail stays useful on courses that omit the separate submission view.
                synchronized (SESSION_LOCK) {
                    checkActive(version);
                }
            }
        }
        HomeworkAccount.Token account;
        synchronized (SESSION_LOCK) {
            checkActive(version);
            account = HomeworkAccount.token(context);
        }
        return new Assignment(version, assignmentId, data, account);
    }

    private static void mergeBlankField(JSONObject target, JSONObject from, String field) throws Failure {
        String value = CourseData.text(from, field);
        if (CourseData.text(target, field).isEmpty() && !value.isEmpty()) {
            try {
                target.put(field, value);
            } catch (JSONException impossible) {
                throw new Failure("教学云提交记录无法解析。", false);
            }
        }
    }

    private static JSONObject assignmentData(Context context, long version, String assignmentId) throws Failure {
        if (assignmentId == null || assignmentId.trim().isEmpty()) {
            throw new Failure("这条作业没有教学云编号。", false);
        }
        return read(context, version, "/ykt-site/work/detail?assignmentId=" + encode(assignmentId.trim()),
                false, "读取作业详情");
    }

    static URI attachmentPreview(Context context, Assignment assignment, CourseData.Resource resource)
            throws Failure {
        String preview = "";
        try {
            JSONObject response = request("/blade-source/resource/preview-url?resourceId=" + encode(resource.id),
                    "", false, null, null).checked("读取附件预览地址");
            preview = CourseData.text(response.optJSONObject("data"), "previewUrl");
        } catch (Failure unavailable) {
            synchronized (SESSION_LOCK) {
                checkActive(assignment.version);
            }
        }
        synchronized (SESSION_LOCK) {
            checkActive(assignment.version);
        }
        URI link = CourseData.schoolAttachmentUri(preview);
        if (link == null) {
            return attachmentDownload(context, assignment, resource);
        }
        return link;
    }

    static URI attachmentDownload(Context context, Assignment assignment, CourseData.Resource resource)
            throws Failure {
        JSONArray items = readResponse(context, assignment.version,
                "/blade-source/resource/list/byId?resourceIds=" + encode(resource.id),
                false, null, "读取附件信息").optJSONArray("data");
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (resource.id.equals(CourseData.text(item, "id", "storageId", "resourceId"))) {
                URI link = CourseData.originalAttachmentUri(item);
                if (link != null) {
                    return link;
                }
            }
        }
        throw new Failure("教学云未提供可用的北邮原文件地址，请在教学云网页打开该附件。", false);
    }

    static void checkSubmission(Context context, Assignment assignment) throws Failure {
        checkSubmissionAccount(requireAccess(context, assignment.version), assignment);
        JSONObject data = assignmentData(context, assignment.version, assignment.id);
        if (!CourseData.canSubmit(data, CourseData.campusNow())) {
            throw new Failure("平台当前未开放此作业的个人提交，请刷新作业状态。", false);
        }
    }

    static String upload(Context context, Assignment assignment, File file, String name, String mime)
            throws Failure {
        long size = file.length();
        if (!file.isFile() || size <= 0 || size > MAX_ATTACHMENT_BYTES) {
            throw new Failure("附件为空或超过 100 MB 上限。", false);
        }
        HomeworkAccount.Token token = requireAccess(context, assignment.version);
        checkSubmissionAccount(token, assignment);
        if (clean(token.userId).isEmpty() || !token.userId.matches("[A-Za-z0-9_-]+")) {
            throw new Failure("教学云会话缺少可用的用户编号。", true);
        }
        String boundary = "----BuptLife" + UUID.randomUUID();
        String filename = name.replaceAll("[\\x00-\\x1F\\x7F\\\\\"]", "_");
        String media = mime != null && mime.matches("[A-Za-z0-9!#$&^_.+-]+/[A-Za-z0-9!#$&^_.+-]+")
                ? mime : "application/octet-stream";
        byte[] header = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + filename + "\"\r\nContent-Type: " + media + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        StringBuilder ending = new StringBuilder("\r\n");
        appendPart(ending, boundary, "userId", token.userId);
        appendPart(ending, boundary, "bizType", "3");
        byte[] footer = ending.append("--").append(boundary).append("--\r\n")
                .toString().getBytes(StandardCharsets.UTF_8);
        synchronized (SESSION_LOCK) {
            checkActive(assignment.version);
        }
        Response response = requestBody("/blade-source/resource/upload/biz", token.access, true,
                "multipart/form-data; boundary=" + boundary, header.length + size + footer.length, output -> {
                    output.write(header);
                    try (InputStream input = new FileInputStream(file)) {
                        byte[] buffer = new byte[8192];
                        int read;
                        while ((read = input.read(buffer)) != -1) {
                            checkInterrupted();
                            output.write(buffer, 0, read);
                        }
                    }
                    output.write(footer);
                });
        synchronized (SESSION_LOCK) {
            checkActive(assignment.version);
        }
        if (response.unauthorized()) {
            throw new Failure("上传期间教学云登录已过期，请查看平台状态后重新登录。", true);
        }
        JSONObject result = response.checked("上传附件");
        String id = CourseData.text(result.optJSONObject("data"), "resourceId", "id");
        if (id.isEmpty() && result.optJSONObject("data") == null) {
            id = CourseData.text(result, "data");
        }
        if (id.isEmpty() || id.length() > 200 || !id.matches("[A-Za-z0-9._~-]+")) {
            throw new Failure("教学云未返回可用的附件编号，请先在网页查看上传状态。", false);
        }
        return id;
    }

    static SubmissionResult submit(Context context, Assignment assignment, String content, List<String> resources)
            throws Failure {
        checkSubmission(context, assignment);
        HomeworkAccount.Token token = requireAccess(context, assignment.version);
        checkSubmissionAccount(token, assignment);
        if (clean(token.userId).isEmpty() || (content.trim().isEmpty() && resources.isEmpty())) {
            throw new Failure("提交需要作业文字或附件，以及有效的教学云会话。", false);
        }
        JSONObject form = jsonObject("assignmentId", assignment.id, "assignmentType", 0,
                "assignmentContent", content, "attachmentIds", new JSONArray(resources),
                "userId", token.userId, "groupId", "", "commitId", "");
        synchronized (SESSION_LOCK) {
            checkActive(assignment.version);
        }
        boolean accepted = false;
        try {
            Response response = request("/ykt-site/work/submit", token.access, true, "application/json", form.toString());
            accepted = response.checked("提交作业").optBoolean("success", false);
        } catch (Failure rejectedOrLost) {
            // A missing or transport-failed response can still mean the school received the write.
            // The write is never sent twice. Read the platform status before offering another attempt.
        }
        try {
            JSONObject latest = assignmentData(context, assignment.version, assignment.id);
            if (CourseData.submissionStatus(latest) == CourseData.SUBMITTED) {
                return SubmissionResult.VERIFIED;
            }
        } catch (Failure unavailable) {
            synchronized (SESSION_LOCK) {
                checkActive(assignment.version);
            }
        }
        return accepted ? SubmissionResult.ACCEPTED : SubmissionResult.UNCONFIRMED;
    }

    private static void checkSubmissionAccount(HomeworkAccount.Token token, Assignment assignment) throws Failure {
        if (assignment.accountId.isEmpty() || !assignment.accountId.equals(clean(token.userId))) {
            throw new Failure("教学云账号已更改，请在当前账号重新打开作业。", false);
        }
    }

    private static JSONObject jsonObject(Object... values) throws Failure {
        JSONObject body = new JSONObject();
        try {
            for (int i = 0; i < values.length; i += 2) {
                body.put((String) values[i], values[i + 1]);
            }
        } catch (JSONException malformed) {
            throw new Failure("教学云请求参数格式异常。", false);
        }
        return body;
    }

    static boolean hasSession(Context context) {
        synchronized (SESSION_LOCK) {
            HomeworkAccount.Token token = HomeworkAccount.token(context);
            return !clean(token.refresh).isEmpty() || isAccessValid(token);
        }
    }

    static boolean needsSignInAgain(Context context) {
        synchronized (SESSION_LOCK) {
            HomeworkAccount.Token token = HomeworkAccount.token(context);
            return accountPreferences(context).getBoolean("session_expired", false)
                    || (!clean(token.access).isEmpty() && !isAccessValid(token));
        }
    }

    static void signOut(Context context) {
        synchronized (SESSION_LOCK) {
            ++sessionVersion;
            accountPreferences(context).edit().clear().apply();
        }
    }

    static String accountName(Context context) {
        synchronized (SESSION_LOCK) {
            HomeworkAccount.Token token = HomeworkAccount.token(context);
            return firstNonempty(token.realName, token.userName);
        }
    }

    static final class Session {
        final long version;
        final String accountId;

        Session(long version, String accountId) {
            this.version = version;
            this.accountId = accountId;
        }
    }

    static Session session(Context context) {
        synchronized (SESSION_LOCK) {
            return new Session(sessionVersion, clean(HomeworkAccount.token(context).userId));
        }
    }

    static long currentVersion() {
        synchronized (SESSION_LOCK) {
            return sessionVersion;
        }
    }

    static void checkActive(long version) throws Failure {
        checkInterrupted();
        if (version != currentVersion()) {
            throw new Failure("登录状态已更改，请重试。", false);
        }
    }

    private static void checkInterrupted() throws Failure {
        if (Thread.currentThread().isInterrupted()) {
            throw new Failure("教学云请求已取消。", false);
        }
    }

    private static List<Homework> fetchHomework(Context context, long version, Runnable beforeListRequest)
            throws Failure {
        String action = "读取未完成作业";
        JSONObject data = requireData(readResponse(context, version, "/ykt-site/site/student/undone?userId=",
                true, null, action, beforeListRequest), action);
        JSONArray items = data.optJSONArray("undoneList");
        if (items == null && data.optInt("undoneNum", -1) != 0) {
            throw new Failure("教学云返回的未完成列表格式有变化。", false);
        }
        List<Homework> result = new ArrayList<>();
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String title = text(item, "activityName", "assignmentTitle", "title");
            if (title.isEmpty()) {
                continue;
            }
            Homework homework = new Homework();
            homework.title = title;
            JSONObject course = item.optJSONObject("courseInfo");
            homework.course = firstNonempty(text(item, "siteName", "courseName", "className"),
                    text(course, "name", "siteName"));
            homework.ext = text(item, "activityId", "assignmentId", "id");
            homework.source = "ucloud";
            homework.status = Homework.TODO;
            int type = item.optInt("type", 3);
            switch (type) {
                case 2:
                    homework.note = "问卷";
                    break;
                case 3:
                    homework.note = "";
                    break;
                case 4:
                    homework.note = "测验";
                    break;
                default:
                    homework.note = "类型" + type;
            }
            String deadline = text(item, "endTime", "assignmentEndTime");
            LocalDateTime dateTime = dateTime(deadline);
            if (dateTime != null) {
                homework.due = dateTime.toLocalDate();
                homework.dueTime = dateTime.format(TIME);
            } else if (deadline.length() == 10) {
                try {
                    homework.due = LocalDate.parse(deadline);
                } catch (DateTimeParseException ignored) {
                    // Leave the deadline unset when the platform date is unusable.
                }
            }
            result.add(homework);
        }
        return result;
    }

    private static JSONObject read(Context context, long version, String path, boolean addUserId,
                                   String action) throws Failure {
        return requireData(readResponse(context, version, path, addUserId, null, action), action);
    }

    private static JSONObject requireData(JSONObject response, String action) throws Failure {
        JSONObject data = response.optJSONObject("data");
        if (data == null) {
            throw new Failure(action + "失败，教学云未返回所需数据。", false);
        }
        return data;
    }

    private static JSONObject readResponse(Context context, long version, String path, boolean addUserId,
                                           String body, String action) throws Failure {
        return readResponse(context, version, path, addUserId, body, action, null);
    }

    private static JSONObject readResponse(Context context, long version, String path, boolean addUserId,
                                           String body, String action, Runnable beforeRequest) throws Failure {
        HomeworkAccount.Token token;
        synchronized (SESSION_LOCK) {
            checkActive(version);
            token = HomeworkAccount.token(context);
        }
        boolean refreshed = !isAccessValid(token);
        if (refreshed) {
            token = refresh(context, version, token);
        }
        Response response = requestRead(path, addUserId, token, body, beforeRequest);
        if (response.unauthorized() && !refreshed) {
            token = refresh(context, version, token);
            response = requestRead(path, addUserId, token, body, null);
        }
        synchronized (SESSION_LOCK) {
            checkActive(version);
            if (response.unauthorized()) {
                clearRejectedSession(context, token);
                throw new Failure("教学云拒绝了本次读取，请重新登录后重试。", true);
            }
        }
        return response.checked(action);
    }

    private static Response requestRead(String path, boolean addUserId, HomeworkAccount.Token token, String body,
                                        Runnable beforeRequest) throws Failure {
        if (addUserId && clean(token.userId).isEmpty()) {
            throw new Failure("登录会话缺少教学云用户编号，请重新登录。", true);
        }
        String url = addUserId ? path + encode(token.userId) : path;
        if (beforeRequest != null) {
            beforeRequest.run();
        }
        return request(url, token.access, true, "application/json; charset=UTF-8", body);
    }

    private static HomeworkAccount.Token requireAccess(Context context, long version) throws Failure {
        HomeworkAccount.Token token;
        synchronized (SESSION_LOCK) {
            checkActive(version);
            token = HomeworkAccount.token(context);
        }
        return isAccessValid(token) ? token : refresh(context, version, token);
    }

    private static boolean isAccessValid(HomeworkAccount.Token token) {
        return !clean(token.access).isEmpty()
                && token.expiresAt > System.currentTimeMillis() + EXPIRES_SKEW_MS;
    }

    private static HomeworkAccount.Token refresh(Context context, long version,
                                                HomeworkAccount.Token previous) throws Failure {
        synchronized (REFRESH_LOCK) {
            HomeworkAccount.Token current;
            synchronized (SESSION_LOCK) {
                checkActive(version);
                current = HomeworkAccount.token(context);
            }
            if (isAccessValid(current) && !clean(current.access).equals(clean(previous.access))) {
                return current;
            }
            if (clean(current.refresh).isEmpty()) {
                synchronized (SESSION_LOCK) {
                    checkActive(version);
                    clearRejectedSession(context, current);
                }
                throw new Failure("请先登录北邮教学云。", true);
            }

            HomeworkAccount.Token updated;
            try {
                updated = exchangeRefresh(current);
                if (!clean(current.userId).isEmpty() && !clean(current.userId).equals(updated.userId)) {
                    throw new Failure("续期返回了不同的教学云账号，请重新登录。", true);
                }
            } catch (Failure failure) {
                if (failure.needsLogin) {
                    synchronized (SESSION_LOCK) {
                        checkActive(version);
                        clearRejectedSession(context, current);
                    }
                }
                throw failure;
            }
            synchronized (SESSION_LOCK) {
                checkActive(version);
                if (!sameCredentials(HomeworkAccount.token(context), current)) {
                    throw new Failure("教学云登录已失效，请重新登录。", true);
                }
                saveSession(context, updated);
                return updated;
            }
        }
    }

    // Called with SESSION_LOCK held. A completed refresh may have replaced the rejected credential.
    private static void clearRejectedSession(Context context, HomeworkAccount.Token rejected) {
        if (sameCredentials(HomeworkAccount.token(context), rejected)) {
            HomeworkAccount.clearToken(context);
            if (!clean(rejected.access).isEmpty() || !clean(rejected.refresh).isEmpty()) {
                accountPreferences(context).edit().putBoolean("session_expired", true).apply();
            }
        }
    }

    private static boolean sameCredentials(HomeworkAccount.Token current, HomeworkAccount.Token previous) {
        return clean(current.access).equals(clean(previous.access))
                && clean(current.refresh).equals(clean(previous.refresh));
    }

    private static String studentRole(String refreshToken) throws Failure {
        Response response = request("/ykt-basics/userroledomaindept/listByUserId",
                refreshToken, false, null, null);
        if (response.unauthorized()) {
            throw new Failure("本次统一认证会话已失效，请重新登录。", true);
        }
        JSONArray roles = response.checked("读取教学云角色").optJSONArray("data");
        String fallback = "";
        for (int i = 0; roles != null && i < roles.length(); i++) {
            JSONObject role = roles.optJSONObject(i);
            String id = text(role, "id");
            if (id.isEmpty()) {
                continue;
            }
            String name = text(role, "roleName");
            String code = text(role, "roleCode");
            if (name.contains("学生") || name.equalsIgnoreCase("student") || "JS005".equals(code)) {
                return id;
            }
            if (fallback.isEmpty()) {
                fallback = id;
            }
        }
        if (fallback.isEmpty()) {
            throw new Failure("这个账号没有可用的教学云角色。", true);
        }
        return fallback;
    }

    private static HomeworkAccount.Token exchangeRefresh(HomeworkAccount.Token previous)
            throws Failure {
        String boundary = "----BuptLife" + UUID.randomUUID();
        StringBuilder form = new StringBuilder();
        appendPart(form, boundary, "grant_type", "refresh_token");
        appendPart(form, boundary, "refresh_token", previous.refresh);
        if (!clean(previous.roleId).isEmpty()) {
            appendPart(form, boundary, "identity", previous.roleId);
        }
        form.append("--").append(boundary).append("--\r\n");
        Response response = request(TOKEN, "", false,
                "multipart/form-data; boundary=" + boundary, form.toString());
        JSONObject payload = tokenResponse(response, "续期教学云会话", false);
        HomeworkAccount.Token updated = parseToken(payload, previous);
        if (updated.access.isEmpty()) {
            throw new Failure("教学云未返回新的登录会话，请重试。", false);
        }
        return updated;
    }

    private static JSONObject tokenResponse(Response response, String action, boolean signIn)
            throws Failure {
        String error = text(response.body, "error");
        if (response.unauthorized() || response.status == 403
                || "invalid_grant".equalsIgnoreCase(error)
                || "invalid_token".equalsIgnoreCase(error)
                || (signIn && response.status == 400)) {
            throw new Failure("教学云登录凭据已失效，请重新登录。", true);
        }
        return response.checked(action);
    }

    private static void appendPart(StringBuilder form, String boundary, String name, String value) {
        form.append("--").append(boundary).append("\r\n")
                .append("Content-Disposition: form-data; name=\"").append(name).append("\"\r\n\r\n")
                .append(value).append("\r\n");
    }

    private static HomeworkAccount.Token parseToken(JSONObject payload, HomeworkAccount.Token previous) {
        HomeworkAccount.Token token = new HomeworkAccount.Token();
        token.access = text(payload, "access_token");
        token.refresh = firstNonempty(text(payload, "refresh_token"), previous.refresh);
        token.roleId = clean(previous.roleId);
        JSONObject claims = claims(token.access);
        token.userId = firstNonempty(text(payload, "user_id", "userId"),
                text(claims, "user_id", "userId"), previous.userId, text(claims, "sub"));
        token.realName = firstNonempty(text(payload, "real_name", "realName"),
                text(claims, "real_name", "realName"), previous.realName);
        token.userName = firstNonempty(text(payload, "user_name", "userName", "account"),
                text(claims, "user_name", "userName", "account"), previous.userName);
        long expiresIn = payload.optLong("expires_in", 0);
        long jwtExpiry = claims == null ? 0 : claims.optLong("exp", 0);
        long now = System.currentTimeMillis();
        long fromResponse = expiresIn > 0 && expiresIn <= 31_536_000L ? now + expiresIn * 1000 : 0;
        long fromJwt = jwtExpiry > 0 && jwtExpiry <= Long.MAX_VALUE / 1000 ? jwtExpiry * 1000 : 0;
        if (fromResponse > 0 && fromJwt > 0) {
            token.expiresAt = Math.min(fromResponse, fromJwt);
        } else {
            token.expiresAt = Math.max(fromResponse, fromJwt);
        }
        if (token.expiresAt == 0) {
            token.expiresAt = now + 30 * 60_000L;
        }
        return token;
    }

    private static JSONObject claims(String token) {
        String[] pieces = token.split("\\.");
        if (pieces.length != 3) {
            return null;
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(pieces[1]);
            return parseJson(new String(decoded, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException | IllegalStateException | IOException | JSONException ignored) {
            return null;
        }
    }

    private static void saveSession(Context context, HomeworkAccount.Token token) throws Failure {
        SharedPreferences preferences = accountPreferences(context);
        HomeworkAccount.Token previous = HomeworkAccount.token(context);
        boolean wasExpired = preferences.getBoolean("session_expired", false);
        if (!writeSession(preferences, token).remove("session_expired").commit()) {
            // SharedPreferences can update its in-process snapshot even when the disk write fails.
            writeSession(preferences, previous).putBoolean("session_expired", wasExpired).apply();
            throw new Failure("手机暂时无法保存教学云登录状态，请稍后重试。", false);
        }
    }

    private static SharedPreferences.Editor writeSession(SharedPreferences preferences, HomeworkAccount.Token token) {
        return preferences.edit()
                .remove("user")
                .remove("pass")
                .remove("key")
                .putString("access_token", token.access)
                .putString("refresh_token", token.refresh)
                .putString("user_id", token.userId)
                .putString("user_name", token.userName)
                .putString("real_name", token.realName)
                .putString("role_id", token.roleId)
                .putLong("expires_at", token.expiresAt);
    }

    private static SharedPreferences accountPreferences(Context context) {
        return context.getSharedPreferences("ucloud_account", Context.MODE_PRIVATE);
    }

    private static String detailText(JSONObject data) {
        StringBuilder content = new StringBuilder();
        appendLine(content, "课程", text(data, "siteName", "courseName", "className"));
        appendLine(content, "章节", text(data, "chapterName"));
        int status = CourseData.submissionStatus(data);
        if (status == CourseData.SUBMITTED) {
            appendLine(content, "状态", "已提交");
        } else if (status == CourseData.NOT_SUBMITTED) {
            appendLine(content, "状态", "未提交");
        }
        appendLine(content, "开始", displayDate(text(data, "assignmentBeginTime", "beginTime", "startTime")));
        appendLine(content, "截止", displayDate(text(data, "assignmentEndTime", "endTime")));
        if (status == CourseData.SUBMITTED) {
            appendLine(content, "提交时间", displayDate(text(data, "submitTime", "commitTime")));
        }
        int late = data.optInt("isOvertimeCommit", -1);
        if (late == 0 || late == 1) {
            appendLine(content, "补交", late == 0 ? "允许" : "截止后不可提交");
        }
        if (data.optDouble("assignmentScore", data.optDouble("score", 0)) > 0) {
            appendLine(content, "评分", text(data, "assignmentScore", "score"));
        }
        appendLine(content, "评语", plainHtml(text(data, "assignmentComment")));

        JSONArray resources = data.optJSONArray("assignmentResource");
        int unnamed = 0;
        for (int i = 0; resources != null && i < resources.length(); i++) {
            JSONObject resource = resources.optJSONObject(i);
            if (resource != null) {
                String name = text(resource, "resourceName", "fileName", "name", "originalName");
                if (name.isEmpty()) {
                    unnamed++;
                } else {
                    appendLine(content, "附件", name);
                }
            }
        }
        if (unnamed > 0) {
            appendLine(content, "附件", "另有 " + unnamed + " 个附件未返回名称");
        }
        String body = plainHtml(text(data, "assignmentContent", "content"));
        if (!body.isEmpty()) {
            if (content.length() > 0) {
                content.append('\n');
            }
            content.append(body);
        }
        return content.length() == 0 ? "教学云未提供可显示的作业详情。" : content.toString().trim();
    }

    private static String plainHtml(String value) {
        if (value.isEmpty()) {
            return "";
        }
        String cleanMarkup = value.replaceAll("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>", "");
        return Html.fromHtml(cleanMarkup, Html.FROM_HTML_MODE_LEGACY).toString()
                .replace('\u00a0', ' ').replace('\ufffc', ' ').trim();
    }

    private static void appendLine(StringBuilder result, String label, String value) {
        if (!value.isEmpty()) {
            result.append(label).append('：').append(value).append('\n');
        }
    }

    private static String displayDate(String value) {
        LocalDateTime parsed = dateTime(value);
        return parsed == null ? value : parsed.format(DATE_TIME);
    }

    private static LocalDateTime dateTime(String value) {
        if (value.length() <= 10) {
            return null;
        }
        String iso = value.replace(' ', 'T').replaceFirst("([+-]\\d{2})(\\d{2})$", "$1:$2");
        try {
            return OffsetDateTime.parse(iso).atZoneSameInstant(CAMPUS_ZONE).toLocalDateTime();
        } catch (DateTimeParseException ignored) {
            try {
                return LocalDateTime.parse(iso);
            } catch (DateTimeParseException unrecognized) {
                return null;
            }
        }
    }

    private static String text(JSONObject object, String... names) {
        if (object == null) {
            return "";
        }
        for (String name : names) {
            if (!object.isNull(name)) {
                String value = clean(object.optString(name, ""));
                if (!value.isEmpty()) {
                    return value;
                }
            }
        }
        return "";
    }

    private static String firstNonempty(String... values) {
        for (String value : values) {
            String cleaned = clean(value);
            if (!cleaned.isEmpty()) {
                return cleaned;
            }
        }
        return "";
    }

    private static String clean(String value) {
        return value == null || "null".equalsIgnoreCase(value.trim()) ? "" : value.trim();
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static final class Response {
        final int status;
        final JSONObject body;

        Response(int status, JSONObject body) {
            this.status = status;
            this.body = body;
        }

        boolean unauthorized() {
            return status == 401 || (body != null && body.optInt("code", 0) == 401);
        }

        JSONObject checked(String action) throws Failure {
            if (status == 429) {
                throw new Failure("教学云请求过于频繁，请稍后重试。", false);
            }
            if (status < 200 || status >= 300) {
                throw new Failure(action + "失败（HTTP " + status + "）。", false);
            }
            if (body == null) {
                throw new Failure(action + "失败，教学云返回了无法识别的数据。", false);
            }
            int code = body.optInt("code", 0);
            if (!body.optBoolean("success", true) || (code != 0 && (code < 200 || code >= 300))
                    || !text(body, "error").isEmpty()) {
                throw new Failure(action + "失败，教学云拒绝了请求。", false);
            }
            return body;
        }
    }

    private static Response request(String path, String bladeAuth, boolean student, String contentType,
                                    String body) throws Failure {
        byte[] bytes = body == null ? null : body.getBytes(StandardCharsets.UTF_8);
        Payload payload = bytes == null ? null : output -> output.write(bytes);
        return requestBody(path, bladeAuth, student, contentType, bytes == null ? 0 : bytes.length, payload);
    }

    private interface Payload {
        void write(OutputStream output) throws Failure, IOException;
    }

    private static Response requestBody(String path, String bladeAuth, boolean student, String contentType,
                                        long size, Payload payload) throws Failure {
        checkInterrupted();
        HttpsURLConnection connection = null;
        try {
            connection = (HttpsURLConnection) new URL(API + path).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(20_000);
            connection.setRequestMethod(payload == null ? "GET" : "POST");
            connection.setRequestProperty("Accept", "application/json, text/plain, */*");
            connection.setRequestProperty("Authorization", AUTHORIZATION);
            connection.setRequestProperty("Referer", PORTAL);
            connection.setRequestProperty("tenant-id", "000000");
            if (!clean(bladeAuth).isEmpty()) {
                connection.setRequestProperty("Blade-Auth", bladeAuth);
            }
            if (student) {
                connection.setRequestProperty("identity", STUDENT_IDENTITY);
                connection.setRequestProperty("pragma", "no-cache");
            }
            if (payload != null) {
                connection.setRequestProperty("Content-Type", contentType);
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(size);
                try (OutputStream stream = connection.getOutputStream()) {
                    payload.write(stream);
                }
            }
            int status = connection.getResponseCode();
            InputStream input = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            JSONObject json = null;
            if (input != null) {
                String raw = readBody(input);
                try {
                    json = parseJson(raw);
                } catch (IOException | JSONException | IllegalStateException ignored) {
                    // An HTTP failure may have an HTML body. Its status still drives recovery.
                }
            }
            checkInterrupted();
            return new Response(status, json);
        } catch (SocketTimeoutException e) {
            throw new Failure("连接教学云超时，请稍后重试。", false);
        } catch (SSLException e) {
            throw new Failure("无法与教学云建立安全连接，请检查网络。", false);
        } catch (IOException e) {
            checkInterrupted();
            throw new Failure("暂时无法连接教学云，请检查网络后重试。", false);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String readBody(InputStream input) throws IOException {
        try (InputStream stream = input; ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = stream.read(buffer)) != -1) {
                if (bytes.size() > MAX_RESPONSE_BYTES - count) {
                    throw new IOException("Response exceeds size limit");
                }
                bytes.write(buffer, 0, count);
            }
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static JSONObject parseJson(String raw) throws IOException, JSONException {
        try (JsonReader reader = new JsonReader(new StringReader(raw))) {
            Object value = readJsonValue(reader, 0);
            if (!(value instanceof JSONObject) || reader.peek() != JsonToken.END_DOCUMENT) {
                throw new JSONException("Expected a JSON object");
            }
            return (JSONObject) value;
        }
    }

    private static Object readJsonValue(JsonReader reader, int depth) throws IOException, JSONException {
        if (depth > 64) {
            throw new JSONException("Response nesting exceeds limit");
        }
        switch (reader.peek()) {
            case BEGIN_OBJECT:
                JSONObject object = new JSONObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    object.put(reader.nextName(), readJsonValue(reader, depth + 1));
                }
                reader.endObject();
                return object;
            case BEGIN_ARRAY:
                JSONArray array = new JSONArray();
                reader.beginArray();
                while (reader.hasNext()) {
                    array.put(readJsonValue(reader, depth + 1));
                }
                reader.endArray();
                return array;
            case BOOLEAN:
                return reader.nextBoolean();
            case NULL:
                reader.nextNull();
                return JSONObject.NULL;
            case NUMBER:
            case STRING:
                // A long numeric activity ID must never round through a floating-point value.
                return reader.nextString();
            default:
                throw new JSONException("Unexpected JSON token");
        }
    }
}
