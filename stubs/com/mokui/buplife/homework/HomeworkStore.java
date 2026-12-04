package com.mokui.buplife.homework;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import java.util.List;

public final class HomeworkStore implements AutoCloseable {
    public HomeworkStore(Context context) {
        throw new AssertionError("Compile-only APK stub");
    }

    public native SQLiteDatabase getWritableDatabase();
    public native List<Homework> all();
    public native long save(Homework homework);
    public native int merge(List<Homework> items);
    @Override public native void close();
}
