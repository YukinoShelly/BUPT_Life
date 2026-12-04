package com.mokui.buplife.core;

import android.content.Context;

public final class RateGuard {
    public static final String SCOPE_HOMEWORK = "homework";

    public static final class Decision {
        public boolean allowed;
        public String reason;
        public long waitMs;
    }

    public static native Decision check(Context context, String scope);
    public static native long lastSuccess(Context context, String scope);
    public static native void recordAttempt(Context context, String scope);
    public static native void recordSuccess(Context context, String scope);
    public static native void recordFailure(Context context, String scope);
    public static native String waitText(long waitMs);
}
