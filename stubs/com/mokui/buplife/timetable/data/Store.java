package com.mokui.buplife.timetable.data;

import android.content.Context;
import com.mokui.buplife.timetable.model.Timetable;

public final class Store {
    public static native Timetable load(Context context);
    public static native void save(Context context, Timetable timetable);
}
