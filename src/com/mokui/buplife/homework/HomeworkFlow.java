package com.mokui.buplife.homework;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.mokui.buplife.core.RateGuard;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;

/** School sign-in and read-only synchronization for the recovered homework tab. */
final class HomeworkFlow {
    private static final String HOMEWORK = RateGuard.SCOPE_HOMEWORK;
    private static final String PORTAL_HOST = "ucloud.bupt.edu.cn";
    private static final String REAUTH_PREFS = "ucloud_ui";
    private static final String REQUIRE_REAUTH = "require_reauth";

    // Accessed on the Android main thread. A committed refresh keeps its slot until the
    // worker finishes, even if the activity has been destroyed in the meantime.
    private static HomeworkFlow active;
    private static DetailRequest activeDetail;

    private final Context app;
    private final boolean syncAfterLogin;
    private final Runnable afterLogin;
    private final Handler main = new Handler(Looper.getMainLooper());
    private HomeworkTab tab;
    private Activity host;
    private Dialog login;
    private WebView web;
    private TextView loginStatus;
    private AlertDialog progress;
    private boolean callbackQueued;
    private boolean processing;
    private boolean scanMode;
    private boolean pageModeApplied;
    private int loginNavigation;
    private String normalUserAgent;
    private Button qrView;
    private boolean focusQr;
    private boolean qrTabSelected;
    private boolean syncAttemptRecorded;

    private HomeworkFlow(HomeworkTab tab, Activity host, boolean syncAfterLogin, Runnable afterLogin) {
        this.tab = tab;
        this.host = host;
        this.app = host.getApplicationContext();
        this.syncAfterLogin = syncAfterLogin;
        this.afterLogin = afterLogin;
    }

    static void sync(HomeworkTab tab, Activity host) {
        if (!available(host)) {
            return;
        }
        boolean signedIn = UcloudSessionClient.hasSession(host);
        new AlertDialog.Builder(host)
                .setTitle(signedIn ? "从教学云同步" : "登录教学云")
                .setMessage(signedIn ? "读取教学云未完成的作业、测验和问卷。两次列表同步至少间隔 30 分钟。" :
                        "优先打开北邮统一认证的扫码入口。登录后可同步作业。")
                .setNegativeButton("取消", null)
                .setPositiveButton(signedIn ? "开始同步" : "扫码登录",
                        (dialog, which) -> start(tab, host, false, true))
                .show();
    }

    static void account(HomeworkTab tab, Activity host) {
        if (!available(host)) {
            return;
        }
        boolean signedIn = UcloudSessionClient.hasSession(host);
        String name = UcloudSessionClient.accountName(host);
        AlertDialog.Builder builder = new AlertDialog.Builder(host)
                .setTitle("教学云账号")
                .setMessage(signedIn ? (name.isEmpty() ? "教学云登录已保存在本机。"
                        : "当前账号 · " + name + "\n登录已保存在本机。")
                        : "请使用北邮统一认证登录教学云。")
                .setNegativeButton("关闭", null)
                .setPositiveButton(signedIn ? "切换账号" : "扫码登录",
                        (dialog, which) -> start(tab, host, signedIn, false));
        if (signedIn) {
            builder.setNeutralButton("退出登录", (dialog, which) -> {
                if (available(host)) {
                    UcloudSessionClient.signOut(host);
                    setRequireReauth(host, true);
                    toast(host, "已退出教学云，本地作业仍可查看");
                }
            });
        }
        builder.show();
    }

    static void reauthenticate(HomeworkTab tab, Activity host, Runnable afterLogin) {
        if (!available(host)) {
            return;
        }
        active = new HomeworkFlow(tab, host, false, afterLogin);
        active.openLogin(true);
    }

    private static void start(HomeworkTab tab, Activity host, boolean switchAccount, boolean syncAfterLogin) {
        if (!available(host)) {
            return;
        }
        active = new HomeworkFlow(tab, host, syncAfterLogin, null);
        if (switchAccount || !UcloudSessionClient.hasSession(host)) {
            active.openLogin(switchAccount || requiresReauth(host));
        } else if (syncAfterLogin) {
            active.fetch(null);
        } else {
            active.finishLogin(null);
        }
    }

    private static boolean available(Activity host) {
        if (!visible(host)) {
            return false;
        }
        if (active != null || activeDetail != null) {
            toast(host, "教学云正在读取，请稍候");
            return false;
        }
        return true;
    }

    private void openLogin(boolean renew) {
        if (!visible(host)) {
            release();
            return;
        }
        Dialog screen = new Dialog(host);
        screen.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout layout = new LinearLayout(host);
        layout.setOrientation(LinearLayout.VERTICAL);
        LinearLayout toolbar = new LinearLayout(host);
        int padding = Math.round(12 * host.getResources().getDisplayMetrics().density);
        toolbar.setPadding(padding, 0, padding, 0);
        toolbar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        loginStatus = new TextView(host);
        loginStatus.setText("北邮统一认证 · auth.bupt.edu.cn");
        toolbar.addView(loginStatus, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button close = new Button(host);
        close.setText("关闭");
        close.setOnClickListener(view -> screen.dismiss());
        toolbar.addView(close);
        layout.addView(toolbar);
        LinearLayout modes = new LinearLayout(host);
        addLoginMode(modes, "加载扫码页", () -> loadLoginMode(true, renew));
        qrView = addLoginMode(modes, "完整页", this::toggleQrView);
        addLoginMode(modes, "密码登录", () -> loadLoginMode(false, renew));
        layout.addView(modes);

        login = screen;
        try {
            web = new WebView(host);
            WebSettings settings = web.getSettings();
            normalUserAgent = settings.getUserAgentString();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setSupportZoom(true);
            settings.setBuiltInZoomControls(true);
            settings.setDisplayZoomControls(false);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            web.setWebViewClient(new WebViewClient() {
                @Override
                public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    return request.isForMainFrame() && intercept(request.getUrl().toString());
                }

                @Override
                public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                    if (web == view) {
                        loginNavigation++;
                        pageModeApplied = false;
                        if (intercept(url)) {
                            view.stopLoading();
                        } else {
                            loginStatus.setText(scanMode ? "正在加载学校扫码页…" : "北邮统一认证 · 密码登录");
                        }
                    }
                }

                @Override
                public void onPageFinished(WebView view, String url) {
                    if (view != web || pageModeApplied || !url.equals(view.getUrl()) || !BuptLoginPage.isEntry(url)) {
                        return;
                    }
                    pageModeApplied = true;
                    if (scanMode) {
                        updateQrLayout(view, url, loginNavigation);
                    }
                    selectLoginMode(view, url, loginNavigation, 8);
                }

                @Override
                public void onReceivedError(WebView view, WebResourceRequest request,
                                            WebResourceError error) {
                    if (web == view && request.isForMainFrame()) {
                        loginStatus.setText("无法打开北邮统一认证页面，请检查网络后重试");
                    }
                }
            });
            layout.addView(web, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            screen.setContentView(layout);
            screen.setOnDismissListener(dialog -> {
                if (login == screen) {
                    login = null;
                    destroyWeb();
                    if (!processing) {
                        release();
                    }
                }
            });
            Window window = screen.getWindow();
            if (window != null) {
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
            screen.show();
            if (window != null) {
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            }
            loadLoginMode(true, renew);
        } catch (RuntimeException unavailable) {
            Activity owner = host;
            release();
            message(owner, "无法打开北邮统一认证", "请检查设备的 Android System WebView 后再试。");
        }
    }

    private Button addLoginMode(LinearLayout modes, String title, Runnable action) {
        Button button = new Button(host);
        button.setText(title);
        button.setOnClickListener(view -> action.run());
        modes.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return button;
    }

    private void loadLoginMode(boolean scan, boolean renew) {
        if (web == null || callbackQueued || processing) {
            return;
        }
        scanMode = scan;
        pageModeApplied = false;
        focusQr = scan;
        qrTabSelected = false;
        qrView.setVisibility(scan ? View.VISIBLE : View.GONE);
        qrView.setText("完整页");
        loginNavigation++;
        web.stopLoading();
        WebSettings settings = web.getSettings();
        settings.setUserAgentString(scan ? BuptLoginPage.desktopUserAgent(normalUserAgent) : normalUserAgent);
        settings.setUseWideViewPort(false);
        settings.setLoadWithOverviewMode(false);
        loginStatus.setText(scan ? "正在加载学校扫码页…" : "正在加载学校密码登录页…");
        web.loadUrl(BuptLoginPage.startUrl(renew));
    }

    private void selectLoginMode(WebView view, String url, int navigation, int retries) {
        if (!currentLoginPage(view, url, navigation)) {
            return;
        }
        view.evaluateJavascript(BuptLoginPage.selectMode(scanMode), handled -> {
            if (!currentLoginPage(view, url, navigation)) {
                return;
            }
            if ("true".equals(handled)) {
                if (scanMode) {
                    qrTabSelected = true;
                    loginStatus.setText("等待校方二维码加载…");
                }
            } else if (retries > 0) {
                main.postDelayed(() -> selectLoginMode(view, url, navigation, retries - 1), 500);
            } else if (scanMode) {
                loginStatus.setText("学校扫码控件暂未加载，可重新加载扫码页或用密码登录");
            }
        });
    }

    private void toggleQrView() {
        if (web == null || !scanMode) {
            return;
        }
        focusQr = !focusQr;
        qrView.setText(focusQr ? "完整页" : "放大二维码");
        web.evaluateJavascript(BuptQrLayout.script(focusQr), null);
        loginStatus.setText(focusQr ? "正在适配扫码区…" : "正在查看学校完整认证页");
    }

    private void updateQrLayout(WebView view, String url, int navigation) {
        if (!scanMode || !currentLoginPage(view, url, navigation)) {
            return;
        }
        boolean focus = focusQr;
        view.evaluateJavascript(BuptQrLayout.script(focus), result -> {
            if (!scanMode || !currentLoginPage(view, url, navigation)) {
                return;
            }
            if (focus && focusQr && qrTabSelected && "\"focused\"".equals(result)) {
                loginStatus.setText("请按学校页面提示扫码");
            }
            main.postDelayed(() -> updateQrLayout(view, url, navigation), 800);
        });
    }

    private boolean currentLoginPage(WebView view, String url, int navigation) {
        return view == web && loginStatus != null && loginNavigation == navigation
                && !callbackQueued && !processing && url.equals(view.getUrl());
    }

    private boolean intercept(String url) {
        if (active != this || callbackQueued || processing || !visible(host)) {
            return true;
        }
        String ticket = callbackTicket(url);
        if (ticket != null) {
            callbackQueued = true;
            main.post(() -> {
                if (active == this && login != null && login.isShowing() && visible(host)) {
                    fetch(ticket);
                }
            });
            return true;
        }
        if (isSchoolUrl(url)) {
            return false;
        }
        loginStatus.setText("已阻止跳转到北邮统一认证以外的地址");
        return true;
    }

    // Package-visible so the navigation rules can be checked without starting a WebView.
    static boolean isSchoolUrl(String url) {
        return schoolUri(url) != null;
    }

    static String callbackTicket(String url) {
        URI uri = schoolUri(url);
        if (uri == null || !PORTAL_HOST.equalsIgnoreCase(uri.getHost())
                || !(uri.getRawPath().isEmpty() || "/".equals(uri.getRawPath()))) {
            return null;
        }
        String query = uri.getRawQuery();
        if (query == null) {
            return null;
        }
        String ticket = null;
        for (String part : query.split("&")) {
            if (part.startsWith("ticket=")) {
                String value = part.substring("ticket=".length());
                if (ticket != null || value.length() > 4096 || !value.matches("ST-[A-Za-z0-9._~-]+")) {
                    return null;
                }
                ticket = value;
            }
        }
        return ticket;
    }

    private static URI schoolUri(String url) {
        if (url == null) {
            return null;
        }
        try {
            URI uri = new URI(url);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null
                    || uri.getRawUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)) {
                return null;
            }
            String domain = host.toLowerCase(Locale.ROOT);
            return domain.equals("bupt.edu.cn") || domain.endsWith(".bupt.edu.cn") ? uri : null;
        } catch (URISyntaxException invalid) {
            return null;
        }
    }

    private void fetch(String ticket) {
        processing = true;
        closeLogin();
        progress = new AlertDialog.Builder(host)
                .setTitle(ticket == null ? "正在同步作业" : "正在连接教学云")
                .setMessage(ticket == null ? "正在读取未完成的作业、测验和问卷…" : "正在确认北邮统一认证结果…")
                .setCancelable(false)
                .show();

        new Thread(() -> {
            try {
                if (ticket != null) {
                    UcloudSessionClient.signIn(app, ticket);
                    setRequireReauth(app, false);
                    if (!syncAfterLogin) {
                        main.post(() -> finishLogin(null));
                        return;
                    }
                }
                List<Homework> items = UcloudSessionClient.sync(app, this::reserveListRequest);
                int added = HomeworkImport.merge(app, items);
                RateGuard.recordSuccess(app, HOMEWORK);
                main.post(() -> finishSync(items.size(), added));
            } catch (SyncCooldown paused) {
                main.post(() -> {
                    if (ticket != null) {
                        finishLogin(paused.getMessage());
                    } else {
                        Activity owner = host;
                        release();
                        message(owner, "暂时无法同步作业", paused.getMessage());
                    }
                });
            } catch (UcloudSessionClient.Failure failure) {
                if (ticket == null && failure.needsLogin) {
                    main.post(() -> requestLogin(failure.getMessage()));
                } else {
                    recordListFailure();
                    main.post(() -> finishFailure(ticket != null && !syncAttemptRecorded
                            ? "无法连接教学云" : "同步教学云失败", failure.getMessage()));
                }
            } catch (RuntimeException failure) {
                recordListFailure();
                main.post(() -> finishFailure("教学云操作失败", "无法完成本次操作，请稍后重试。"));
            }
        }, "homework-sync").start();
    }

    private void reserveListRequest() {
        if (syncAttemptRecorded) {
            return;
        }
        RateGuard.Decision decision = RateGuard.check(app, HOMEWORK);
        if (!decision.allowed) {
            String wait = RateGuard.waitText(decision.waitMs);
            throw new SyncCooldown(decision.reason + (wait.isEmpty() ? "。" : "。" + wait + "可再次同步。"));
        }
        RateGuard.recordAttempt(app, HOMEWORK);
        syncAttemptRecorded = true;
    }

    private void recordListFailure() {
        if (syncAttemptRecorded) {
            RateGuard.recordFailure(app, HOMEWORK);
        }
    }

    private static final class SyncCooldown extends RuntimeException {
        SyncCooldown(String message) {
            super(message);
        }
    }

    private void requestLogin(String reason) {
        closeProgress();
        processing = false;
        callbackQueued = false;
        if (visible(host)) {
            toast(host, reason);
            openLogin(true);
        } else {
            release();
        }
    }

    private void finishSync(int total, int added) {
        Activity owner = host;
        HomeworkTab screen = tab;
        release();
        if (visible(owner)) {
            if (screen.view() != null) {
                screen.onShow();
            }
            toast(owner, "已读取 " + total + " 项未完成活动，新增 " + added + " 项");
        }
    }

    private void finishLogin(String syncNotice) {
        Activity owner = host;
        // The account dialog can be opened before HomeworkTab has been created.
        HomeworkTab screen = tab;
        release();
        if (visible(owner)) {
            if (screen.view() != null) {
                screen.onShow();
            }
            if (syncNotice == null) {
                toast(owner, "教学云登录已保存");
            } else {
                message(owner, "已登录教学云", syncNotice);
            }
            if (afterLogin != null) {
                afterLogin.run();
            }
        }
    }

    private void finishFailure(String title, String reason) {
        Activity owner = host;
        release();
        message(owner, title, reason);
    }

    private static boolean requiresReauth(Context context) {
        return context.getSharedPreferences(REAUTH_PREFS, Context.MODE_PRIVATE)
                .getBoolean(REQUIRE_REAUTH, false);
    }

    private static void setRequireReauth(Context context, boolean required) {
        context.getSharedPreferences(REAUTH_PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(REQUIRE_REAUTH, required).apply();
    }

    static void addDetailButton(LinearLayout form, Activity host, Homework homework) {
        if (hasDetail(homework)) {
            Button button = new Button(host);
            button.setText("教学云详情");
            button.setOnClickListener(view -> detail(host, homework));
            form.addView(button, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private static boolean hasDetail(Homework homework) {
        return homework != null && "ucloud".equals(homework.source)
                && homework.ext != null && !homework.ext.isEmpty()
                && (homework.note == null || !("测验".equals(homework.note)
                || "问卷".equals(homework.note) || homework.note.startsWith("类型")));
    }

    static void detail(Activity host, Homework homework) {
        if (!hasDetail(homework) || !available(host)) {
            return;
        }
        if (!UcloudSessionClient.hasSession(host)) {
            CourseCenter.openAssignment(host, homework.title, homework.ext);
            return;
        }
        activeDetail = new DetailRequest(host, homework);
        activeDetail.start();
    }

    private static final class DetailRequest {
        final Activity host;
        final AlertDialog dialog;
        final Thread worker;
        final long version;

        DetailRequest(Activity host, Homework homework) {
            this.host = host;
            version = UcloudSessionClient.currentVersion();
            dialog = new AlertDialog.Builder(host).setTitle(homework.title)
                    .setMessage("正在读取教学云详情…")
                    .setPositiveButton("关闭", null)
                    .setNeutralButton("附件与提交", (ignored, which) -> openAssignment(homework)).create();
            dialog.setOnDismissListener(ignored -> close());
            String assignmentId = homework.ext;
            Context app = host.getApplicationContext();
            worker = new Thread(() -> {
                try {
                    show(UcloudSessionClient.detail(app, version, assignmentId).text);
                } catch (UcloudSessionClient.Failure failure) {
                    show(failure.needsLogin ? "登录已过期。点「附件与提交」可重新登录。"
                            : failure.getMessage());
                } catch (RuntimeException failure) {
                    show("无法读取教学云详情，请稍后重试。");
                }
            }, "homework-detail");
        }

        void start() {
            dialog.show();
            worker.start();
        }

        void show(String text) {
            host.runOnUiThread(() -> {
                if (activeDetail == this && visible(host) && dialog.isShowing()) {
                    if (version == UcloudSessionClient.currentVersion()) {
                        dialog.setMessage(text);
                    } else {
                        close();
                        toast(host, "教学云登录状态已更改，请重新打开作业");
                    }
                }
            });
        }

        private void openAssignment(Homework homework) {
            if (version == UcloudSessionClient.currentVersion()) {
                CourseCenter.openAssignment(host, homework.title, homework.ext);
            } else {
                toast(host, "教学云登录状态已更改，请重新打开作业");
            }
        }

        void close() {
            if (activeDetail == this) {
                activeDetail = null;
                worker.interrupt();
                dialog.dismiss();
            }
        }
    }

    static void destroy(Activity host) {
        if (activeDetail != null && activeDetail.host == host) {
            activeDetail.close();
        }
        if (active != null && active.host == host) {
            active.host = null;
            active.tab = null;
            active.closeProgress();
            active.closeLogin();
            if (!active.processing) {
                active.release();
            }
        }
    }

    private void release() {
        closeProgress();
        closeLogin();
        host = null;
        tab = null;
        if (active == this) {
            active = null;
        }
    }

    private void closeProgress() {
        if (progress != null) {
            progress.dismiss();
            progress = null;
        }
    }

    private void closeLogin() {
        Dialog screen = login;
        login = null;
        if (screen != null) {
            screen.dismiss();
        }
        destroyWeb();
    }

    private void destroyWeb() {
        loginStatus = null;
        qrView = null;
        WebView view = web;
        web = null;
        if (view != null) {
            view.stopLoading();
            view.setWebViewClient(new WebViewClient());
            if (view.getParent() instanceof ViewGroup) {
                ((ViewGroup) view.getParent()).removeView(view);
            }
            view.destroy();
        }
    }

    private static boolean visible(Activity host) {
        return host != null && !host.isFinishing() && !host.isDestroyed();
    }

    private static void toast(Activity host, String text) {
        Toast.makeText(host, text, Toast.LENGTH_SHORT).show();
    }

    private static void message(Activity host, String title, String text) {
        if (visible(host)) {
            new AlertDialog.Builder(host).setTitle(title).setMessage(text)
                    .setPositiveButton("知道了", null).show();
        }
    }
}
