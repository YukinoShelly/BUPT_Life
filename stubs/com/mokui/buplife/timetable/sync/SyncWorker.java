package com.mokui.buplife.timetable.sync;

import android.content.Context;
import com.mokui.buplife.timetable.model.Timetable;

public final class SyncWorker {
    public static native void applyLegacyUnchecked(Context context, Timetable timetable);
}
