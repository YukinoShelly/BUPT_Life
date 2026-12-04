package com.mokui.buplife.homework;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

import com.mokui.buplife.AppActivity;
import com.mokui.buplife.core.RateGuard;
import com.mokui.buplife.core.Tab;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class UcloudAccess {
    private static final DateTimeFormatter SYNC_TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.ROOT)
            .withZone(ZoneId.of("Asia/Shanghai"));

    private UcloudAccess() {
    }

    public static String status(Context context) {
        if (!UcloudSessionClient.hasSession(context)) {
            return UcloudSessionClient.needsSignInAgain(context) ? "教学云 · 会话已失效" : "教学云 · 未登录";
        }
        String name = UcloudSessionClient.accountName(context);
        return name.isEmpty() ? "教学云 · 登录已保存" : "教学云 · " + name + "（登录已保存）";
    }

    public static String syncStatus(Context context) {
        if (!UcloudSessionClient.hasSession(context)) {
            return "作业同步 · 待登录";
        }
        long lastSync = RateGuard.lastSuccess(context, RateGuard.SCOPE_HOMEWORK);
        return lastSync > 0 ? "本机上次作业同步 · " + SYNC_TIME.format(Instant.ofEpochMilli(lastSync))
                : "作业同步 · 本机暂无成功记录";
    }

    public static void openAccount(Activity host) {
        Tab tab = host instanceof AppActivity ? ((AppActivity) host).tab("homework") : null;
        if (tab instanceof HomeworkTab) {
            HomeworkFlow.account((HomeworkTab) tab, host);
        } else {
            Toast.makeText(host, "请从作业页打开教学云账号", Toast.LENGTH_SHORT).show();
        }
    }

    public static void login(Activity host) {
        Tab tab = host instanceof AppActivity ? ((AppActivity) host).tab("homework") : null;
        if (tab instanceof HomeworkTab) {
            HomeworkFlow.sync((HomeworkTab) tab, host);
        } else {
            Toast.makeText(host, "请从作业页登录教学云", Toast.LENGTH_SHORT).show();
        }
    }

    static void reauthenticate(Activity host, Runnable afterLogin) {
        Tab tab = host instanceof AppActivity ? ((AppActivity) host).tab("homework") : null;
        if (tab instanceof HomeworkTab) {
            HomeworkFlow.reauthenticate((HomeworkTab) tab, host, afterLogin);
        } else {
            Toast.makeText(host, "请从作业页登录教学云", Toast.LENGTH_SHORT).show();
        }
    }
}
