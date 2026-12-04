package com.mokui.buplife.agenda;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import java.time.LocalDate;
import java.util.List;

public final class EventStore implements AutoCloseable {
    public EventStore(Context context) {
        throw new AssertionError("Compile-only APK stub");
    }
    public native long save(Event event);
    public native Event byId(long id);
    public native void delete(long id);
    public native List<Event> all();
    public native List<Event> between(LocalDate from, LocalDate through);
    public native SQLiteDatabase getWritableDatabase();
    @Override public native void close();
}
