package com.mokui.buplife.life;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.mokui.buplife.campus.CampusFlow;
import com.mokui.buplife.campus.CampusTimetableSync;
import com.mokui.buplife.homework.UcloudAccess;

/** Left drawer for the two school accounts and their sync status. */
public final class SchoolAccountsPage extends Dialog {
    private static final int PAPER = 0xfffffdf8;
    private static final int INK = 0xff201e1a;
    private static final int SECONDARY = 0xff665d50;
    private static final int LINE = 0xffeae3d8;
    private static final int ACCENT = 0xff914024;
    private static final int SOFT = 0xfff7e2d9;
    private static final int CLOUD_INK = 0xff32576d;
    private static final int CLOUD_SOFT = 0xffe1edf3;
    private static final int MAX_WIDTH_DP = 360;
    private static final long REFRESH_INTERVAL = 3_000;

    private final Activity host;
    private final View hostDecor;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AccountSection campus;
    private final AccountSection cloud;
    private final View.OnLayoutChangeListener resize = (view, left, top, right, bottom,
            oldLeft, oldTop, oldRight, oldBottom) -> {
        if (right - left != oldRight - oldLeft) {
            updateWindowSize();
        }
    };
    private final Runnable refreshWhileOpen = new Runnable() {
        @Override public void run() {
            if (!isShowing() || !usable(host)) {
                return;
            }
            Window window = getWindow();
            if (window != null && window.getDecorView().hasWindowFocus()) {
                refresh();
            }
            main.postDelayed(this, REFRESH_INTERVAL);
        }
    };

    private SchoolAccountsPage(Activity host) {
        super(host);
        this.host = host;
        hostDecor = host.getWindow().getDecorView();
        setOwnerActivity(host);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setCanceledOnTouchOutside(true);

        LinearLayout page = column();
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(PAPER);
        float corner = dp(20);
        surface.setCornerRadii(new float[] {0, 0, corner, corner, corner, corner, 0, 0});
        page.setBackground(surface);
        page.addView(header());
        addDivider(page, 0);

        ScrollView scroll = new ScrollView(host);
        scroll.setFillViewport(true);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout body = column();
        body.setPadding(dp(16), 0, dp(16), dp(20));
        scroll.addView(body);

        campus = section("移动教务", "教", ACCENT, SOFT, () -> CampusFlow.openAccount(host), "同步课表",
                () -> LifeHub.openTimetableSync(host));
        cloud = section("教学云", "云", CLOUD_INK, CLOUD_SOFT, () -> UcloudAccess.openAccount(host), "同步作业",
                () -> UcloudAccess.login(host));
        body.addView(campus.layout);
        addDivider(body, 2);
        body.addView(cloud.layout);
        setContentView(page);
    }

    public static void open(Activity host) {
        if (usable(host)) {
            new SchoolAccountsPage(host).show();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.TOP | Gravity.LEFT);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.35f);
            updateWindowSize();
        }
        hostDecor.addOnLayoutChangeListener(resize);
        refresh();
        main.removeCallbacks(refreshWhileOpen);
        main.postDelayed(refreshWhileOpen, REFRESH_INTERVAL);
    }

    @Override protected void onStop() {
        main.removeCallbacks(refreshWhileOpen);
        hostDecor.removeOnLayoutChangeListener(resize);
        super.onStop();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && isShowing() && usable(host)) {
            refresh();
        }
    }

    private void refresh() {
        campus.account.setText(withoutTitle("移动教务", CampusFlow.accountStatus(host)));
        campus.sync.setText(CampusTimetableSync.status(host));
        cloud.account.setText(withoutTitle("教学云", UcloudAccess.status(host)));
        cloud.sync.setText(UcloudAccess.syncStatus(host));
    }

    private void updateWindowSize() {
        Window window = getWindow();
        if (window == null) {
            return;
        }
        int available = hostDecor.getWidth();
        if (available <= 0) {
            available = dp(host.getResources().getConfiguration().screenWidthDp);
        }
        if (available <= 0) {
            available = host.getResources().getDisplayMetrics().widthPixels;
        }
        int gutter = dp(available < dp(300) ? 32 : 52);
        int width = Math.min(dp(MAX_WIDTH_DP), Math.max(1, available - gutter));
        window.setLayout(width, WindowManager.LayoutParams.MATCH_PARENT);
    }

    private LinearLayout header() {
        LinearLayout row = new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(4), dp(12), dp(4));
        TextView title = text("学校账号", 22, INK);
        title.setTypeface(null, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button close = new Button(host, null, android.R.attr.borderlessButtonStyle);
        close.setText("关闭");
        close.setTextColor(SECONDARY);
        close.setMinWidth(dp(48));
        close.setMinHeight(dp(48));
        close.setOnClickListener(view -> dismiss());
        row.addView(close);
        return row;
    }

    private AccountSection section(String name, String mark, int ink, int fill,
            Runnable manage, String syncLabel, Runnable sync) {
        LinearLayout layout = column();
        layout.setPadding(dp(2), dp(16), dp(2), dp(16));

        LinearLayout identity = new LinearLayout(host);
        identity.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = text(mark, 17, ink);
        icon.setGravity(Gravity.CENTER);
        icon.setTypeface(null, Typeface.BOLD);
        icon.setBackground(rounded(fill, 20));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        iconParams.setMarginEnd(dp(10));
        identity.addView(icon, iconParams);

        LinearLayout label = column();
        TextView title = text(name, 17, INK);
        title.setTypeface(null, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        label.addView(title);
        TextView account = text("", 14, SECONDARY);
        label.addView(account);
        identity.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        layout.addView(identity);

        TextView details = text("", 13, SECONDARY);
        details.setPadding(0, dp(9), 0, 0);
        layout.addView(details);

        LinearLayout actions = new LinearLayout(host);
        actions.setPadding(0, dp(8), 0, 0);
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        left.setMarginEnd(dp(8));
        actions.addView(button("管理登录", PAPER, INK, manage), left);
        actions.addView(button(syncLabel, fill, ink, sync),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        layout.addView(actions);
        return new AccountSection(layout, account, details);
    }

    private void addDivider(LinearLayout parent, int margin) {
        View divider = new View(host);
        divider.setBackgroundColor(LINE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        params.setMarginStart(dp(margin));
        params.setMarginEnd(dp(margin));
        parent.addView(divider, params);
    }

    private Button button(String title, int fill, int ink, Runnable action) {
        Button button = new Button(host);
        button.setText(title);
        button.setTextColor(ink);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(48));
        button.setPadding(dp(6), dp(7), dp(6), dp(7));
        GradientDrawable style = rounded(fill, 16);
        if (fill == PAPER) {
            style.setStroke(dp(1), LINE);
        }
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22201e1a),
                style, null));
        button.setStateListAnimator(null);
        button.setOnClickListener(view -> {
            if (usable(host)) {
                action.run();
            }
        });
        return button;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private TextView text(String content, int size, int color) {
        TextView text = new TextView(host);
        text.setText(content);
        text.setTextSize(size);
        text.setTextColor(color);
        return text;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(host);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private int dp(int value) {
        return Math.round(value * host.getResources().getDisplayMetrics().density);
    }

    private static boolean usable(Activity host) {
        return host != null && !host.isFinishing() && !host.isDestroyed();
    }

    private static String withoutTitle(String title, String status) {
        String prefix = title + " · ";
        return status.startsWith(prefix) ? status.substring(prefix.length()) : status;
    }

    private static final class AccountSection {
        final LinearLayout layout;
        final TextView account;
        final TextView sync;

        AccountSection(LinearLayout layout, TextView account, TextView sync) {
            this.layout = layout;
            this.account = account;
            this.sync = sync;
        }
    }
}
