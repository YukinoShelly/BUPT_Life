package com.mokui.buplife.homework;

import android.content.Context;

public final class HomeworkAccount {
    public static final class Token {
        public String access = "";
        public String refresh = "";
        public String userId = "";
        public String userName = "";
        public String realName = "";
        public String roleId = "";
        public long expiresAt;
    }

    public static native Token token(Context context);
    public static native void saveToken(Context context, Token token);
    public static native void clearToken(Context context);
    public static native void clearCredentials(Context context);
}
